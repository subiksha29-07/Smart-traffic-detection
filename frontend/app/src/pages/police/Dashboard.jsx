import { useState, useEffect, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import { motion } from 'framer-motion'
import toast from 'react-hot-toast'
import axios from 'axios'
import { policeApi } from '../../api'
import DashboardLayout from '../../components/DashboardLayout'
import { validate } from '../../utils/validation'

function normalizePlate(value) {
  return value.toUpperCase().replace(/[^A-Z0-9]/g, '').replace(/^([A-Z]{2})(\d{2})([A-Z]{2})(\d{4}).*/, '$1-$2-$3-$4')
}

function detectedViolations(result) {
  if (Array.isArray(result?.violations) && result.violations.length > 0) return result.violations
  if (result?.violation && result?.violation_type) return [{ violation_type: result.violation_type, confidence: result.confidence }]
  return []
}

const AI_WS_URL = import.meta.env.VITE_AI_WS_URL
  || `${window.location.protocol === 'https:' ? 'wss' : 'ws'}://${window.location.hostname || 'localhost'}:8000/ws/live-detect`
const AI_READY_URL = import.meta.env.VITE_AI_READY_URL
  || `${window.location.protocol}//${window.location.hostname || 'localhost'}:8000/ready`
const FRAME_SEND_GAP_MS = 250
const MAX_ANALYSIS_FRAME_WIDTH = 960
const BACKEND_COOLDOWN_MS = 7000
const AI_RETRY_DELAY_MS = 2000
const AI_READY_TIMEOUT_MS = 60000

function cameraErrorMessage(err) {
  if (!navigator.mediaDevices?.getUserMedia) return 'Camera API is not available. Open the app on localhost or HTTPS.'
  if (!window.isSecureContext) return 'Camera needs a secure page. Use http://localhost:3000 or HTTPS.'
  if (err?.name === 'NotAllowedError') return 'Camera permission blocked. Allow camera access in the browser.'
  if (err?.name === 'NotFoundError') return 'No laptop camera was found.'
  if (err?.name === 'NotReadableError') return 'Camera is busy in another app. Close Zoom/Meet/Camera and retry.'
  return err?.message || 'Camera permission denied or unavailable.'
}

function LiveAiCamera({ active, stationId }) {
  const videoRef = useRef(null)
  const canvasRef = useRef(null)
  const wsRef = useRef(null)
  const streamRef = useRef(null)
  const animationRef = useRef(null)
  const retryTimerRef = useRef(null)
  const readyWaitStartedAtRef = useRef(0)
  const activeRef = useRef(false)
  const hasConnectedRef = useRef(false)
  const isStartingRef = useRef(false)
  const lastFrameSentRef = useRef(0)
  const frameInFlightRef = useRef(false)
  const nextFrameIdRef = useRef(0)
  const lastResultFrameIdRef = useRef(-1)
  const lastBackendSentByTypeRef = useRef({})
  const lastPlateWarningRef = useRef(0)
  const lastMissingAlertRef = useRef(0)
  const ocrPriorityFrameRef = useRef(false)
  const pendingConfirmedViolationRef = useRef(null)
  const [status, setStatus] = useState('Loading AI model...')
  const [cameraError, setCameraError] = useState('')
  const [result, setResult] = useState(null)
  const [locationOptions, setLocationOptions] = useState([])
  const [selectedLocation, setSelectedLocation] = useState('')
  const selectedLocationRef = useRef('')

  // WebSocket callbacks retain the values from the render that created them.
  // Keep the current selection in a ref so the saved violation always uses
  // the location currently shown in the camera selector.
  useEffect(() => {
    selectedLocationRef.current = selectedLocation
  }, [selectedLocation])

  // Read jurisdiction from JWT token stored in localStorage
  useEffect(() => {
    try {
      const token = localStorage.getItem('stc_token')
      if (!token) return
      const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')))
      const jurisdiction = payload.jurisdiction || ''
      if (jurisdiction) {
        const locs = jurisdiction.split(',').map(l => l.trim()).filter(Boolean)
        setLocationOptions(locs)
        setSelectedLocation(locs[0] || '')
      } else {
        // JWT has no jurisdiction yet — show a free-text input
        setLocationOptions([])
        setSelectedLocation('Live AI Camera')
      }
    } catch (e) {
      setSelectedLocation('Live AI Camera')
    }
  }, [])

  useEffect(() => {
    activeRef.current = active
    if (active) startCamera()
    else stopCamera()
    return () => { activeRef.current = false; stopCamera() }
  }, [active])

  function stopCamera() {
    clearTimeout(retryTimerRef.current)
    cancelAnimationFrame(animationRef.current)
    wsRef.current?.close()
    wsRef.current = null
    streamRef.current?.getTracks().forEach(track => track.stop())
    streamRef.current = null
    if (videoRef.current) videoRef.current.srcObject = null
  }

  async function openCameraStream() {
    try {
      // Plate OCR needs enough source pixels. Ask for the camera's highest
      // common HD mode before falling back to the browser default.
      return await navigator.mediaDevices.getUserMedia({
        video: { width: { ideal: 1920 }, height: { ideal: 1080 } },
        audio: false,
      })
    } catch (err) {
      if (err?.name !== 'NotAllowedError') return navigator.mediaDevices.getUserMedia({ video: true, audio: false })
      throw err
    }
  }

  async function startCamera() {
    if (!activeRef.current || isStartingRef.current) return

    isStartingRef.current = true
    stopCamera()
    setResult(null)
    setCameraError('')
    hasConnectedRef.current = false
    pendingConfirmedViolationRef.current = null
    setStatus('Starting laptop camera...')
    readyWaitStartedAtRef.current = Date.now()
    try {
      if (!navigator.mediaDevices?.getUserMedia || !window.isSecureContext) throw new Error(cameraErrorMessage())
      const stream = await openCameraStream()
      if (!activeRef.current) { stream.getTracks().forEach(track => track.stop()); return }
      streamRef.current = stream
      if (!videoRef.current) { stream.getTracks().forEach(track => track.stop()); return }
      videoRef.current.srcObject = stream
      videoRef.current.muted = true
      videoRef.current.playsInline = true
      await videoRef.current.play()
      if (activeRef.current) waitForAiService()
    } catch (err) {
      if (!activeRef.current) return
      const message = cameraErrorMessage(err)
      setStatus('Camera not connected')
      setCameraError(message)
    } finally {
      isStartingRef.current = false
    }
  }

  async function waitForAiService() {
    if (!activeRef.current || !streamRef.current) return
    if (Date.now() - readyWaitStartedAtRef.current >= AI_READY_TIMEOUT_MS) {
      setStatus('AI model is still loading. Please reconnect in a moment.')
      return
    }
    setStatus(hasConnectedRef.current ? 'Reconnecting live AI detection...' : 'Loading AI model...')
    try {
      const response = await fetch(AI_READY_URL, { cache: 'no-store' })
      if (!response.ok) throw new Error('AI model is loading')
      connectWebSocket()
    } catch {
      if (!activeRef.current) return
      retryTimerRef.current = setTimeout(waitForAiService, AI_RETRY_DELAY_MS)
    }
  }

  function connectWebSocket() {
    if (!activeRef.current || wsRef.current) return
    const ws = new WebSocket(AI_WS_URL)
    wsRef.current = ws
    ws.onopen = () => {
      if (!activeRef.current) return ws.close()
      hasConnectedRef.current = true
      setStatus('Live AI detection running')
      streamFrames()
    }
    ws.onmessage = async event => {
      frameInFlightRef.current = false
      const data = JSON.parse(event.data)
      const responseFrameId = Number(data.frame_id)
      if (Number.isFinite(responseFrameId) && responseFrameId < lastResultFrameIdRef.current) return
      if (Number.isFinite(responseFrameId)) lastResultFrameIdRef.current = responseFrameId
      setResult(data)
      ocrPriorityFrameRef.current = Number(data?.diagnostics?.confirmation_streak || 0) >= 3
        && !data.vehicle_number
      const missingPlate = String(data.vehicle_number || '').replace(/[^A-Z0-9]/gi, '').toUpperCase()
      if (/^[A-Z]{2}\d{2}[A-Z]{1,3}\d{4}$/.test(missingPlate) && Date.now() - lastMissingAlertRef.current > BACKEND_COOLDOWN_MS) {
        lastMissingAlertRef.current = Date.now()
        axios.post('/api/ai/missing-detection', { plate: missingPlate, location: selectedLocationRef.current || 'Live AI Camera', stationId }).then(({ data: alert }) => {
          if (alert?.data?.matched) toast(`Missing vehicle alert sent for ${missingPlate}`, { icon: '🚨' })
        }).catch(() => {})
      }
      const hasReadablePlate = /^[A-Z]{2}\d{2}[A-Z]{1,3}\d{4}$/.test(missingPlate)
      if (data.violation === true && data.confidence >= 0.4) {
        if (hasReadablePlate) {
          pendingConfirmedViolationRef.current = null
          await sendViolationToBackend(data)
        } else {
          // Confirmation arrives one frame before the high-resolution OCR
          // pass. Hold this violation in memory rather than writing an
          // untraceable PENDING_IDENTIFICATION database record.
          pendingConfirmedViolationRef.current = data
          if (Date.now() - lastPlateWarningRef.current >= BACKEND_COOLDOWN_MS) {
            lastPlateWarningRef.current = Date.now()
            toast('Violation confirmed; reading the number plate before saving.', { icon: 'Camera' })
          }
        }
      } else if (pendingConfirmedViolationRef.current && hasReadablePlate) {
        const confirmedViolation = pendingConfirmedViolationRef.current
        pendingConfirmedViolationRef.current = null
        await sendViolationToBackend({
          ...confirmedViolation,
          vehicle_number: missingPlate,
          diagnostics: { ...confirmedViolation.diagnostics, ocr_attempted: true },
        })
      }
    }
    ws.onerror = () => ws.close()
    ws.onclose = () => {
      frameInFlightRef.current = false
      if (activeRef.current && wsRef.current === ws) {
        wsRef.current = null
        setStatus('Reconnecting live AI detection...')
        readyWaitStartedAtRef.current = Date.now()
        retryTimerRef.current = setTimeout(waitForAiService, AI_RETRY_DELAY_MS)
      }
    }
  }

  function streamFrames() {
    const video = videoRef.current
    const canvas = canvasRef.current
    const ws = wsRef.current
    if (activeRef.current && video && canvas && ws?.readyState === WebSocket.OPEN && video.videoWidth > 0 && !frameInFlightRef.current) {
      const now = performance.now()
      if (now - lastFrameSentRef.current >= FRAME_SEND_GAP_MS) {
        lastFrameSentRef.current = now
        // Once a violation has been confirmed, preserve the full camera
        // frame for the next OCR attempt. Normal frames remain lightweight.
        const ocrPriority = ocrPriorityFrameRef.current
        const maxWidth = ocrPriority ? video.videoWidth : MAX_ANALYSIS_FRAME_WIDTH
        const scale = Math.min(1, maxWidth / video.videoWidth)
        canvas.width = Math.round(video.videoWidth * scale); canvas.height = Math.round(video.videoHeight * scale)
        canvas.getContext('2d').drawImage(video, 0, 0, canvas.width, canvas.height)
        // Do not queue old frames while inference is running. A single fresh
        // frame gives the detector an immediate result instead of a backlog.
        frameInFlightRef.current = true
        ws.send(JSON.stringify({
          frameId: ++nextFrameIdRef.current,
          imageBase64: canvas.toDataURL('image/jpeg', ocrPriority ? 0.96 : 0.82),
        }))
        ocrPriorityFrameRef.current = false
      }
    }
    if (activeRef.current) animationRef.current = requestAnimationFrame(streamFrames)
  }

  async function sendViolationToBackend(detection) {
    const now = Date.now()
    const violations = Array.from(
      new Map(detectedViolations(detection).map(item => [item.violation_type, item])).values(),
    ).filter(item => item.violation_type && now - (lastBackendSentByTypeRef.current[item.violation_type] || 0) >= BACKEND_COOLDOWN_MS)
    if (violations.length === 0) return
    const plate = String(detection.vehicle_number || '').replace(/[^A-Z0-9]/gi, '').toUpperCase()
    const hasReadablePlate = /^[A-Z]{2}\d{2}[A-Z]{1,3}\d{4}$/.test(plate)
    // Do not create an untraceable violation. The live message handler holds
    // a confirmed event until its next high-resolution OCR frame returns.
    if (!hasReadablePlate) return
    for (const item of violations) lastBackendSentByTypeRef.current[item.violation_type] = now
    canvasRef.current?.toBlob(async blob => {
      if (!blob) return
      const saved = []
      for (const item of violations) {
        const form = new FormData()
        form.append('image', blob, `violation-${now}-${item.violation_type}.jpg`)
        form.append('violation_type', item.violation_type || 'UNKNOWN')
        form.append('vehicle_number', plate)
        form.append('location', selectedLocationRef.current || 'Camera location not set')
        try {
          const { data } = await axios.post('/api/violations', form, { headers: { Authorization: `Bearer ${localStorage.getItem('stc_token')}`, 'Content-Type': 'multipart/form-data' } })
          if (data.success) saved.push(item.violation_type)
        } catch (err) { toast.error(err.response?.data?.message || `Failed to save ${item.violation_type}`) }
      }
      if (saved.length > 0) toast.success(`${saved.join(', ')} recorded for ${plate}`)
    }, 'image/jpeg', 0.9)
  }

  const activeViolations = detectedViolations(result)
  const candidateViolations = Array.isArray(result?.candidate_violations) ? result.candidate_violations : []
  const detectionLabel = activeViolations.length > 0
    ? activeViolations.map(v => v.violation_type).join(', ')
    : candidateViolations.length > 0 ? `Verifying: ${candidateViolations.map(v => v.violation_type).join(', ')}` : 'No violation'
  const detectionConfidence = activeViolations.length > 0 ? Math.max(...activeViolations.map(v => Number(v.confidence || 0))) : Number(result?.confidence || 0)
  const badgeClass = result?.violation ? 'border-red-500/40 bg-red-500/15 text-red-200' : candidateViolations.length > 0 ? 'border-amber-500/40 bg-amber-500/15 text-amber-100' : 'border-emerald-500/30 bg-emerald-500/10 text-emerald-200'
  return <><div className="grid lg:grid-cols-[1fr_320px] gap-4">
    <div className="relative overflow-hidden rounded-2xl border border-white/10 bg-black">
      <video ref={videoRef} className="w-full aspect-video object-cover" muted playsInline />
      <div className="absolute top-3 left-3 px-3 py-1.5 rounded-lg bg-black/60 text-xs text-white">{status}</div>
      {cameraError && <div className="absolute inset-x-4 bottom-4 rounded-xl border border-red-500/30 bg-red-950/80 p-4 text-sm text-red-100"><p>{cameraError}</p><button onClick={startCamera} className="mt-3 rounded-lg bg-red-600 px-3 py-2 text-xs font-semibold text-white hover:bg-red-500">Retry Camera</button></div>}
    </div>
    <div className="glass rounded-2xl border border-white/10 p-5 space-y-4">
      <div className={`rounded-xl border p-4 ${badgeClass}`}><p className="text-xs uppercase tracking-wide opacity-70">Detection</p><p className="mt-1 text-lg font-semibold">{detectionLabel}</p><p className="text-sm opacity-80">Confidence: {detectionConfidence.toFixed(2)}</p></div>
      <div className="rounded-xl border border-white/10 bg-white/5 p-4 text-xs text-slate-300 space-y-1">
        <p className="font-semibold text-slate-100">Live diagnostics</p>
        <p>Classes: {result?.diagnostics?.detected_classes?.join(', ') || 'none'}</p>
        <p>Vehicles: {result?.diagnostics?.vehicle_count ?? 0} - Persons: {result?.diagnostics?.person_count ?? 0} - Phones: {result?.diagnostics?.phone_count ?? 0}</p>
        <p>OCR: {result?.vehicle_number || 'No plate read'} ({result?.diagnostics?.ocr_source || 'not attempted'}) - Red signal: {result?.red_light_detected ? 'Yes' : 'No'}</p>
        <p>Helmet model: {result?.diagnostics?.dedicated_helmet_model ? `Dedicated model (${result?.diagnostics?.helmet_input || 'enhanced'} frame)` : 'Generic fallback'}</p>
        <p>{result?.diagnostics?.fallback_detection_used ? 'Enhanced center crop used' : 'Full-frame detection'}</p>
        <p>Frame: {result?.frame_id ?? 'waiting'} - Confirmation: {result?.diagnostics?.confirmation_streak ?? 0}/3</p>
      </div>
      {locationOptions.length > 0 ? (
        <div className="rounded-xl border border-white/10 bg-white/5 p-4">
          <p className="text-xs text-slate-400 mb-2">Camera Location</p>
          <select
            value={selectedLocation}
            onChange={e => setSelectedLocation(e.target.value)}
            className="w-full bg-slate-800 border border-white/10 rounded-lg px-3 py-2 text-sm text-white outline-none focus:border-cyan-500/50"
          >
            {locationOptions.map(loc => (
              <option key={loc} value={loc}>{loc}</option>
            ))}
          </select>
        </div>
      ) : (
        <div className="rounded-xl border border-white/10 bg-white/5 p-4">
          <p className="text-xs text-slate-400 mb-2">Camera Location</p>
          <input
            type="text"
            value={selectedLocation}
            onChange={e => setSelectedLocation(e.target.value)}
            placeholder="Enter camera location..."
            className="w-full bg-slate-800 border border-white/10 rounded-lg px-3 py-2 text-sm text-white outline-none focus:border-cyan-500/50"
          />
          <p className="text-xs text-slate-500 mt-1">Log out and back in to load station locations</p>
        </div>
      )}
      <div className="rounded-xl border border-white/10 bg-white/5 p-4"><p className="text-xs text-slate-400">Backend trigger cooldown</p><p className="mt-1 text-sm text-white">{BACKEND_COOLDOWN_MS / 1000}s</p></div>
      <button onClick={startCamera} className="w-full rounded-xl bg-slate-700 px-4 py-3 text-sm font-semibold text-white hover:bg-slate-600">Reconnect Laptop Camera</button>
    </div>
  </div><canvas ref={canvasRef} className="hidden" /></>
}

function ReportMissingForm({ onReported }) {
  const [vehicleNumber, setVehicleNumber] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)

  const submit = async e => {
    e.preventDefault()
    const err = validate('vehicleNumber', vehicleNumber)
    if (err) { setError(err); return }
    setLoading(true)
    try {
      const { data } = await policeApi.post('/missing', { vehicleNumber })
      if (data.success) {
        toast.success(`${vehicleNumber} reported as missing`)
        setVehicleNumber('')
        onReported()
      } else toast.error(data.message || 'Failed to report')
    } catch (err) { toast.error(err.response?.data?.message || 'Vehicle not found') }
    finally { setLoading(false) }
  }

  return (
    <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="glass rounded-2xl border border-white/10 p-6 max-w-xl">
      <h3 className="font-semibold text-white mb-2 text-lg">Report Missing Vehicle</h3>
      <p className="text-slate-400 text-xs mb-5">Add a missing vehicle case from the RTO vehicle records.</p>
      <form onSubmit={submit} className="space-y-4">
        <input value={vehicleNumber} onChange={e => { setVehicleNumber(normalizePlate(e.target.value)); setError('') }} placeholder="TN-00-AB-1234" className="w-full glass-input rounded-xl px-3 py-3 text-sm text-white outline-none border focus:border-orange-500/70" />
        {error && <p className="text-red-400 text-xs">{error}</p>}
        <button type="submit" disabled={loading} className="w-full py-3 rounded-xl bg-gradient-to-r from-orange-600 to-red-600 hover:from-orange-500 hover:to-red-500 text-white font-semibold text-sm disabled:opacity-50">
          {loading ? 'Reporting...' : 'Mark as Missing'}
        </button>
      </form>
    </motion.div>
  )
}

