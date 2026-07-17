import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { motion } from 'framer-motion'
import toast from 'react-hot-toast'
import AuthLayout from '../../components/AuthLayout'
import InputField from '../../components/InputField'
import Button from '../../components/Button'
import { authApi } from '../../api'
import { RiMailLine, RiLockPasswordLine, RiShieldCheckLine } from 'react-icons/ri'

export default function LoginAdmin() {
  const navigate = useNavigate()
  const [form, setForm]     = useState({ email: '', password: '' })
  const [errors, setErrors] = useState({})
  const [loading, setLoading] = useState(false)

  const change = e => { setForm(p => ({ ...p, [e.target.name]: e.target.value })); setErrors(p => ({ ...p, [e.target.name]: '' })) }

  const submit = async e => {
    e.preventDefault()
    const errs = {}
    if (!form.email)    errs.email    = 'Email is required'
    if (!form.password) errs.password = 'Password is required'
    if (Object.keys(errs).length) { setErrors(errs); return }
    setLoading(true)
    try {
      const { data } = await authApi.post('/admin/login', form)
      if (data.success && data.data.role === 'ADMIN') {
        localStorage.setItem('stc_token', data.data.token)
        localStorage.setItem('stc_admin', JSON.stringify(data.data))
        toast.success(`Welcome, ${data.data.name}!`)
        navigate('/admin/dashboard')
      } else { toast.error(data.message || 'Not authorized as admin') }
    } catch (err) { toast.error(err.response?.data?.message || 'Admin login failed') }
    finally { setLoading(false) }
  }

  return (
    <AuthLayout title="Admin Login" subtitle="Authorized personnel only" badge="Super Admin" badgeColor="emerald">
      <motion.div initial={{ opacity: 0, y: -10 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.2 }}
        className="flex items-start gap-3 p-3.5 rounded-xl bg-emerald-500/8 border border-emerald-500/20 mb-6">
        <RiShieldCheckLine className="text-emerald-400 text-lg flex-shrink-0 mt-0.5" />
        <p className="text-xs text-slate-300 leading-relaxed">Restricted admin area. All access attempts are logged.</p>
      </motion.div>

      <form onSubmit={submit} className="space-y-5">
        <InputField label="Admin Email" type="email" name="email" value={form.email} onChange={change}
          placeholder="admin@traffic.com" icon={RiMailLine} error={errors.email} required />
        <InputField label="Password" type="password" name="password" value={form.password} onChange={change}
          placeholder="Admin password" icon={RiLockPasswordLine} error={errors.password} required />
        <Button type="submit" loading={loading}
          className="w-full py-4 text-base bg-gradient-to-r from-emerald-600 via-teal-600 to-cyan-700 hover:from-emerald-500 hover:via-teal-500 hover:to-cyan-600 shadow-emerald-900/30">
          Access Admin Panel
        </Button>
      </form>

      <div className="mt-5 p-3 rounded-xl bg-slate-500/5 border border-white/8">
        <p className="text-xs text-slate-500 text-center mb-1 font-medium">Demo credentials</p>
        <p className="text-xs text-slate-400 text-center font-mono">admin@traffic.com · Admin@123</p>
      </div>
    </AuthLayout>
  )
}
