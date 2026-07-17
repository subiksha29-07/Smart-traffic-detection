"""
YOLOv8 detector wrapper.
Loads the model once as a module-level singleton so FastAPI workers
don't reload it on every request.
"""
import logging
from pathlib import Path

import numpy as np
from ultralytics import YOLO

from config import (
    YOLO_MODEL, YOLO_CONF, YOLO_IOU, YOLO_IMGSZ,
    VEHICLE_CLASSES, COCO_TRAFFIC_LIGHT,
)

logger = logging.getLogger(__name__)

# ── Singleton model ───────────────────────────────────────────────────
_model: YOLO | None = None

def _get_model() -> YOLO:
    global _model
    if _model is None:
        logger.info("[YOLO] Loading model %s ...", YOLO_MODEL)
        _model = YOLO(YOLO_MODEL)
        logger.info("[YOLO] Model ready.")
    return _model


# ── Detection result schema ───────────────────────────────────────────

def _box_to_dict(box, names: dict) -> dict:
    """Convert a single ultralytics Box object to a plain dict."""
    cls_id = int(box.cls[0])
    return {
        "class_id":   cls_id,
        "class_name": names.get(cls_id, str(cls_id)),
        "confidence": round(float(box.conf[0]), 4),
        "x1": int(box.xyxy[0][0]),
        "y1": int(box.xyxy[0][1]),
        "x2": int(box.xyxy[0][2]),
        "y2": int(box.xyxy[0][3]),
    }


# ── Public API ────────────────────────────────────────────────────────

def detect_objects(img: np.ndarray, confidence: float | None = None) -> list[dict]:
    """
    Run YOLOv8 on a BGR numpy image.
    Returns a list of detection dicts (see _box_to_dict).
    """
    model = _get_model()
    results = model.predict(
        img,
        conf=YOLO_CONF if confidence is None else confidence,
        iou=YOLO_IOU,
        imgsz=YOLO_IMGSZ,
        verbose=False,
    )

    detections = []
    if results:
        names = results[0].names
        for box in results[0].boxes:
            detections.append(_box_to_dict(box, names))
    return detections


def detect_vehicles(img: np.ndarray) -> list[dict]:
    """Return only detections that belong to vehicle classes."""
    return [d for d in detect_objects(img) if d["class_id"] in VEHICLE_CLASSES]


def detect_persons(img: np.ndarray) -> list[dict]:
    """Return only person detections."""
    from config import COCO_PERSON
    return [d for d in detect_objects(img) if d["class_id"] == COCO_PERSON]


def detect_traffic_lights(img: np.ndarray) -> list[dict]:
    """Return COCO YOLOv8 traffic-light detections (class 9)."""
    return [d for d in detect_objects(img) if d["class_id"] == COCO_TRAFFIC_LIGHT]
