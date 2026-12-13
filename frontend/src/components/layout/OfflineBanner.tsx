import { useEffect, useState } from 'react'
import { WifiOff } from 'lucide-react'
import { cn } from '@/lib/utils'
import { useAuthStore } from '@/stores/authStore'
import { useSyncStore } from '@/stores/syncStore'

export function OfflineBanner() {
  const [online, setOnline] = useState(navigator.onLine)
  const { setOffline } = useAuthStore()
  const { pendingCount } = useSyncStore()

  useEffect(() => {
    function onOnline() {
      setOnline(true)
      setOffline(false)
    }
    function onOffline() {
      setOnline(false)
      setOffline(true)
    }
    window.addEventListener('online', onOnline)
    window.addEventListener('offline', onOffline)
    return () => {
      window.removeEventListener('online', onOnline)
      window.removeEventListener('offline', onOffline)
    }
  }, [setOffline])

  if (online) return null

  return (
    <div className={cn(
      'fixed left-0 right-0 top-0 z-50 flex items-center justify-center gap-2',
      'bg-amber-900/90 px-4 py-2 text-xs font-medium text-amber-200 backdrop-blur-md',
    )}>
      <WifiOff className="h-3.5 w-3.5" />
      <span>Offline - {pendingCount > 0 ? `${pendingCount} changes pending sync` : 'all changes saved locally'}</span>
    </div>
  )
}
