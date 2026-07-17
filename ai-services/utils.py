"""
Shared utility functions for image decoding, quality checks, and plate formatting.
"""
import base64
import re
import cv2
import numpy as np
from config import BLUR_THRESHOLD


# ── Image decoding ────────────────────────────────────────────────────

def decode_base64_image(payload: str) -> np.ndarray:
    """Decode a base64 string (with or without data-URI prefix) to a BGR numpy array."""
    if "," in payload:
        payload = payload.split(",", 1)[1]
    data = base64.b64decode(payload)
    img = cv2.imdecode(np.frombuffer(data, np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError("Invalid or corrupt base64 image data")
    return img


def encode_image_base64(img: np.ndarray) -> str:
    """Encode a BGR numpy array to a base64 string."""
    _, buf = cv2.imencode(".jpg", img)
    return base64.b64encode(buf).decode("utf-8")


# ── Quality checks ────────────────────────────────────────────────────

def blur_score(img: np.ndarray) -> float:
    """Laplacian variance — higher = sharper. Below BLUR_THRESHOLD = blurry."""
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    return float(cv2.Laplacian(gray, cv2.CV_64F).var())


def brightness_score(img: np.ndarray) -> float:
    """Mean brightness of the image (0–255)."""
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    return float(np.mean(gray))


def is_good_quality(img: np.ndarray) -> dict:
    """
    Returns a dict with quality flags:
      blur_ok, brightness_ok, overall_ok, blur_score, brightness_score
    """
    bscore = blur_score(img)
    lscore = brightness_score(img)
    blur_ok = bscore >= BLUR_THRESHOLD
    bright_ok = 40.0 <= lscore <= 230.0   # not too dark, not overexposed
    return {
        "blur_ok": blur_ok,
        "brightness_ok": bright_ok,
        "overall_ok": blur_ok and bright_ok,
        "blur_score": round(bscore, 2),
        "brightness_score": round(lscore, 2),
    }


# ── Plate text normalisation ──────────────────────────────────────────

# Indian plate pattern: 2 letters + 2 digits + 1-2 letters + 4 digits
# e.g.  MH12AB1234  or  TN05CD5678
_PLATE_RE = re.compile(r"[A-Z]{2}[-\s]?\d{2}[-\s]?[A-Z]{1,3}[-\s]?\d{4}", re.IGNORECASE)

def normalise_plate(raw: str) -> str:
    """
    Clean and normalise raw OCR text to a standard Indian plate format.
    Returns the best candidate or the cleaned raw string if no pattern found.

    Also fixes common OCR misreads (B→8, O→0, I→1, etc.) in digit positions.
    """
    # Apply OCR fixes only in numeric positions. State-code characters are
    # letters: converting their I/L glyphs to 1 corrupts valid registrations.
    # Common misreads: B↔8, O↔0, I/L↔1, S↔5, G↔6, Z↔2, Q↔0
    OCR_DIGIT_FIXES = {'O': '0', 'I': '1', 'L': '1', 'S': '5',
                       'B': '8', 'G': '6', 'Z': '2', 'Q': '0'}
    compact = re.sub(r"[^A-Z0-9]", "", raw.upper())
    matches = _PLATE_RE.findall(compact)
    candidates = matches or [compact]
    for candidate in sorted(candidates, key=len, reverse=True):
        chars = list(candidate)
        if len(chars) < 9:
            continue

        # The state code is always alphabetic. I at the leading position is a
        # common T misread, but no state code is hard-coded here.
        if chars[0] == "I" and chars[1].isalpha():
            chars[0] = "T"
        if not (chars[0].isalpha() and chars[1].isalpha()):
            continue

        # The last four characters and positions 2-3 are numeric. The middle
        # segment remains letters, so an OCR 'D' is never converted to 0.
        digit_positions = [2, 3] + list(range(len(chars) - 4, len(chars)))
        for pos in digit_positions:
            if chars[pos] in OCR_DIGIT_FIXES:
                chars[pos] = OCR_DIGIT_FIXES[chars[pos]]
        fixed = ''.join(chars)
        if re.fullmatch(r"[A-Z]{2}\d{2}[A-Z]{1,3}\d{4}", fixed):
            return fixed

    # A missing middle letter cannot be reliably invented from pixels. The
    # backend resolves such near-matches against registered vehicle numbers.
    return ""


# ── Bounding-box helpers ──────────────────────────────────────────────

def xywh_to_xyxy(x, y, w, h):
    return int(x), int(y), int(x + w), int(y + h)


def crop_region(img: np.ndarray, x1: int, y1: int, x2: int, y2: int,
                pad: int = 4) -> np.ndarray:
    """Crop a region from an image with optional pixel padding."""
    h, w = img.shape[:2]
    x1 = max(0, x1 - pad)
    y1 = max(0, y1 - pad)
    x2 = min(w, x2 + pad)
    y2 = min(h, y2 + pad)
    return img[y1:y2, x1:x2]


# ── Pre-processing for OCR ────────────────────────────────────────────

def enhance_for_detection(img: np.ndarray) -> np.ndarray:
    """
    Lightly enhance a camera frame for better YOLO detection.
    Keeps the image natural — heavy processing hurts detection.
    """
    h, w = img.shape[:2]

    # 1. Upscale only if very small
    if w < 480:
        scale = 640 / w
        img = cv2.resize(img, (640, int(h * scale)), interpolation=cv2.INTER_LINEAR)

    # 2. Mild contrast boost with CLAHE (lighter settings)
    lab = cv2.cvtColor(img, cv2.COLOR_BGR2LAB)
    l, a, b = cv2.split(lab)
    clahe = cv2.createCLAHE(clipLimit=1.5, tileGridSize=(8, 8))
    l = clahe.apply(l)
    lab = cv2.merge([l, a, b])
    img = cv2.cvtColor(lab, cv2.COLOR_LAB2BGR)

    return img

def preprocess_plate_image(plate_img: np.ndarray) -> np.ndarray:
    """
    Enhance a plate crop for better OCR accuracy:
    resize → grayscale → denoise → threshold
    """
    # Resize to a fixed height for consistent OCR input
    target_h = 64
    h, w = plate_img.shape[:2]
    if h == 0 or w == 0:
        return plate_img
    scale = target_h / h
    resized = cv2.resize(plate_img, (int(w * scale), target_h),
                         interpolation=cv2.INTER_CUBIC)

    gray = cv2.cvtColor(resized, cv2.COLOR_BGR2GRAY)
    denoised = cv2.bilateralFilter(gray, 9, 75, 75)
    _, thresh = cv2.threshold(denoised, 0, 255,
                               cv2.THRESH_BINARY + cv2.THRESH_OTSU)
    return thresh
