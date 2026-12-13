import { Link, useLocation } from 'react-router-dom'
import { BookOpen, Calendar, CheckSquare, Ellipsis, Search, Settings } from 'lucide-react'
import { cn } from '@/lib/utils'

const ITEMS = [
  { to: '/dashboard', icon: BookOpen, label: 'Notes', paths: ['/dashboard', '/notes'] },
  { to: '/tasks', icon: CheckSquare, label: 'Tasks', paths: ['/tasks'] },
  { to: '/calendar', icon: Calendar, label: 'Calendar', paths: ['/calendar'] },
  { to: '/search', icon: Search, label: 'Search', paths: ['/search'] },
  { to: '/settings', icon: Settings, label: 'Settings', paths: ['/settings'] },
  { to: '/more', icon: Ellipsis, label: 'More', paths: ['/more', '/notebooks', '/tags', '/clip', '/sync'] },
]

export function Rail() {
  const { pathname } = useLocation()
  return (
    <nav aria-label="Main" className="fixed bottom-0 left-0 top-0 z-30 hidden w-[76px] flex-col items-center gap-2 overflow-y-auto bg-surface-1 py-4 lg:flex">
      <img src="/favicon.svg" alt="Jotter" className="mb-2 h-10 w-10 rounded-[10px]" />
      {ITEMS.map(({ to, icon: Icon, label, paths }) => {
        const active = paths.some((path) => pathname === path || pathname.startsWith(`${path}/`))
        return (
          <Link
            key={to}
            to={to}
            aria-current={active ? 'page' : undefined}
            className={cn(
              'flex h-14 w-16 flex-shrink-0 flex-col items-center justify-center gap-1 rounded-[10px] text-[11px]',
              active ? 'bg-surface-3 text-foreground' : 'text-muted-foreground hover:bg-surface-2 hover:text-foreground',
            )}
          >
            <Icon className={cn('h-5 w-5', active && 'text-primary')} />
            {label}
          </Link>
        )
      })}
    </nav>
  )
}
