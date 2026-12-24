"""Import hand-labelled chat messages from production logs into the NLU dataset.

Two steps (see README "Data nyata dari log"):

1. Collect candidates
   - From the database: run export_intent_logs.sql and save the result as CSV.
   - From the application log (shadow-mode disagreements):
       uv run import_labeled_logs.py --from-app-log backend.log --out eval/candidates.csv
2. Fill the "label" column by hand (TRANSFER, TOPUP_EWALLET, MUTATION_QUERY, SPENDING_ANOMALY,
   QUEST_PROGRESS, OUT_OF_SCOPE). Leave it empty to skip a row. Then:
       uv run import_labeled_logs.py eval/candidates.csv            # dry run: report only
       uv run import_labeled_logs.py eval/candidates.csv --apply    # write the files

What --apply does:
   - masks PINs and long digit runs (account, NIK, phone) again, for rows logged before the backend redaction
     fix, and replaces them with neutral placeholders so the model never trains on real numbers;
   - skips rows already in the dataset or in the holdout (same normalize_text as prepare_dataset.py);
   - sends about 20% of the new rows to eval/holdout.jsonl (chosen by a hash of the text, so re-running
     gives the same split) and the rest to dataset_nara_nlu.jsonl, both with subgroup "real_log".
An invalid label stops the import before anything is written.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

from prepare_dataset import ALLOWED_LABELS, normalize_text

BASE_DIR = Path(__file__).resolve().parent
SUBGROUP = "real_log"

# Same rules as PiiRedactionLoggingFilter.redact() in the backend.
FREE_TEXT_SECRET = re.compile(
    r"\b(pin|password|kata sandi|sandi)\b(\s*[:=]?\s*(?:saya|aku|ku|nya)?\s*[:=]?\s*)(\d{4,8})(?!\d)",
    re.IGNORECASE,
)
LONG_DIGIT_RUN = re.compile(r"(?<!\d)\d{10,}(?!\d)")
# What the backend already wrote: "******" for a PIN, "******123" for a long number.
MASKED_NUMBER = re.compile(r"\*{6}\d{3}(?!\d)")
MASKED_SECRET = re.compile(r"\*{6}")

PLACEHOLDER_NUMBER = "0000000000"
PLACEHOLDER_SECRET = "000000"

APP_LOG_LINE = re.compile(
    r"NLU_ROUTING_DISAGREEMENT mode=(?P<mode>\S+) tier0=(?P<tier0>\S+) model=(?P<model>\S+) "
    r"p1=(?P<p1>\S+) margin=(?P<margin>\S+) decision=(?P<decision>\S+) msg=\"(?P<msg>.*)\"\s*$"
)


def scrub(text: str) -> str:
    """Mask secrets and long numbers, then turn every mask into a neutral placeholder."""
    out = FREE_TEXT_SECRET.sub(lambda m: m.group(1) + m.group(2) + "******", text)
    out = LONG_DIGIT_RUN.sub(lambda m: "******" + m.group()[-3:], out)
    out = MASKED_NUMBER.sub(PLACEHOLDER_NUMBER, out)
    out = MASKED_SECRET.sub(PLACEHOLDER_SECRET, out)
    return " ".join(out.split())


def holdout_bucket(norm_text: str, fraction: float) -> bool:
    digest = hashlib.sha256(norm_text.encode("utf-8")).digest()
    return int.from_bytes(digest[:4], "big") / 2**32 < fraction


def load_norms(path: Path) -> set[str]:
    if not path.exists():
        return set()
    with path.open("r", encoding="utf-8") as fh:
        return {normalize_text(json.loads(line)["text"]) for line in fh if line.strip()}


@dataclass
class ImportResult:
    to_dataset: list[dict] = field(default_factory=list)
    to_holdout: list[dict] = field(default_factory=list)
    unlabeled: int = 0
    duplicates: int = 0
    scrubbed: int = 0
    invalid: list[str] = field(default_factory=list)


def read_labeled_csv(path: Path) -> list[tuple[int, str, str]]:
    """Rows of (line number, text, label). Header names are case-insensitive (Oracle exports upper case)."""
    with path.open("r", encoding="utf-8-sig", newline="") as fh:
        reader = csv.DictReader(fh)
        if reader.fieldnames is None:
            return []
        cols = {name.strip().lower(): name for name in reader.fieldnames}
        if "text" not in cols or "label" not in cols:
            raise SystemExit(f"ERROR: {path} needs 'text' and 'label' columns, found {reader.fieldnames}")
        rows = []
        for line_no, row in enumerate(reader, start=2):
            rows.append((line_no, (row.get(cols["text"]) or "").strip(), (row.get(cols["label"]) or "").strip().upper()))
        return rows


def plan_import(rows: list[tuple[int, str, str]], existing_norms: set[str], holdout_fraction: float,
                subgroup: str = SUBGROUP) -> ImportResult:
    result = ImportResult()
    seen = set(existing_norms)
    for line_no, text, label in rows:
        if not text:
            continue
        if not label:
            result.unlabeled += 1
            continue
        if label not in ALLOWED_LABELS:
            result.invalid.append(f"line {line_no}: invalid label {label!r}")
            continue
        clean = scrub(text)
        if clean != " ".join(text.split()):
            result.scrubbed += 1
        norm = normalize_text(clean)
        if not norm or norm in seen:
            result.duplicates += 1
            continue
        seen.add(norm)
        record = {"text": clean, "label": label, "subgroup": subgroup}
        (result.to_holdout if holdout_bucket(norm, holdout_fraction) else result.to_dataset).append(record)
    return result


def append_jsonl(path: Path, records: list[dict]) -> None:
    if not records:
        return
    needs_newline = path.exists() and path.stat().st_size > 0 and not path.read_bytes().endswith(b"\n")
    with path.open("a", encoding="utf-8") as fh:
        if needs_newline:
            fh.write("\n")
        for record in records:
            fh.write(json.dumps(record, ensure_ascii=False) + "\n")


def candidates_from_app_log(log_path: Path, out_path: Path) -> int:
    """Turn NLU_ROUTING_DISAGREEMENT lines into a CSV to label. Repeated messages are written once."""
    seen: set[str] = set()
    rows = []
    with log_path.open("r", encoding="utf-8", errors="replace") as fh:
        for line in fh:
            m = APP_LOG_LINE.search(line)
            if not m:
                continue
            text = scrub(m.group("msg"))
            norm = normalize_text(text)
            if not norm or norm in seen:
                continue
            seen.add(norm)
            rows.append({"text": text, "label": "", "tier0": m.group("tier0"), "model": m.group("model"),
                         "p1": m.group("p1"), "decision": m.group("decision")})
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", encoding="utf-8", newline="") as fh:
        writer = csv.DictWriter(fh, fieldnames=["text", "label", "tier0", "model", "p1", "decision"])
        writer.writeheader()
        writer.writerows(rows)
    return len(rows)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("csv", nargs="?", type=Path, help="Labelled CSV with 'text' and 'label' columns")
    parser.add_argument("--apply", action="store_true", help="Write the files (default: dry run)")
    parser.add_argument("--holdout-fraction", type=float, default=0.2)
    parser.add_argument("--dataset", type=Path, default=BASE_DIR / "dataset_nara_nlu.jsonl")
    parser.add_argument("--holdout", type=Path, default=BASE_DIR / "eval" / "holdout.jsonl")
    parser.add_argument("--subgroup", default=SUBGROUP, help="Subgroup written on every new row")
    parser.add_argument("--from-app-log", type=Path, help="Build a candidate CSV from NLU_ROUTING_DISAGREEMENT log lines")
    parser.add_argument("--out", type=Path, default=BASE_DIR / "eval" / "candidates.csv")
    args = parser.parse_args(argv)

    if args.from_app_log:
        count = candidates_from_app_log(args.from_app_log, args.out)
        print(f"wrote {count} candidate messages to {args.out}; fill the 'label' column, then import it")
        return 0
    if args.csv is None:
        parser.error("give a labelled CSV, or --from-app-log")

    existing = load_norms(args.dataset) | load_norms(args.holdout) | load_norms(BASE_DIR / "eval" / "holdout_blind.jsonl")
    result = plan_import(read_labeled_csv(args.csv), existing, args.holdout_fraction, args.subgroup)

    if result.invalid:
        print("ERROR: fix these labels first (nothing was written):", file=sys.stderr)
        for problem in result.invalid:
            print(f"  {problem}", file=sys.stderr)
        print(f"  allowed: {', '.join(ALLOWED_LABELS)}", file=sys.stderr)
        return 1

    print(f"new rows -> dataset : {len(result.to_dataset)}")
    print(f"new rows -> holdout : {len(result.to_holdout)}")
    print(f"skipped (no label)  : {result.unlabeled}")
    print(f"skipped (duplicate) : {result.duplicates}")
    print(f"numbers/PIN masked  : {result.scrubbed}")
    if not args.apply:
        print("dry run: nothing written. Re-run with --apply to write.")
        return 0

    append_jsonl(args.dataset, result.to_dataset)
    append_jsonl(args.holdout, result.to_holdout)
    print(f"written. Next: uv run prepare_dataset.py && uv run train_and_export_onnx.py")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
