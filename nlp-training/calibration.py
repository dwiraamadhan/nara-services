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


def energy_score(logits: np.ndarray, temperature: float = 1.0) -> np.ndarray:
    """Helmholtz free energy E(x; T) = -T * logsumexp(logits / T) (Liu et al., NeurIPS 2020).

    Lower (more negative) energy = confident in-domain activation; higher (less negative) energy =
    flat/uncertain out-of-distribution activation that softmax normalization can otherwise mask.
    Default T=1.0 operates directly on raw logits, decoupled from softmax calibration temperature.
    """
    t = float(temperature)
    scaled = np.asarray(logits, dtype=np.float64) / t
    max_val = scaled.max(axis=-1)
    lse = max_val + np.log(np.exp(scaled - max_val[..., None]).sum(axis=-1))
    return -t * lse


def fit_energy_threshold(
    logits: np.ndarray,
    labels: np.ndarray,
    oos_id: int,
    quantile: float = 1.0,
    margin: float = 0.25,
    temperature: float = 1.0,
) -> float:
    """Fit a conservative upper energy bound on correctly classified in-domain validation samples.

    Samples with energy > threshold are rejected as HIGH_ENERGY_OOS. Sets the bound at the high
    in-domain quantile plus a small safety buffer (tightened to the midpoint if a validation OOS
    sample sits inside the buffer) so in-domain recall is preserved while flat/OOD inputs are caught.
    """
    energies = energy_score(logits, temperature)
    preds = np.asarray(logits).argmax(axis=1)
    in_ok = (labels != oos_id) & (preds == labels)
    if not in_ok.any():
        in_ok = labels != oos_id
    if not in_ok.any():
        return float("inf")

    in_energies = energies[in_ok]
    q_val = float(np.quantile(in_energies, quantile))
    upper = q_val + float(margin)

    # If any validation OOS row was misclassified as in-domain and lies in (q_val, upper), split the gap.
    oos_mis = (labels == oos_id) & (preds != oos_id)
    if oos_mis.any():
        candidate_oos = energies[oos_mis]
        in_band = candidate_oos[(candidate_oos > q_val) & (candidate_oos < upper)]
        if in_band.size > 0:
            upper = 0.5 * (q_val + float(in_band.min()))

    return round(float(upper), 4)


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


def gate_score(
    probs: np.ndarray,
    labels: np.ndarray,
    oos_id: int,
    confidence: float,
    margin: float,
    energies: np.ndarray | None = None,
    energy_threshold: float | None = None,
) -> GateScore:
    order = np.sort(probs, axis=1)[:, ::-1]
    pred = probs.argmax(axis=1)
    rejected = (pred == oos_id) | (order[:, 0] < confidence) | (order[:, 0] - order[:, 1] < margin)
    if energies is not None and energy_threshold is not None and np.isfinite(energy_threshold):
        rejected = rejected | (energies > energy_threshold)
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
