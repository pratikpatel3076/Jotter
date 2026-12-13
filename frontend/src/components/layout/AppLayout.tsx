import { Outlet } from 'react-router-dom'
import { Rail } from './Rail'
import { PhoneBar } from './PhoneBar'
import { OfflineBanner } from './OfflineBanner'
import { Toaster } from '@/components/ui/toast'
import { AutoSync } from '@/components/sync/AutoSync'
import { AppChromeEnhancements } from './AppChromeEnhancements'

export function AppLayout() {
  return (
    <div className="relative flex min-h-screen flex-col bg-background">
      <AutoSync />
      <AppChromeEnhancements />
      <Rail />
      <OfflineBanner />
      <main className="flex-1 pt-safe lg:pl-[76px]">
        <PhoneBar />
        <Outlet />
      </main>
      <Toaster
        position={typeof window !== 'undefined' && window.matchMedia('(max-width: 640px)').matches ? 'bottom-center' : 'top-center'}
        mobileOffset={{ bottom: 88, left: 16, right: 16 }}
        toastOptions={{
          style: {
            background: 'var(--color-surface-1)',
            border: '1px solid var(--color-border)',
            color: 'var(--color-foreground)',
          },
        }}
      />
    </div>
  )
}
