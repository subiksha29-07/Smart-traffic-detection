# Smart Traffic Violation System — Complete Testing Guide

> Base URLs:  
> Backend → `http://localhost:8080`  
> AI Service → `http://localhost:8000`  
> Frontend → `http://localhost:3000`

---

## 0. Prerequisites — Start All Services

Open **4 separate terminals** and run:

```bash
# Terminal 1 — MySQL + MongoDB + Redis must be running (or Docker)
# If using Docker:
docker-compose up -d mysql mongo redis

# Terminal 2 — Fake RTO API (port 5000)
cd fake-rto-api
node server.js         # or however it is started

# Terminal 3 — Fake Police API (port 6000)
cd fake-police-api
node server.js

# Terminal 4 — Spring Boot Backend
cd backend
./mvnw spring-boot:run

# Terminal 5 — AI Service (auto-started by backend OR manually)
cd ai-services
venv\Scripts\activate
uvicorn main:app --reload --port 8000

# Terminal 6 — React Frontend
cd frontend/app
npm run dev
```

**Verify everything is up:**
```
GET http://localhost:8080/actuator/health  → {"status":"UP"}
GET http://localhost:8000/health           → {"status":"ok"}
Frontend                                   → http://localhost:3000
```

> **Reset test data anytime:**  
> Run `db/reset_test_data.sql` against MySQL then open mongosh and run:  
> `db.evidence.deleteMany({}); db.ai_results.deleteMany({}); db.activity_logs.deleteMany({})`

---

## 1. Admin — Login & Dashboard

### 1.1 Admin Login
```
POST /api/auth/admin/login
{
  "email": "admin@traffic.com",
  "password": "Admin@123"
}
```
**Expected:** 200 with JWT token. Save as `ADMIN_TOKEN`.

**UI:** Go to `http://localhost:3000/login/admin` → enter credentials → redirected to `/admin/dashboard`.

---

### 1.2 Admin Dashboard Stats
```
GET /api/admin/dashboard
Authorization: Bearer <ADMIN_TOKEN>
```
**Expected:** counts for violations, users, stations, officers, payments, missing vehicles.

---

### 1.3 View Stations & Officers
```
GET /api/admin/stations
Authorization: Bearer <ADMIN_TOKEN>
```
Expected stations: STN001 (Andheri), STN002 (Connaught Place), STN003 (Bandra), STN004 (Lajpat Nagar), STN006 (MG Road)

```
GET /api/admin/stations/STN001/police
Authorization: Bearer <ADMIN_TOKEN>
```
Expected officers: OFF001 (Rajesh Kumar), OFF003 (Arjun Mehta), OFF005 (Rohit Sharma)

**UI:** Admin dashboard → Stations section → click a station → `/admin/stations/STN001`

---

## 2. Citizen — Register, Login, View Violations, Pay

### 2.1 Register a New Citizen
```
POST /api/auth/register
{
  "name": "Rahul Sharma",
  "email": "rahul.sharma@gmail.com",
  "password": "Test@1234",
  "phone": "9876543210",
  "aadhaar": "123456789012"
}
```
**Expected:** 200, OTP sent to email. Check email for 6-digit OTP.

**UI:** `http://localhost:3000/register`

---

### 2.2 Verify Registration OTP
```
POST /api/auth/verify-otp
{
  "email": "rahul.sharma@gmail.com",
  "otp": "<OTP from email>"
}
```
**Expected:** 200, account activated.

---

### 2.3 Citizen Login
```
POST /api/auth/citizen/login
{
  "email": "rahul.sharma@gmail.com",
  "password": "Test@1234"
}
```
**Expected:** 200 with JWT. Save as `CITIZEN_TOKEN`.

**UI:** `http://localhost:3000/login/citizen` → redirected to `/citizen/dashboard`

---

