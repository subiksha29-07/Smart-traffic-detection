import { useState, useEffect } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { motion } from 'framer-motion'
import { adminApi } from '../../api'
import OrbBackground from '../../components/OrbBackground'

export default function StationDetails() {
  const { stationId } = useParams()
  const navigate      = useNavigate()

  const [station,  setStation]  = useState(null)
  const [officers, setOfficers] = useState([])
  const [loading,  setLoading]  = useState(true)
  const [error,    setError]    = useState('')

  useEffect(() => {
    if (!localStorage.getItem('stc_token')) { navigate('/login/admin'); return }
    fetchData()
  }, [stationId])

  const fetchData = async () => {
    setLoading(true)
    setError('')
    try {
      // Run both fetches — station metadata failure is non-fatal
      const officersRes = await adminApi.get(`/officers/${encodeURIComponent(stationId)}`)
      setOfficers(officersRes.data.data ?? [])

      // Station header is best-effort
      try {
        const stationsRes = await adminApi.get('/stations')
        const found = (stationsRes.data.data ?? []).find(s => s.stationId === stationId)
        setStation(found ?? { stationId, stationName: stationId, city: '', state: '', contact: '', jurisdiction: '' })
      } catch {
        setStation({ stationId, stationName: stationId, city: '', state: '', contact: '', jurisdiction: '' })
      }
    } catch (err) {
      const status = err?.response?.status
      const msg    = err?.response?.data?.message || err?.response?.statusText || err?.message || 'Unknown error'
      setError(`Error ${status ?? ''}: ${msg} — URL: /api/admin/officers/${stationId}`)
    } finally {
      setLoading(false)
    }
  }

  const rankColor = rank => {
    const r = (rank || '').toLowerCase()
    if (r.includes('inspector') && r.includes('sub')) return 'bg-blue-500/20 text-blue-300 border-blue-500/30'
    if (r.includes('inspector'))  return 'bg-violet-500/20 text-violet-300 border-violet-500/30'
    if (r.includes('superintendent')) return 'bg-amber-500/20 text-amber-300 border-amber-500/30'
    if (r.includes('constable'))  return 'bg-slate-500/20 text-slate-300 border-slate-500/30'
    return 'bg-indigo-500/20 text-indigo-300 border-indigo-500/30'
  }

  return (
    <div className="min-h-screen bg-slate-950 text-white relative overflow-x-hidden">
      <OrbBackground />

      <div className="relative z-10 max-w-5xl mx-auto px-4 py-8">

        {/* ── Back button ── */}
        <motion.button
          initial={{ opacity: 0, x: -16 }}
          animate={{ opacity: 1, x: 0 }}
          onClick={() => navigate('/admin/dashboard', { state: { tab: 'stations' } })}
          className="flex items-center gap-2 text-slate-400 hover:text-white text-sm mb-8 group transition-colors"
        >
          <svg className="w-4 h-4 group-hover:-translate-x-1 transition-transform" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 19l-7-7 7-7" />
          </svg>
          Back to Stations
        </motion.button>

        {/* ── Station header ── */}
        {station && (
          <motion.div
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            className="glass rounded-3xl border border-white/10 p-6 mb-6"
          >
            <div className="flex items-start justify-between gap-4 flex-wrap">
              <div>
                <div className="flex items-center gap-3 mb-2">
                  <div className="w-10 h-10 rounded-2xl bg-indigo-500/20 border border-indigo-500/30 grid place-items-center text-xl">
                    🏛️
                  </div>
                  <span className="text-xs px-2.5 py-1 rounded-full border bg-indigo-500/20 text-indigo-300 border-indigo-500/30 font-mono">
                    {station.stationId}
                  </span>
                </div>
                <h1 className="text-2xl font-bold text-white">{station.stationName}</h1>
                {(station.city || station.state) && (
                  <p className="text-slate-400 text-sm mt-1">
                    {[station.city, station.state].filter(Boolean).join(', ')}
                  </p>
                )}
              </div>

              <div className="flex flex-col items-end gap-2">
                {station.contact && (
                  <div className="flex items-center gap-2 text-slate-300 text-sm">
                    <svg className="w-4 h-4 text-slate-500" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M3 5a2 2 0 012-2h3.28a1 1 0 01.948.684l1.498 4.493a1 1 0 01-.502 1.21l-2.257 1.13a11.042 11.042 0 005.516 5.516l1.13-2.257a1 1 0 011.21-.502l4.493 1.498a1 1 0 01.684.949V19a2 2 0 01-2 2h-1C9.716 21 3 14.284 3 6V5z" />
                    </svg>
                    {station.contact}
                  </div>
                )}
                {station.jurisdiction && (
                  <span className="text-xs px-2.5 py-1 rounded-full border bg-emerald-500/15 text-emerald-300 border-emerald-500/25">
                    {station.jurisdiction}
                  </span>
                )}
              </div>
            </div>
          </motion.div>
        )}

        {/* ── Officers section ── */}
        <motion.div
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.08 }}
        >
          <div className="flex items-center justify-between mb-4">
            <h2 className="text-lg font-semibold text-white">
              Officers
              {!loading && (
                <span className="ml-2 text-sm font-normal text-slate-400">({officers.length})</span>
              )}
            </h2>
            {!loading && (
              <button onClick={fetchData} className="text-xs text-slate-500 hover:text-slate-300 transition-colors flex items-center gap-1">
                <svg className="w-3.5 h-3.5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" />
                </svg>
                Refresh
              </button>
            )}
          </div>

          {/* Loading */}
          {loading && (
            <div className="flex items-center justify-center py-20">
              <div className="text-center">
                <div className="w-10 h-10 border-2 border-indigo-500/30 border-t-indigo-500 rounded-full animate-spin mx-auto mb-3" />
                <p className="text-slate-400 text-sm">Loading officers...</p>
              </div>
            </div>
          )}

          {/* Error */}
          {!loading && error && (
            <div className="glass rounded-2xl border border-red-500/20 p-6 text-center">
              <p className="text-red-400 text-sm mb-3">{error}</p>
              <button onClick={fetchData} className="text-xs px-4 py-2 rounded-xl bg-red-500/20 hover:bg-red-500/30 text-red-300 border border-red-500/30 transition-colors">
                Try Again
              </button>
            </div>
          )}

          {/* Empty */}
          {!loading && !error && officers.length === 0 && (
            <div className="glass rounded-2xl border border-white/10 p-10 text-center">
              <div className="text-4xl mb-3">👮</div>
              <p className="text-slate-400 text-sm">No officers assigned to this station.</p>
            </div>
          )}

          {/* Officer cards */}
          {!loading && !error && officers.length > 0 && (
            <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
              {officers.map((o, i) => (
                <motion.div
                  key={o.id ?? o.officerId}
                  initial={{ opacity: 0, y: 16 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: i * 0.04 }}
                  className="glass rounded-2xl border border-white/10 hover:border-indigo-500/40 transition-colors p-5"
                >
                  {/* Avatar + status */}
                  <div className="flex items-start justify-between mb-4">
                    <div className="w-11 h-11 rounded-2xl bg-gradient-to-br from-indigo-500/30 to-violet-500/30 border border-indigo-500/20 grid place-items-center text-lg">
                      👮
                    </div>
                    <span className={`text-[11px] px-2 py-1 rounded-full border ${o.isActive ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/25' : 'bg-red-500/15 text-red-300 border-red-500/25'}`}>
                      {o.isActive ? 'Active' : 'Inactive'}
                    </span>
                  </div>

                  {/* Name */}
                  <p className="font-semibold text-white text-sm leading-snug mb-1">{o.name}</p>

                  {/* Rank badge */}
                  {o.rank && (
                    <span className={`inline-block text-[11px] px-2 py-0.5 rounded-full border mb-3 ${rankColor(o.rank)}`}>
                      {o.rank}
                    </span>
                  )}

                  {/* Detail rows */}
                  <div className="space-y-2 mt-2">
                    <div className="flex items-center gap-2 text-xs text-slate-400">
                      <svg className="w-3.5 h-3.5 text-slate-600 flex-shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M10 6H5a2 2 0 00-2 2v9a2 2 0 002 2h14a2 2 0 002-2V8a2 2 0 00-2-2h-5m-4 0V5a2 2 0 114 0v1m-4 0a2 2 0 104 0m-5 8a2 2 0 100-4 2 2 0 000 4zm0 0c1.306 0 2.417.835 2.83 2M9 14a3.001 3.001 0 00-2.83 2M15 11h3m-3 4h2" />
                      </svg>
                      <span className="font-mono">Badge: {o.badge || '—'}</span>
                    </div>

                    <div className="flex items-center gap-2 text-xs text-slate-400">
                      <svg className="w-3.5 h-3.5 text-slate-600 flex-shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M3 5a2 2 0 012-2h3.28a1 1 0 01.948.684l1.498 4.493a1 1 0 01-.502 1.21l-2.257 1.13a11.042 11.042 0 005.516 5.516l1.13-2.257a1 1 0 011.21-.502l4.493 1.498a1 1 0 01.684.949V19a2 2 0 01-2 2h-1C9.716 21 3 14.284 3 6V5z" />
                      </svg>
                      <span>{o.contact || '—'}</span>
                    </div>

                    <div className="flex items-center gap-2 text-xs text-slate-400">
                      <svg className="w-3.5 h-3.5 text-slate-600 flex-shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M3 8l7.89 5.26a2 2 0 002.22 0L21 8M5 19h14a2 2 0 002-2V7a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z" />
                      </svg>
                      <span className="truncate">{o.email || '—'}</span>
                    </div>
                  </div>
                </motion.div>
              ))}
            </div>
          )}
        </motion.div>
      </div>
    </div>
  )
}
