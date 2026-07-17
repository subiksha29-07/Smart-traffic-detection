"""Dedicated YOLOv8 license-plate localisation model."""
import logging

import numpy as np
from ultralytics import YOLO

from config import LICENSE_PLATE_CONF, LICENSE_PLATE_IMGSZ, LICENSE_PLATE_MODEL_PATH

logger = logging.getLogger(__name__)
_model: YOLO | None = None
_missing_logged = False


def _get_model() -> YOLO | None:
    global _model, _missing_logged
    if _model is not None:
        return _model
    if not LICENSE_PLATE_MODEL_PATH.is_file():
        if not _missing_logged:
            logger.warning("[PLATE] Dedicated plate model missing at %s", LICENSE_PLATE_MODEL_PATH)
            _missing_logged = True
        return None
    logger.info("[PLATE] Loading dedicated plate detector: %s", LICENSE_PLATE_MODEL_PATH)
    _model = YOLO(str(LICENSE_PLATE_MODEL_PATH))
    return _model


def detect_license_plates(img: np.ndarray) -> list[dict]:
    model = _get_model()
    if model is None:
        return []
    result = model.predict(img, conf=LICENSE_PLATE_CONF, imgsz=LICENSE_PLATE_IMGSZ, verbose=False)[0]
    return [{
        "confidence": round(float(box.conf[0]), 4),
        "x1": int(box.xyxy[0][0]), "y1": int(box.xyxy[0][1]),
        "x2": int(box.xyxy[0][2]), "y2": int(box.xyxy[0][3]),
    } for box in result.boxes]
