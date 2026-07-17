# Smart Traffic AI-Powered Violation Detection System

Complete AI system for detecting traffic violations, extracting number plates, and identifying missing vehicles from images, videos, and real-time camera feeds.

---

## 🚀 Features

✅ **Vehicle Detection** — YOLOv8-based detection (car, motorcycle, bicycle, bus, truck)  
✅ **Number Plate OCR** — EasyOCR + Tesseract for Indian plate format extraction  
✅ **Violation Detection** — NO_HELMET, TRIPLE_RIDING, RED_LIGHT, OVERSPEED  
✅ **Missing Vehicle Check** — Auto-checks detected plates against the database  
✅ **Image Quality Checks** — Blur, brightness validation  
✅ **Video Processing** — Analyse recorded video files frame-by-frame  
✅ **Real-Time Camera** — Live webcam / RTSP stream processing  
✅ **Auto-Fine Generation** — Violations trigger auto-fines in the backend  
✅ **REST API** — FastAPI endpoints for all features  

---

## 📁 Project Structure

```
smart-traffic-violation/
├── ai-services/              # Python AI module
│   ├── main.py               # FastAPI app (entry point)
│   ├── config.py             # All tunable parameters
│   ├── yolo.py               # YOLOv8 vehicle detection
│   ├── ocr.py                # EasyOCR number plate reading
│   ├── utils.py              # Image utils (decode, quality)
│   ├── violation_detector.py # Violation logic
│   ├── plate_extractor.py    # Plate extraction pipeline
│   ├── missing_vehicle_checker.py # Backend integration
│   ├── video_processor.py    # Video & camera processing
│   ├── requirements.txt
│   └── Dockerfile
│
├── backend/                  # Spring Boot backend
│   ├── src/main/java/com/smarttraffic/backend/
│   │   ├── controllers/
│   │   │   ├── AiController.java       # NEW: /api/ai endpoints
│   │   │   ├── PoliceController.java
│   │   │   ├── CitizenController.java
│   │   │   └── AdminController.java
│   │   ├── services/
│   │   │   ├── AiService.java          # UPDATED: Python API integration
│   │   │   └── ViolationService.java   # UPDATED: AI violation creation
│   │   └── models/
│   │       ├── mysql/
│   │       │   ├── Violation.java
│   │       │   └── MissingVehicle.java
│   │       └── mongodb/
│   │           ├── Evidence.java
│   │           └── AiResult.java
│   └── pom.xml
│
├── frontend/                 # React frontend (existing)
│
├── fake-rto-api/             # Fake RTO vehicle data
│   └── vehicles.json
│
├── fake-police-api/          # Fake police station data
│   └── stations.json
│
└── db/
    └── mysql/
        └── traffic_system.sql
```

---

## ⚙️ Installation & Setup

### Prerequisites
- **Python 3.11+**
- **Java 17+** (for Spring Boot backend)
- **Node.js 18+** (for React frontend)
- **MySQL 8.0+**
- **MongoDB 6.0+**
- **Redis 7.0+**

---

### 1️⃣ Setup Backend (Spring Boot)

```bash
cd backend

# Install dependencies (Maven)
./mvnw clean install

# Configure application.properties
# Update MySQL, MongoDB, Redis, Email SMTP

# Run database migrations
mysql -u root -p < ../db/mysql/traffic_system.sql

# Start backend
./mvnw spring-boot:run
```

Backend will run on **http://localhost:8080**

---

### 2️⃣ Setup AI Service (Python)

```bash
cd ai-services

# Create virtual environment
python -m venv venv
source venv/bin/activate   # Windows: venv\Scripts\activate

# Install dependencies
pip install -r requirements.txt

# Pre-download AI models (optional — speeds up first run)
python -c "import easyocr; easyocr.Reader(['en'], gpu=False)"
python -c "from ultralytics import YOLO; YOLO('yolov8n.pt')"

# Start AI service
uvicorn main:app --host 0.0.0.0 --port 8000 --reload
```

AI service will run on **http://localhost:8000**

Access FastAPI docs: **http://localhost:8000/docs**

---

### 3️⃣ Configuration (config.py)

Edit `ai-services/config.py` to tune parameters:

```python
# YOLO
YOLO_MODEL = "yolov8n.pt"    # swap to yolov8s.pt for better accuracy
YOLO_CONF = 0.40              # detection confidence threshold

# OCR
OCR_LANGUAGES = ["en"]
OCR_GPU = False               # set True if CUDA available

# Image Quality
BLUR_THRESHOLD = 80.0

# Fines (INR)
FINE_TABLE = {
    "NO_HELMET":      1000.0,
    "TRIPLE_RIDING":  2000.0,
    "RED_LIGHT":      5000.0,
    "OVERSPEED":      2000.0,
}

# Backend
BACKEND_URL = "http://localhost:8080"
```

---

## 🔥 Usage

### A. Analyse a Single Image (Base64)