export default function PoliceDashboard() {
  const navigate = useNavigate()
  const officer = JSON.parse(localStorage.getItem('stc_officer') || '{}')
  const [tab, setTab] = useState('violations')
  const [violations, setViolations] = useState([])
  const [missing, setMissing] = useState([])

  useEffect(() => {
    if (!localStorage.getItem('stc_token')) { navigate('/login/police'); return }
    fetchViolations(); fetchMissing()
  }, [])

  const fetchViolations = async () => { try { const { data } = await policeApi.get('/violations'); setViolations(data.data ?? []) } catch {} }
  const fetchMissing = async () => { try { const { data } = await policeApi.get('/missing-vehicles'); setMissing(data.data ?? []) } catch {} }

  const updateUnpaidFine = async (id, status) => {
    try {
      const { data } = await policeApi.patch(`/unpaid-fines/${id}/status`, { status })
      if (data.success) { toast.success('Updated'); fetchViolations() }
    } catch { toast.error('Update failed') }
  }

  const updateMissing = async (id, status) => {
    try {
      const { data } = await policeApi.patch(`/missing-vehicles/${id}/status`, { status })
      if (data.success) { toast.success('Updated'); fetchMissing() }
    } catch { toast.error('Update failed') }
  }

  const undoFound = async id => {
    try { const { data } = await policeApi.post(`/missing-vehicles/${id}/undo-found`); if (data.success) { toast.success('Found action undone'); fetchMissing() } } catch (err) { toast.error(err.response?.data?.message || 'Undo unavailable') }
  }

  const closeWithCode = async id => {
    const code = window.prompt('Enter the owner’s 6-digit collection code')
    if (!code) return
    try { const { data } = await policeApi.post(`/missing-vehicles/${id}/close`, { code }); if (data.success) { toast.success('Case closed'); fetchMissing() } } catch (err) { toast.error(err.response?.data?.message || 'Code could not be verified') }
  }

  const tabs = [
    { id: 'violations', label: `Station Queue (${violations.length})` },
    { id: 'ai-camera', label: 'Live AI Camera' },
    { id: 'missing', label: 'Missing Vehicle' },
    { id: 'missing-list', label: `Watchlist (${missing.length})` },
  ]

  return (
    <DashboardLayout title="Police Portal" icon="Police" userName={officer.name} accentColor="gray" tabs={tabs} activeTab={tab} onTabChange={setTab}>
      {tab === 'violations' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="glass rounded-2xl border border-white/10 p-5">
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
            <h3 className="font-semibold text-white">Station Queue</h3>
          </div>
          {violations.length === 0
            ? <p className="text-slate-500 text-sm text-center py-8">No unpaid violations assigned to this station.</p>
            : <div className="grid md:grid-cols-2 gap-3">
                {violations.map(v => (
                  <div key={v.id} className="p-4 rounded-xl bg-white/3 border border-white/8 hover:border-cyan-400/30 transition-colors">
                    <div className="flex items-start justify-between gap-3">
                      <div>
                        <p className="font-bold text-white">{v.vehicleNumber}</p>
                        <p className="text-slate-400 text-xs mt-1">{v.violationType} · Rs.{v.fineAmount}</p>
                        <p className="text-slate-500 text-xs">{v.location || 'No location'}</p>
                      </div>
                      <span className="text-xs px-2 py-1 rounded-full border bg-yellow-500/15 text-yellow-300 border-yellow-500/30">{v.status || 'PENDING_ACTION'}</span>
                    </div>
                    <div className="flex gap-2 mt-3">
                      <button onClick={() => updateUnpaidFine(v.id, 'INVESTIGATING')} className="text-xs px-3 py-1.5 rounded-lg bg-blue-600/30 text-blue-300 hover:bg-blue-600/50">Investigate</button>
                      <button onClick={() => updateUnpaidFine(v.id, 'RESOLVED')} className="text-xs px-3 py-1.5 rounded-lg bg-emerald-600/30 text-emerald-300 hover:bg-emerald-600/50">Resolve</button>
                    </div>
                  </div>
                ))}
              </div>
          }
        </motion.div>
      )}

      {tab === 'ai-camera' && <LiveAiCamera active={tab === 'ai-camera'} stationId={officer.stationId} />}

      {tab === 'missing' && <ReportMissingForm onReported={fetchMissing} />}

      {tab === 'missing-list' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="glass rounded-2xl border border-white/10 p-5">
          <h3 className="font-semibold text-white mb-4">Missing Vehicle Watchlist</h3>
          {missing.length === 0
            ? <p className="text-slate-500 text-sm text-center py-8">No active missing vehicle cases.</p>
            : <div className="grid md:grid-cols-2 gap-3">
                {missing.map(v => {
                  const myStationId = officer.stationId
                  const isComplaintStation = v.reportedStationId === myStationId
                  const isFoundStation = v.foundStationId === myStationId
                  const isSameStation = v.reportedStationId === v.foundStationId
                  const canUndoFound = v.foundUndoUntil && new Date(v.foundUndoUntil) > new Date()

                  return (
                    <div key={v.id} className="p-4 rounded-xl bg-orange-500/8 border border-orange-500/20 space-y-3">
                      {/* Header */}
                      <div className="flex items-start justify-between gap-3">
                        <div>
                          <p className="font-bold text-white">{v.vehicleNumber}</p>
                          <p className="text-slate-400 text-xs mt-0.5">{v.vehicleType} · Owner: {v.ownerName}</p>
                          <p className="text-slate-500 text-xs">Contact: {v.ownerContact}</p>
                        </div>
                        <span className="text-xs px-2 py-1 rounded-full border bg-orange-500/20 text-orange-300 border-orange-500/30 shrink-0">{v.status}</span>
                      </div>

                      {/* Reporter info */}
                      <div className="rounded-lg bg-white/5 border border-white/8 p-2.5 text-xs space-y-1">
                        <p className="text-slate-400">
                          <span className="text-slate-500">Reported by: </span>
                          <span className="text-white font-medium">{v.reportedByOfficerName || v.reportedByOfficerId}</span>
                        </p>
                        <p className="text-slate-400">
                          <span className="text-slate-500">Complaint station: </span>
                          <span className="text-indigo-300 font-medium">{v.reportedStationName || v.reportedStationId}</span>
                        </p>
                        {v.foundStationName && (
                          <p className="text-slate-400">
                            <span className="text-slate-500">Found by: </span>
                            <span className="text-emerald-300 font-medium">{v.foundStationName}</span>
                          </p>
                        )}
                      </div>

                      {/* Action buttons based on status + station */}
                      <div className="flex flex-wrap gap-2">
                        {/* REPORTED — any station can mark Found */}
                        {v.status === 'REPORTED' && (
                          <button onClick={() => updateMissing(v.id, 'FOUND')}
                            className="text-xs px-3 py-1.5 rounded-lg bg-emerald-600/30 text-emerald-300 hover:bg-emerald-600/50">
                            Found
                          </button>
                        )}

                        {/* FOUND — same station: skip transfer, go to Ready */}
                        {v.status === 'FOUND' && isSameStation && isComplaintStation && (
                          <>
                            <button onClick={() => updateMissing(v.id, 'READY_FOR_COLLECTION')}
                              className="text-xs px-3 py-1.5 rounded-lg bg-cyan-600/30 text-cyan-200 hover:bg-cyan-600/50">
                              Ready for Collection
                            </button>
                            {canUndoFound && (
                              <button onClick={() => undoFound(v.id)}
                                className="text-xs px-3 py-1.5 rounded-lg bg-red-600/30 text-red-200 hover:bg-red-600/50">
                                Undo Found
                              </button>
                            )}
                          </>
                        )}

                        {/* FOUND — finding station (different from complaint): Transfer */}
                        {v.status === 'FOUND' && !isSameStation && isFoundStation && (
                          <>
                            <button onClick={() => updateMissing(v.id, 'TRANSFERRED')}
                              className="text-xs px-3 py-1.5 rounded-lg bg-violet-600/30 text-violet-200 hover:bg-violet-600/50">
                              Mark Transferred
                            </button>
                            {canUndoFound && (
                              <button onClick={() => undoFound(v.id)}
                                className="text-xs px-3 py-1.5 rounded-lg bg-red-600/30 text-red-200 hover:bg-red-600/50">
                                Undo Found
                              </button>
                            )}
                          </>
                        )}

                        {/* TRANSFERRED — complaint station confirms receipt */}
                        {v.status === 'TRANSFERRED' && isComplaintStation && (
                          <button onClick={() => updateMissing(v.id, 'READY_FOR_COLLECTION')}
                            className="text-xs px-3 py-1.5 rounded-lg bg-cyan-600/30 text-cyan-200 hover:bg-cyan-600/50">
                            Confirm Present → Ready
                          </button>
                        )}

                        {/* READY_FOR_COLLECTION — complaint station closes with code */}
                        {v.status === 'READY_FOR_COLLECTION' && isComplaintStation && (
                          <button onClick={() => closeWithCode(v.id)}
                            className="text-xs px-3 py-1.5 rounded-lg bg-emerald-600/30 text-emerald-200 hover:bg-emerald-600/50">
                            Close with Code
                          </button>
                        )}
                      </div>
                    </div>
                  )
                })}
              </div>
          }
        </motion.div>
      )}
    </DashboardLayout>
  )
}
