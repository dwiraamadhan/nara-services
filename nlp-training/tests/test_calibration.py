"""Tests for calibration.py. Run from nlp-training/:  uv run python -m unittest discover tests"""

from __future__ import annotations

import sys
import unittest
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import calibration as cal  # noqa: E402

OOS = 2  # 3-class toy problem: 0, 1 in-domain, 2 = OUT_OF_SCOPE


class TemperatureTest(unittest.TestCase):
    def test_temperature_softens_without_changing_argmax(self):
        logits = np.array([[4.0, 1.0, 0.0], [0.0, 3.0, 2.5]])
        sharp, soft = cal.softmax_t(logits, 1.0), cal.softmax_t(logits, 3.0)
        self.assertTrue(np.array_equal(sharp.argmax(1), soft.argmax(1)))
        self.assertTrue(np.all(soft.max(1) < sharp.max(1)))
        np.testing.assert_allclose(soft.sum(1), 1.0)

    def test_fit_recovers_overconfidence(self):
        # Logits that are 3x too large: the model claims far more certainty than it has.
        # Labels are drawn from softmax(true_logits), so true_logits are calibrated and the right T is 3.
        rng = np.random.default_rng(0)
        true_logits = rng.normal(0, 2, (4000, 3))
        labels = np.array([rng.choice(3, p=p) for p in cal.softmax_t(true_logits)])
        t = cal.fit_temperature(true_logits * 3.0, labels)
        self.assertTrue(2.4 < t < 3.6, t)
        self.assertLess(cal.ece(true_logits * 3.0, labels, t), cal.ece(true_logits * 3.0, labels, 1.0))

    def test_well_calibrated_logits_keep_temperature_near_one(self):
        rng = np.random.default_rng(1)
        logits = rng.normal(0, 2, (3000, 3))
        probs = cal.softmax_t(logits)
        labels = np.array([rng.choice(3, p=p) for p in probs])
        self.assertTrue(0.85 < cal.fit_temperature(logits, labels) < 1.15)


class ThresholdTest(unittest.TestCase):
    def setUp(self):
        # in-domain rows: confident, medium (p1 0.62), and one OOS row the model confidently gets wrong.
        self.probs = np.array([
            [0.95, 0.03, 0.02],   # class 0, correct
            [0.62, 0.30, 0.08],   # class 0, correct but unsure
            [0.05, 0.90, 0.05],   # class 1, correct
            [0.02, 0.03, 0.95],   # OOS, correct
            [0.70, 0.10, 0.20],   # OOS sentence the model calls class 0 with 0.70
        ])
        self.labels = np.array([0, 0, 1, OOS, OOS])

    def test_gate_score(self):
        s = cal.gate_score(self.probs, self.labels, OOS, 0.78, 0.25)
        self.assertAlmostEqual(s.in_domain_accuracy, 2 / 3)
        self.assertEqual(s.oos_false_positives, 0)

    def test_choose_never_trades_oos_safety_for_recall(self):
        best = cal.choose_thresholds(self.probs, self.labels, OOS)
        # Accepting the 0.62 row would need confidence <= 0.60, which also lets the 0.70 OOS row through.
        self.assertEqual(best.oos_false_positives, 0)
        self.assertGreater(best.confidence, 0.70)
        self.assertAlmostEqual(best.in_domain_accuracy, 2 / 3)

    def test_choose_lowers_confidence_when_it_is_safe(self):
        probs, labels = self.probs[:4], self.labels[:4]
        best = cal.choose_thresholds(probs, labels, OOS)
        self.assertEqual(best.in_domain_accuracy, 1.0)
        self.assertEqual(best.confidence, 0.60)  # highest grid value that still accepts p1 = 0.62
        self.assertGreaterEqual(best.margin, cal.MIN_MARGIN)

    def test_tie_keeps_production_thresholds(self):
        probs, labels = self.probs[:4], self.labels[:4]
        # 0.50/0.10 accepts the same sentences as the most cautious best setting (0.60/...), so it is kept.
        kept = cal.choose_thresholds(probs, labels, OOS, prefer=(0.50, 0.10))
        self.assertEqual((kept.confidence, kept.margin), (0.50, 0.10))
        self.assertEqual(kept.in_domain_accuracy, 1.0)

    def test_preference_never_overrides_safety_or_accuracy(self):
        # 0.95 rejects the 0.62 row, so it is not among the best and the usual choice is made.
        best = cal.choose_thresholds(self.probs[:4], self.labels[:4], OOS, prefer=(0.95, 0.60))
        self.assertEqual(best.confidence, 0.60)
        unsafe = cal.choose_thresholds(self.probs, self.labels, OOS, prefer=(0.50, 0.10))
        self.assertEqual(unsafe.oos_false_positives, 0)

    def test_tightens_only_as_far_as_needed(self):
        # The 0.70 OOS row forces confidence above 0.70; the gate moves to the nearest safe setting
        # instead of the strictest one on the grid.
        best = cal.choose_thresholds(self.probs, self.labels, OOS, prefer=(0.60, 0.20))
        self.assertEqual(best.oos_false_positives, 0)
        self.assertGreater(best.confidence, 0.70)
        self.assertLess(best.confidence, max(cal.CONF_GRID))
        strictest = cal.choose_thresholds(self.probs, self.labels, OOS)
        self.assertLessEqual(best.confidence, strictest.confidence)

    def test_floors(self):
        self.assertEqual(min(cal.CONF_GRID), cal.MIN_CONFIDENCE)
        self.assertEqual(min(cal.MARGIN_GRID), cal.MIN_MARGIN)


class EnergyGateTest(unittest.TestCase):
    def test_energy_separates_strong_in_domain_from_flat_ood_logits(self):
        strong = np.array([[5.0, -1.0, -1.0]])
        flat_ood = np.array([[1.4, -0.3, -0.4]])
        e_strong = float(cal.energy_score(strong)[0])
        e_flat = float(cal.energy_score(flat_ood)[0])
        self.assertLess(e_strong, e_flat)
        self.assertAlmostEqual(e_strong, -np.log(np.exp(5.0) + 2 * np.exp(-1.0)), places=6)

    def test_fit_energy_threshold_catches_flat_oos_without_hurting_in_domain(self):
        logits = np.array([
            [4.8, -1.0, -1.0],   # class 0, strong in-domain
            [4.5, -0.8, -1.1],   # class 0, strong in-domain
            [-1.0, 4.6, -0.9],   # class 1, strong in-domain
            [-1.2, -1.0, 4.4],   # OOS, correct
            [1.6, -0.3, -0.4],   # flat OOS mispredicted as class 0 with ~0.77 softmax prob
        ])
        labels = np.array([0, 0, 1, OOS, OOS])
        probs = cal.softmax_t(logits, 1.0)
        energies = cal.energy_score(logits)
        thresh = cal.fit_energy_threshold(logits, labels, OOS, quantile=1.0, margin=0.20)

        without_energy = cal.gate_score(probs, labels, OOS, 0.60, 0.20)
        with_energy = cal.gate_score(probs, labels, OOS, 0.60, 0.20, energies=energies, energy_threshold=thresh)

        self.assertEqual(without_energy.oos_false_positives, 1)
        self.assertEqual(with_energy.oos_false_positives, 0)
        self.assertEqual(with_energy.in_domain_accuracy, 1.0)


if __name__ == "__main__":
    unittest.main()
