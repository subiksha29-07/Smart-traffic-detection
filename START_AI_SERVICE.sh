#!/bin/bash

echo "============================================"
echo "Smart Traffic AI Service Startup"
echo "============================================"
echo ""

cd ai-services || exit 1

# Check if venv exists
if [ ! -d "venv" ]; then
    echo "Creating virtual environment..."
    python3 -m venv venv
    echo ""
fi

# Activate venv
source venv/bin/activate

# Install/upgrade deps
echo "Installing dependencies..."
pip install --upgrade pip
pip install -r requirements.txt
echo ""

# Pre-download models
echo "Pre-downloading AI models (may take a few minutes on first run)..."
python -c "import easyocr; easyocr.Reader(['en'], gpu=False)" 2>/dev/null || true
python -c "from ultralytics import YOLO; YOLO('yolov8n.pt')" 2>/dev/null || true
echo ""

# Start FastAPI
echo "Starting AI service on http://localhost:8000"
echo "API docs: http://localhost:8000/docs"
echo ""
uvicorn main:app --host 0.0.0.0 --port 8000 --reload
