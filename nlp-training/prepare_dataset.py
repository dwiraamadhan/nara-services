"""Validate, analyze, and stratify-split NARA 6-class NLU dataset for Tier-1 BERT."""

from __future__ import annotations

import argparse
import hashlib
import json
import random
import re
import sys
from collections import Counter
from pathlib import Path

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.model_selection import train_test_split

ALLOWED_LABELS = (
    "TRANSFER",
    "TOPUP_EWALLET",
    "MUTATION_QUERY",
    "SPENDING_ANOMALY",
    "QUEST_PROGRESS",
    "OUT_OF_SCOPE",
)

# Mirrors Tier0IndonesianParser.java regexes purely for dataset coverage diagnostics.
TIER0_PATTERNS = {
    "QUEST_PROGRESS": re.compile(r"\b(quest|tantangan|progres|badge|lencana|voucher|reward|hadiah)\b"),
    "SPENDING_ANOMALY": re.compile(r"\b(bengkak|boros|lonjakan|melonjak|anomali|kenapa.*naik|kenapa.*banyak|kebocoran)\b"),
    "MUTATION_QUERY": re.compile(r"\b(habis berapa|berapa|pengeluaran|pemasukan|mutasi|transaksi|jajan|riwayat|cek)\b"),
    "TX_VERB": re.compile(r"\b(transfer(?:in|kan)?|kirim(?:in|kan)?|tf|trf|isi|topup|top-up|bayar)\b"),
    "TOPUP_EWALLET": re.compile(r"\b(isi|topup|top-up|top up|bayar|gopay|ovo|linkaja|ewallet|e-wallet)\b"),
    "TRANSFER": re.compile(r"\b(transfer(?:in|kan)?|kirim(?:in|kan)?|tf|trf)\b"),
}


def simulate_tier0(text: str) -> str:
    lower = text.lower()
    if TIER0_PATTERNS["QUEST_PROGRESS"].search(lower):
        return "QUEST_PROGRESS"
    if TIER0_PATTERNS["SPENDING_ANOMALY"].search(lower):
        return "SPENDING_ANOMALY"
    if TIER0_PATTERNS["MUTATION_QUERY"].search(lower) and not TIER0_PATTERNS["TX_VERB"].search(lower):
        return "MUTATION_QUERY"
    if TIER0_PATTERNS["TOPUP_EWALLET"].search(lower):
        return "TOPUP_EWALLET"
    if TIER0_PATTERNS["TRANSFER"].search(lower):
        return "TRANSFER"
    return "UNKNOWN"


def normalize_text(text: str) -> str:
    return " ".join(text.lower().strip().split())


def normalize_alnum(text: str) -> str:
    return " ".join(re.findall(r"[a-z0-9]+", text.lower()))


def val_bucket(norm_text: str, val_fraction: float = 0.20, salt: str = "nara-nlu-val-v1") -> bool:
    """Deterministic hash-based assignment so adding rows never shuffles existing train/val rows."""
    digest = hashlib.sha256(f"{salt}:{norm_text}".encode("utf-8")).digest()
    return int.from_bytes(digest[:4], "big") / 2**32 < val_fraction


def split_train_val(
    records: list[dict],
    split_mode: str = "hash",
    val_fraction: float = 0.20,
    seed: int = 42,
) -> tuple[list[dict], list[dict]]:
    if split_mode == "hash":
        train_records: list[dict] = []
        val_records: list[dict] = []
        for row in records:
            if val_bucket(normalize_text(row["text"]), val_fraction=val_fraction):
                val_records.append(row)
            else:
                train_records.append(row)
        return train_records, val_records
    labels = [r["label"] for r in records]
    return train_test_split(
        records,
        test_size=val_fraction,
        random_state=seed,
        stratify=labels,
    )


# Intent-bearing words: typos are injected here first because that is where a real user's slip
# hurts classification most (and mirrors what Tier0IndonesianParser.normalizeTypos repairs).
TYPO_TARGET_WORDS = {
    "transfer", "transferin", "kirim", "kirimin", "kirimkan", "tf", "trf", "operin", "pindahin", "setorin",
    "topup", "isi", "gopay", "ovo", "linkaja", "dana", "shopeepay", "saldo", "dompet",
    "mutasi", "pengeluaran", "pemasukan", "riwayat", "transaksi", "berapa", "habis", "jajan",
    "bengkak", "boros", "lonjakan", "melonjak", "anomali", "naik",
    "quest", "tantangan", "progres", "badge", "lencana", "voucher", "reward", "hadiah", "misi", "poin",
}