### 2.4 View My Vehicles
```
GET /api/citizen/vehicles
Authorization: Bearer <CITIZEN_TOKEN>
```
**Expected:** Vehicle `MH12AB1234` (Rahul Sharma's car from fake-rto-api)

**UI:** Dashboard shows the vehicle card.

---

### 2.5 Forgot Password Flow
```
POST /api/auth/citizen/forgot-password
{ "email": "rahul.sharma@gmail.com" }

# Check email → get OTP

POST /api/auth/citizen/reset-password
{
  "email": "rahul.sharma@gmail.com",
  "otp": "<OTP>",
  "newPassword": "NewPass@5678"
}
```
**Expected:** Password updated. Login with new password succeeds.

---

## 3. Police Officer — Login & Violation Management

### 3.1 Police Login — Step 1
```
POST /api/auth/police/login
{
  "email": "subikshavs5126@gmail.com",
  "officerId": "OFF001",
  "stationId": "STN001"
}
```
**Expected:** 200, OTP sent to `subikshavs5126@gmail.com`. Check email.

**UI:** `http://localhost:3000/login/police`

---

### 3.2 Police Login — Step 2 (Verify OTP)
```
POST /api/auth/police/verify-otp
{
  "email": "subikshavs5126@gmail.com",
  "otp": "<OTP from email>"
}
```
**Expected:** 200 with JWT (contains `officerId: OFF001`, `stationId: STN001`). Save as `OFFICER_TOKEN`.

**UI:** Redirected to `/police/dashboard`

---

### 3.3 Create a Violation Manually
```
POST /api/police/violation
Authorization: Bearer <OFFICER_TOKEN>
{
  "vehicleNumber": "MH12AB1234",
  "violationType": "NO_HELMET",
  "fineAmount": 1000.00,
  "location": "Andheri East, Mumbai"
}
```
**Expected:** 200, violation created with `payment_status: PENDING`, `due_date` set. Owner gets an email notification.

---

### 3.4 Create Another Violation (for payment test)
```
POST /api/police/violation
Authorization: Bearer <OFFICER_TOKEN>
{
  "vehicleNumber": "TN05CD5678",
  "violationType": "SIGNAL_JUMPING",
  "fineAmount": 1500.00,
  "location": "MG Road, Bengaluru"
}
```

---

### 3.5 Create Violation via Image Upload
```
POST /api/violations
Authorization: Bearer <OFFICER_TOKEN>
Content-Type: multipart/form-data

image: <any .jpg file>
violation_type: OVERSPEED
vehicle_number: DL05CD5678
location: Connaught Place, Delhi
```
**Expected:** 200, violation created, AI processes image, evidence stored in MongoDB.

---

## 4. Citizen — View & Pay Violations

### 4.1 View Violations for a Vehicle
```
GET /api/citizen/violations/MH12AB1234
Authorization: Bearer <CITIZEN_TOKEN>
```
**Expected:** List of violations for that vehicle.

---

### 4.2 View Evidence for a Violation
```
GET /api/citizen/violations/id/{violationId}/evidence
Authorization: Bearer <CITIZEN_TOKEN>
```
**Expected:** Evidence object with image data and AI metadata from MongoDB.

---

### 4.3 Pay a Fine
```
POST /api/citizen/violations/{violationId}/pay
Authorization: Bearer <CITIZEN_TOKEN>
{
  "method": "UPI"
}
```
**Allowed methods:** `UPI`, `CARD`, `NET_BANKING`, `CASH`

**Expected:** 200, violation `payment_status` → `PAID`, record moved to `paid_fines`, payment entry in `payments` table.

**UI:** Dashboard → click vehicle → click "Pay Fine" on the violation.

---

### 4.4 Verify Payment in DB
```sql
SELECT * FROM paid_fines;
SELECT * FROM payments;
SELECT payment_status FROM violations WHERE id = <violationId>;
```
paid_fines should have the entry, payment_status should be `PAID`.

---

### 4.5 View Notifications
```
GET /api/citizen/notifications
Authorization: Bearer <CITIZEN_TOKEN>
```
**Expected:** Notification for each violation created for this citizen.

```
POST /api/citizen/notifications/read
Authorization: Bearer <CITIZEN_TOKEN>
```
**Expected:** All marked as read.

---

## 5. Unpaid Fine Flow (Due Date Expired)

> The scheduler automatically moves overdue violations to `unpaid_fines`. To test without waiting:

### 5.1 Manually trigger (or wait for scheduler)
Create a violation, let the due date pass (or directly insert into `unpaid_fines` via SQL for testing):
```sql
-- Check what's pending
SELECT id, vehicle_number, payment_status, due_date FROM violations;

-- Simulate overdue by manually inserting (or adjust due_date to past)
UPDATE violations SET due_date = DATE_SUB(NOW(), INTERVAL 1 DAY) WHERE id = <id>;
```
The scheduler will then pick it up on next run, or trigger the job manually if exposed.

---

### 5.2 Officer Views Unpaid Fines for Their Station
```
GET /api/police/violations
Authorization: Bearer <OFFICER_TOKEN>
```
**Expected:** List of unpaid fines for STN001.

---

### 5.3 Officer Updates Unpaid Fine Status
```
PATCH /api/police/unpaid-fines/{id}/status
Authorization: Bearer <OFFICER_TOKEN>
{
  "status": "INVESTIGATING",
  "notes": "Contacting vehicle owner"
}
```
**Allowed statuses:** `PENDING_ACTION`, `INVESTIGATING`, `RESOLVED`

---

## 6. Missing Vehicle Flow

### 6.1 Citizen Reports Their Vehicle Missing
Login as citizen owning `TN05CD5678` (email: `24ita51@karpagamtech.ac.in`):
```
POST /api/citizen/missing-vehicles
Authorization: Bearer <CITIZEN_TOKEN_SUBIKSHA>
{
  "vehicleNumber": "TN05CD5678"
}
```
**Expected:** Case created with `status: REPORTED`.

---

### 6.2 Officer Reports a Missing Vehicle
```
POST /api/police/missing
Authorization: Bearer <OFFICER_TOKEN>
{
  "vehicleNumber": "MH12AB1234"
}
```

---

### 6.3 Officer Views All Missing Vehicles
```
GET /api/police/missing-vehicles
Authorization: Bearer <OFFICER_TOKEN>
```

---

### 6.4 Officer Progresses the Case

```
# Move to INVESTIGATING
PATCH /api/police/missing-vehicles/{id}/status
Authorization: Bearer <OFFICER_TOKEN>
{ "status": "INVESTIGATING", "notes": "Checking CCTV footage" }

# Mark as FOUND
PATCH /api/police/missing-vehicles/{id}/status
Authorization: Bearer <OFFICER_TOKEN>
{ "status": "FOUND", "notes": "Vehicle found at Andheri station" }
```

---

### 6.5 Citizen Generates Collection Code
```
POST /api/citizen/missing-vehicles/{id}/collection-code
Authorization: Bearer <CITIZEN_TOKEN>
```
**Expected:** 6-digit code returned. Citizen shows this to the officer.

---

### 6.6 Officer Closes the Case
```
POST /api/police/missing-vehicles/{id}/close
Authorization: Bearer <OFFICER_TOKEN>
{ "code": "<6-digit code from citizen>" }
```
**Expected:** Case status → `CLOSED`.

---

### 6.7 Undo Found (if needed)
```
POST /api/police/missing-vehicles/{id}/undo-found
Authorization: Bearer <OFFICER_TOKEN>
```

---

## 7. AI Service Tests

### 7.1 Health Check
```
GET http://localhost:8000/health
```
**Expected:** `{"status": "ok", ...}`

---

### 7.2 Get Fine Table
```
GET http://localhost:8000/fine-table
```
**Expected:** JSON with violation types and amounts.

---

### 7.3 AI Scan — Upload Image
```
POST http://localhost:8000/scan
Content-Type: multipart/form-data

file: <image with a motorcycle rider or license plate>
```
**Expected:** Detected vehicles, plate (if readable), violations detected.

---

### 7.4 AI Full Pipeline — Base64 Image
```
POST http://localhost:8000/analyze
{
  "image": "<base64 encoded image>",
  "checkMissing": true
}
```
**Expected:** Full pipeline result — detections, OCR plate, violations, missing vehicle check.

---

### 7.5 OCR Only
```
POST http://localhost:8000/ocr
Content-Type: multipart/form-data

file: <image with a license plate>
```
**Expected:** Extracted plate text.

---

### 7.6 Missing Vehicle Check (Backend AI endpoint)
```
GET /api/ai/missing-check?plate=TN05CD5678
```
**Expected (after step 6.1 above):** `{"isMissing": true, "vehicleNumber": "TN05CD5678", ...}`

After closing the case:
```
GET /api/ai/missing-check?plate=TN05CD5678
```
**Expected:** `{"isMissing": false, ...}`

---

### 7.7 Auto-Create Violation from AI
```
POST /api/ai/violation
{
  "vehicleNumber": "DL05CD5678",
  "violationType": "NO_HELMET",
  "fineAmount": 1000.0,
  "description": "Rider without helmet detected by AI camera",
  "location": "Connaught Place, Delhi",
  "stationId": "STN002",
  "confidence": 0.92
}
```
**Expected:** Violation created, owner email notification sent to `priya.mehta@gmail.com`.

---

## 8. Admin — Evidence Review & Audit Logs

### 8.1 View Camera Operations
```
GET /api/admin/camera-ops
Authorization: Bearer <ADMIN_TOKEN>
```
**Expected:** List of AI-generated evidence entries.

---

### 8.2 Review Evidence
```
PATCH /api/admin/camera-evidence/{evidenceId}/review
Authorization: Bearer <ADMIN_TOKEN>
{
  "status": "VERIFIED",
  "note": "Plate clearly visible, violation confirmed"
}
```
**Allowed statuses:** `VERIFIED`, `REJECTED`, `PENDING`

---

### 8.3 View Audit Logs
```
GET /api/admin/audit-logs
Authorization: Bearer <ADMIN_TOKEN>
```
**Expected:** Activity log of all major actions in the system.

---

## 9. End-to-End Scenario — Full Flow

Run this in order to test the complete lifecycle:

| Step | Action | Who |
|------|--------|-----|
| 1 | Register citizen `rahul.sharma@gmail.com` | Citizen |
| 2 | Verify registration OTP | Citizen |
| 3 | Login as citizen | Citizen |
| 4 | Police officer logs in (OFF001 / STN001) | Officer |
| 5 | Officer creates violation for `MH12AB1234` (NO_HELMET) | Officer |
| 6 | Check citizen dashboard — violation visible | Citizen |
| 7 | Check citizen email — violation notification received | Citizen |
| 8 | Citizen views evidence for the violation | Citizen |
| 9 | Citizen pays the fine (method: UPI) | Citizen |
| 10 | Verify `paid_fines` table has the record | DB check |
| 11 | Admin views dashboard — payment count updated | Admin |
| 12 | Admin reviews evidence from step 5 | Admin |
| 13 | Officer creates another violation (SIGNAL_JUMPING) — do NOT pay | Officer |
| 14 | Simulate due date passed (update DB) | DB |
| 15 | Officer views unpaid fines → sees the unpaid violation | Officer |
| 16 | Officer marks it INVESTIGATING | Officer |
| 17 | Citizen reports vehicle `MH12AB1234` as missing | Citizen |
| 18 | Officer finds it — marks FOUND | Officer |
| 19 | Citizen generates collection code | Citizen |
| 20 | Officer closes case with code | Officer |
| 21 | Verify missing vehicle status is CLOSED | DB check |
| 22 | AI missing check for that plate returns isMissing: false | API check |

---

## 10. Test Accounts Quick Reference

| Role | Email | Password / Credentials |
|------|-------|------------------------|
| Admin | `admin@traffic.com` | `Admin@123` |
| Officer (OFF001, STN001) | `subikshavs5126@gmail.com` | OTP-based: officerId=OFF001, stationId=STN001 |
| Officer (OFF002, STN002) | `kavita.singh@traffic.gov.in` | OTP-based: officerId=OFF002, stationId=STN002 |
| Citizen (vehicle MH12AB1234) | `rahul.sharma@gmail.com` | Register then login |
| Citizen (vehicle DL05CD5678) | `priya.mehta@gmail.com` | Register then login |
| Citizen (vehicle TN05CD5678) | `24ita51@karpagamtech.ac.in` | Register then login |

---

## 11. Vehicles in RTO Registry

| Plate | Owner | Type | Insurance | PUC |
|-------|-------|------|-----------|-----|
| MH12AB1234 | Rahul Sharma | Car | ✅ | ✅ |
| DL05CD5678 | Priya Mehta | Bike | ✅ | ✅ |
| TN05CD5678 | Subiksha | Bike | ✅ | ✅ |

---

## 12. Valid Violation Types & Fines

| Type | Fine |
|------|------|
| NO_HELMET | ₹1,000 |
| SIGNAL_JUMPING | ₹1,500 |
| TRIPLE_RIDING | ₹1,000 |
| OVERSPEED | ₹2,000 |
| WRONG_SIDE | ₹500 |
| NO_SEATBELT | ₹500 |
| MOBILE_WHILE_DRIVING | ₹1,000 |
| OVERLOADING | ₹500 |

---

## 13. Reset & Repeat

```sql
-- Reset all test data (MySQL)
-- Run: db/reset_test_data.sql
```

```js
// Reset MongoDB collections
db.evidence.deleteMany({})
db.ai_results.deleteMany({})
db.activity_logs.deleteMany({})
```

Then restart from Section 1 for a fresh run.
