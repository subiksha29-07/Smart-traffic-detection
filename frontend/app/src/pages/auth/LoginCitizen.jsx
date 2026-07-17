import { useState } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import toast from 'react-hot-toast'
import AuthLayout from '../../components/AuthLayout'
import InputField from '../../components/InputField'
import Button from '../../components/Button'
import { authApi } from '../../api'
import {
  RiMailLine, RiLockPasswordLine,
  RiEyeLine, RiEyeOffLine, RiShieldCheckLine,
} from 'react-icons/ri'

const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const pwdRegex   = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[@$!%*?&#])[A-Za-z\d@$!%*?&#]{6,}$/

const slide = {
  enter:  { opacity: 0, x: 32 },
  center: { opacity: 1, x: 0  },
  exit:   { opacity: 0, x: -32 },
}

// view: 'login' | 'forgot' | 'reset'
export default function LoginCitizen() {
  const navigate = useNavigate()

  const [view, setView]       = useState('login')
  const [loading, setLoading] = useState(false)

  // Login state
  const [loginForm, setLoginForm]   = useState({ email: '', password: '' })
  const [loginErrors, setLoginErrors] = useState({})
  const [showPwd, setShowPwd]       = useState(false)

  // Forgot password state
  const [fpEmail, setFpEmail]     = useState('')
  const [fpEmailErr, setFpEmailErr] = useState('')

  // Reset password state (OTP + new password)
  const [resetOtp, setResetOtp]       = useState('')
  const [resetPwd, setResetPwd]       = useState('')
  const [resetPwdConfirm, setResetPwdConfirm] = useState('')
  const [resetErrors, setResetErrors] = useState({})
  const [showNewPwd, setShowNewPwd]   = useState(false)
  const [showConfirmPwd, setShowConfirmPwd] = useState(false)

  // ── LOGIN ──────────────────────────────────────────────────
  const loginChange = e => {
    const { name, value } = e.target
    setLoginForm(p => ({ ...p, [name]: value }))
    setLoginErrors(p => ({ ...p, [name]: '' }))
  }

  const loginSubmit = async e => {
    e.preventDefault()
    const errs = {}
    if (!loginForm.email.trim())              errs.email    = 'Email is required'
    else if (!emailRegex.test(loginForm.email)) errs.email  = 'Enter a valid email address'
    if (!loginForm.password)                  errs.password = 'Password is required'
    else if (loginForm.password.length < 6)   errs.password = 'Password must be at least 6 characters'
    if (Object.keys(errs).length) { setLoginErrors(errs); return }

    setLoading(true)
    try {
      const { data } = await authApi.post('/citizen/login', {
        email:    loginForm.email.trim().toLowerCase(),
        password: loginForm.password,
      })
      if (data.success) {
        localStorage.setItem('stc_token', data.data.token)
        localStorage.setItem('stc_user',  JSON.stringify(data.data))
        toast.success(`Welcome back, ${data.data.name}!`)
        navigate('/citizen/dashboard')
      } else {
        toast.error(data.message || 'Login failed')
      }
    } catch (err) {
      const msg = err.response?.data?.message || 'Login failed. Please try again.'
      if (msg.toLowerCase().includes('invalid') || err.response?.status === 401) {
        setLoginErrors({ password: 'Invalid email or password' })
      } else if (msg.toLowerCase().includes('not verified')) {
        setLoginErrors({ email: 'Account not verified. Check your email for the OTP.' })
      } else {
        toast.error(msg)
      }
    } finally {
      setLoading(false)
    }
  }

  // ── FORGOT PASSWORD: send OTP ──────────────────────────────
  const forgotSubmit = async e => {
    e.preventDefault()
    if (!fpEmail.trim())            { setFpEmailErr('Email is required'); return }
    if (!emailRegex.test(fpEmail))  { setFpEmailErr('Enter a valid email address'); return }
    setFpEmailErr('')
    setLoading(true)
    try {
      const { data } = await authApi.post('/citizen/forgot-password', { email: fpEmail.trim().toLowerCase() })
      // Always show success (backend uses generic message to prevent enumeration)
      toast.success(data.message || 'OTP sent to your email')
      setView('reset')
    } catch (err) {
      toast.error(err.response?.data?.message || 'Could not send OTP. Try again.')
    } finally {
      setLoading(false)
    }
  }

  // ── RESET PASSWORD: verify OTP + new password ──────────────
  const resetSubmit = async e => {
    e.preventDefault()
    const errs = {}
    if (resetOtp.length !== 6)        errs.otp     = 'Enter the 6-digit OTP'
    if (!resetPwd)                    errs.pwd     = 'New password is required'
    else if (!pwdRegex.test(resetPwd)) errs.pwd    = 'Min 6 chars · 1 uppercase · 1 number · 1 special char'
    if (resetPwd !== resetPwdConfirm) errs.confirm = 'Passwords do not match'
    if (Object.keys(errs).length) { setResetErrors(errs); return }

    setLoading(true)
    try {
      const { data } = await authApi.post('/citizen/reset-password', {
        email: fpEmail.trim().toLowerCase(),
        otp:   resetOtp,
        newPassword: resetPwd,
      })
      if (data.success) {
        toast.success('Password reset! Please sign in.')
        // Reset all state and go back to login
        setResetOtp(''); setResetPwd(''); setResetPwdConfirm('')
        setFpEmail(''); setResetErrors({})
        setView('login')
      } else {
        setResetErrors({ otp: data.message || 'Invalid or expired OTP' })
      }
    } catch (err) {
      const msg = err.response?.data?.message || 'Reset failed. Try again.'
      if (msg.toLowerCase().includes('otp') || msg.toLowerCase().includes('expired')) {
        setResetErrors({ otp: msg })
      } else {
        toast.error(msg)
      }
    } finally {
      setLoading(false)
    }
  }

  // ── OTP digit input helper ─────────────────────────────────
  const setOtpDigit = (index, value) => {
    const digit  = value.replace(/\D/, '')
    const digits = resetOtp.padEnd(6, ' ').split('')
    digits[index] = digit || ' '
    setResetOtp(digits.join('').trimEnd().slice(0, 6))
    setResetErrors(p => ({ ...p, otp: '' }))
    if (digit && index < 5) document.getElementById(`fp-otp-${index + 1}`)?.focus()
  }

  // ── Titles per view ────────────────────────────────────────
  const titles = {
    login:  { title: 'Citizen Login',      subtitle: 'Sign in to manage your vehicles and fines' },
    forgot: { title: 'Forgot Password',    subtitle: 'Enter your email to receive a reset OTP'   },
    reset:  { title: 'Reset Password',     subtitle: `OTP sent to ${fpEmail}`                    },
  }

  return (
    <AuthLayout
      title={titles[view].title}
      subtitle={titles[view].subtitle}
      badge="Citizen Portal"
      badgeColor="indigo"
    >
      <AnimatePresence mode="wait">

        {/* ── LOGIN VIEW ── */}
        {view === 'login' && (
          <motion.form key="login"
            variants={slide} initial="enter" animate="center" exit="exit"
            transition={{ duration: 0.25 }}
            onSubmit={loginSubmit} className="space-y-5" noValidate
          >
            <InputField label="Email Address" type="email" name="email"
              value={loginForm.email} onChange={loginChange}
              placeholder="you@example.com" icon={RiMailLine}
              error={loginErrors.email} required />

            <div className="relative">
              <InputField label="Password" type={showPwd ? 'text' : 'password'} name="password"
                value={loginForm.password} onChange={loginChange}
                placeholder="Enter your password" icon={RiLockPasswordLine}
                error={loginErrors.password} required />
              <button type="button" onClick={() => setShowPwd(v => !v)} tabIndex={-1}
                className="absolute right-3 top-9 text-slate-500 hover:text-slate-300 transition-colors"
                aria-label={showPwd ? 'Hide password' : 'Show password'}>
                {showPwd ? <RiEyeOffLine size={18} /> : <RiEyeLine size={18} />}
              </button>
            </div>

            {/* Forgot password link */}
            <div className="text-right -mt-2">
              <button type="button" onClick={() => { setView('forgot'); setFpEmail(loginForm.email) }}
                className="text-xs text-indigo-400 hover:text-indigo-300 transition-colors">
                Forgot password?
              </button>
            </div>

            <Button type="submit" loading={loading} className="w-full py-4 text-base">
              Sign In
            </Button>

            <p className="text-center text-sm text-slate-400">
              Don't have an account?{' '}
              <Link to="/register" className="text-indigo-400 hover:text-indigo-300 font-semibold transition-colors">
                Create account
              </Link>
            </p>
          </motion.form>
        )}

        {/* ── FORGOT PASSWORD VIEW ── */}
        {view === 'forgot' && (
          <motion.form key="forgot"
            variants={slide} initial="enter" animate="center" exit="exit"
            transition={{ duration: 0.25 }}
            onSubmit={forgotSubmit} className="space-y-5" noValidate
          >
            <div className="p-4 rounded-2xl bg-indigo-500/10 border border-indigo-500/20 text-center">
              <RiShieldCheckLine className="mx-auto text-indigo-400 text-2xl mb-2" />
              <p className="text-xs text-slate-400">
                Enter your registered email. We'll send a 6-digit OTP to reset your password.
              </p>
            </div>

            <div>
              <label className="block text-sm font-medium text-slate-300 mb-1.5">
                Email Address <span className="text-red-400">*</span>
              </label>
              <div className="relative">
                <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
                  <RiMailLine size={16} />
                </span>
                <input
                  type="email" value={fpEmail}
                  onChange={e => { setFpEmail(e.target.value); setFpEmailErr('') }}
                  placeholder="you@example.com"
                  className={`w-full glass-input rounded-xl pl-9 pr-4 py-3 text-sm text-white
                    placeholder-slate-500 outline-none border transition-all
                    ${fpEmailErr ? 'border-red-500/50' : 'focus:border-indigo-500/70'}`}
                />
              </div>
              {fpEmailErr && <p className="text-red-400 text-xs mt-1">{fpEmailErr}</p>}
            </div>

            <Button type="submit" loading={loading} className="w-full py-4 text-base">
              Send Reset OTP
            </Button>

            <button type="button" onClick={() => setView('login')}
              className="w-full text-xs text-slate-500 hover:text-slate-300 transition-colors text-center">
              ← Back to Sign In
            </button>
          </motion.form>
        )}

        {/* ── RESET PASSWORD VIEW ── */}
        {view === 'reset' && (
          <motion.form key="reset"
            variants={slide} initial="enter" animate="center" exit="exit"
            transition={{ duration: 0.25 }}
            onSubmit={resetSubmit} className="space-y-5" noValidate
          >
            {/* OTP info */}
            <div className="p-4 rounded-2xl bg-indigo-500/10 border border-indigo-500/20 text-center">
              <RiShieldCheckLine className="mx-auto text-indigo-400 text-xl mb-1" />
              <p className="text-xs text-slate-300">
                OTP sent to <span className="text-indigo-300 font-semibold">{fpEmail}</span>
              </p>
              <p className="text-xs text-slate-500 mt-0.5">Valid for 5 minutes · single use</p>
            </div>

            {/* OTP boxes */}
            <div>
              <label className="block text-sm font-medium text-slate-300 mb-3 text-center">
                Enter 6-Digit OTP
              </label>
              <div className="flex gap-2 justify-center">
                {[0,1,2,3,4,5].map(i => (
                  <input key={i} id={`fp-otp-${i}`}
                    type="text" inputMode="numeric" maxLength={1}
                    value={resetOtp[i] || ''}
                    onChange={e => setOtpDigit(i, e.target.value)}
                    onKeyDown={e => {
                      if (e.key === 'Backspace' && !resetOtp[i] && i > 0)
                        document.getElementById(`fp-otp-${i - 1}`)?.focus()
                    }}
                    className={`w-10 h-11 text-center text-lg font-bold glass-input rounded-xl
                      text-white border focus:outline-none transition-all
                      ${resetErrors.otp ? 'border-red-500/50' : 'focus:border-indigo-500/70'}`}
                  />
                ))}
              </div>
              {resetErrors.otp && <p className="text-red-400 text-xs mt-2 text-center">{resetErrors.otp}</p>}
            </div>

            {/* New password */}
            <div className="relative">
              <label className="block text-sm font-medium text-slate-300 mb-1.5">
                New Password <span className="text-red-400">*</span>
              </label>
              <div className="relative">
                <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
                  <RiLockPasswordLine size={16} />
                </span>
                <input
                  type={showNewPwd ? 'text' : 'password'}
                  value={resetPwd}
                  onChange={e => { setResetPwd(e.target.value); setResetErrors(p => ({ ...p, pwd: '' })) }}
                  placeholder="Min 6 chars · upper · number · special"
                  className={`w-full glass-input rounded-xl pl-9 pr-10 py-3 text-sm text-white
                    placeholder-slate-500 outline-none border transition-all
                    ${resetErrors.pwd ? 'border-red-500/50' : 'focus:border-indigo-500/70'}`}
                />
                <button type="button" onClick={() => setShowNewPwd(v => !v)} tabIndex={-1}
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-500 hover:text-slate-300 transition-colors">
                  {showNewPwd ? <RiEyeOffLine size={16} /> : <RiEyeLine size={16} />}
                </button>
              </div>
              {resetErrors.pwd && <p className="text-red-400 text-xs mt-1">{resetErrors.pwd}</p>}
            </div>

            {/* Confirm password */}
            <div className="relative">
              <label className="block text-sm font-medium text-slate-300 mb-1.5">
                Confirm Password <span className="text-red-400">*</span>
              </label>
              <div className="relative">
                <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
                  <RiLockPasswordLine size={16} />
                </span>
                <input
                  type={showConfirmPwd ? 'text' : 'password'}
                  value={resetPwdConfirm}
                  onChange={e => { setResetPwdConfirm(e.target.value); setResetErrors(p => ({ ...p, confirm: '' })) }}
                  placeholder="Re-enter your new password"
                  className={`w-full glass-input rounded-xl pl-9 pr-10 py-3 text-sm text-white
                    placeholder-slate-500 outline-none border transition-all
                    ${resetErrors.confirm ? 'border-red-500/50' : 'focus:border-indigo-500/70'}`}
                />
                <button type="button" onClick={() => setShowConfirmPwd(v => !v)} tabIndex={-1}
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-500 hover:text-slate-300 transition-colors">
                  {showConfirmPwd ? <RiEyeOffLine size={16} /> : <RiEyeLine size={16} />}
                </button>
              </div>
              {resetErrors.confirm && <p className="text-red-400 text-xs mt-1">{resetErrors.confirm}</p>}
            </div>

            <Button type="submit" loading={loading} className="w-full py-4 text-base">
              Reset Password
            </Button>

            <div className="flex justify-between text-xs">
              <button type="button" onClick={() => { setView('forgot'); setResetOtp(''); setResetErrors({}) }}
                className="text-indigo-400 hover:text-indigo-300 transition-colors">
                Resend OTP
              </button>
              <button type="button" onClick={() => setView('login')}
                className="text-slate-500 hover:text-slate-300 transition-colors">
                ← Back to Sign In
              </button>
            </div>
          </motion.form>
        )}

      </AnimatePresence>
    </AuthLayout>
  )
}