QWERTY_ROWS = ["qwertyuiop", "asdfghjkl", "zxcvbnm"]
QWERTY_NEIGHBOURS: dict[str, str] = {}
for _r, _row in enumerate(QWERTY_ROWS):
    for _c, _ch in enumerate(_row):
        near = []
        if _c > 0:
            near.append(_row[_c - 1])
        if _c < len(_row) - 1:
            near.append(_row[_c + 1])
        QWERTY_NEIGHBOURS[_ch] = "".join(near)


def corrupt_word(word: str, rng: random.Random) -> str:
    """One keyboard slip: adjacent swap, dropped letter, doubled letter, or neighbour-key substitution.
    The first letter is kept, as in most real typos."""
    if len(word) < 4:
        return word
    i = rng.randrange(1, len(word) - 1)
    op = rng.choice(("swap", "drop", "double", "neighbour"))
    if op == "swap":
        return word[:i] + word[i + 1] + word[i] + word[i + 2:]
    if op == "drop":
        return word[:i] + word[i + 1:]
    if op == "double":
        return word[:i] + word[i] + word[i:]
    near = QWERTY_NEIGHBOURS.get(word[i], "")
    return word[:i] + rng.choice(near) + word[i + 1:] if near else word


def make_typo_variant(text: str, rng: random.Random) -> str:
    tokens = text.split()
    alpha_idx = [i for i, t in enumerate(tokens) if t.isalpha() and len(t) >= 4]
    if not alpha_idx:
        return text
    preferred = [i for i in alpha_idx if tokens[i].lower() in TYPO_TARGET_WORDS]
    idx = rng.choice(preferred) if preferred and rng.random() < 0.8 else rng.choice(alpha_idx)
    tokens[idx] = corrupt_word(tokens[idx], rng)
    return " ".join(tokens)


def near_duplicates(eval_texts: list[str], data_texts: list[str], threshold: float = 0.80) -> list[tuple[float, str, str]]:
    """(similarity, eval text, closest dataset text) for eval rows that a dataset row nearly repeats, most similar
    first. Cosine over character 3-5-grams, so a paraphrase that only swaps a word or adds a typo still counts."""
    if not eval_texts or not data_texts:
        return []
    vectorizer = TfidfVectorizer(analyzer="char_wb", ngram_range=(3, 5)).fit(data_texts)
    sims = (vectorizer.transform(eval_texts) @ vectorizer.transform(data_texts).T).toarray()
    best = sims.argmax(axis=1)
    hits = [(float(sims[i][j]), eval_texts[i], data_texts[j]) for i, j in enumerate(best) if sims[i][j] >= threshold]
    return sorted(hits, reverse=True)


def load_holdout_norms(path: Path) -> set[str]:
    """Normalized texts of eval/holdout.jsonl (hand-written, never trained on). Validates labels and duplicates."""
    if not path.exists():
        return set()
    norms: set[str] = set()
    with path.open("r", encoding="utf-8") as fh:
        for line_no, raw in enumerate(fh, start=1):
            if not raw.strip():
                continue
            item = json.loads(raw)
            if item.get("label") not in ALLOWED_LABELS:
                raise SystemExit(f"ERROR: holdout line {line_no}: invalid label {item.get('label')!r}")
            norm = normalize_text(str(item.get("text", "")))
            if not norm or norm in norms:
                raise SystemExit(f"ERROR: holdout line {line_no}: blank or duplicate text")
            norms.add(norm)
    return norms


