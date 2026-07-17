import { useState, useEffect } from 'react'
import { useNavigate, useLocation } from 'react-router-dom'
import { motion } from 'framer-motion'
import toast from 'react-hot-toast'
import { BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer, PieChart, Pie, Cell, Legend } from 'recharts'
import { adminApi } from '../../api'
import DashboardLayout from '../../components/DashboardLayout'

const COLORS = ['#6366f1', '#f59e0b', '#10b981', '#ef4444', '#3b82f6', '#8b5cf6', '#ec4899', '#14b8a6']

const kpiCards = (stats) => [
  { label: 'Total Users',       value: stats.totalUsers,        color: 'from-blue-500/20 to-indigo-500/20',    border: 'border-blue-500/30',    icon: 'Users' },
  { label: 'Total Violations',  value: stats.totalViolations,   color: 'from-red-500/20 to-rose-500/20',       border: 'border-red-500/30',     icon: 'Cases' },
  { label: 'Pending Fines',     value: stats.pendingViolations, color: 'from-yellow-500/20 to-amber-500/20',   border: 'border-yellow-500/30',  icon: 'Due' },
  { label: 'Paid Fines',        value: stats.paidViolations,    color: 'from-emerald-500/20 to-teal-500/20',   border: 'border-emerald-500/30', icon: 'Paid' },
  { label: 'Unpaid Fines',      value: stats.notPaidViolations, color: 'from-red-500/20 to-rose-500/20',       border: 'border-red-500/30',     icon: 'Overdue' },
  { label: 'Officers',          value: stats.totalOfficers,     color: 'from-pink-500/20 to-rose-500/20',      border: 'border-pink-500/30',    icon: 'Staff' },
  { label: 'Stations',          value: stats.totalStations,     color: 'from-indigo-500/20 to-violet-500/20',  border: 'border-indigo-500/30',  icon: 'Units' },
  { label: 'Recovery Rate',     value: stats.recoveryRate,      color: 'from-teal-500/20 to-cyan-500/20',      border: 'border-teal-500/30',    icon: 'Rate' },
]

const tooltipStyle = { backgroundColor: 'rgba(15,12,41,0.95)', border: '1px solid rgba(99,102,241,0.3)', borderRadius: '8px', color: '#e2e8f0', fontSize: '12px' }

