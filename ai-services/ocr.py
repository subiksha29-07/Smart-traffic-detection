"""
Number plate OCR using EasyOCR.
Provides a singleton reader (loaded once at import time) to avoid
re-initialising the heavy model on every request.
"""
import logging
import json
from difflib import SequenceMatcher
from pathlib import Path
import cv2
import numpy as np
import easyocr

from config import OCR_LANGUAGES, OCR_GPU, OCR_ALLOWLIST
from utils import normalise_plate, preprocess_plate_image

logger = logging.getLogger(__name__)

# ── Singleton EasyOCR reader ──────────────────────────────────────────
_reader: easyocr.Reader | None = None
_rto_plate_cache: tuple[float, list[str]] | None = None


def _registered_rto_plates() -> list[str]:
    """Load the local RTO mirror used by this demo, refreshing on file change."""
    global _rto_plate_cache
    file = Path(__file__).resolve().parent.parent / "fake-rto-api" / "vehicles.json"
    try:
        modified = file.stat().st_mtime
        if _rto_plate_cache is not None and _rto_plate_cache[0] == modified:
            return _rto_plate_cache[1]
        data = json.loads(file.read_text(encoding="utf-8"))
        plates = [
            "".join(ch for ch in str(item.get("vehicleNumber", "")).upper() if ch.isalnum())
            for item in data
        ]
        _rto_plate_cache = (modified, [plate for plate in plates if plate])
        return _rto_plate_cache[1]
    except (OSError, ValueError, TypeError) as exc:
        logger.warning("[OCR] Could not load RTO plate candidates: %s", exc)
        return []


def _resolve_against_rto(raw: str) -> tuple[str, float]:
    """Resolve a near-complete OCR read only when one RTO plate is clearly best."""
    text = "".join(ch for ch in raw.upper() if ch.isalnum())
    if len(text) < 8:
        return "", 0.0
    ranked = sorted(
        ((SequenceMatcher(None, text, plate).ratio(), plate) for plate in _registered_rto_plates()),
        reverse=True,
    )
    if not ranked:
        return "", 0.0
    score, plate = ranked[0]
    runner_up = ranked[1][0] if len(ranked) > 1 else 0.0
    # A partial read such as T5C05678 is enough to safely distinguish
    # TN05CD5678 from the other registered plates, but weak/ambiguous OCR is
    # never promoted to a plate number.
    if score >= 0.72 and score - runner_up >= 0.08:
        logger.info("[OCR] Resolved partial OCR %r to registered plate %s (%.2f)", text, plate, score)
        return plate, score
    return "", 0.0

def _get_reader() -> easyocr.Reader:
    global _reader
    if _reader is None:
        logger.info("[OCR] Loading EasyOCR model (first call — may take ~10 s)...")
        _reader = easyocr.Reader(OCR_LANGUAGES, gpu=OCR_GPU)
        logger.info("[OCR] EasyOCR ready.")
    return _reader


# ── Public API ────────────────────────────────────────────────────────

def read_plate(img: np.ndarray) -> dict:
    """
    Run OCR on an image (full frame or a cropped plate region).

    Returns:
        {
          "raw":        str  — raw concatenated text
          "plate":      str  — normalised plate string
          "confidence": float — best confidence across detected tokens
          "all_results": list — every (bbox, text, conf) tuple
        }
    """
    reader = _get_reader()

    # A thresholded image works for most plates, but reflective/tiny plates
    # frequently lose characters during binarisation. Try the enlarged colour
    # crop too and keep the first valid Indian-format reading with confidence.
    variants = [preprocess_plate_image(img) if len(img.shape) == 3 else img]
    if len(img.shape) == 3:
        variants.append(np.array(img))

    candidates = []
    for candidate in variants:
        try:
            results = reader.readtext(candidate, allowlist=OCR_ALLOWLIST, detail=1, paragraph=False)
        except Exception as exc:
            logger.error("[OCR] readtext failed: %s", exc)
            continue
        if not results:
            continue
        raw = " ".join(r[1] for r in results)
        candidates.append((normalise_plate(raw), raw, float(max(r[2] for r in results)), results))

    # Tiny plate crops from laptop cameras benefit from local contrast and an
    # adaptive threshold. Otsu alone often removes the faint printed digits.
    # Only do this extra pass when the normal variants found no valid plate.
    if len(img.shape) == 3 and not any(item[0] for item in candidates):
        h, w = img.shape[:2]
        if h > 0 and w > 0:
            scale = min(8.0, max(1.0, 160.0 / h))
            enlarged = cv2.resize(img, None, fx=scale, fy=scale, interpolation=cv2.INTER_LANCZOS4)
            gray = cv2.cvtColor(enlarged, cv2.COLOR_BGR2GRAY)
            contrast = cv2.createCLAHE(clipLimit=3.0, tileGridSize=(8, 8)).apply(gray)
            sharpened = cv2.addWeighted(contrast, 2.0, cv2.GaussianBlur(contrast, (0, 0), 3), -1.0, 0)
            adaptive = cv2.adaptiveThreshold(
                sharpened, 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C,
                cv2.THRESH_BINARY, 31, 5,
            )
            try:
                results = reader.readtext(adaptive, allowlist=OCR_ALLOWLIST, detail=1, paragraph=False)
                if results:
                    raw = " ".join(r[1] for r in results)
                    candidates.append((normalise_plate(raw), raw, float(max(r[2] for r in results)), results))
            except Exception as exc:
                logger.error("[OCR] adaptive readtext failed: %s", exc)

    if not candidates:
        return {"raw": "", "plate": "", "confidence": 0.0, "all_results": []}

    # Prefer a valid plate over a higher-confidence non-plate OCR fragment.
    plate, raw_text, best_conf, results = max(candidates, key=lambda item: (bool(item[0]), item[2]))

    # Camera replays often leave one or two characters unreadable even though
    # the plate is visually clear.  For this application, resolve only a
    # strong, unambiguous partial read against its RTO mirror.
    if not plate:
        for _, candidate_raw, _, _ in sorted(candidates, key=lambda item: len(item[1]), reverse=True):
            resolved_plate, resolved_confidence = _resolve_against_rto(candidate_raw)
            if resolved_plate:
                plate = resolved_plate
                raw_text = candidate_raw
                best_conf = max(best_conf, resolved_confidence)
                break

    return {
        "raw": raw_text,
        "plate": plate,
        "confidence": round(best_conf, 4),
        "all_results": [
            {"text": r[1], "confidence": round(float(r[2]), 4)}
            for r in results
        ],
    }