def augment_with_typos(train_records: list[dict], blocked_norms: set[str], variants: int, seed: int) -> list[dict]:
    """Adds up to `variants` typo copies per TRAIN row (all labels, OOS included so the model does not
    learn "typo means in-domain"). Copies that collide with any existing train/val text are skipped,
    so val stays leakage-free."""
    rng = random.Random(seed)
    seen = set(blocked_norms)
    augmented: list[dict] = []
    for row in train_records:
        for _ in range(variants):
            for _attempt in range(5):
                variant = make_typo_variant(row["text"], rng)
                norm = normalize_text(variant)
                if norm not in seen:
                    seen.add(norm)
                    augmented.append({"text": variant, "label": row["label"], "subgroup": "aug_typo"})
                    break
    return augmented


def main() -> int:
    cli = argparse.ArgumentParser(description="Validate, split and typo-augment the NARA NLU dataset")
    cli.add_argument("--typo-variants", type=int, default=1,
                     help="Typo-augmented copies per TRAIN row (0 disables augmentation)")
    cli.add_argument("--split-mode", choices=("hash", "stratified"), default="hash",
                     help="Deterministic hash split (stable across dataset additions) or sklearn stratified split")
    cli.add_argument("--val-fraction", type=float, default=0.20)
    cli.add_argument("--seed", type=int, default=42)
    args = cli.parse_args()

    base_dir = Path(__file__).resolve().parent
    dataset_path = base_dir / "dataset_nara_nlu.jsonl"
    data_dir = base_dir / "data"
    data_dir.mkdir(parents=True, exist_ok=True)

    if not dataset_path.exists():
        print(f"ERROR: Dataset not found at {dataset_path}", file=sys.stderr)
        return 1

    records: list[dict] = []
    seen_norm: dict[str, int] = {}
    duplicates: list[tuple[int, str]] = []

    with dataset_path.open("r", encoding="utf-8") as fh:
        for line_no, raw_line in enumerate(fh, start=1):
            stripped = raw_line.strip()
            if not stripped:
                continue
            item = json.loads(stripped)
            text = str(item.get("text", "")).strip()
            label = str(item.get("label", "")).strip()
            subgroup = str(item.get("subgroup", "general")).strip()

            if not text:
                print(f"ERROR: Blank text at line {line_no}", file=sys.stderr)
                return 1
            if label not in ALLOWED_LABELS:
                print(f"ERROR: Invalid label '{label}' at line {line_no}", file=sys.stderr)
                return 1

            norm = normalize_text(text)
            if norm in seen_norm:
                duplicates.append((line_no, text))
            else:
                seen_norm[norm] = line_no
                records.append({"text": text, "label": label, "subgroup": subgroup})

    if duplicates:
        print(f"ERROR: Found {len(duplicates)} duplicate utterance(s):", file=sys.stderr)
        for line_no, dup_text in duplicates[:10]:
            print(f"  line {line_no}: {dup_text}", file=sys.stderr)
        return 1

    label_counts = Counter(r["label"] for r in records)
    oos_subgroups = Counter(r["subgroup"] for r in records if r["label"] == "OUT_OF_SCOPE")

    train_records, val_records = split_train_val(
        records,
        split_mode=args.split_mode,
        val_fraction=args.val_fraction,
        seed=args.seed,
    )

    train_norms = {normalize_text(r["text"]) for r in train_records}
    val_norms = {normalize_text(r["text"]) for r in val_records}
    overlap = train_norms & val_norms
    if overlap:
        print(f"ERROR: Train/Val leakage detected ({len(overlap)} rows)", file=sys.stderr)
        return 1

    holdout_norms = load_holdout_norms(base_dir / "eval" / "holdout.jsonl")
    weird_holdout_norms = load_holdout_norms(base_dir / "eval" / "holdout_weird.jsonl")
    blind_norms = load_holdout_norms(base_dir / "eval" / "holdout_blind.jsonl")
    all_holdout_norms = holdout_norms | weird_holdout_norms | blind_norms
    leaked = all_holdout_norms & (train_norms | val_norms)
    if leaked:
        print(f"ERROR: Holdout leaks into train/val ({len(leaked)} rows), e.g. {sorted(leaked)[:3]}", file=sys.stderr)
        return 1

    holdout_alnums = {normalize_alnum(t) for t in all_holdout_norms if normalize_alnum(t)}
    data_alnums = {normalize_alnum(t) for t in (train_norms | val_norms) if normalize_alnum(t)}
    near_leaked = holdout_alnums & data_alnums
    if near_leaked:
        print(f"ERROR: Holdout punctuation-stripped near-leak ({len(near_leaked)} rows), e.g. {sorted(near_leaked)[:3]}", file=sys.stderr)
        return 1

    # The older holdouts already have paraphrases in the dataset, so only the blind set is held to this rule.
    near = near_duplicates(sorted(blind_norms), [r["text"].lower() for r in records])
    if near:
        print(f"ERROR: {len(near)} blind holdout row(s) nearly repeated in the dataset. Remove the dataset row if it "
              "was written after the blind row, otherwise the blind row:", file=sys.stderr)
        for sim, blind_text, data_text in near[:10]:
            print(f"  {sim:.2f} blind: {blind_text}  <=  dataset: {data_text}", file=sys.stderr)
        return 1

    augmented = augment_with_typos(
        train_records, train_norms | val_norms | all_holdout_norms, args.typo_variants, args.seed)
    original_train_count = len(train_records)
    train_records = train_records + augmented

    tier0_unknown_count = sum(1 for r in records if simulate_tier0(r["text"]) == "UNKNOWN")
    tier0_oos_false_positive = sum(
        1 for r in records if r["label"] == "OUT_OF_SCOPE" and simulate_tier0(r["text"]) != "UNKNOWN"
    )

    train_path = data_dir / "train.jsonl"
    val_path = data_dir / "val.jsonl"
    summary_path = data_dir / "dataset_summary.json"

    for out_path, rows in ((train_path, train_records), (val_path, val_records)):
        with out_path.open("w", encoding="utf-8") as fh:
            for row in rows:
                fh.write(json.dumps(row, ensure_ascii=False) + "\n")

    train_counts = Counter(r["label"] for r in train_records)
    val_counts = Counter(r["label"] for r in val_records)
    total = len(records)
    oos_ratio = round(label_counts["OUT_OF_SCOPE"] / total, 4)

    summary = {
        "split_mode": args.split_mode,
        "total_samples": total,
        "train_samples": len(train_records),
        "train_original_samples": original_train_count,
        "train_typo_augmented_samples": len(augmented),
        "val_samples": len(val_records),
        "train_val_overlap": len(overlap),
        "oos_ratio": oos_ratio,
        "class_distribution": {
            lbl: {
                "total": label_counts[lbl],
                "train": train_counts[lbl],
                "val": val_counts[lbl],
            }
            for lbl in ALLOWED_LABELS
        },
        "holdout_samples": len(holdout_norms),
        "holdout_blind_samples": len(blind_norms),
        "oos_subgroups": dict(sorted(oos_subgroups.items())),
        "diagnostics": {
            "tier0_unknown_count": tier0_unknown_count,
            "tier0_oos_keyword_false_positives": tier0_oos_false_positive,
        },
    }

    summary_path.write_text(json.dumps(summary, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    print("=== NARA NLU Dataset Validation & Stratified Split Report ===")
    print(f"Total unique samples : {total}")
    print(f"Train / Val split    : {original_train_count} / {len(val_records)} (overlap: {len(overlap)})")
    print(f"Typo augmentation    : +{len(augmented)} train rows (train total {len(train_records)}; val untouched)")
    print(f"Holdout (eval only)  : {len(holdout_norms)} hand-written rows, no overlap with train/val/augmentation")
    print(f"OUT_OF_SCOPE ratio   : {oos_ratio * 100:.2f}% ({label_counts['OUT_OF_SCOPE']}/{total})")
    print("\nPer-class distribution:")
    for lbl in ALLOWED_LABELS:
        print(f"  - {lbl:<18}: total={label_counts[lbl]:>3} | train={train_counts[lbl]:>3} | val={val_counts[lbl]:>3}")
    print("\nOUT_OF_SCOPE subgroups:")
    for sg, cnt in sorted(oos_subgroups.items()):
        print(f"  - {sg:<24}: {cnt}")
    print(
        f"\nTier-0 Regex Diagnostics: {tier0_unknown_count}/{total} fall through to Tier-1; "
        f"{tier0_oos_false_positive} OOS hard-negatives contain banking keywords (proves why Tier-1 BERT + Guardrails are required)."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
