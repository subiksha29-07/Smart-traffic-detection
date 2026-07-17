"""
Helmet detector.

Priority:
  1. If models/helmet.pt exists (dedicated Roboflow/custom model) → use it directly.
     Expected classes: "With Helmet" / "Without Helmet" (or similar).
  2. Fallback: use the base yolov8n.pt (COCO) with a person+motorcycle heuristic.
     - Detects motorcycles and persons via COCO class IDs.
     - Any rider on a motorcycle is flagged as NO_HELMET (conservative/heuristic).
     - This is the same logic that was previously in violation_detector.py but
       now lives here so violation_detector can call detect_helmets() uniformly.
"""
import logging
from pathlib import Path

import numpy as np
from ultralytics import YOLO

from config import (
    HELMET_CONF, HELMET_MODEL_PATH, YOLO_IMGSZ,
    COCO_MOTORCYCLE, COCO_BICYCLE, COCO_PERSON,
    YOLO_MODEL, YOLO_CONF,
)

logger = logging.getLogger(__name__)

# ── model singletons ──────────────────────────────────────────────────
_helmet_model: YOLO | None = None
_base_model:   YOLO | None = None

# True when a dedicated helmet.pt with "With Helmet"/"Without Helmet" classes is loaded
_using_dedicated = False


def _is_dedicated_model(path: Path) -> bool:
    """Return True only when path points to a real dedicated helmet model (not base yolov8n)."""
    return path.is_file() and path.name != Path(YOLO_MODEL).name


def _get_model() -> tuple[YOLO, bool]:
    """Return (model, is_dedicated).  Loads once, cached in module globals."""
    global _helmet_model, _base_model, _using_dedicated

    if _helmet_model is not None:
        return _helmet_model, _using_dedicated

    if _is_dedicated_model(HELMET_MODEL_PATH):
        logger.info("[HELMET] Loading dedicated helmet model: %s", HELMET_MODEL_PATH)
        _helmet_model = YOLO(str(HELMET_MODEL_PATH))
        _using_dedicated = True
        logger.info("[HELMET] Dedicated model ready.")
    else:
        logger.info("[HELMET] No dedicated helmet.pt found — using COCO heuristic via %s", YOLO_MODEL)
        _helmet_model = YOLO(YOLO_MODEL)
        _using_dedicated = False

    return _helmet_model, _using_dedicated


def using_dedicated_helmet_model() -> bool:
    """Report whether a real helmet model is configured, without loading it."""
    return _using_dedicated or _is_dedicated_model(HELMET_MODEL_PATH)


# ── helpers ───────────────────────────────────────────────────────────

def _overlaps(a: dict, b: dict, threshold: float = 0.15) -> bool:
    """True if inner box 'a' overlaps outer box 'b' by at least threshold of a's area."""
    ix1 = max(a["x1"], b["x1"])
    iy1 = max(a["y1"], b["y1"])
    ix2 = min(a["x2"], b["x2"])
    iy2 = min(a["y2"], b["y2"])
    inter = max(0, ix2 - ix1) * max(0, iy2 - iy1)
    area_a = max(1, (a["x2"] - a["x1"]) * (a["y2"] - a["y1"]))
    return (inter / area_a) >= threshold


def _box(box) -> dict:
    return {
        "x1": int(box.xyxy[0][0]), "y1": int(box.xyxy[0][1]),
        "x2": int(box.xyxy[0][2]), "y2": int(box.xyxy[0][3]),
    }


# ── public API ────────────────────────────────────────────────────────

def detect_helmets(img: np.ndarray) -> list[dict]:
    """
    Returns a list of helmet detection dicts.

    Each dict has:
      class_name    : "With Helmet" | "Without Helmet"
      helmet_status : "with" | "without"
      confidence    : float
      x1, y1, x2, y2: bounding box

    When using the COCO fallback:
      - Each rider detected on a motorcycle is returned as "Without Helmet"
        (conservative — we cannot confirm helmet presence without a dedicated model).
      - confidence is set to the motorcycle detection confidence.
    """
    # The COCO fallback requires a second complete YOLO pass, but cannot prove
    # a helmet violation and is never ticketed by the live pipeline.  Skipping
    # it keeps each live frame to one object-model inference.
    if not _is_dedicated_model(HELMET_MODEL_PATH):
        return []

    model, dedicated = _get_model()

    results = model.predict(img, conf=HELMET_CONF if dedicated else YOLO_CONF,
                            imgsz=YOLO_IMGSZ, verbose=False)
    if not results:
        return []

    names = results[0].names
    detections = []

    if dedicated:
        # ── Dedicated helmet model path ───────────────────────────────
        for box in results[0].boxes:
            cls_id = int(box.cls[0])
            label = str(names[cls_id])
            normalized = label.lower().replace("_", " ").replace("-", " ")
            status = "without" if ("without" in normalized or "no helmet" in normalized) else "with"
            detections.append({
                "class_id":     cls_id,
                "class_name":   label,
                "helmet_status": status,
                "confidence":   round(float(box.conf[0]), 4),
                **_box(box),
            })
    else:
        # ── COCO heuristic fallback ───────────────────────────────────
        raw = []
        for box in results[0].boxes:
            cls_id = int(box.cls[0])
            raw.append({
                "class_id":   cls_id,
                "class_name": names.get(cls_id, str(cls_id)),
                "confidence": round(float(box.conf[0]), 4),
                **_box(box),
            })

        motorcycles = [d for d in raw if d["class_id"] in {COCO_MOTORCYCLE, COCO_BICYCLE}]
        persons     = [d for d in raw if d["class_id"] == COCO_PERSON]

        for bike in motorcycles:
            riders = [p for p in persons if _overlaps(p, bike)]
            for rider in riders:
                # Without dedicated model we can't confirm helmet — flag as without
                detections.append({
                    "class_id":      -1,
                    "class_name":    "Without Helmet",
                    "helmet_status": "without",
                    "confidence":    round(min(bike["confidence"], rider["confidence"]), 4),
                    "x1": rider["x1"], "y1": rider["y1"],
                    "x2": rider["x2"], "y2": rider["y2"],
                    "note": "heuristic — place models/helmet.pt for real detection",
                })

    return detections
