export default function OrbBackground() {
  return (
    <div className="fixed inset-0 overflow-hidden pointer-events-none -z-10">
      <div className="absolute inset-0 bg-[radial-gradient(ellipse_at_top,_#1e1b4b_0%,_#0f0c29_50%,_#020617_100%)]" />
      <div className="absolute -top-40 -left-40 w-96 h-96 rounded-full bg-purple-600/20 blur-[120px] animate-pulse-slow" />
      <div className="absolute -top-20 right-0 w-80 h-80 rounded-full bg-indigo-500/20 blur-[100px] animate-pulse-slow" style={{ animationDelay: '2s' }} />
      <div className="absolute bottom-0 -left-20 w-72 h-72 rounded-full bg-blue-600/15 blur-[100px] animate-pulse-slow" style={{ animationDelay: '4s' }} />
      <div className="absolute -bottom-20 right-10 w-96 h-96 rounded-full bg-violet-600/15 blur-[120px] animate-pulse-slow" style={{ animationDelay: '1s' }} />
      <div className="absolute inset-0 opacity-[0.03]"
        style={{ backgroundImage: `radial-gradient(circle at 1px 1px, rgba(255,255,255,0.6) 1px, transparent 0)`, backgroundSize: '40px 40px' }} />
    </div>
  )
}
