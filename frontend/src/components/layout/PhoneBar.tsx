import { Link, useLocation } from 'react-router-dom'
import { ArrowLeft, Search, Settings } from 'lucide-react'
import { cn } from '@/lib/utils'

const ICON_LINK = 'flex h-11 w-11 flex-shrink-0 items-center justify-center rounded-[10px] text-foreground hover:bg-surface-2'

/** Top navigation below the desktop width. The note editor has its own back button. */
export function PhoneBar() {
  const { pathname } = useLocation()
  if (pathname.startsWith('/notes/')) return null

  if (pathname !== '/dashboard' && pathname !== '/tasks') {
    return (
      <nav aria-label="Main" className="px-2 pt-2 lg:hidden">
        <Link to="/dashboard" className="inline-flex h-11 items-center gap-2 rounded-[10px] px-2 text-sm text-muted-foreground">
          <ArrowLeft className="h-4 w-4" /> Notes
        </Link>
      </nav>
    )
  }

  return (
    <nav aria-label="Main" className="flex items-center gap-1 px-3 pt-3 lg:hidden">
      <div className="flex flex-1 rounded-2xl bg-surface-1 p-1">
        {[['/dashboard', 'Notes'], ['/tasks', 'Tasks']].map(([to, label]) => (
          <Link
            key={to}
            to={to}
            aria-current={pathname === to ? 'page' : undefined}
            className={cn(
              'flex h-11 flex-1 items-center justify-center rounded-[10px] text-sm font-semibold',
              pathname === to ? 'bg-surface-3 text-foreground' : 'text-muted-foreground',
            )}
          >
            {label}
          </Link>
        ))}
      </div>
      <Link to="/search" className={ICON_LINK} aria-label="Search">
        <Search className="h-5 w-5" />
      </Link>
      <Link to="/more" className={ICON_LINK} aria-label="More and settings">
        <Settings className="h-5 w-5" />
      </Link>
    </nav>
  )
}
