import { useState } from 'react'
import { motion } from 'framer-motion'

export default function InputField({ label, type = 'text', name, value, onChange, placeholder, icon: Icon, error, required, ...props }) {
  const [focused, setFocused] = useState(false)
  const [showPass, setShowPass] = useState(false)
  const isPassword = type === 'password'
  const inputType = isPassword ? (showPass ? 'text' : 'password') : type

  return (
    <div className="w-full">
      {label && (
        <label className="block text-sm font-medium text-slate-300 mb-1.5 ml-1">
          {label} {required && <span className="text-purple-400">*</span>}
        </label>
      )}
      <motion.div
        animate={{ borderColor: focused ? 'rgba(139,92,246,0.8)' : 'rgba(255,255,255,0.1)' }}
        className="relative flex items-center rounded-xl glass-input overflow-hidden"
        style={{ boxShadow: focused ? '0 0 0 3px rgba(139,92,246,0.15)' : 'none' }}
      >
        {Icon && <div className="pl-4 pr-2 text-slate-400"><Icon size={18} /></div>}
        <input
          type={inputType} name={name} value={value} onChange={onChange}
          placeholder={placeholder}
          onFocus={() => setFocused(true)} onBlur={() => setFocused(false)}
          className="flex-1 bg-transparent py-3.5 pr-4 text-white placeholder-slate-500 text-sm outline-none w-full"
          style={{ paddingLeft: Icon ? '0' : '1rem' }}
          {...props}
        />
        {isPassword && (
          <button type="button" onClick={() => setShowPass(!showPass)}
            className="pr-4 text-slate-400 hover:text-slate-200 transition-colors" tabIndex={-1}>
            {showPass
              ? <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13.875 18.825A10.05 10.05 0 0112 19c-4.478 0-8.268-2.943-9.543-7a9.97 9.97 0 011.563-3.029m5.858.908a3 3 0 114.243 4.243M9.878 9.878l4.242 4.242M9.88 9.88l-3.29-3.29m7.532 7.532l3.29 3.29M3 3l3.59 3.59m0 0A9.953 9.953 0 0112 5c4.478 0 8.268 2.943 9.543 7a10.025 10.025 0 01-4.132 5.411m0 0L21 21" /></svg>
              : <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" /><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z" /></svg>
            }
          </button>
        )}
      </motion.div>
      {error && <motion.p initial={{ opacity: 0, y: -4 }} animate={{ opacity: 1, y: 0 }} className="text-red-400 text-xs mt-1.5 ml-1">{error}</motion.p>}
    </div>
  )
}
