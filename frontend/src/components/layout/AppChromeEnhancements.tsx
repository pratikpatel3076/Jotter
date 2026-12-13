import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Archive, BookOpen, Calendar, CheckSquare, Cloud, Command, FileText, Keyboard,
  RefreshCw, Search, Settings, Sparkles, Star, Trash2,
} from 'lucide-react'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { useNotes } from '@/hooks/useNotes'

const PRIMARY_ACTIONS = [
  { label: 'New rich note', icon: FileText, to: '/notes/new?type=rich', hint: 'N' },
  { label: 'New checklist', icon: CheckSquare, to: '/notes/new?type=checklist', hint: 'C' },
  { label: 'Meeting note', icon: Calendar, to: '/notes/new?type=meeting', hint: 'M' },
  { label: 'Web clip', icon: Sparkles, to: '/clip', hint: 'W' },
]

const NAV_ITEMS = [
  { to: '/dashboard', icon: FileText, label: 'Notes' },
  { to: '/search', icon: Search, label: 'Search' },
  { to: '/notebooks', icon: BookOpen, label: 'Notebooks' },
  { to: '/tasks', icon: CheckSquare, label: 'Tasks' },
  { to: '/calendar', icon: Calendar, label: 'Calendar' },
  { to: '/sync', icon: Cloud, label: 'Sync Center' },
  { to: '/dashboard?view=favorites', icon: Star, label: 'Favorites' },
  { to: '/dashboard?view=archived', icon: Archive, label: 'Archive' },
  { to: '/dashboard?view=trash', icon: Trash2, label: 'Trash' },
  { to: '/settings', icon: Settings, label: 'Settings' },
]

export function AppChromeEnhancements() {
  const navigate = useNavigate()
  const [commandOpen, setCommandOpen] = useState(false)
  const [shortcutsOpen, setShortcutsOpen] = useState(false)
  const { syncNow } = useNotes()

  useEffect(() => {
    function handleKeyDown(event: KeyboardEvent) {
      const key = event.key.toLowerCase()
      if ((event.ctrlKey || event.metaKey) && key === 'k') {
        event.preventDefault()
        setCommandOpen(true)
      }
      if (event.key === '?') {
        const target = event.target as HTMLElement | null
        if (target && (target.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName))) return
        setShortcutsOpen(true)
      }
      if ((event.ctrlKey || event.metaKey) && key === 'n') {
        event.preventDefault()
        navigate('/notes/new?type=rich')
      }
      if ((event.ctrlKey || event.metaKey) && key === 's') {
        event.preventDefault()
        syncNow()
      }
    }
    const showShortcuts = () => setShortcutsOpen(true)
    window.addEventListener('keydown', handleKeyDown)
    window.addEventListener('jotter:shortcuts', showShortcuts)
    return () => {
      window.removeEventListener('keydown', handleKeyDown)
      window.removeEventListener('jotter:shortcuts', showShortcuts)
    }
  }, [navigate, syncNow])

  function go(path: string) {
    setCommandOpen(false)
    navigate(path)
  }

  return (
    <>
      <Dialog open={commandOpen} onOpenChange={setCommandOpen}>
        <DialogContent className="max-w-xl p-0">
          <DialogHeader className="border-b border-border/60 px-4 py-3">
            <DialogTitle className="flex items-center gap-2"><Command className="h-4 w-4" /> Command Palette</DialogTitle>
          </DialogHeader>
          <div className="p-3">
            <div className="grid gap-2 sm:grid-cols-2">
              {PRIMARY_ACTIONS.map(({ label, icon: Icon, to, hint }) => (
                <button key={label} onClick={() => go(to)} className="flex items-center gap-3 rounded-xl border border-border/60 bg-surface-2 p-3 text-left hover:bg-surface-3">
                  <Icon className="h-4 w-4 text-primary" />
                  <span className="min-w-0 flex-1 text-sm font-medium">{label}</span>
                  <span className="rounded bg-background px-1.5 py-0.5 text-[10px] text-muted-foreground">{hint}</span>
                </button>
              ))}
            </div>
            <div className="mt-3 space-y-1">
              {NAV_ITEMS.map(({ to, icon: Icon, label }) => (
                <button key={to} onClick={() => go(to)} className="flex w-full items-center gap-3 rounded-lg px-3 py-2 text-left text-sm hover:bg-surface-2">
                  <Icon className="h-4 w-4 text-muted-foreground" />
                  {label}
                </button>
              ))}
              <button onClick={() => { setCommandOpen(false); syncNow() }} className="flex w-full items-center gap-3 rounded-lg px-3 py-2 text-left text-sm hover:bg-surface-2">
                <RefreshCw className="h-4 w-4 text-muted-foreground" />
                Sync now
              </button>
            </div>
          </div>
        </DialogContent>
      </Dialog>

      <Dialog open={shortcutsOpen} onOpenChange={setShortcutsOpen}>
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2"><Keyboard className="h-4 w-4" /> Keyboard Shortcuts</DialogTitle>
          </DialogHeader>
          <div className="grid gap-2 text-sm">
            <Shortcut keys="Ctrl K" label="Open command palette" />
            <Shortcut keys="Ctrl N" label="Create note" />
            <Shortcut keys="Ctrl S" label="Sync now" />
            <Shortcut keys="?" label="Show shortcuts" />
            <Shortcut keys="/" label="Editor slash menu" />
            <Shortcut keys="[[" label="Link another note" />
          </div>
        </DialogContent>
      </Dialog>
    </>
  )
}

function Shortcut({ keys, label }: { keys: string; label: string }) {
  return (
    <div className="flex items-center justify-between rounded-xl bg-surface-2 px-3 py-2">
      <span>{label}</span>
      <kbd className="rounded bg-background px-2 py-1 text-xs text-muted-foreground">{keys}</kbd>
    </div>
  )
}
