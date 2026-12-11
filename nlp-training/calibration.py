"""Probability calibration and gate-threshold selection for the NARA intent model (numpy only).

Used by train_and_export_onnx.py --calibrate. Kept separate so it can be unit tested without a model.

- Temperature scaling: probabilities = softmax(logits / T). T > 1 softens over-confident outputs, T < 1
  sharpens them. Argmax never changes, only how sure the model claims to be, which is what the
  confidence/margin gates and the routing policy (OOS p1 >= 0.90) read.
- Thresholds: the dual gate rejects an in-domain prediction when p1 < confidence or p1 - p2 < margin.
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np

# Safety floors: never let the gate accept guesses this uncertain, whatever a small calibration set says.
MIN_CONFIDENCE = 0.50
MIN_MARGIN = 0.10
CONF_GRID = tuple(round(x, 2) for x in np.arange(MIN_CONFIDENCE, 0.951, 0.05))
MARGIN_GRID = tuple(round(x, 2) for x in np.arange(MIN_MARGIN, 0.601, 0.05))


def softmax_t(logits: np.ndarray, temperature: float = 1.0) -> np.ndarray:
    scaled = np.asarray(logits, dtype=np.float64) / float(temperature)
    scaled = scaled - scaled.max(axis=-1, keepdims=True)
    exp = np.exp(scaled)
    return exp / exp.sum(axis=-1, keepdims=True)


def nll(logits: np.ndarray, labels: np.ndarray, temperature: float = 1.0) -> float:
    probs = softmax_t(logits, temperature)
    return float(-np.mean(np.log(probs[np.arange(len(labels)), labels] + 1e-12)))


def ece(logits: np.ndarray, labels: np.ndarray, temperature: float = 1.0, bins: int = 10) -> float:
    """Expected calibration error: average gap between stated confidence and actual accuracy."""
    probs = softmax_t(logits, temperature)
    conf = probs.max(axis=1)
    correct = probs.argmax(axis=1) == labels
    total = 0.0
    for i in range(bins):
        in_bin = (conf > i / bins) & (conf <= (i + 1) / bins)
        if in_bin.any():
            total += in_bin.mean() * abs(correct[in_bin].mean() - conf[in_bin].mean())
    return float(total)


def fit_temperature(logits: np.ndarray, labels: np.ndarray) -> float:
    """Temperature minimising NLL, by a deterministic grid search over [0.25, 10] (log-spaced)."""
    grid = np.exp(np.linspace(np.log(0.25), np.log(10.0), 400))
    losses = [nll(logits, labels, t) for t in grid]
    return float(round(grid[int(np.argmin(losses))], 3))


@dataclass(frozen=True)
class GateScore:
    confidence: float
    margin: float
    in_domain_accuracy: float
    oos_false_positives: int
    oos_total: int


def gate_score(probs: np.ndarray, labels: np.ndarray, oos_id: int, confidence: float, margin: float) -> GateScore:
    order = np.sort(probs, axis=1)[:, ::-1]
    pred = probs.argmax(axis=1)
    rejected = (pred == oos_id) | (order[:, 0] < confidence) | (order[:, 0] - order[:, 1] < margin)
    gated = np.where(rejected, oos_id, pred)
    in_domain = labels != oos_id
    accuracy = float((gated[in_domain] == labels[in_domain]).mean()) if in_domain.any() else 0.0
    false_pos = int(((gated != oos_id) & ~in_domain).sum())
    return GateScore(confidence, margin, accuracy, false_pos, int((~in_domain).sum()))


def choose_thresholds(
    probs: np.ndarray, labels: np.ndarray, oos_id: int, prefer: tuple[float, float] | None = None
) -> GateScore:
    """Pick (confidence, margin) on a calibration set.

    1. Never let more out-of-scope sentences through than the strictest setting on the grid does.
    2. Among those, maximise in-domain accuracy (fewer good requests answered with help text).
    3. Ties: with ``prefer`` (the thresholds in production), take the best setting closest to it, so the
       gate only moves as far as the validation set requires. A confident model scores equally on many
       settings, and jumping to the strictest one (0.95/0.60) rejected 13% of the in-domain holdout for
       model v4-try1 while validation looked perfect. Equal distance, or no ``prefer``: the highest
       confidence, then the highest margin (the most cautious).
    """
    scores = [gate_score(probs, labels, oos_id, c, m) for c in CONF_GRID for m in MARGIN_GRID]
    min_fp = min(s.oos_false_positives for s in scores)
    safe = [s for s in scores if s.oos_false_positives == min_fp]
    best_acc = max(s.in_domain_accuracy for s in safe)
    best = [s for s in safe if s.in_domain_accuracy == best_acc]
    if prefer is not None:
        return min(best, key=lambda s: (abs(s.confidence - prefer[0]) + abs(s.margin - prefer[1]),
                                        -s.confidence, -s.margin))
    return max(best, key=lambda s: (s.confidence, s.margin))
