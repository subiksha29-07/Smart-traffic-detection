import { useState, useEffect, useRef, useCallback } from 'react'
import { useNavigate, useLocation } from 'react-router-dom'
import { motion } from 'framer-motion'
import { citizenApi } from '../../api'
import toast from 'react-hot-toast'
import DashboardLayout from '../../components/DashboardLayout'


// ── Missing vehicle panel ─────────────────────────────────
/* function MissingVehiclePanel({ vehicles, reports, onReported }) {
  const [vehicleNumber, setVehicleNumber] = useState(vehicles[0]?.vehicleNumber || '')
  const [error, setError]   = useState('')
  const [loading, setLoading] = useState(false)

  const submit = async e => {
    e.preventDefault()
    if (!vehicleNumber) { setError('Please select a vehicle'); return }
    setError('')
    setLoading(true)
    try {
      const { data } = await citizenApi.post('/missing-vehicles', { vehicleNumber })
      if (data.success) {
        toast.success('Missing vehicle report submitted')
        onReported()
      } else toast.error(data.message)
    } catch (err) { toast.error(err.response?.data?.message || 'Failed to report missing vehicle') }
    finally { setLoading(false) }
  }

  return (
    <div className="space-y-4">
      <div className="glass rounded-2xl border border-white/10 p-5">
        <h3 className="font-semibold text-white mb-1">Report Missing Vehicle</h3>
        <p className="text-slate-500 text-xs mb-4">Select one of your registered vehicles to report as missing.</p>

        {vehicles.length === 0 ? (
          <p className="text-slate-500 text-sm text-center py-6">
            No vehicles linked to your account. Contact RTO to link your vehicle.
          </p>
        ) : (
          <form onSubmit={submit} className="space-y-3">
            <div>
              <label className="text-xs text-slate-400 mb-1 block">Select Vehicle *</label>
              <select value={vehicleNumber} onChange={e => { setVehicleNumber(e.target.value); setError('') }}
                className="w-full glass-input rounded-xl px-3 py-2.5 text-sm text-white outline-none border focus:border-orange-500/70 bg-slate-900">
                {vehicles.map(v => (
                  <option key={v.id} value={v.vehicleNumber} className="bg-slate-800">
                    {v.vehicleNumber} — {v.vehicleType} ({v.ownerName})
                  </option>
                ))}
              </select>
              {error && <p className="text-red-400 text-xs mt-1">{error}</p>}
            </div>
            <button type="submit" disabled={loading}
              className="w-full py-2.5 rounded-xl bg-gradient-to-r from-orange-600 to-red-600 hover:from-orange-500 hover:to-red-500 text-white text-sm font-semibold disabled:opacity-50 transition-all">
              {loading ? 'Submitting...' : 'Submit Missing Report'}
            </button>
          </form>
        )}
      </div>

      <div className="glass rounded-2xl border border-white/10 p-5">
        <h3 className="font-semibold text-white mb-4">My Missing Vehicle Reports ({reports.length})</h3>
        {reports.length === 0
          ? <p className="text-slate-500 text-sm text-center py-8">No missing vehicle reports yet.</p>
          : <div className="space-y-3">
              {reports.map(r => (
                <div key={r.id} className="flex items-center justify-between p-4 rounded-xl bg-white/3 border border-white/8 hover:border-white/15 transition-colors">
                  <div>
                    <p className="font-bold text-white">{r.vehicleNumber}</p>
                    <p className="text-slate-400 text-xs mt-0.5">{r.vehicleType} — {r.ownerName}</p>
                    {r.reportedAt && <p className="text-slate-500 text-xs mt-0.5">{new Date(r.reportedAt).toLocaleDateString('en-IN')}</p>}
                  </div>
                  <span className="text-xs px-2 py-1 rounded-full border bg-orange-500/20 text-orange-300 border-orange-500/30">
                    {r.status}
                  </span>
                </div>
              ))}
            </div>
        }
      </div>
    </div>
  )
} */


