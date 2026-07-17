import { Routes, Route, Navigate, useLocation } from 'react-router-dom'
import { AnimatePresence } from 'framer-motion'

// Landing
import Landing from './pages/Landing'

// Auth pages
import LoginCitizen from './pages/auth/LoginCitizen'
import LoginPolice  from './pages/auth/LoginPolice'
import LoginAdmin   from './pages/auth/LoginAdmin'
import Register     from './pages/auth/Register'

// Dashboards
import CitizenDashboard from './pages/citizen/Dashboard'
import VehicleDetails   from './pages/citizen/VehicleDetails'
import PoliceDashboard  from './pages/police/Dashboard'
import AdminDashboard   from './pages/admin/Dashboard'
import StationDetails   from './pages/admin/StationDetails'

// Protected route helper
function Protected({ storageKey, redirectTo, children }) {
  return localStorage.getItem(storageKey) ? children : <Navigate to={redirectTo} replace />
}

export default function App() {
  const location = useLocation()

  return (
    <AnimatePresence mode="wait" initial={false}>
      <Routes location={location} key={location.pathname}>
        {/* ── Public ── */}
        <Route path="/"               element={<Landing />} />
        <Route path="/login/citizen"  element={<LoginCitizen />} />
        <Route path="/login/police"   element={<LoginPolice />} />
        <Route path="/login/admin"    element={<LoginAdmin />} />
        <Route path="/register"       element={<Register />} />

        {/* ── Protected Dashboards ── */}
        <Route path="/citizen/dashboard" element={
          <Protected storageKey="stc_token" redirectTo="/login/citizen">
            <CitizenDashboard />
          </Protected>
        } />
        <Route path="/citizen/vehicles/:vehicleNumber" element={
          <Protected storageKey="stc_token" redirectTo="/login/citizen">
            <VehicleDetails />
          </Protected>
        } />
        <Route path="/police/dashboard" element={
          <Protected storageKey="stc_token" redirectTo="/login/police">
            <PoliceDashboard />
          </Protected>
        } />
        <Route path="/admin/dashboard" element={
          <Protected storageKey="stc_token" redirectTo="/login/admin">
            <AdminDashboard />
          </Protected>
        } />
        <Route path="/admin/stations/:stationId" element={
          <Protected storageKey="stc_token" redirectTo="/login/admin">
            <StationDetails />
          </Protected>
        } />

        {/* ── Catch-all ── */}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </AnimatePresence>
  )
}