**Python API:**
```bash
POST http://localhost:8000/analyze
Content-Type: application/json

{
  "imageBase64": "data:image/jpeg;base64,/9j/4AAQSkZJRg...",
  "checkMissing": true,
  "inStopZone": false,
  "speedLimitKmh": 60.0
}
```

**Response:**
```json
{
  "plate": {
    "text": "MH12AB1234",
    "confidence": 0.92,
    "rawText": "MH 12 AB 1234",
    "source": "vehicle_crop"
  },
  "violations": [
    {
      "violationType": "NO_HELMET",
      "fineAmount": 1000.0,
      "description": "Rider on motorcycle appears to be without helmet",
      "confidence": 0.72
    }
  ],
  "detections": [...],
  "personCount": 1,
  "vehicleCount": 1,
  "quality": {
    "blur_ok": true,
    "brightness_ok": true,
    "overall_ok": true,
    "blur_score": 145.3,
    "brightness_score": 125.8
  },
  "missingVehicle": {
    "is_missing": false,
    "vehicle_number": "MH12AB1234"
  }
}
```

---

### B. Upload Image File

```bash
POST http://localhost:8000/scan
Content-Type: multipart/form-data

file: <image.jpg>
checkMissing: true
inStopZone: false
speedLimit: 60.0
```

---

### C. Process Video File

```bash
POST http://localhost:8000/scan-video
Content-Type: multipart/form-data

file: <traffic.mp4>
inStopZone: false
speedLimit: 60.0
annotate: true
```

**Response:**
```json
{
  "framesProcessed": 120,
  "platesDetected": [
    {"plate": "MH12AB1234", "confidence": 0.92},
    {"plate": "DL05CD5678", "confidence": 0.88}
  ],
  "violations": [
    {
      "frameIndex": 45,
      "timestampSec": 1.8,
      "violationType": "NO_HELMET",
      "fineAmount": 1000.0,
      "description": "Rider without helmet",
      "confidence": 0.72
    }
  ],
  "missingAlerts": [],
  "frames": [...]
}
```

---

### D. Real-Time Camera Processing

**Start camera:**
```bash
POST http://localhost:8000/camera-start
Content-Type: application/json

{
  "cameraSource": 0,         # 0 = default webcam, or "rtsp://..."
  "maxFrames": 100,
  "inStopZone": false,
  "speedLimitKmh": 60.0
}
```

**Get results:**
```bash
GET http://localhost:8000/camera-results
```

**Stop camera:**
```bash
GET http://localhost:8000/camera-stop
```

---

### E. Missing Vehicle Check (Backend Integration)

The Python AI service automatically calls the Spring Boot backend to check if a detected plate is missing:

```bash
GET http://localhost:8080/api/ai/missing-check?plate=MH12AB1234
```

**Response:**
```json
{
  "success": true,
  "data": {
    "isMissing": true,
    "vehicleNumber": "MH12AB1234",
    "status": "REPORTED",
    "ownerName": "Rahul Sharma",
    "stationId": "STN001"
  }
}
```

---

### F. Auto-Generate Violation (AI → Backend)

The AI service can auto-create violations in the backend:

```bash
POST http://localhost:8080/api/ai/violation
Content-Type: application/json

{
  "vehicleNumber": "MH12AB1234",
  "violationType": "NO_HELMET",
  "fineAmount": 1000.0,
  "description": "Rider without helmet detected by AI",
  "location": "Andheri East, Mumbai",
  "stationId": "STN001",
  "confidence": 0.85,
  "imageBase64": "..."
}
```

---

## 🧪 Testing with Postman / cURL

**Test AI health:**
```bash
curl http://localhost:8000/health
```

**Test backend health:**
```bash
curl http://localhost:8080/actuator/health
```

**Test full pipeline:**
```bash
# 1. Login (get JWT token)
curl -X POST http://localhost:8080/api/auth/police/login \
  -H "Content-Type: application/json" \
  -d '{"email":"officer@traffic.gov.in","officerId":"OFF001","stationId":"STN001"}'

# 2. Verify OTP → get token
curl -X POST http://localhost:8080/api/auth/police/verify-otp \
  -H "Content-Type: application/json" \
  -d '{"email":"officer@traffic.gov.in","otp":"123456"}'

# 3. Scan image
curl -X POST http://localhost:8000/scan \
  -F "file=@/path/to/traffic-image.jpg" \
  -F "checkMissing=true"
```

---

## 🏗️ Docker Deployment

Build and run the AI service as a Docker container:

```bash
cd ai-services

# Build image
docker build -t smart-traffic-ai:latest .

# Run container
docker run -d \
  --name traffic-ai \
  -p 8000:8000 \
  -e BACKEND_URL=http://host.docker.internal:8080 \
  smart-traffic-ai:latest

# View logs
docker logs -f traffic-ai
```

---

## 📊 Database Schema

