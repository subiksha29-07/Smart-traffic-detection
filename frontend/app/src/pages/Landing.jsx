import { useNavigate } from 'react-router-dom'
import { motion } from 'framer-motion'
import OrbBackground from '../components/OrbBackground'

const roles = [
  {
    id: 'citizen', title: 'Citizen Portal', path: '/login/citizen',
    icon: <svg className="w-8 h-8" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z" /></svg>,
    subtitle: 'Manage vehicles, pay fines, report missing vehicles.',
    gradient: 'from-blue-500/20 via-indigo-500/20 to-purple-500/20',
    border: 'border-blue-500/30 hover:border-blue-400/60',
    iconBg: 'bg-blue-500/20', iconColor: 'text-blue-400',
    badge: 'bg-blue-500/20 text-blue-300 border-blue-500/30', badgeText: 'Public Access',
    features: ['View violations', 'Pay fines online', 'Report missing vehicle', 'Track vehicles'],
    glow: 'hover:shadow-blue-500/20',
  },
  {
    id: 'police', title: 'Police Portal', path: '/login/police',
    icon: <svg className="w-8 h-8" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z" /></svg>,
    subtitle: 'Record violations, manage FIRs, update case status.',
    gradient: 'from-violet-500/20 via-purple-500/20 to-fuchsia-500/20',
    border: 'border-violet-500/30 hover:border-violet-400/60',
    iconBg: 'bg-violet-500/20', iconColor: 'text-violet-400',
    badge: 'bg-violet-500/20 text-violet-300 border-violet-500/30', badgeText: 'Restricted',
    features: ['Record violations', 'Manage FIRs', 'Missing vehicles', 'Update cases'],
    glow: 'hover:shadow-violet-500/20',
  },
  {
    id: 'admin', title: 'Admin Portal', path: '/login/admin',
    icon: <svg className="w-8 h-8" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M10.325 4.317c.426-1.756 2.924-1.756 3.35 0a1.724 1.724 0 002.573 1.066c1.543-.94 3.31.826 2.37 2.37a1.724 1.724 0 001.065 2.572c1.756.426 1.756 2.924 0 3.35a1.724 1.724 0 00-1.066 2.573c.94 1.543-.826 3.31-2.37 2.37a1.724 1.724 0 00-2.572 1.065c-.426 1.756-2.924 1.756-3.35 0a1.724 1.724 0 00-2.573-1.066c-1.543.94-3.31-.826-2.37-2.37a1.724 1.724 0 00-1.065-2.572c-1.756-.426-1.756-2.924 0-3.35a1.724 1.724 0 001.066-2.573c-.94-1.543.826-3.31 2.37-2.37.996.608 2.296.07 2.572-1.065z" /><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" /></svg>,
    subtitle: 'Full system access, analytics dashboard, audit logs.',
    gradient: 'from-emerald-500/20 via-teal-500/20 to-cyan-500/20',
    border: 'border-emerald-500/30 hover:border-emerald-400/60',
    iconBg: 'bg-emerald-500/20', iconColor: 'text-emerald-400',
    badge: 'bg-emerald-500/20 text-emerald-300 border-emerald-500/30', badgeText: 'Super Admin',
    features: ['Analytics dashboard', 'Manage stations', 'Audit logs', 'Full control'],
    glow: 'hover:shadow-emerald-500/20',
  },
]

const stats = [
  { v: '50K+', l: 'Violations Tracked' }, { v: '200+', l: 'Police Stations' },
  { v: '99.9%', l: 'System Uptime' },     { v: '24/7', l: 'Active Monitoring' },
]

const container = { hidden: {}, visible: { transition: { staggerChildren: 0.15 } } }
const item = { hidden: { opacity: 0, y: 40 }, visible: { opacity: 1, y: 0, transition: { duration: 0.6, ease: [0.4,0,0.2,1] } } }

