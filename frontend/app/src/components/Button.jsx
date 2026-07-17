import { motion } from 'framer-motion'

export default function Button({ children, onClick, type = 'button', variant = 'primary', className = '', loading = false, disabled = false, ...props }) {
  const base = {
    primary:   'bg-gradient-to-r from-indigo-600 via-purple-600 to-purple-700 hover:from-indigo-500 hover:via-purple-500 hover:to-purple-600 text-white shadow-lg shadow-purple-900/40',
    secondary: 'glass border border-white/10 text-white hover:bg-white/10',
    ghost:     'text-slate-300 hover:text-white hover:bg-white/5',
    danger:    'bg-gradient-to-r from-red-600 to-rose-600 text-white hover:from-red-500',
  }
  return (
    <motion.button
      type={type} onClick={onClick} disabled={disabled || loading}
      whileHover={{ scale: disabled || loading ? 1 : 1.02, y: -1 }}
      whileTap={{ scale: disabled || loading ? 1 : 0.98 }}
      transition={{ type: 'spring', stiffness: 400, damping: 17 }}
      className={`relative flex items-center justify-center gap-2 px-6 py-3.5 rounded-xl font-semibold text-sm transition-all duration-200 disabled:opacity-50 disabled:cursor-not-allowed ${base[variant]} ${className}`}
      {...props}
    >
      {loading && <svg className="animate-spin h-4 w-4" fill="none" viewBox="0 0 24 24"><circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" /><path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" /></svg>}
      {children}
    </motion.button>
  )
}
