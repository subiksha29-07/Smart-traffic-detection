"""
Central configuration for the AI service.
All tunable parameters live here — change here, applies everywhere.
"""

import os
from pathlib import Path
from dotenv import load_dotenv

# The AI service is started from ai-services/, while secrets live in the
# project-root .env. Load it once before reading model and camera settings.
SERVICE_DIR = Path(__file__).resolve().parent
load_dotenv(SERVICE_DIR.parent / ".env")

# ── YOLO ─────────────────────────────────────────────────────────────
# Use an absolute path so startup is independent of the process working directory.
YOLO_MODEL       = str(SERVICE_DIR / "yolov8n.pt")
YOLO_CONF        = 0.25                # minimum detection confidence
YOLO_IOU         = 0.45                # NMS IoU threshold
YOLO_IMGSZ       = 640                 # inference image size
COCO_TRAFFIC_LIGHT = 9                 # COCO traffic-light class

# ── Helmet model ─────────────────────────────────────────────────────
# Falls back to the base YOLO model if no dedicated helmet.pt is present.
MODELS_DIR = SERVICE_DIR / "models"
_helmet_env = os.getenv("HELMET_MODEL_PATH", "")
if _helmet_env:
    HELMET_MODEL_PATH = Path(_helmet_env)
elif (MODELS_DIR / "helmet.pt").is_file():
    HELMET_MODEL_PATH = MODELS_DIR / "helmet.pt"
else:
    # Fallback: reuse the base YOLOv8n already on disk
    HELMET_MODEL_PATH = Path(YOLO_MODEL)
HELMET_CONF = float(os.getenv("HELMET_CONF", "0.40"))

# ── License plate model ───────────────────────────────────────────────
LICENSE_PLATE_MODEL_PATH = MODELS_DIR / "license_plate.pt" if (MODELS_DIR / "license_plate.pt").is_file() else MODELS_DIR / "license_plate.pt"
LICENSE_PLATE_CONF = float(os.getenv("LICENSE_PLATE_CONF", "0.30"))

# Dedicated plate localisation model. OCR is run only after this detector
# isolates the plate, which is much more reliable for a phone-screen replay.
LICENSE_PLATE_MODEL_PATH = Path(os.getenv("LICENSE_PLATE_MODEL_PATH", MODELS_DIR / "license_plate.pt"))
LICENSE_PLATE_CONF = float(os.getenv("LICENSE_PLATE_CONF", "0.20"))
# Plates occupy a tiny part of a laptop-camera frame. Run only the dedicated
# plate localiser at higher resolution; the fast live violation detector stays
# at 640px.
LICENSE_PLATE_IMGSZ = int(os.getenv("LICENSE_PLATE_IMGSZ", "1280"))

# ── Speed calibration ────────────────────────────────────────────────
# Set this value per installed camera after measuring the road plane.
PIXELS_PER_METER = float(os.getenv("PIXELS_PER_METER", "0"))

# ── OCR ──────────────────────────────────────────────────────────────
OCR_LANGUAGES    = ["en"]              # EasyOCR language list
OCR_GPU          = False               # set True if CUDA available
OCR_ALLOWLIST    = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

# ── IMAGE QUALITY ─────────────────────────────────────────────────────
BLUR_THRESHOLD   = 80.0                # Laplacian variance; below = blurry
MIN_PLATE_AREA   = 500                 # px² — ignore tiny bounding boxes

# ── VIOLATION FINE TABLE (INR) ────────────────────────────────────────
FINE_TABLE: dict[str, float] = {
    "NO_HELMET":            500.0,
    "TRIPLE_RIDING":        500.0,
    "SIGNAL_JUMPING":      1500.0,
    "OVERSPEED":           1000.0,
    "WRONG_SIDE":           500.0,
    "NO_SEATBELT":          500.0,
    "MOBILE_WHILE_DRIVING":1000.0,
    "OVERLOADING":          500.0,
}

# ── OVERSPEED THRESHOLDS ──────────────────────────────────────────────
SPEED_LIMIT_DEFAULT     = 60    # km/h — used when no zone-specific limit
SPEED_LIMIT_SCHOOL_ZONE = 25
SPEED_LIMIT_HIGHWAY     = 100

# Per-camera direction convention for wrong-side detection. ``left_to_right``
# is the default; set TRAFFIC_FLOW_DIRECTION=right_to_left for reversed views.
TRAFFIC_FLOW_DIRECTION = os.getenv("TRAFFIC_FLOW_DIRECTION", "left_to_right").lower()
WRONG_SIDE_MIN_X_DELTA = float(os.getenv("WRONG_SIDE_MIN_X_DELTA", "4"))
WRONG_SIDE_CONSECUTIVE_FRAMES = int(os.getenv("WRONG_SIDE_CONSECUTIVE_FRAMES", "3"))

# ── COCO CLASS IDs used for violation detection ───────────────────────
# COCO classes: 0=person,1=bicycle,2=car,3=motorcycle,15=cat,16=dog...
# bicycle=1, motorcycle=3, person=0
COCO_PERSON     = 0
COCO_BICYCLE    = 1
COCO_CAR        = 2
COCO_MOTORCYCLE = 3
COCO_BUS        = 5
COCO_TRUCK      = 7
COCO_CELL_PHONE = 67

# Classes we consider as "vehicles" for plate detection
VEHICLE_CLASSES = {COCO_BICYCLE, COCO_CAR, COCO_MOTORCYCLE, COCO_BUS, COCO_TRUCK}

# ── BACKEND INTEGRATION ───────────────────────────────────────────────
BACKEND_URL      = "http://localhost:8080"
BACKEND_AI_TOKEN = ""          # set if your backend requires auth for AI callbacks

# ── VIDEO PROCESSING ──────────────────────────────────────────────────
VIDEO_FRAME_SKIP      = 5      # process every N-th frame
VIDEO_MAX_FRAMES      = 500    # max frames before auto-stop (safety)
CAMERA_INDEX          = 0      # default webcam index for real-time mode
