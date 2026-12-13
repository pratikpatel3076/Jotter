import { Link } from 'react-router-dom'
import {
  Archive, BookOpen, Calendar, ChevronRight, Globe, Keyboard, RefreshCw, Settings, Star, Tags, Trash2,
} from 'lucide-react'
import { cn } from '@/lib/utils'

const LINKS = [
  { to: '/calendar', icon: Calendar, label: 'Calendar' },
  { to: '/dashboard?view=favorites', icon: Star, label: 'Favorites' },
  { to: '/dashboard?view=archived', icon: Archive, label: 'Archive' },
  { to: '/dashboard?view=trash', icon: Trash2, label: 'Trash' },
  { to: '/tags', icon: Tags, label: 'Tags' },
  { to: '/notebooks', icon: BookOpen, label: 'Notebooks' },
  { to: '/clip', icon: Globe, label: 'Web clipper' },
  { to: '/sync', icon: RefreshCw, label: 'Sync Center' },
  { to: '/settings', icon: Settings, label: 'Settings' },
]

const ROW = 'flex min-h-14 w-full items-center gap-4 px-4 text-left hover:bg-surface-3'

export default function MorePage() {
  return (
    <div className="mx-auto max-w-screen-sm px-3 py-3 lg:py-8">
      <h1 className="mb-3 px-1 text-lg font-semibold">More</h1>
      <ul className="divide-y divide-border overflow-hidden rounded-2xl bg-surface-1">
        {LINKS.map(({ to, icon: Icon, label }) => (
          // Calendar and Settings already sit in the desktop rail.
          <li key={to} className={cn((to === '/calendar' || to === '/settings') && 'lg:hidden')}>
            <Link to={to} className={ROW}>
              <Icon className="h-5 w-5 text-primary" />
              <span className="flex-1">{label}</span>
              <ChevronRight className="h-4 w-4 text-muted-foreground" />
            </Link>
          </li>
        ))}
        <li className="hidden lg:block">
          <button className={ROW} onClick={() => window.dispatchEvent(new Event('jotter:shortcuts'))}>
            <Keyboard className="h-5 w-5 text-primary" />
            <span className="flex-1">Keyboard shortcuts</span>
          </button>
        </li>
      </ul>
    </div>
  )
}