// ── Main dashboard ────────────────────────────────────────
export default function CitizenDashboard() {
  const navigate = useNavigate()
  const location = useLocation()
  const user = JSON.parse(localStorage.getItem('stc_user') || '{}')

  const [tab, setTab]                       = useState(location.state?.tab ?? 'vehicles')
  const [vehicles, setVehicles]             = useState([])
  const [notifications, setNotifications]   = useState([])
  const [openedNotifications, setOpenedNotifications] = useState([])
  const [notificationMenuOpen, setNotificationMenuOpen] = useState(false)
  const [missingCases, setMissingCases] = useState([])

  // Track whether the user has ever opened the panel this session.
  // Using a ref avoids stale closure issues in useEffect.
  const hasMarkedReadRef = useRef(false)

  useEffect(() => {
    if (!localStorage.getItem('stc_token')) { navigate('/login/citizen'); return }
    fetchVehicles()
    fetchNotifications()
    fetchMissingCases()
  }, [])

  // Re-fetch when navigating back to dashboard — but skip if user already
  // opened the panel and marked notifications read (prevents badge reappearing)
  useEffect(() => {
    if (!hasMarkedReadRef.current) fetchNotifications()
  }, [location.key])

  const fetchVehicles       = async () => { try { const { data } = await citizenApi.get('/vehicles'); setVehicles(data.data ?? []) } catch {} }
  const fetchNotifications  = async () => { try { const { data } = await citizenApi.get('/notifications'); setNotifications(data.data ?? []) } catch {} }

  const openNotifications = async () => {
    if (notificationMenuOpen) { setNotificationMenuOpen(false); return }
    // Snapshot current notifications for display inside the panel
    setOpenedNotifications(notifications)
    setNotificationMenuOpen(true)
    hasMarkedReadRef.current = true
    if (notifications.length > 0) {
      // Clear badge immediately in UI
      setNotifications([])
      // Remember we've read them so the location.key re-fetch won't restore badge
      // Persist read state to backend (fire-and-forget — badge stays gone regardless)
      try { await citizenApi.post('/notifications/read') } catch { /* badge stays cleared */ }
    }
  }
  const fetchMissingCases = async () => { try { const { data } = await citizenApi.get('/missing-vehicles'); setMissingCases(data.data ?? []) } catch {} }
  const getCollectionCode = async id => { try { const { data } = await citizenApi.post(`/missing-vehicles/${id}/collection-code`); if (data.success) toast.success(`Collection code: ${data.data.code} (valid 30 minutes)`, { duration: 30000 }) } catch (e) { toast.error(e.response?.data?.message || 'Unable to generate a collection code') } }
  const cancelCollectionCode = async id => { try { await citizenApi.post(`/missing-vehicles/${id}/collection-code/cancel`); toast.success('Collection code cancelled') } catch { toast.error('Unable to cancel code') } }

  const tabs = [
    { id: 'vehicles',   label: 'My Vehicles' },
    { id: 'violations', label: 'Violations' },
  ]

  return (
    <DashboardLayout title="Citizen Dashboard" icon="Citizen" userName={user.name} accentColor="indigo" tabs={tabs} activeTab={tab} onTabChange={setTab}>
      <div className="relative mb-4 flex justify-end">
        <button
          onClick={openNotifications}
          className="relative grid h-10 w-10 place-items-center rounded-xl border border-white/10 bg-white/5 text-slate-200 transition-colors hover:bg-white/10 hover:text-white"
          title="Notifications"
          aria-label="Notifications"
        >
          <svg className="h-5 w-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9" />
          </svg>
          {notifications.length > 0 && <span className="absolute -right-1 -top-1 min-w-4 rounded-full bg-red-500 px-1 text-[10px] font-bold leading-4 text-white">{notifications.length}</span>}
        </button>
        {notificationMenuOpen && (
          <div className="absolute right-0 top-12 z-20 w-full max-w-sm rounded-2xl border border-amber-500/30 bg-slate-900 p-3 shadow-2xl shadow-black/40">
            <p className="mb-2 px-2 text-sm font-semibold text-white">Notifications</p>
            {openedNotifications.length === 0 ? (
              <p className="px-2 py-5 text-center text-xs text-slate-500">No new notifications</p>
            ) : openedNotifications.map(notification => (
              <button key={notification.id} onClick={() => { setNotificationMenuOpen(false); navigate(`/citizen/vehicles/${notification.details?.vehicleNumber}`) }} className="w-full rounded-xl border border-amber-500/20 bg-amber-500/10 p-3 text-left text-sm text-amber-100 transition-colors hover:bg-amber-500/15">
                <p className="font-semibold">New violation notification</p>
                <p className="mt-1 text-xs text-amber-200/80">{notification.details?.message || 'A violation requires your attention.'}</p>
                {notification.details?.vehicleNumber && <p className="mt-1.5 font-mono text-xs text-amber-300">Plate: {notification.details.vehicleNumber}</p>}
              </button>
            ))}
          </div>
        )}
      </div>

      {/* ── VEHICLES TAB ── */}
      {tab === 'vehicles' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
          <div className="glass rounded-2xl border border-white/10 p-5">
            <div className="flex items-center justify-between mb-4">
              <h3 className="font-semibold text-white">My Vehicles ({vehicles.length})</h3>
              <span className="text-xs text-slate-500 bg-white/5 px-3 py-1 rounded-full border border-white/10">
                Read-only · Managed by RTO
              </span>
            </div>

            {vehicles.length === 0 ? (
              <div className="text-center py-12">
                <div className="text-4xl mb-3">🚗</div>
                <p className="text-slate-400 text-sm font-medium">No vehicles linked to your account</p>
                <p className="text-slate-500 text-xs mt-1">
                  Vehicles are registered by the RTO and linked to your email address.
                </p>
              </div>
            ) : (
              <div className="space-y-3">
                {vehicles.map(v => (
                  <motion.div
                    key={v.id}
                    whileHover={{ scale: 1.01 }}
                    whileTap={{ scale: 0.99 }}
                    onClick={() => navigate(`/citizen/vehicles/${v.vehicleNumber}`)}
                    className="cursor-pointer flex items-center justify-between p-4 rounded-xl bg-white/3 border border-white/8 hover:border-indigo-500/40 hover:bg-indigo-500/5 transition-all group"
                  >
                    <div>
                      <p className="font-bold text-white group-hover:text-indigo-200 transition-colors">{v.vehicleNumber}</p>
                      <p className="text-slate-400 text-xs mt-0.5">{v.vehicleType} — {v.ownerName}</p>
                    </div>
                    <div className="flex gap-2 flex-wrap justify-end items-center">
                      <span className={`text-xs px-2 py-1 rounded-full border ${v.insuranceValid ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/30' : 'bg-red-500/20 text-red-300 border-red-500/30'}`}>
                        {v.insuranceValid ? 'Insurance ✓' : 'Insurance ✗'}
                      </span>
                      <span className={`text-xs px-2 py-1 rounded-full border ${v.pucValid ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/30' : 'bg-red-500/20 text-red-300 border-red-500/30'}`}>
                        {v.pucValid ? 'PUC ✓' : 'PUC ✗'}
                      </span>
                      <svg className="w-4 h-4 text-slate-500 group-hover:text-indigo-400 group-hover:translate-x-1 transition-all" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
                      </svg>
                    </div>
                  </motion.div>
                ))}
              </div>
            )}
          </div>
          {missingCases.length > 0 && <div className="glass mt-4 rounded-2xl border border-white/10 p-5"><h3 className="font-semibold text-white">Missing vehicle cases</h3><div className="mt-3 space-y-3">{missingCases.map(c => <div key={c.id} className="rounded-xl border border-white/10 bg-white/5 p-4 flex flex-wrap items-center justify-between gap-3"><div><p className="font-semibold text-white">{c.vehicleNumber}</p><p className="text-xs text-slate-400">{c.status} · Complaint station: {c.stationId}</p></div>{c.status === 'READY_FOR_COLLECTION' && <div className="flex gap-2"><button onClick={() => getCollectionCode(c.id)} className="rounded-lg bg-emerald-600 px-3 py-2 text-xs font-semibold text-white">I am at the station</button><button onClick={() => cancelCollectionCode(c.id)} className="rounded-lg bg-slate-700 px-3 py-2 text-xs text-white">Cancel code</button></div>}</div>)}</div></div>}
        </motion.div>
      )}

      {/* ── VIOLATIONS TAB ── */}
      {tab === 'violations' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
          <div className="glass rounded-2xl border border-white/10 p-6 text-center">
            <div className="text-3xl mb-3">🚗</div>
            <p className="text-slate-300 text-sm font-medium mb-1">View violations per vehicle</p>
            <p className="text-slate-500 text-xs mb-5">Click any vehicle card to see its full violation history, fines, and evidence.</p>
            <button onClick={() => setTab('vehicles')}
              className="text-xs px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white transition-colors">
              Go to My Vehicles →
            </button>
          </div>
        </motion.div>
      )}

      {/* ── MISSING VEHICLE TAB ── */}
      {/* {tab === 'missing' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
          <MissingVehiclePanel
            vehicles={vehicles}
            reports={missingReports}
            onReported={fetchMissingReports}
          />
        </motion.div>
      )} */}

    </DashboardLayout>
  )
}
