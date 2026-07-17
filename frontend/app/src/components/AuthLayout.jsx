import { useNavigate } from 'react-router-dom'
import { motion } from 'framer-motion'
import OrbBackground from './OrbBackground'

export default function AuthLayout({ children, title, subtitle, badge, badgeColor = 'indigo' }) {
  const navigate = useNavigate()
  const badgeCls = {
    indigo:  'bg-indigo-500/10 border-indigo-500/30 text-indigo-300',
    violet:  'bg-violet-500/10 border-violet-500/30 text-violet-300',
    emerald: 'bg-emerald-500/10 border-emerald-500/30 text-emerald-300',
  }
  const dotCls = { indigo: 'bg-indigo-400', violet: 'bg-violet-400', emerald: 'bg-emerald-400' }

  return (
    <div className="min-h-screen relative flex flex-col">
      <OrbBackground />
      <motion.button
        initial={{ opacity: 0, x: -20 }} animate={{ opacity: 1, x: 0 }} transition={{ delay: 0.2 }}
        onClick={() => navigate('/')}
        className="absolute top-6 left-6 z-20 flex items-center gap-2 text-slate-400 hover:text-white text-sm transition-colors group"
      >
        <svg className="w-4 h-4 group-hover:-translate-x-1 transition-transform" fill="none" stroke="currentColor" viewBox="0 0 24 24">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 19l-7-7 7-7" />
        </svg>
        Back
      </motion.button>

      <div className="relative z-10 flex-1 flex items-center justify-center px-4 py-16">
        <motion.div
          initial={{ opacity: 0, y: 40, scale: 0.95 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          transition={{ duration: 0.5, ease: [0.4, 0, 0.2, 1] }}
          className="w-full max-w-md"
        >
          <div className="text-center mb-8">
            <motion.div initial={{ scale: 0 }} animate={{ scale: 1 }} transition={{ delay: 0.1, type: 'spring', stiffness: 300 }}
              className="inline-flex items-center justify-center w-14 h-14 rounded-2xl bg-gradient-to-br from-indigo-500 to-purple-600 shadow-xl shadow-purple-900/50 mb-4">
              <svg className="w-7 h-7 text-white" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13 10V3L4 14h7v7l9-11h-7z" />
              </svg>
            </motion.div>
            {badge && (
              <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} transition={{ delay: 0.2 }}
                className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full border text-xs font-medium mb-3 ${badgeCls[badgeColor]}`}>
                <span className={`w-1.5 h-1.5 rounded-full animate-pulse ${dotCls[badgeColor]}`} />
                {badge}
              </motion.div>
            )}
            <motion.h1 initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.25 }}
              className="text-2xl font-bold text-white">{title}</motion.h1>
            <motion.p initial={{ opacity: 0 }} animate={{ opacity: 1 }} transition={{ delay: 0.3 }}
              className="text-slate-400 text-sm mt-1.5">{subtitle}</motion.p>
          </div>

          <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} transition={{ delay: 0.35 }}
            className="glass rounded-2xl p-8 border border-white/10 shadow-2xl shadow-black/40">
            {children}
          </motion.div>
        </motion.div>
      </div>
    </div>
  )
}
