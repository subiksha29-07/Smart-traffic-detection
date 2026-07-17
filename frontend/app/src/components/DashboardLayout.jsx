import { useNavigate } from 'react-router-dom'

export default function DashboardLayout({ title, icon, children, tabs, activeTab, onTabChange, userName, accentColor = 'indigo' }) {
  const nav = useNavigate()
  const navColors = {
    indigo:  'bg-gradient-to-r from-indigo-900 to-indigo-800 border-indigo-700/50',
    gray:    'bg-gradient-to-r from-gray-900 to-slate-800 border-gray-700/50',
    purple:  'bg-gradient-to-r from-purple-900 to-violet-800 border-purple-700/50',
  }
  const btnColors = {
    indigo: 'bg-indigo-600 text-white',
    gray:   'bg-gray-600 text-white',
    purple: 'bg-purple-600 text-white',
  }
  const tabActive = {
    indigo: 'bg-indigo-600 text-white',
    gray:   'bg-slate-700 text-white',
    purple: 'bg-purple-700 text-white',
  }

  const logout = () => { localStorage.clear(); nav('/') }

  return (
    <div className="min-h-screen bg-slate-950">
      {/* Navbar */}
      <nav className={`border-b ${navColors[accentColor]} px-6 py-4 flex justify-between items-center sticky top-0 z-50`}>
        <div className="flex items-center gap-3">
          <div className="w-8 h-8 rounded-xl bg-gradient-to-br from-indigo-500 to-purple-600 flex items-center justify-center">
            <svg className="w-4 h-4 text-white" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13 10V3L4 14h7v7l9-11h-7z" />
            </svg>
          </div>
          <span className="text-white font-bold text-sm hidden sm:block">TrafficIQ</span>
        </div>
        <div className="flex items-center gap-3">
          <span className="text-slate-300 text-sm hidden sm:block">{userName}</span>
          <button onClick={logout}
            className={`${btnColors[accentColor]} text-xs px-3 py-1.5 rounded-lg font-medium hover:opacity-90 transition-opacity`}>
            Logout
          </button>
        </div>
      </nav>

      {/* Tab bar */}
      {tabs && (
        <div className="border-b border-white/5 bg-slate-900/60 backdrop-blur-sm px-6 py-3">
          <div className="flex flex-wrap gap-2 max-w-6xl mx-auto">
            {tabs.map(t => (
              <button key={t.id} onClick={() => onTabChange(t.id)}
                className={`px-4 py-2 rounded-lg text-xs font-medium transition-all
                  ${activeTab === t.id ? tabActive[accentColor] : 'text-slate-400 hover:text-white hover:bg-white/5'}`}>
                {t.label}
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Content */}
      <main className="max-w-6xl mx-auto p-6">
        {children}
      </main>
    </div>
  )
}
