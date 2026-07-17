# 🚀 Quick Start Guide

Complete setup in 5 minutes.

---

## ✅ Prerequisites Checklist

- [ ] **Python 3.11+** installed — `python --version`
- [ ] **Java 17+** installed — `java -version`
- [ ] **Node.js 18+** installed — `node --version`
- [ ] **MySQL 8.0+** running — `mysql --version`
- [ ] **MongoDB 6.0+** running — `mongod --version`
- [ ] **Git** installed — `git --version`

---

## 🔥 Step-by-Step Setup

### 1️⃣ Clone & Navigate
```bash
cd d:\smart-traffic-violation
```

---

### 2️⃣ Setup Database (MySQL)

```bash
# Login to MySQL
mysql -u root -p

# Create database and run schema
source db/mysql/traffic_system.sql

# Verify tables
USE traffic_system;
SHOW TABLES;
```

**Expected tables:** users, admin, officers, police_stations, vehicles, violations, paid_fines, unpaid_fines, missing_vehicles, complaints, payments, otp_store

---

### 3️⃣ Start Backend (Spring Boot)

**Terminal 1:**
```bash
cd backend

# Configure application.properties first
# Update:
#   - MySQL password
#   - MongoDB URI
#   - Email SMTP credentials

# Build & run
./mvnw clean install
./mvnw spring-boot:run
```

Wait for: `Started SmartTrafficBackendApplication in X seconds`

Test: http://localhost:8080/actuator/health

---

### 4️⃣ Start AI Service (Python)

**Terminal 2 (Windows):**
```bash
START_AI_SERVICE.bat
```

**Terminal 2 (Linux/Mac):**
```bash
chmod +x START_AI_SERVICE.sh
./START_AI_SERVICE.sh
```

**Or manually:**
```bash
cd ai-services

# Create venv
python -m venv venv
source venv/bin/activate  # Windows: venv\Scripts\activate

# Install deps (may take 5-10 minutes)
pip install -r requirements.txt

# Start FastAPI
uvicorn main:app --host 0.0.0.0 --port 8000 --reload
```

Wait for: `Application startup complete`

Test: http://localhost:8000/health  
Docs: http://localhost:8000/docs

---

### 5️⃣ Start Frontend (React)

**Terminal 3:**
```bash
cd frontend/app

# Install deps
npm install

# Start dev server
npm run dev
```

Open: http://localhost:3000

---

## 🧪 Test the System

### A. Test Backend API

```bash
# Health check
curl http://localhost:8080/actuator/health

# Request OTP (citizen login)
curl -X POST http://localhost:8080/api/auth/citizen/request-otp \
  -H "Content-Type: application/json" \
  -d '{"email":"your@email.com"}'

# Check OTP in backend logs
# Then verify
curl -X POST http://localhost:8080/api/auth/citizen/verify-otp \
  -H "Content-Type: application/json" \
  -d '{"email":"your@email.com","otp":"123456"}'
```

---

### B. Test AI Service

```bash
# Health check
curl http://localhost:8000/health

# Get fine table
curl http://localhost:8000/fine-table

# Run test script
cd ai-services
python test_api.py
```

---

### C. Test Missing Vehicle Check

```bash
# Add a missing vehicle (via backend or MySQL)
INSERT INTO missing_vehicles (vehicle_number, owner_name, status)
VALUES ('MH12AB1234', 'Test Owner', 'REPORTED');

# Check via AI service
curl "http://localhost:8080/api/ai/missing-check?plate=MH12AB1234"

# Expected: { "success": true, "data": { "isMissing": true, ... } }
```

---

### D. Test Full Pipeline (Image Upload)

Save this as `test_image.sh`:

```bash
#!/bin/bash

# Upload an image to the AI service
curl -X POST http://localhost:8000/scan \
  -F "file=@/path/to/traffic-image.jpg" \
  -F "checkMissing=true" \
  -F "inStopZone=false" \
  -F "speedLimit=60.0"
```

Run: `chmod +x test_image.sh && ./test_image.sh`

---

## 🎯 Common Issues & Fixes

### Issue 1: Backend won't start
**Error:** `Cannot load driver class: com.mysql.cj.jdbc.Driver`

**Fix:**
```bash
cd backend
./mvnw dependency:purge-local-repository
./mvnw clean install -U
```

---

### Issue 2: AI service "ModuleNotFoundError"
**Error:** `ModuleNotFoundError: No module named 'easyocr'`

**Fix:**
```bash
cd ai-services
pip install --force-reinstall -r requirements.txt
```

---

### Issue 3: OCR not detecting plates
**Cause:** Image quality too low (blur_score < 80)

**Fix:**
- Use higher-resolution images
- Ensure good lighting
- Check `config.py` → lower `BLUR_THRESHOLD` to 50 (for testing)

---

### Issue 4: Frontend API calls fail (CORS)
**Fix:** Verify `SecurityConfig.java` allows CORS from `http://localhost:3000`

---

### Issue 5: Missing vehicle check returns false negatives
**Fix:** Check plate normalisation — the AI sends uppercase with no spaces/hyphens:
```python
# AI sends:  "MH12AB1234"
# DB has:    "MH-12-AB-1234"  ❌ Won't match

# Solution: normalise in DB query OR store normalised format
```

---

## 📊 Project Status Check

Run this to verify all services are up:

```bash
# Backend
curl -s http://localhost:8080/actuator/health | jq '.status'

# AI Service
curl -s http://localhost:8000/health | jq '.status'

# Frontend
curl -s http://localhost:3000 | head -n 1

# MySQL
mysql -u root -p -e "SELECT 1" 2>/dev/null && echo "MySQL: UP" || echo "MySQL: DOWN"

# MongoDB
mongosh --eval "db.adminCommand('ping')" 2>/dev/null && echo "MongoDB: UP" || echo "MongoDB: DOWN"
```

---

## 🎬 Next Steps

1. **Load sample data:**
   - Add vehicles from `fake-rto-api/vehicles.json` to MySQL `vehicles` table
   - Add police stations from `fake-police-api/stations.json` to `police_stations` table

2. **Create test users:**
   ```sql
   INSERT INTO users (name, email, password, phone, aadhaar, is_verified)
   VALUES ('Test Citizen', 'test@example.com', 
           '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 
           '9876543210', '123456789012', 1);
   ```
   Password: `Test@123`

3. **Test the full flow:**
   - Login as citizen → http://localhost:3000/login/citizen
   - Upload traffic image
   - Verify violation created
   - Check email notification

4. **Deploy with Docker:**
   ```bash
   docker-compose up -d
   ```

---

## 📖 Full Documentation

- **AI System:** [AI_SYSTEM_README.md](./AI_SYSTEM_README.md)
- **API Docs:** http://localhost:8000/docs
- **Backend OpenAPI:** http://localhost:8080/swagger-ui.html (if configured)

---

## 🆘 Need Help?

- Check logs:
  - Backend: `backend/logs/spring.log`
  - AI Service: Console output
  - Frontend: Browser DevTools → Console

- Join Discord: [link]
- Email: support@smarttraffic.local

---

**System ready! 🎉**

Start testing with the endpoints in `AI_SYSTEM_README.md`.