export default function AdminDashboard() {
  const navigate = useNavigate()
  const location = useLocation()
  const admin = JSON.parse(localStorage.getItem('stc_admin') || '{}')
  const [tab, setTab]         = useState(location.state?.tab ?? 'dashboard')
  const [stats, setStats]     = useState(null)
  const [logs, setLogs]       = useState([])
  const [stations, setStations] = useState([])
  const [cameraOps, setCameraOps] = useState(null)
  const [users, setUsers]     = useState([])
  const [userSearch, setUserSearch] = useState('')

  useEffect(() => {
    if (!localStorage.getItem('stc_token')) { navigate('/login/admin'); return }
    fetchDashboard(); fetchLogs(); fetchStations(); fetchCameraOps(); fetchUsers()
  }, [])

  const fetchDashboard = async () => { try { const { data } = await adminApi.get('/dashboard'); setStats(data.data) } catch(e) { console.error('dashboard', e) } }
  const fetchLogs      = async () => { try { const { data } = await adminApi.get('/audit-logs');  setLogs(data.data ?? []) }  catch(e) { console.error('logs', e) } }
  const fetchStations  = async () => { try { const { data } = await adminApi.get('/stations');    setStations(data.data ?? []) } catch(e) { console.error('stations', e) } }
  const fetchCameraOps = async () => { try { const { data } = await adminApi.get('/camera-ops'); setCameraOps(data.data) } catch(e) { console.error('camera ops', e) } }
  const fetchUsers     = async () => { try { const { data } = await adminApi.get('/users');       setUsers(data.data ?? []) }    catch(e) { console.error('users', e) } }

  const reviewEvidence = async (evidenceId, status) => {
    const note = status === 'REJECTED'
      ? window.prompt('Reason for rejecting this camera evidence?', 'Plate or scene is not clear') || ''
      : 'Camera evidence approved'
    try {
      const { data } = await adminApi.patch(`/camera-evidence/${evidenceId}/review`, { status, note })
      if (data.success) {
        toast.success(`Evidence ${status.toLowerCase()}`)
        fetchCameraOps()
        fetchLogs()
      } else toast.error(data.message || 'Review failed')
    } catch (err) {
      toast.error(err.response?.data?.message || 'Review failed')
    }
  }

  const tabs = [
    { id: 'dashboard', label: 'Dashboard' },
    { id: 'camera', label: 'Camera Ops' },
    { id: 'stations',  label: 'Stations' },
    { id: 'users',     label: 'Users' },
    { id: 'logs',      label: 'Audit Logs' },
  ]

  const violationTypeData = stats?.violationsByType ? Object.entries(stats.violationsByType).map(([name, value]) => ({ name, value })) : []
  const peakHourData      = stats?.peakHours        ? Object.entries(stats.peakHours).map(([hour, count]) => ({ hour: `${hour}:00`, count: Number(count) })) : []

  const roleBadge = r =>
    r === 'ADMIN'  ? 'bg-purple-500/20 text-purple-300 border-purple-500/30' :
    r === 'POLICE' ? 'bg-slate-500/20 text-slate-300 border-slate-500/30' :
                     'bg-emerald-500/20 text-emerald-300 border-emerald-500/30'

  return (
    <DashboardLayout title="Admin Portal" icon="Admin" userName={admin.name} accentColor="purple" tabs={tabs} activeTab={tab} onTabChange={setTab}>

      {tab === 'dashboard' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="space-y-6">
          {stats ? (
            <>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-4">
                {kpiCards(stats).map(k => (
                  <div key={k.label} className={`bg-gradient-to-br ${k.color} border ${k.border} rounded-2xl p-4 backdrop-blur-sm`}>
                    <div className="text-2xl mb-1">{k.icon}</div>
                    <p className="text-2xl font-black text-white">{k.value}</p>
                    <p className="text-xs text-slate-400 mt-0.5">{k.label}</p>
                  </div>
                ))}
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                <div className="glass rounded-2xl border border-white/10 p-5">
                  <h4 className="font-semibold text-white mb-4">Violations by Type</h4>
                  {violationTypeData.length === 0
                    ? <p className="text-slate-500 text-sm text-center py-8">No data yet</p>
                    : <ResponsiveContainer width="100%" height={220}>
                        <PieChart>
                          <Pie data={violationTypeData} dataKey="value" nameKey="name" cx="50%" cy="50%" outerRadius={80}>
                            {violationTypeData.map((_, i) => <Cell key={i} fill={COLORS[i % COLORS.length]} />)}
                          </Pie>
                          <Tooltip contentStyle={tooltipStyle} />
                          <Legend wrapperStyle={{ fontSize: '11px', color: '#94a3b8' }} />
                        </PieChart>
                      </ResponsiveContainer>
                  }
                </div>

                <div className="glass rounded-2xl border border-white/10 p-5">
                  <h4 className="font-semibold text-white mb-4">Peak Hours</h4>
                  {peakHourData.length === 0
                    ? <p className="text-slate-500 text-sm text-center py-8">No data yet</p>
                    : <ResponsiveContainer width="100%" height={220}>
                        <BarChart data={peakHourData}>
                          <CartesianGrid strokeDasharray="3 3" stroke="rgba(255,255,255,0.05)" />
                          <XAxis dataKey="hour" tick={{ fontSize: 10, fill: '#94a3b8' }} />
                          <YAxis tick={{ fontSize: 10, fill: '#94a3b8' }} />
                          <Tooltip contentStyle={tooltipStyle} />
                          <Bar dataKey="count" fill="url(#barGrad)" radius={[4,4,0,0]} />
                          <defs>
                            <linearGradient id="barGrad" x1="0" y1="0" x2="0" y2="1">
                              <stop offset="0%" stopColor="#6366f1" />
                              <stop offset="100%" stopColor="#8b5cf6" />
                            </linearGradient>
                          </defs>
                        </BarChart>
                      </ResponsiveContainer>
                  }
                </div>
              </div>
            </>
          ) : (
            <div className="flex items-center justify-center py-20">
              <div className="text-center">
                <div className="w-12 h-12 border-2 border-purple-500/30 border-t-purple-500 rounded-full animate-spin mx-auto mb-4" />
                <p className="text-slate-400 text-sm">Loading dashboard...</p>
              </div>
            </div>
          )}
        </motion.div>
      )}

      {tab === 'camera' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="space-y-6">
          {cameraOps ? (
            <>
              <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
                {[
                  ['Evidence Frames', cameraOps.totalEvidence, 'from-cyan-500/20 to-blue-500/20', 'border-cyan-500/30'],
                  ['Auto-Approved', cameraOps.verifiedEvidence, 'from-emerald-500/20 to-teal-500/20', 'border-emerald-500/30'],
                  ['Needs Review', cameraOps.pendingHumanReview, 'from-yellow-500/20 to-orange-500/20', 'border-yellow-500/30'],
                  ['Verified Rate', cameraOps.verifiedRate, 'from-purple-500/20 to-indigo-500/20', 'border-purple-500/30'],
                ].map(([label, value, color, border]) => (
                  <div key={label} className={`bg-gradient-to-br ${color} border ${border} rounded-2xl p-4`}>
                    <p className="text-2xl font-black text-white">{value}</p>
                    <p className="text-xs text-slate-400 mt-1">{label}</p>
                    {label === 'Needs Review' && Number(value) > 0 && (
                      <p className="text-[10px] text-yellow-400 mt-1">Score &lt; 40% — action required</p>
                    )}
                    {label === 'Auto-Approved' && (
                      <p className="text-[10px] text-emerald-400 mt-1">Score ≥ 40% — sent automatically</p>
                    )}
                  </div>
                ))}
              </div>

              <div className="grid lg:grid-cols-[0.8fr_1.2fr] gap-6">
                <div className="glass rounded-2xl border border-white/10 p-5">
                  <h4 className="font-semibold text-white mb-4">Recent Plate Hits</h4>
                  {Object.keys(cameraOps.recentVehicleHits || {}).length === 0
                    ? <p className="text-slate-500 text-sm text-center py-8">No camera hits yet.</p>
                    : <div className="space-y-3">
                        {Object.entries(cameraOps.recentVehicleHits).map(([plate, count]) => (
                          <div key={plate} className="flex justify-between items-center rounded-xl bg-white/5 border border-white/10 p-3">
                            <span className="font-mono text-white text-sm">{plate || 'UNKNOWN'}</span>
                            <span className="text-xs px-2 py-1 rounded-full bg-cyan-500/15 text-cyan-300 border border-cyan-500/20">{count} frame{count > 1 ? 's' : ''}</span>
                          </div>
                        ))}
                      </div>
                  }
                </div>

                <div className="glass rounded-2xl border border-white/10 p-5">
                  <h4 className="font-semibold text-white mb-4">Evidence Review Queue</h4>
                  {(cameraOps.recentEvidence || []).length === 0
                    ? <p className="text-slate-500 text-sm text-center py-8">No camera evidence captured yet.</p>
                    : <div className="grid md:grid-cols-2 gap-4">
                        {cameraOps.recentEvidence.map(e => (
                          <div key={e.id} className="rounded-2xl overflow-hidden border border-white/10 bg-slate-950/60">
                            {e.imageBase64
                              ? <img src={e.imageBase64} alt={`Evidence ${e.vehicleNumber}`} className="h-36 w-full object-cover" />
                              : <div className="h-36 grid place-items-center text-slate-600 text-xs bg-black">No image</div>
                            }
                            <div className="p-3">
                              <div className="flex items-start justify-between gap-3">
                                <div>
                                  <p className="font-mono text-white text-sm">{e.vehicleNumber}</p>
                                  <p className="text-slate-500 text-xs">OCR: {e.detectedPlate || 'Not clear'}</p>
                                </div>
                                <span className={`text-xs px-2 py-1 rounded-full border ${e.aiStatus === 'VERIFIED' ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/20' : 'bg-yellow-500/15 text-yellow-300 border-yellow-500/20'}`}>
                                  {e.aiStatus}
                                </span>
                              </div>
                              <div className="mt-3 flex items-center justify-between gap-2">
                                <span className={`text-[11px] px-2 py-1 rounded-full border ${
                                  e.reviewStatus === 'APPROVED' || e.reviewStatus === 'AUTO_APPROVED'
                                    ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/20' :
                                  e.reviewStatus === 'REJECTED' ? 'bg-red-500/15 text-red-300 border-red-500/20' :
                                  'bg-yellow-500/15 text-yellow-300 border-yellow-500/20'
                                }`}>
                                  {e.reviewStatus === 'AUTO_APPROVED' ? '⚡ Auto-Approved' :
                                   e.reviewStatus === 'APPROVED' ? 'Human: APPROVED' :
                                   e.reviewStatus === 'REJECTED' ? 'Human: REJECTED' : 'Human: PENDING'}
                                </span>
                                {e.reviewedAt && <span className="text-[10px] text-slate-500">{new Date(e.reviewedAt).toLocaleDateString('en-IN')}</span>}
                              </div>
                              <div className="mt-3 grid grid-cols-3 gap-2 text-center">
                                <div className="rounded-lg bg-white/5 p-2"><p className="text-[10px] text-slate-500">Blur</p><p className={e.blurCheckPassed ? 'text-emerald-300 text-xs' : 'text-red-300 text-xs'}>{e.blurCheckPassed ? 'Pass' : 'Fail'}</p></div>
                                <div className="rounded-lg bg-white/5 p-2"><p className="text-[10px] text-slate-500">Light</p><p className={e.brightnessCheckPassed ? 'text-emerald-300 text-xs' : 'text-red-300 text-xs'}>{e.brightnessCheckPassed ? 'Pass' : 'Fail'}</p></div>
                                <div className="rounded-lg bg-white/5 p-2"><p className="text-[10px] text-slate-500">Score</p><p className={`text-xs font-bold ${(e.confidenceScore || 0) >= 0.40 ? 'text-emerald-300' : 'text-red-400'}`}>{Math.round((e.confidenceScore || 0) * 100)}%</p></div>
                              </div>
                              {e.reviewNote && <p className="mt-3 text-[11px] text-slate-400 bg-white/5 rounded-lg p-2">{e.reviewNote}</p>}

                              {/* Show Approve/Reject ONLY for low-confidence pending evidence */}
                              {e.reviewStatus === 'PENDING' && (e.confidenceScore || 0) < 0.40 ? (
                                <div className="mt-3 space-y-2">
                                  <p className="text-[10px] text-yellow-400 text-center">
                                    ⚠️ Score below 40% — Admin review required
                                  </p>
                                  <div className="grid grid-cols-2 gap-2">
                                    <button onClick={() => reviewEvidence(e.id, 'APPROVED')}
                                      className="rounded-lg py-2 text-xs font-semibold bg-emerald-600/25 hover:bg-emerald-600/40 text-emerald-200 border border-emerald-500/20">
                                      Approve
                                    </button>
                                    <button onClick={() => reviewEvidence(e.id, 'REJECTED')}
                                      className="rounded-lg py-2 text-xs font-semibold bg-red-600/25 hover:bg-red-600/40 text-red-200 border border-red-500/20">
                                      Reject
                                    </button>
                                  </div>
                                </div>
                              ) : e.reviewStatus === 'AUTO_APPROVED' ? (
                                <div className="mt-3 text-center py-2 rounded-lg bg-emerald-500/10 border border-emerald-500/20">
                                  <p className="text-[11px] text-emerald-300">⚡ Fine sent automatically — no review needed</p>
                                </div>
                              ) : e.reviewStatus === 'APPROVED' ? (
                                <div className="mt-3 text-center py-2 rounded-lg bg-emerald-500/10 border border-emerald-500/20">
                                  <p className="text-[11px] text-emerald-300">✓ Approved by admin — fine sent to citizen</p>
                                </div>
                              ) : e.reviewStatus === 'REJECTED' ? (
                                <div className="mt-3 text-center py-2 rounded-lg bg-red-500/10 border border-red-500/20">
                                  <p className="text-[11px] text-red-300">✗ Rejected — no fine issued</p>
                                </div>
                              ) : null}
                            </div>
                          </div>
                        ))}
                      </div>
                  }
                </div>
              </div>
            </>
          ) : (
            <div className="text-center py-20 text-slate-500">Loading camera operations...</div>
          )}
        </motion.div>
      )}

      {tab === 'stations' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}
          className="glass rounded-2xl border border-white/10 p-5">
          <h3 className="font-semibold text-white mb-4">Police Stations ({stations.length})</h3>
          {stations.length === 0
            ? <p className="text-slate-500 text-sm text-center py-8">No stations loaded yet.</p>
            : <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
                {stations.map(s => (
                  <motion.div
                    key={s.id}
                    whileHover={{ scale: 1.02 }}
                    whileTap={{ scale: 0.98 }}
                    onClick={() => navigate(`/admin/stations/${s.stationId}`)}
                    className="cursor-pointer p-5 rounded-2xl bg-white/3 border border-white/8 hover:border-indigo-500/50 hover:bg-indigo-500/5 transition-all group"
                  >
                    <div className="flex items-start justify-between mb-3">
                      <div className="w-9 h-9 rounded-xl bg-indigo-500/20 border border-indigo-500/30 grid place-items-center text-base">
                        🏛️
                      </div>
                      <span className="text-xs px-2 py-1 rounded-full border bg-indigo-500/20 text-indigo-300 border-indigo-500/30 font-mono">
                        {s.stationId}
                      </span>
                    </div>
                    <p className="font-semibold text-white text-sm leading-snug mb-1 group-hover:text-indigo-200 transition-colors">
                      {s.stationName}
                    </p>
                    <p className="text-slate-400 text-xs">{[s.city, s.state].filter(Boolean).join(', ')}</p>
                    {s.contact && <p className="text-slate-500 text-xs mt-1">{s.contact}</p>}
                    <div className="mt-4 flex items-center justify-between">
                      {s.jurisdiction
                        ? <span className="text-[11px] px-2 py-0.5 rounded-full border bg-emerald-500/10 text-emerald-400 border-emerald-500/20">{s.jurisdiction}</span>
                        : <span />
                      }
                      <span className="text-xs text-slate-500 group-hover:text-indigo-400 transition-colors flex items-center gap-1">
                        View officers
                        <svg className="w-3 h-3 group-hover:translate-x-1 transition-transform" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
                        </svg>
                      </span>
                    </div>
                  </motion.div>
                ))}
              </div>
          }
        </motion.div>
      )}

      {tab === 'users' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="space-y-4">
          <div className="glass rounded-2xl border border-white/10 p-5">
            {/* Header row */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 mb-5">
              <div>
                <h3 className="font-semibold text-white">Registered Citizens</h3>
                <p className="text-slate-400 text-xs mt-0.5">{users.length} total users</p>
              </div>
              {/* Search */}
              <div className="relative">
                <svg className="absolute left-3 top-1/2 -translate-y-1/2 w-3.5 h-3.5 text-slate-400" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
                </svg>
                <input
                  type="text"
                  placeholder="Search by name, email, phone…"
                  value={userSearch}
                  onChange={e => setUserSearch(e.target.value)}
                  className="pl-8 pr-4 py-2 rounded-xl bg-white/5 border border-white/10 text-white text-xs placeholder:text-slate-500 focus:outline-none focus:border-purple-500/50 w-64"
                />
              </div>
            </div>

            {users.length === 0 ? (
              <p className="text-slate-500 text-sm text-center py-12">No registered users yet.</p>
            ) : (
              <>
                {/* Desktop table */}
                <div className="hidden md:block overflow-x-auto">
                  <table className="w-full text-sm">
                    <thead>
                      <tr className="border-b border-white/10">
                        {['#', 'Name', 'Email', 'Phone', 'Aadhaar', 'Status'].map(h => (
                          <th key={h} className="text-left px-3 py-2.5 text-xs font-medium text-slate-400">{h}</th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {users
                        .filter(u => {
                          const q = userSearch.toLowerCase()
                          return !q || u.name?.toLowerCase().includes(q) || u.email?.toLowerCase().includes(q) || u.phone?.includes(q)
                        })
                        .map((u, i) => (
                          <tr key={u.id} className="border-b border-white/5 hover:bg-white/3 transition-colors">
                            <td className="px-3 py-3 text-slate-500 text-xs">{i + 1}</td>
                            <td className="px-3 py-3">
                              <div className="flex items-center gap-2.5">
                                <div className="w-8 h-8 rounded-full bg-gradient-to-br from-purple-500/30 to-indigo-500/30 border border-purple-500/20 flex items-center justify-center text-xs font-bold text-purple-300 shrink-0">
                                  {u.name?.charAt(0).toUpperCase()}
                                </div>
                                <span className="text-white text-sm font-medium">{u.name}</span>
                              </div>
                            </td>
                            <td className="px-3 py-3 text-slate-300 text-xs">{u.email}</td>
                            <td className="px-3 py-3 text-slate-300 text-xs font-mono">{u.phone}</td>
                            <td className="px-3 py-3 text-slate-400 text-xs font-mono">{u.aadhaar ?? '—'}</td>
                            <td className="px-3 py-3">
                              {u.isVerified
                                ? <span className="text-xs px-2 py-0.5 rounded-full border bg-emerald-500/15 text-emerald-300 border-emerald-500/20">Verified</span>
                                : <span className="text-xs px-2 py-0.5 rounded-full border bg-yellow-500/15 text-yellow-300 border-yellow-500/20">Unverified</span>
                              }
                            </td>
                          </tr>
                        ))
                      }
                    </tbody>
                  </table>
                  {users.filter(u => {
                    const q = userSearch.toLowerCase()
                    return !q || u.name?.toLowerCase().includes(q) || u.email?.toLowerCase().includes(q) || u.phone?.includes(q)
                  }).length === 0 && (
                    <p className="text-center text-slate-500 text-sm py-10">No users match your search.</p>
                  )}
                </div>

                {/* Mobile cards */}
                <div className="md:hidden space-y-3">
                  {users
                    .filter(u => {
                      const q = userSearch.toLowerCase()
                      return !q || u.name?.toLowerCase().includes(q) || u.email?.toLowerCase().includes(q) || u.phone?.includes(q)
                    })
                    .map(u => (
                      <div key={u.id} className="rounded-xl bg-white/4 border border-white/8 p-4 flex items-start gap-3">
                        <div className="w-10 h-10 rounded-full bg-gradient-to-br from-purple-500/30 to-indigo-500/30 border border-purple-500/20 flex items-center justify-center text-sm font-bold text-purple-300 shrink-0">
                          {u.name?.charAt(0).toUpperCase()}
                        </div>
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center justify-between gap-2">
                            <p className="text-white text-sm font-medium truncate">{u.name}</p>
                            {u.isVerified
                              ? <span className="text-[10px] px-2 py-0.5 rounded-full border bg-emerald-500/15 text-emerald-300 border-emerald-500/20 shrink-0">Verified</span>
                              : <span className="text-[10px] px-2 py-0.5 rounded-full border bg-yellow-500/15 text-yellow-300 border-yellow-500/20 shrink-0">Unverified</span>
                            }
                          </div>
                          <p className="text-slate-400 text-xs mt-0.5 truncate">{u.email}</p>
                          <div className="flex items-center gap-3 mt-1.5">
                            <span className="text-slate-500 text-xs font-mono">{u.phone}</span>
                            {u.aadhaar && <span className="text-slate-600 text-xs font-mono">{u.aadhaar}</span>}
                          </div>
                        </div>
                      </div>
                    ))
                  }
                </div>
              </>
            )}
          </div>
        </motion.div>
      )}

      {tab === 'logs' && (
        <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}
          className="glass rounded-2xl border border-white/10 p-5">
          <h3 className="font-semibold text-white mb-4">Audit Logs - Last 100</h3>
          <div className="overflow-x-auto">
            <table className="w-full text-sm min-w-[600px]">
              <thead>
                <tr className="border-b border-white/10">
                  {['Action', 'Actor', 'Role', 'Entity', 'Time'].map(h => (
                    <th key={h} className="text-left px-3 py-2.5 text-xs font-medium text-slate-400">{h}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {logs.map(l => (
                  <tr key={l.id} className="border-b border-white/5 hover:bg-white/3 transition-colors">
                    <td className="px-3 py-2.5">
                      <span className="bg-indigo-500/20 text-indigo-300 px-2 py-0.5 rounded text-xs border border-indigo-500/30">{l.action}</span>
                    </td>
                    <td className="px-3 py-2.5 text-slate-300 text-xs">{l.actorId}</td>
                    <td className="px-3 py-2.5">
                      <span className={`px-2 py-0.5 rounded text-xs border ${roleBadge(l.actorRole)}`}>{l.actorRole}</span>
                    </td>
                    <td className="px-3 py-2.5 text-slate-400 text-xs">{l.targetEntity}:{l.targetId}</td>
                    <td className="px-3 py-2.5 text-slate-500 text-xs">{l.timestamp ? new Date(l.timestamp).toLocaleString('en-IN') : ''}</td>
                  </tr>
                ))}
                {logs.length === 0 && (
                  <tr><td colSpan={5} className="text-center text-slate-500 text-sm py-10">No audit logs yet.</td></tr>
                )}
              </tbody>
            </table>
          </div>
        </motion.div>
      )}
    </DashboardLayout>
  )
}