export default function Landing() {
  const navigate = useNavigate()
  return (
    <div className="min-h-screen relative">
      <OrbBackground />

      {/* Navbar */}
      <motion.nav initial={{ opacity: 0, y: -20 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.5 }}
        className="relative z-10 flex items-center justify-between px-6 md:px-12 py-5">
        <div className="flex items-center gap-3">
          <div className="w-9 h-9 rounded-xl bg-gradient-to-br from-indigo-500 to-purple-600 flex items-center justify-center shadow-lg shadow-purple-900/50">
            <svg className="w-5 h-5 text-white" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13 10V3L4 14h7v7l9-11h-7z" />
            </svg>
          </div>
          <span className="text-lg font-bold text-white tracking-tight">TrafficIQ</span>
        </div>
        <motion.button whileHover={{ scale: 1.04 }} whileTap={{ scale: 0.97 }}
          onClick={() => navigate('/register')}
          className="px-5 py-2 text-sm font-semibold rounded-xl bg-gradient-to-r from-indigo-600 to-purple-600 hover:from-indigo-500 hover:to-purple-500 text-white shadow-lg shadow-purple-900/30 transition-all">
          Get Started
        </motion.button>
      </motion.nav>

      {/* Hero */}
      <section className="relative z-10 max-w-6xl mx-auto px-6 pt-16 pb-20 text-center">
        <motion.div initial={{ opacity: 0, scale: 0.9 }} animate={{ opacity: 1, scale: 1 }} transition={{ duration: 0.6 }}>
          <motion.div initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.1 }}
            className="inline-flex items-center gap-2 px-4 py-1.5 rounded-full bg-indigo-500/10 border border-indigo-500/30 text-indigo-300 text-xs font-medium mb-8 tracking-wide">
            <span className="w-1.5 h-1.5 rounded-full bg-indigo-400 animate-pulse" />
            AI-Powered Traffic Violation Management
          </motion.div>

          <motion.h1 initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.2, duration: 0.7 }}
            className="text-5xl md:text-7xl font-black leading-tight tracking-tight mb-6">
            <span className="text-white">Smart </span><span className="gradient-text">Traffic</span><br />
            <span className="text-white">Control </span><span className="gradient-text">System</span>
          </motion.h1>

          <motion.p initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.3 }}
            className="text-lg md:text-xl text-slate-400 max-w-2xl mx-auto mb-10 leading-relaxed">
            A unified platform for citizens, police, and administrators to manage traffic violations
            with AI-assisted detection and real-time analytics.
          </motion.p>

          <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.4 }}
            className="flex flex-col sm:flex-row items-center justify-center gap-4">
            <motion.button whileHover={{ scale: 1.04, y: -2 }} whileTap={{ scale: 0.97 }}
              onClick={() => navigate('/register')}
              className="px-8 py-4 rounded-2xl text-sm font-bold bg-gradient-to-r from-indigo-600 via-purple-600 to-purple-700 hover:from-indigo-500 hover:via-purple-500 hover:to-purple-600 text-white shadow-xl shadow-purple-900/40 transition-all w-full sm:w-auto">
              Register as Citizen →
            </motion.button>
            <motion.button whileHover={{ scale: 1.04, y: -2 }} whileTap={{ scale: 0.97 }}
              onClick={() => navigate('/login/police')}
              className="px-8 py-4 rounded-2xl text-sm font-bold glass border border-white/10 text-slate-300 hover:text-white hover:border-white/20 transition-all w-full sm:w-auto">
              Police Login
            </motion.button>
          </motion.div>
        </motion.div>
      </section>

      {/* Stats */}
      <section className="relative z-10 max-w-5xl mx-auto px-6 pb-20">
        <motion.div variants={container} initial="hidden" whileInView="visible" viewport={{ once: true, margin: '-80px' }}
          className="grid grid-cols-2 md:grid-cols-4 gap-4">
          {stats.map(s => (
            <motion.div key={s.l} variants={item}
              className="glass rounded-2xl p-6 text-center border border-white/5 hover:border-purple-500/20 transition-colors">
              <div className="text-3xl font-black gradient-text mb-1">{s.v}</div>
              <div className="text-xs text-slate-400 font-medium">{s.l}</div>
            </motion.div>
          ))}
        </motion.div>
      </section>

      {/* Portal Cards */}
      <section className="relative z-10 max-w-6xl mx-auto px-6 pb-28">
        <motion.div initial={{ opacity: 0, y: 30 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.6 }}
          className="text-center mb-14">
          <h2 className="text-3xl md:text-4xl font-bold text-white mb-4">Choose Your <span className="gradient-text">Portal</span></h2>
          <p className="text-slate-400 text-base max-w-xl mx-auto">Three dedicated access points — each tailored to your role.</p>
        </motion.div>

        <motion.div variants={container} initial="hidden" whileInView="visible" viewport={{ once: true, margin: '-60px' }}
          className="grid grid-cols-1 md:grid-cols-3 gap-6">
          {roles.map(role => (
            <motion.div key={role.id} variants={item}
              whileHover={{ y: -8, scale: 1.01 }} whileTap={{ scale: 0.98 }}
              transition={{ type: 'spring', stiffness: 280, damping: 20 }}
              onClick={() => navigate(role.path)}
              className={`relative cursor-pointer rounded-2xl p-6 bg-gradient-to-br ${role.gradient} border ${role.border} backdrop-blur-xl shadow-xl ${role.glow} hover:shadow-2xl transition-all duration-300 group overflow-hidden`}>
              <div className="absolute inset-0 opacity-0 group-hover:opacity-100 transition-opacity duration-500">
                <div className="absolute inset-0 bg-gradient-to-br from-white/5 to-transparent" />
              </div>
              <div className="relative z-10">
                <div className="flex items-start justify-between mb-5">
                  <div className={`w-14 h-14 rounded-2xl ${role.iconBg} ${role.iconColor} flex items-center justify-center group-hover:scale-110 transition-transform duration-300`}>{role.icon}</div>
                  <span className={`px-3 py-1 rounded-full text-xs font-semibold border ${role.badge}`}>{role.badgeText}</span>
                </div>
                <h3 className="text-xl font-bold text-white mb-2">{role.title}</h3>
                <p className="text-slate-400 text-sm leading-relaxed mb-5">{role.subtitle}</p>
                <ul className="space-y-2 mb-6">
                  {role.features.map(f => (
                    <li key={f} className="flex items-center gap-2 text-xs text-slate-300">
                      <svg className="w-3.5 h-3.5 text-purple-400 flex-shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M5 13l4 4L19 7" />
                      </svg>
                      {f}
                    </li>
                  ))}
                </ul>
                <div className="flex items-center justify-between pt-4 border-t border-white/10">
                  <span className="text-sm font-semibold text-white">Sign In</span>
                  <div className="flex items-center gap-1 text-slate-300 group-hover:gap-2 transition-all duration-200 text-xs">
                    Access portal
                    <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
                    </svg>
                  </div>
                </div>
              </div>
            </motion.div>
          ))}
        </motion.div>
      </section>

      {/* Footer */}
      <footer className="relative z-10 border-t border-white/5 px-6 py-8">
        <div className="max-w-6xl mx-auto flex flex-col md:flex-row items-center justify-between gap-4">
          <div className="flex items-center gap-2 text-slate-400 text-sm">TrafficIQ © 2026</div>
          <div className="flex items-center gap-4 text-xs text-slate-500">
            <span>MySQL + MongoDB</span><span>·</span><span>Spring Boot + React</span><span>·</span><span>AI-Powered</span>
          </div>
        </div>
      </footer>
    </div>
  )
}
