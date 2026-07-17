import { useState, useEffect } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { motion } from 'framer-motion'
import toast from 'react-hot-toast'
import { citizenApi } from '../../api'
import OrbBackground from '../../components/OrbBackground'

const statusBadge = s =>
  s === 'PAID'    ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/30' :
  s === 'PENDING' ? 'bg-yellow-500/20  text-yellow-300  border-yellow-500/30'  :
                    'bg-red-500/20     text-red-300     border-red-500/30'

const boolBadge = ok =>
  ok ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/30'
     : 'bg-red-500/20 text-red-300 border-red-500/30'

export default function VehicleDetails() {
  const { vehicleNumber } = useParams()
  const navigate          = useNavigate()

  const [vehicle,    setVehicle]    = useState(null)
  const [violations, setViolations] = useState([])
  const [loading,    setLoading]    = useState(true)
  const [error,      setError]      = useState('')
  const [payingId,   setPayingId]   = useState(null)
  const [evidenceMap, setEvidenceMap] = useState({})   // violationId → evidence[]
  const [evidenceLoading, setEvidenceLoading] = useState(null)

  useEffect(() => {
    if (!localStorage.getItem('stc_token')) { navigate('/login/citizen'); return }
    fetchAll()
  }, [vehicleNumber])

  const fetchAll = async () => {
    setLoading(true); setError('')
    try {
      const [vehRes, violRes] = await Promise.allSettled([
        citizenApi.get(`/vehicles/${vehicleNumber}`),
        citizenApi.get(`/violations/${vehicleNumber}`),
      ])

      if (vehRes.status === 'fulfilled' && vehRes.value.data.success) {
        setVehicle(vehRes.value.data.data)
      } else {
        setError('Vehicle not found or you do not have access to this vehicle.')
      }

      if (violRes.status === 'fulfilled' && violRes.value.data.success) {
        setViolations(violRes.value.data.data ?? [])
      }
      // violations error is non-fatal — just show empty
    } catch {
      setError('Failed to load vehicle details.')
    } finally {
      setLoading(false)
    }
  }

  const pay = async (violationId) => {
    setPayingId(violationId)
    try {
      const { data } = await citizenApi.post(`/violations/${violationId}/pay`, { method: 'UPI' })
      if (data.success) { toast.success('Payment successful!'); fetchAll() }
      else toast.error(data.message)
    } catch { toast.error('Payment failed') }
    finally { setPayingId(null) }
  }

  const toggleEvidence = async (violationId) => {
    if (evidenceMap[violationId] !== undefined) {
      setEvidenceMap(p => { const n = { ...p }; delete n[violationId]; return n })
      return
    }
    setEvidenceLoading(violationId)
    try {
      const { data } = await citizenApi.get(`/violations/id/${violationId}/evidence`)
      if (data.success) setEvidenceMap(p => ({ ...p, [violationId]: data.data || [] }))
      else toast.error(data.message || 'Evidence not available')
    } catch (err) {
      toast.error(err.response?.data?.message || 'Could not load evidence')
    } finally {
      setEvidenceLoading(null)
    }
  }

  // ── Render ──────────────────────────────────────────────
  return (
    <div className="min-h-screen bg-slate-950 text-white relative overflow-x-hidden">
      <OrbBackground />
      <div className="relative z-10 max-w-4xl mx-auto px-4 py-8">

        {/* Back button */}
        <motion.button
          initial={{ opacity: 0, x: -16 }} animate={{ opacity: 1, x: 0 }}
          onClick={() => navigate('/citizen/dashboard', { state: { tab: 'vehicles' } })}
          className="flex items-center gap-2 text-slate-400 hover:text-white text-sm mb-8 group transition-colors"
        >
          <svg className="w-4 h-4 group-hover:-translate-x-1 transition-transform" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 19l-7-7 7-7" />
          </svg>
          Back to My Vehicles
        </motion.button>

        {/* Loading */}
        {loading && (
          <div className="flex items-center justify-center py-24">
            <div className="text-center">
              <div className="w-10 h-10 border-2 border-indigo-500/30 border-t-indigo-500 rounded-full animate-spin mx-auto mb-3" />
              <p className="text-slate-400 text-sm">Loading vehicle details...</p>
            </div>
          </div>
        )}

        {/* Access error */}
        {!loading && error && (
          <div className="glass rounded-2xl border border-red-500/20 p-10 text-center">
            <p className="text-red-400 text-sm mb-4">{error}</p>
            <button onClick={() => navigate('/citizen/dashboard')}
              className="text-xs px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white transition-colors">
              Back to Dashboard
            </button>
          </div>
        )}

        {/* Vehicle card */}
        {!loading && vehicle && (
          <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>

            {/* ── Vehicle info ── */}
            <div className="glass rounded-3xl border border-white/10 p-6 mb-6">
              <div className="flex items-start gap-4 mb-6">
                <div className="w-12 h-12 rounded-2xl bg-indigo-500/20 border border-indigo-500/30 grid place-items-center text-2xl flex-shrink-0">
                  🚗
                </div>
                <div>
                  <h1 className="text-2xl font-bold text-white font-mono">{vehicle.vehicleNumber}</h1>
                  <p className="text-slate-400 text-sm mt-0.5">{vehicle.vehicleType} · {vehicle.ownerName}</p>
                </div>
              </div>

              <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
                <InfoRow label="Owner Name"          value={vehicle.ownerName      || '—'} />
                <InfoRow label="Vehicle Type"        value={vehicle.vehicleType    || '—'} />
                <InfoRow label="Registration Date"   value={vehicle.registrationDate ? new Date(vehicle.registrationDate).toLocaleDateString('en-IN') : '—'} />
                <InfoRow label="Owner Contact"       value={vehicle.ownerContact   || '—'} />
                <div>
                  <p className="text-xs text-slate-500 mb-1">Insurance Status</p>
                  <span className={`text-xs px-2.5 py-1 rounded-full border font-medium ${boolBadge(vehicle.insuranceValid)}`}>
                    {vehicle.insuranceValid ? 'Valid ✓' : 'Expired / Missing ✗'}
                  </span>
                </div>
                <div>
                  <p className="text-xs text-slate-500 mb-1">PUC Status</p>
                  <span className={`text-xs px-2.5 py-1 rounded-full border font-medium ${boolBadge(vehicle.pucValid)}`}>
                    {vehicle.pucValid ? 'Valid ✓' : 'Expired / Missing ✗'}
                  </span>
                </div>
              </div>
            </div>

            {/* ── Violations section ── */}
            <div>
              <h2 className="text-lg font-semibold text-white mb-4">
                Violations
                <span className="ml-2 text-sm font-normal text-slate-400">({violations.length})</span>
              </h2>

              {violations.length === 0 ? (
                <div className="glass rounded-2xl border border-white/10 p-10 text-center">
                  <div className="text-4xl mb-3">✅</div>
                  <p className="text-slate-400 text-sm font-medium">No violations found</p>
                  <p className="text-slate-500 text-xs mt-1">This vehicle has a clean record.</p>
                </div>
              ) : (
                <div className="space-y-4">
                  {violations.map((v, i) => (
                    <motion.div key={v.id}
                      initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }}
                      transition={{ delay: i * 0.04 }}
                      className="glass rounded-2xl border border-white/10 overflow-hidden"
                    >
                      <div className="p-5">
                        <div className="flex items-start justify-between gap-4 flex-wrap">
                          {/* Left: details */}
                          <div className="space-y-1.5">
                            <div className="flex items-center gap-2">
                              <span className="text-xs text-slate-500 font-mono">#{v.id}</span>
                              <span className={`text-xs px-2 py-0.5 rounded-full border ${statusBadge(v.paymentStatus)}`}>
                                {v.paymentStatus}
                              </span>
                              {v.vehicleNumber && (
                                <span className="text-xs font-mono text-indigo-300 bg-indigo-500/10 border border-indigo-500/20 px-2 py-0.5 rounded-full">
                                  🔍 {v.vehicleNumber}
                                </span>
                              )}
                            </div>
                            <p className="font-semibold text-white">{v.violationType}</p>
                            {v.recommendation && (
                              <div className="mt-3 max-w-xl rounded-xl border border-amber-400/30 bg-amber-400/10 px-3 py-2.5 text-xs leading-relaxed text-amber-100">
                                <p className="mb-1 font-semibold text-amber-300">Safety Recommendation</p>
                                <p>{v.recommendation}</p>
                              </div>
                            )}
                            <p className="text-slate-400 text-xs">
                              📍 {v.location || 'Location not recorded'}
                            </p>
                            <p className="text-slate-500 text-xs">
                              🕐 {v.violationDate ? new Date(v.violationDate).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '—'}
                            </p>
                          </div>

                          {/* Right: fine + actions */}
                          <div className="flex flex-col items-end gap-2">
                            <p className="text-xl font-bold text-red-400">₹{v.fineAmount}</p>
                            {v.dueDate && v.paymentStatus === 'PENDING' && (
                              <p className="text-xs text-slate-500">
                                Due: {new Date(v.dueDate).toLocaleDateString('en-IN')}
                              </p>
                            )}
                            <button onClick={() => toggleEvidence(v.id)}
                              disabled={evidenceLoading === v.id}
                              className="text-xs px-3 py-1.5 rounded-lg bg-cyan-600/20 hover:bg-cyan-600/35 text-cyan-300 border border-cyan-500/20 disabled:opacity-50 transition-colors">
                              {evidenceLoading === v.id ? 'Loading...' : evidenceMap[v.id] !== undefined ? 'Hide Evidence' : 'View Evidence'}
                            </button>
                            {v.paymentStatus === 'PENDING' && (
                              <button onClick={() => pay(v.id)} disabled={payingId === v.id}
                                className="text-xs px-4 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold disabled:opacity-50 transition-colors">
                                {payingId === v.id ? 'Processing...' : 'Pay ₹' + v.fineAmount}
                              </button>
                            )}
                          </div>
                        </div>
                      </div>

                      {/* Evidence panel */}
                      {evidenceMap[v.id] !== undefined && (
                        <div className="border-t border-white/8 p-5">
                          {evidenceMap[v.id].length === 0 ? (
                            <p className="text-slate-500 text-xs text-center py-2">No camera evidence attached to this violation.</p>
                          ) : (
                            <div className="grid sm:grid-cols-2 gap-4">
                              {evidenceMap[v.id].map(e => (
                                <div key={e.id} className="rounded-2xl overflow-hidden border border-white/10 bg-slate-950/60">
                                  {e.imageBase64
                                    ? <img src={e.imageBase64.startsWith('data:') ? e.imageBase64 : `data:image/jpeg;base64,${e.imageBase64}`} alt="Violation evidence" className="w-full h-44 object-cover" />
                                    : <div className="h-44 grid place-items-center text-slate-600 text-xs bg-black">No image captured</div>
                                  }
                                  <div className="p-3 space-y-2">
                                    <div className="flex justify-between items-center">
                                      <span className="font-mono text-white text-xs">OCR: {e.detectedPlate || 'Not detected'}</span>
                                      <span className={`text-[11px] px-2 py-0.5 rounded-full border ${e.aiStatus === 'VERIFIED' ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/20' : 'bg-yellow-500/15 text-yellow-300 border-yellow-500/20'}`}>
                                        {e.aiStatus}
                                      </span>
                                    </div>
                                    <div className="flex justify-between items-center">
                                      <span className={`text-[11px] px-2 py-0.5 rounded-full border ${
                                        e.reviewStatus === 'APPROVED' ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/20' :
                                        e.reviewStatus === 'REJECTED' ? 'bg-red-500/15 text-red-300 border-red-500/20' :
                                        'bg-slate-500/15 text-slate-300 border-slate-500/20'}`}>
                                        Review: {e.reviewStatus || 'PENDING'}
                                      </span>
                                      {e.capturedAt && <span className="text-[10px] text-slate-500">{new Date(e.capturedAt).toLocaleDateString('en-IN')}</span>}
                                    </div>
                                    {e.reviewNote && <p className="text-[11px] text-slate-400 bg-white/5 rounded-lg p-2">{e.reviewNote}</p>}
                                  </div>
                                </div>
                              ))}
                            </div>
                          )}
                        </div>
                      )}
                    </motion.div>
                  ))}
                </div>
              )}
            </div>
          </motion.div>
        )}
      </div>
    </div>
  )
}

function InfoRow({ label, value }) {
  return (
    <div>
      <p className="text-xs text-slate-500 mb-0.5">{label}</p>
      <p className="text-sm text-white font-medium">{value}</p>
    </div>
  )
}
