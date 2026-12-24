"""Tests for prepare_dataset.py. Run from nlp-training/:  uv run python -m unittest discover tests"""

from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import prepare_dataset as prep  # noqa: E402


class HashSplitTest(unittest.TestCase):
    def test_hash_split_is_invariant_to_dataset_growth(self):
        base = [
            {"text": f"transfer ke teman{i} 50rb", "label": "TRANSFER", "subgroup": "general"}
            for i in range(100)
        ]
        tr1, va1 = prep.split_train_val(base, split_mode="hash", val_fraction=0.20)
        va1_texts = {r["text"] for r in va1}
        tr1_texts = {r["text"] for r in tr1}

        expanded = base + [
            {"text": f"isi gopay nominal {i}0rb dong", "label": "TOPUP_EWALLET", "subgroup": "general"}
            for i in range(1, 80)
        ]
        tr2, va2 = prep.split_train_val(expanded, split_mode="hash", val_fraction=0.20)
        va2_base = {r["text"] for r in va2 if r["label"] == "TRANSFER"}
        tr2_base = {r["text"] for r in tr2 if r["label"] == "TRANSFER"}

        self.assertEqual(va1_texts, va2_base)
        self.assertEqual(tr1_texts, tr2_base)
        self.assertEqual(tr1_texts & va1_texts, set())

    def test_hash_split_ratio_is_near_target_fraction(self):
        rows = [
            {"text": f"cek mutasi transaksi ke {i} bulan ini", "label": "MUTATION_QUERY", "subgroup": "general"}
            for i in range(300)
        ]
        tr, va = prep.split_train_val(rows, split_mode="hash", val_fraction=0.20)
        self.assertEqual(len(tr) + len(va), 300)
        self.assertTrue(40 <= len(va) <= 80, f"Unexpected val count: {len(va)}")

    def test_typo_augmentation_never_collides_with_blocked_texts(self):
        train = [
            {"text": "tolong transfer ke siti 50rb", "label": "TRANSFER", "subgroup": "general"},
            {"text": "..........", "label": "OUT_OF_SCOPE", "subgroup": "gibberish_noise"},
        ]
        blocked = {prep.normalize_text(r["text"]) for r in train} | {"tolong trasnfer ke siti 50rb"}
        aug = prep.augment_with_typos(train, blocked, variants=2, seed=42)
        for row in aug:
            self.assertNotIn(prep.normalize_text(row["text"]), blocked)
            self.assertEqual(row["subgroup"], "aug_typo")
        # Non-alphabetic gibberish produces no typo copy
        self.assertTrue(all(r["label"] == "TRANSFER" for r in aug))

    def test_normalize_alnum_strips_punctuation(self):
        self.assertEqual(prep.normalize_alnum("Apa kabar, NARA?!"), "apa kabar nara")
        self.assertEqual(prep.normalize_alnum("??? !!!"), "")

    def test_near_duplicates_flags_reworded_rows_only(self):
        data = ["cek mutasi rekening minggu lalu dong", "isi gopay 50rb"]
        hits = prep.near_duplicates(["cek mutasi rekening minggu lalu", "resep nasi goreng"], data)
        self.assertEqual([(h[1], h[2]) for h in hits], [("cek mutasi rekening minggu lalu", data[0])])
        self.assertEqual(prep.near_duplicates([], data), [])


if __name__ == "__main__":
    unittest.main()
