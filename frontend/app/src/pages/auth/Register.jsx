import { useState } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import toast from 'react-hot-toast'
import AuthLayout from '../../components/AuthLayout'
import InputField from '../../components/InputField'
import Button from '../../components/Button'
import { authApi } from '../../api'
import {
  RiUserLine, RiMailLine, RiPhoneLine,
  RiLockPasswordLine, RiFingerprint2Line,
  RiEyeLine, RiEyeOffLine, RiShieldCheckLine,
} from 'react-icons/ri'

// ── Validation rules ──────────────────────────────────────
const rules = {
  name:     v => v?.trim().length >= 2                 ? null : 'Name must be at least 2 characters',
  email:    v => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v) ? null : 'Enter a valid email address',
  phone:    v => /^[0-9]{10}$/.test(v)                 ? null : 'Phone must be exactly 10 digits',
  aadhaar:  v => !v || /^[0-9]{12}$/.test(v)           ? null : 'Aadhaar must be exactly 12 digits',
  password: v => /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[@$!%*?&#])[A-Za-z\d@$!%*?&#]{6,}$/.test(v)
    ? null : 'Min 6 chars · 1 uppercase · 1 number · 1 special char',
}

// ── Password strength bar ─────────────────────────────────
function PasswordStrength({ password }) {
  if (!password) return null
  const checks = [
    password.length >= 6,
    /[A-Z]/.test(password),
    /[a-z]/.test(password),
    /\d/.test(password),
    /[@$!%*?&#]/.test(password),
  ]
  const score = checks.filter(Boolean).length
  const bar   = ['', 'bg-red-500', 'bg-orange-500', 'bg-yellow-500', 'bg-blue-500', 'bg-emerald-500']
  const text  = ['', 'text-red-400', 'text-orange-400', 'text-yellow-400', 'text-blue-400', 'text-emerald-400']
  const label = ['', 'Very Weak', 'Weak', 'Fair', 'Good', 'Strong']
  return (
    <motion.div initial={{ opacity: 0, y: -4 }} animate={{ opacity: 1, y: 0 }} className="mt-2">
      <div className="flex gap-1 mb-1">
        {[1,2,3,4,5].map(i => (
          <div key={i} className={`h-1 flex-1 rounded-full transition-all ${i <= score ? bar[score] : 'bg-white/10'}`} />
        ))}
      </div>
      <p className={`text-xs ${text[score]}`}>{label[score]}</p>
    </motion.div>
  )
}

const slideVariants = {
  enter: { opacity: 0, x: 36 },
  center: { opacity: 1, x: 0 },
  exit: { opacity: 0, x: -36 },
}

// ── Main component ────────────────────────────────────────
export default function Register() {
  const navigate = useNavigate()

  // Step 1 = registration form, Step 2 = OTP verification
  const [step, setStep]         = useState(1)
  const [form, setForm]         = useState({ name: '', email: '', phone: '', aadhaar: '', password: '' })
  const [errors, setErrors]     = useState({})
  const [loading, setLoading]   = useState(false)
  const [showPwd, setShowPwd]   = useState(false)

  // OTP step state
  const [otp, setOtp]           = useState('')
  const [otpErr, setOtpErr]     = useState('')
  const [verifying, setVerifying] = useState(false)
  const [resending, setResending] = useState(false)

  const requiredFields = ['name', 'email', 'phone', 'password']
  const progress = Math.round(
    (requiredFields.filter(k => !rules[k]?.(form[k] || '')).length / requiredFields.length) * 100
  )

  const change = e => {
    const { name, value } = e.target
    setForm(p => ({ ...p, [name]: value }))
    const err = rules[name]?.(value)
    setErrors(p => ({ ...p, [name]: err || '' }))
  }

  // ── Step 1: Submit registration form ─────────────────────
  const register = async e => {
    e.preventDefault()
    const errs = {}
    Object.entries(rules).forEach(([k, rule]) => {
      const err = rule(form[k] || '')
      if (err) errs[k] = err
    })
    setErrors(errs)
    if (Object.keys(errs).length) return

    setLoading(true)
    try {
      const { data } = await authApi.post('/register', form)
      if (data.success) {
        toast.success('OTP sent to your email!')
        setStep(2)
      } else {
        const msg = data.message || 'Registration failed'
        if (msg.toLowerCase().includes('email')) setErrors(p => ({ ...p, email: msg }))
        else toast.error(msg)
      }
    } catch (err) {
      const msg = err.response?.data?.message || 'Registration failed'
      if (msg.toLowerCase().includes('email')) setErrors(p => ({ ...p, email: msg }))
      else toast.error(msg)
    } finally {
      setLoading(false)
    }
  }

  // ── Step 2: Verify OTP ───────────────────────────────────
  const verifyOtp = async e => {
    e.preventDefault()
    if (otp.length !== 6) { setOtpErr('Enter the 6-digit OTP'); return }
    setVerifying(true)
    try {
      const { data } = await authApi.post('/verify-otp', { email: form.email, otp })
      if (data.success) {
        toast.success('Account verified! Please sign in.')
        navigate('/login/citizen')
      } else {
        setOtpErr(data.message || 'Invalid or expired OTP')
      }
    } catch (err) {
      setOtpErr(err.response?.data?.message || 'Verification failed')
    } finally {
      setVerifying(false)
    }
  }

  // ── Resend OTP ───────────────────────────────────────────
  const resendOtp = async () => {
    setResending(true)
    try {
      const { data } = await authApi.post('/register', form)
      if (data.success) {
        toast.success('New OTP sent!')
        setOtp('')
        setOtpErr('')
      } else {
        // Already registered — re-send via register endpoint returns the message
        toast.success('New OTP sent to your email.')
      }
    } catch {
      toast.error('Could not resend OTP. Try again.')
    } finally {
      setResending(false)
    }
  }

  // ── OTP box input helper ─────────────────────────────────
  const setOtpDigit = (index, value) => {
    const digit = value.replace(/\D/, '')
    const digits = otp.padEnd(6, ' ').split('')
    digits[index] = digit || ' '
    const next = digits.join('').trimEnd()
    setOtp(next.slice(0, 6))
    setOtpErr('')
    if (digit && index < 5) document.getElementById(`reg-otp-${index + 1}`)?.focus()
  }

  return (
    <AuthLayout
      title={step === 1 ? 'Create Account' : 'Verify Email'}
      subtitle={step === 1 ? 'Join the Smart Traffic platform' : `OTP sent to ${form.email}`}
      badge="Citizen Registration"
      badgeColor="indigo"
    >
      {/* Step indicator */}
      <div className="flex items-center gap-2 mb-7">
        {[1, 2].map(s => (
          <div key={s} className="flex items-center gap-2 flex-1">
            <div className={`w-8 h-8 rounded-full flex items-center justify-center text-xs font-bold transition-all
              ${step > s
                ? 'bg-emerald-500 text-white'
                : step === s
                  ? 'bg-gradient-to-br from-indigo-500 to-purple-600 text-white shadow-lg shadow-indigo-900/40'
                  : 'bg-white/10 text-slate-500'}`}
            >
              {step > s
                ? <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M5 13l4 4L19 7" />
                  </svg>
                : s}
            </div>
            <span className={`text-xs hidden sm:block ${step >= s ? 'text-slate-300' : 'text-slate-600'}`}>
              {s === 1 ? 'Details' : 'Verify Email'}
            </span>
            {s < 2 && <div className={`flex-1 h-px transition-colors ${step > s ? 'bg-indigo-500' : 'bg-white/10'}`} />}
          </div>
        ))}
      </div>

      <AnimatePresence mode="wait">

        {/* ── Step 1: Registration form ── */}
        {step === 1 && (
          <motion.div
            key="form"
            variants={slideVariants} initial="enter" animate="center" exit="exit"
            transition={{ duration: 0.28 }}
          >
            {/* Progress bar */}
            <div className="mb-5">
              <div className="flex justify-between text-xs text-slate-500 mb-1.5">
                <span>Profile completion</span>
                <span className={progress === 100 ? 'text-emerald-400' : ''}>{progress}%</span>
              </div>
              <div className="h-1.5 bg-white/10 rounded-full overflow-hidden">
                <motion.div
                  animate={{ width: `${progress}%` }}
                  transition={{ duration: 0.4 }}
                  className={`h-full rounded-full ${progress === 100
                    ? 'bg-gradient-to-r from-emerald-500 to-teal-500'
                    : 'bg-gradient-to-r from-indigo-500 to-purple-500'}`}
                />
              </div>
            </div>

            <form onSubmit={register} className="space-y-4" noValidate>
              <InputField label="Full Name" name="name" value={form.name} onChange={change}
                placeholder="Rahul Sharma" icon={RiUserLine} error={errors.name} required />

              <InputField label="Email Address" type="email" name="email" value={form.email}
                onChange={change} placeholder="you@example.com" icon={RiMailLine}
                error={errors.email} required />

              <InputField label="Phone (10 digits)" name="phone" value={form.phone}
                onChange={e => change({ target: { name: 'phone', value: e.target.value.replace(/\D/,'').slice(0,10) } })}
                placeholder="9876543210" icon={RiPhoneLine} error={errors.phone} required />

              <InputField label="Aadhaar (12 digits, optional)" name="aadhaar" value={form.aadhaar}
                onChange={e => change({ target: { name: 'aadhaar', value: e.target.value.replace(/\D/,'').slice(0,12) } })}
                placeholder="123456789012" icon={RiFingerprint2Line} error={errors.aadhaar} />

              <div className="relative">
                <InputField label="Password" type={showPwd ? 'text' : 'password'} name="password"
                  value={form.password} onChange={change} placeholder="Create a strong password"
                  icon={RiLockPasswordLine} error={errors.password} required />
                <button type="button" onClick={() => setShowPwd(v => !v)} tabIndex={-1}
                  className="absolute right-3 top-9 text-slate-500 hover:text-slate-300 transition-colors"
                  aria-label={showPwd ? 'Hide password' : 'Show password'}>
                  {showPwd ? <RiEyeOffLine size={18} /> : <RiEyeLine size={18} />}
                </button>
                <PasswordStrength password={form.password} />
              </div>

              <Button type="submit" loading={loading} className="w-full py-4 text-base mt-2">
                Create Account →
              </Button>

              <p className="text-center text-sm text-slate-400">
                Already have an account?{' '}
                <Link to="/login/citizen" className="text-indigo-400 hover:text-indigo-300 font-semibold transition-colors">
                  Sign in
                </Link>
              </p>
            </form>
          </motion.div>
        )}

        {/* ── Step 2: OTP verification ── */}
        {step === 2 && (
          <motion.div
            key="otp"
            variants={slideVariants} initial="enter" animate="center" exit="exit"
            transition={{ duration: 0.28 }}
          >
            {/* Info banner */}
            <div className="p-4 rounded-2xl bg-indigo-500/10 border border-indigo-500/20 text-center mb-6">
              <RiShieldCheckLine className="mx-auto text-indigo-400 text-2xl mb-2" />
              <p className="text-sm text-white font-medium">Check your inbox</p>
              <p className="text-xs text-slate-400 mt-1">
                We sent a 6-digit code to{' '}
                <span className="text-indigo-300 font-semibold">{form.email}</span>
              </p>
              <p className="text-xs text-slate-500 mt-1">Valid for 5 minutes · single use</p>
            </div>

            <form onSubmit={verifyOtp} className="space-y-5">
              <div>
                <label className="block text-sm font-medium text-slate-300 mb-3 text-center">
                  Enter 6-Digit OTP
                </label>
                <div className="flex gap-2 justify-center">
                  {[0,1,2,3,4,5].map(i => (
                    <input
                      key={i}
                      id={`reg-otp-${i}`}
                      type="text"
                      inputMode="numeric"
                      maxLength={1}
                      value={otp[i] || ''}
                      onChange={e => setOtpDigit(i, e.target.value)}
                      onKeyDown={e => {
                        if (e.key === 'Backspace' && !otp[i] && i > 0)
                          document.getElementById(`reg-otp-${i - 1}`)?.focus()
                      }}
                      className={`w-10 h-11 text-center text-lg font-bold glass-input rounded-xl
                        text-white border focus:outline-none transition-all
                        ${otpErr ? 'border-red-500/50' : 'focus:border-indigo-500/70'}`}
                    />
                  ))}
                </div>
                {otpErr && <p className="text-red-400 text-xs mt-2 text-center">{otpErr}</p>}
              </div>

              <Button type="submit" loading={verifying} className="w-full py-4 text-base">
                Verify & Activate Account
              </Button>

              <div className="flex flex-col items-center gap-2">
                <button type="button" onClick={resendOtp} disabled={resending}
                  className="text-xs text-indigo-400 hover:text-indigo-300 disabled:opacity-50 transition-colors">
                  {resending ? 'Sending...' : 'Resend OTP'}
                </button>
                <button type="button"
                  onClick={() => { setStep(1); setOtp(''); setOtpErr('') }}
                  className="text-xs text-slate-500 hover:text-slate-300 transition-colors">
                  ← Edit details
                </button>
              </div>
            </form>
          </motion.div>
        )}

      </AnimatePresence>
    </AuthLayout>
  )
}
