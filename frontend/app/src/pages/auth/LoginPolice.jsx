import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import toast from 'react-hot-toast'
import AuthLayout from '../../components/AuthLayout'
import InputField from '../../components/InputField'
import Button from '../../components/Button'
import { authApi } from '../../api'
import { RiUserLine, RiMailLine, RiShieldCheckLine } from 'react-icons/ri'

const sv = { enter: { opacity: 0, x: 40 }, center: { opacity: 1, x: 0 }, exit: { opacity: 0, x: -40 } }

export default function LoginPolice() {
  const navigate = useNavigate()
  const [step, setStep]       = useState(1)
  const [form, setForm] = useState({ email: '', officerId: '', stationId: '', otp: '' })
  const [errors, setErrors]   = useState({})
  const [loading, setLoading] = useState(false)
  const [maskedEmail, setMaskedEmail] = useState('')

  const change = e => {
    setForm(p => ({ ...p, [e.target.name]: e.target.value }))
    setErrors(p => ({ ...p, [e.target.name]: '' }))
  }

  // ── Step 1: email + officerId + stationId → backend sends OTP ──
  const step1 = async e => {
    e.preventDefault && e.preventDefault()
    const errs = {}
    if (!form.email)     errs.email     = 'Email is required'
    if (!form.officerId) errs.officerId = 'Officer ID is required'
    if (!form.stationId) errs.stationId = 'Station ID is required'
    if (Object.keys(errs).length) { setErrors(errs); return }

    setLoading(true)
    try {
      const { data } = await authApi.post('/police/login', {
        email:     form.email.trim(),
        officerId: form.officerId.trim().toUpperCase(),
        stationId: form.stationId.trim().toUpperCase(),
      })
      if (data.success) {
        setMaskedEmail(data.message || '')
        toast.success('OTP sent to your registered email!')
        setStep(2)
      } else {
        toast.error(data.message || 'Invalid credentials')
      }
    } catch (err) {
      toast.error(err.response?.data?.message || 'Login failed')
    } finally { setLoading(false) }
  }

  // ── Step 2: verify OTP → JWT ──────────────────────────────────
  const step2 = async e => {
    e.preventDefault()
    if (!form.otp || form.otp.length !== 6) { setErrors({ otp: 'Enter 6-digit OTP' }); return }

    setLoading(true)
    try {
      const { data } = await authApi.post('/police/verify-otp', {
        email: form.email.trim(),
        otp:   form.otp,
      })
      if (data.success) {
        localStorage.setItem('stc_token',   data.data.token)
        localStorage.setItem('stc_officer', JSON.stringify(data.data))
        toast.success(`Welcome, ${data.data.name}!`)
        navigate('/police/dashboard')
      } else {
        toast.error(data.message || 'Invalid OTP')
      }
    } catch (err) {
      toast.error(err.response?.data?.message || 'OTP verification failed')
    } finally { setLoading(false) }
  }

  return (
    <AuthLayout
      title={step === 1 ? 'Police Login' : 'Verify Your Identity'}
      subtitle={step === 1 ? 'Enter your email, Officer ID and Station ID' : 'Check your email for the OTP'}
      badge="Restricted Access"
      badgeColor="violet"
    >
      {/* Step indicator */}
      <div className="flex items-center gap-3 mb-7">
        {[1, 2].map(s => (
          <div key={s} className="flex items-center gap-2 flex-1">
            <div className={`w-8 h-8 rounded-full flex items-center justify-center text-xs font-bold transition-all
              ${step >= s ? 'bg-gradient-to-br from-violet-500 to-purple-600 text-white shadow-lg shadow-purple-900/40' : 'bg-white/10 text-slate-500'}`}>
              {step > s
                ? <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={3} d="M5 13l4 4L19 7" /></svg>
                : s}
            </div>
            <span className={`text-xs hidden sm:block transition-colors ${step >= s ? 'text-slate-300' : 'text-slate-600'}`}>
              {s === 1 ? 'Credentials' : 'Email OTP'}
            </span>
            {s < 2 && <div className={`flex-1 h-px transition-colors ${step > s ? 'bg-purple-500' : 'bg-white/10'}`} />}
          </div>
        ))}
      </div>

      <AnimatePresence mode="wait">
        {/* ── STEP 1 ─────────────────────────────────────── */}
        {step === 1 ? (
          <motion.form key="s1" variants={sv} initial="enter" animate="center" exit="exit"
            transition={{ duration: 0.3 }} onSubmit={step1} className="space-y-4">

            <InputField
              label="Officer Email"
              name="email"
              type="email"
              value={form.email}
              onChange={change}
              placeholder="e.g. rajesh.kumar@traffic.gov.in"
              icon={RiMailLine}
              error={errors.email}
              required
            />

            <InputField
              label="Officer ID"
              name="officerId"
              value={form.officerId}
              onChange={change}
              placeholder="e.g. OFF001"
              icon={RiUserLine}
              error={errors.officerId}
              required
            />

            <InputField
              label="Station ID"
              name="stationId"
              value={form.stationId}
              onChange={change}
              placeholder="e.g. STN001"
              icon={RiShieldCheckLine}
              error={errors.stationId}
              required
            />

            <Button type="submit" loading={loading}
              className="w-full py-4 bg-gradient-to-r from-violet-600 to-purple-700
                         hover:from-violet-500 hover:to-purple-600 shadow-purple-900/40">
              Send OTP to Email →
            </Button>

            <div className="p-3 rounded-xl bg-violet-500/5 border border-violet-500/15">
              <p className="text-xs text-slate-400 text-center flex items-center justify-center gap-1.5">
                <RiShieldCheckLine className="text-violet-400" />
                OTP will be sent to your registered officer email
              </p>
            </div>
          </motion.form>

        ) : (
          /* ── STEP 2 ─────────────────────────────────────── */
          <motion.form key="s2" variants={sv} initial="enter" animate="center" exit="exit"
            transition={{ duration: 0.3 }} onSubmit={step2} className="space-y-5">

            <div className="p-4 rounded-xl bg-violet-500/10 border border-violet-500/20">
              <div className="flex items-center gap-2 justify-center mb-1">
                <RiMailLine className="text-violet-400 text-base" />
                <p className="text-xs text-slate-300 font-medium">OTP sent to your email</p>
              </div>
              <p className="text-xs text-violet-300 text-center font-mono">
                {maskedEmail.replace('OTP sent to ', '').replace('. Valid for 5 minutes.', '') || form.email}
              </p>
              <p className="text-xs text-slate-500 text-center mt-1">Valid for 5 minutes · Single use</p>
            </div>

            {/* 6-box OTP input */}
            <div>
              <label className="block text-sm font-medium text-slate-300 mb-3 text-center">
                Enter 6-Digit OTP
              </label>
              <div className="flex gap-2 justify-center">
                {[0, 1, 2, 3, 4, 5].map(i => (
                  <input
                    key={i}
                    id={`pol-otp-${i}`}
                    type="text"
                    inputMode="numeric"
                    maxLength={1}
                    value={form.otp[i] || ''}
                    onChange={e => {
                      const v = e.target.value.replace(/\D/, '')
                      const a = form.otp.split('')
                      a[i] = v
                      setForm(p => ({ ...p, otp: a.join('').slice(0, 6) }))
                      setErrors(p => ({ ...p, otp: '' }))
                      if (v && i < 5) document.getElementById(`pol-otp-${i + 1}`)?.focus()
                    }}
                    onKeyDown={e => {
                      if (e.key === 'Backspace' && !form.otp[i] && i > 0)
                        document.getElementById(`pol-otp-${i - 1}`)?.focus()
                    }}
                    className={`w-10 h-12 text-center text-lg font-bold glass-input
                                rounded-xl text-white border focus:outline-none transition-all
                                ${errors.otp ? 'border-red-500/50' : 'focus:border-violet-500/70'}`}
                  />
                ))}
              </div>
              {errors.otp && (
                <p className="text-red-400 text-xs mt-1.5 text-center">{errors.otp}</p>
              )}
            </div>

            <Button type="submit" loading={loading}
              className="w-full py-4 bg-gradient-to-r from-violet-600 to-purple-700
                         hover:from-violet-500 hover:to-purple-600 shadow-purple-900/40">
              Verify & Login
            </Button>

            <div className="flex flex-col items-center gap-2">
              <button type="button"
                onClick={() => { setForm(p => ({ ...p, otp: '' })); step1({ preventDefault: () => {} }) }}
                className="text-xs text-violet-400 hover:text-violet-300 transition-colors">
                Resend OTP
              </button>
              <button type="button"
                onClick={() => { setStep(1); setErrors({}); setForm(p => ({ ...p, otp: '' })) }}
                className="text-xs text-slate-500 hover:text-slate-300 transition-colors">
                ← Back
              </button>
            </div>
          </motion.form>
        )}
      </AnimatePresence>
    </AuthLayout>
  )
}
