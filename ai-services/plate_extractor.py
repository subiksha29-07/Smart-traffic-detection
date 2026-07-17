"""
Number plate extraction pipeline.

Strategy:
1. Use YOLO to find vehicles in the frame.
2. For each vehicle crop, run OCR on the lower ~30% (where plates are).
3. Also run OCR on the full image as a fallback.
4. Normalise and return the best candidate.
"""
import logging

import cv2
import numpy as np

from config import MIN_PLATE_AREA, VEHICLE_CLASSES
from ocr import read_plate
from plate_detector import detect_license_plates
from utils import crop_region
from yolo import detect_objects

logger = logging.getLogger(__name__)


def _lower_third(img: np.ndarray) -> np.ndarray:
    """Crop the lower third of an image (where plates typically appear)."""
    h = img.shape[0]
    return img[int(h * 0.6):, :]


def extract_plate_from_image(
    img: np.ndarray,
    detections: list[dict] | None = None,
    candidate_regions: list[tuple[int, int, int, int]] | None = None,
) -> dict:
    """
    Full pipeline: detect vehicles → crop plate region → OCR.

    Returns:
    {
      "plate":      str   — best normalised plate text (empty if none found)
      "confidence": float
      "source":     str   — "vehicle_crop" | "full_frame"
      "raw_text":   str
    }
    """
    detections = detections if detections is not None else detect_objects(img)
    vehicle_detections = [d for d in detections if d["class_id"] in VEHICLE_CLASSES]

    best_plate   = ""
    best_conf    = 0.0
    best_raw     = ""
    best_source  = "none"

    # Preferred path: a dedicated model localises the small plate before OCR.
    for plate_box in detect_license_plates(img):
        plate_crop = crop_region(img, plate_box["x1"], plate_box["y1"], plate_box["x2"], plate_box["y2"], pad=10)
        if plate_crop.size == 0:
            continue
        plate_crop = cv2.resize(plate_crop, None, fx=4.0, fy=4.0, interpolation=cv2.INTER_CUBIC)
        result = read_plate(plate_crop)
        if result["plate"] and result["confidence"] > best_conf:
            best_plate = result["plate"]
            best_conf = result["confidence"]
            best_raw = result["raw"]
            best_source = "dedicated_plate_detector"

    # Live camera fallback: OCR enlarged, caller-supplied candidate regions
    # even when the generic vehicle detector does not find a motorcycle.
    for x1, y1, x2, y2 in candidate_regions or []:
        candidate = crop_region(img, x1, y1, x2, y2, pad=8)
        if candidate.size == 0:
            continue
        candidate = np.array(candidate)
        candidate = cv2.resize(candidate, None, fx=2.5, fy=2.5, interpolation=cv2.INTER_CUBIC)
        result = read_plate(candidate)
        if result["plate"] and result["confidence"] > best_conf:
            best_plate = result["plate"]
            best_conf = result["confidence"]
            best_raw = result["raw"]
            best_source = "live_candidate_crop"

    # ── Strategy 1: crop each vehicle, focus on lower region ────────────
    for veh in vehicle_detections:
        area = (veh["x2"] - veh["x1"]) * (veh["y2"] - veh["y1"])
        if area < MIN_PLATE_AREA:
            continue

        veh_crop = crop_region(img, veh["x1"], veh["y1"], veh["x2"], veh["y2"])
        plate_region = _lower_third(veh_crop)

        if plate_region.size == 0:
            plate_region = veh_crop  # fallback: full vehicle crop

        result = read_plate(plate_region)
        if result["plate"] and result["confidence"] > best_conf:
            best_plate  = result["plate"]
            best_conf   = result["confidence"]
            best_raw    = result["raw"]
            best_source = "vehicle_crop"

    # ── Strategy 2: full-frame OCR fallback ─────────────────────────────
    if not best_plate or best_conf < 0.50:
        full_result = read_plate(img)
        if full_result["plate"] and full_result["confidence"] > best_conf:
            best_plate  = full_result["plate"]
            best_conf   = full_result["confidence"]
            best_raw    = full_result["raw"]
            best_source = "full_frame"

    logger.info("[PLATE] Result: plate=%r conf=%.3f source=%s",
                best_plate, best_conf, best_source)

    return {
        "plate":      best_plate,
        "confidence": round(best_conf, 4),
        "source":     best_source,
        "raw_text":   best_raw,
    }