### MySQL — violations table
```sql
CREATE TABLE violations (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    vehicle_number VARCHAR(20) NOT NULL,
    owner_name     VARCHAR(100),
    owner_email    VARCHAR(100),
    violation_type VARCHAR(100) NOT NULL,
    fine_amount    DECIMAL(10,2) NOT NULL,
    location       VARCHAR(200),
    officer_id     VARCHAR(255),
    station_id     VARCHAR(255),
    payment_status ENUM('PENDING','PAID','NOT_PAID') DEFAULT 'PENDING',
    due_date       TIMESTAMP,
    violation_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    evidence_id    VARCHAR(100)
);
```

### MySQL — missing_vehicles table
```sql
CREATE TABLE missing_vehicles (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    vehicle_number   VARCHAR(20) NOT NULL,
    owner_name       VARCHAR(100),
    owner_email      VARCHAR(100),
    owner_contact    VARCHAR(20),
    reported_by      VARCHAR(50),
    reported_by_role ENUM('CITIZEN','OFFICER'),
    status           ENUM('REPORTED','INVESTIGATING','FOUND','CLOSED') DEFAULT 'REPORTED',
    station_id       VARCHAR(255),
    reported_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

### MongoDB — evidence collection
```json
{
  "_id": "...",
  "violationId": "123",
  "vehicleNumber": "MH12AB1234",
  "imageBase64": "...",
  "detectedPlate": "MH12AB1234",
  "blurCheckPassed": true,
  "confidenceScore": 0.92,
  "aiStatus": "VERIFIED",
  "capturedAt": "2024-01-15T10:30:00Z"
}
```

---

## 🔧 Performance Tuning

### Speed vs Accuracy Trade-offs

**For speed (low latency):**
- Use `yolov8n.pt` (nano model)
- Set `VIDEO_FRAME_SKIP = 10` (process every 10th frame)
- Set `YOLO_IMGSZ = 640`

**For accuracy:**
- Use `yolov8x.pt` (extra-large model)
- Set `VIDEO_FRAME_SKIP = 2`
- Set `YOLO_IMGSZ = 1280`

### Hardware Acceleration

**Enable GPU (if CUDA available):**
```python
# config.py
OCR_GPU = True
```

Check GPU support:
```bash
python -c "import torch; print(torch.cuda.is_available())"
```

---

## 🚨 Troubleshooting

**AI service won't start:**
- Check Python version: `python --version` (needs 3.11+)
- Reinstall deps: `pip install --force-reinstall -r requirements.txt`

**"Invalid base64 image" error:**
- Ensure base64 string is properly formatted
- Strip data-URI prefix if present: `data:image/jpeg;base64,`

**OCR not detecting plates:**
- Check image quality (blur_score > 80)
- Try pre-processing: increase contrast, sharpen
- Use `yolov8s.pt` for better vehicle crop accuracy

**Missing vehicle check failing:**
- Verify backend is running on port 8080
- Check `BACKEND_URL` in `config.py`
- Verify `/api/ai/**` endpoints are public in `SecurityConfig.java`

---

## 📖 API Endpoints Summary

### Python AI Service (port 8000)

| Method | Endpoint            | Description                |
|--------|---------------------|----------------------------|
| GET    | `/health`           | Health check               |
| POST   | `/analyze`          | Analyse base64 image       |
| POST   | `/scan`             | Upload image file          |
| POST   | `/detect`           | YOLO detection only        |
| POST   | `/ocr`              | Plate OCR only             |
| POST   | `/scan-video`       | Process video file         |
| POST   | `/camera-start`     | Start real-time camera     |
| GET    | `/camera-results`   | Get camera results         |
| GET    | `/camera-stop`      | Stop camera                |

### Spring Boot Backend (port 8080)

| Method | Endpoint                      | Description                     |
|--------|-------------------------------|---------------------------------|
| GET    | `/api/ai/missing-check`       | Check if plate is missing       |
| POST   | `/api/ai/violation`           | Create AI-generated violation   |
| POST   | `/api/ai/scan`                | Full scan proxy                 |
| POST   | `/api/police/scan-image`      | Police officer scan             |
| POST   | `/api/police/violation`       | Manual violation creation       |
| GET    | `/api/citizen/violations/{vn}`| Get violations for vehicle      |

---

## 🎯 Next Steps / Extensions

✅ Fine-tune a custom helmet detection model (current uses proxy)  
✅ Add traffic-light signal API integration for real red-light detection  
✅ Calibrate `pixels_per_meter` per camera for accurate speed detection  
✅ Add SMS/Email notification service when violations are created  
✅ Build React dashboard for real-time camera monitoring  
✅ Deploy with Docker Compose (backend + frontend + AI + MySQL + MongoDB)  

---

## 📄 License

This project is provided as-is for educational and internal use.  
Contact the team for commercial deployment inquiries.

---

## 👨‍💻 Maintainers

Smart Traffic Violation Detection Team  
Support: support@smarttraffic.local  

