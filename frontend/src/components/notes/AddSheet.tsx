import { useRef } from 'react'
import * as Dialog from '@radix-ui/react-dialog'
import { Camera, CheckSquare, History, Mic, Paperclip, Share2 } from 'lucide-react'

export type AddAction = 'photo' | 'file' | 'audio' | 'task' | 'share' | 'history'

const TILES: Array<{ action: AddAction; label: string; icon: React.ElementType }> = [
  { action: 'photo', label: 'Photo', icon: Camera },
  { action: 'file', label: 'File', icon: Paperclip },
  { action: 'audio', label: 'Audio', icon: Mic },
  { action: 'task', label: 'Task', icon: CheckSquare },
  { action: 'share', label: 'Share', icon: Share2 },
]

/** A bottom sheet on phones and a panel under the Add button on wider screens. */
export function AddSheet({ open, onClose, onPick }: { open: boolean; onClose: () => void; onPick: (action: AddAction) => void }) {
  // Opened from state rather than a Dialog.Trigger, so remember where focus was.
  const opener = useRef<HTMLElement | null>(null)

  function pick(action: AddAction) {
    onClose()
    onPick(action)
  }

  return (
    <Dialog.Root open={open} onOpenChange={(value) => !value && onClose()}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-50 bg-black/60 sm:bg-black/30" />
        <Dialog.Content
          aria-describedby={undefined}
          onOpenAutoFocus={() => { opener.current = document.activeElement as HTMLElement | null }}
          onCloseAutoFocus={(event) => {
            event.preventDefault()
            // A picked action may already have moved focus somewhere useful.
            if (document.activeElement === document.body) opener.current?.focus()
          }}
          className="fixed inset-x-0 bottom-0 z-50 rounded-t-3xl bg-surface-1 p-4 shadow-2xl sm:inset-x-auto sm:bottom-auto sm:right-4 sm:top-16 sm:w-80 sm:rounded-2xl sm:ring-1 sm:ring-border"
          style={{ paddingBottom: 'max(1rem, env(safe-area-inset-bottom))' }}
        >
          <div className="mx-auto mb-3 h-1 w-9 rounded-full bg-border sm:hidden" aria-hidden="true" />
          <Dialog.Title className="mb-3 text-lg font-semibold">Add to this note</Dialog.Title>
          <div className="grid grid-cols-3 gap-2">
            {TILES.map(({ action, label, icon: Icon }) => (
              <button
                key={action}
                onClick={() => pick(action)}
                className="flex min-h-20 flex-col items-center justify-center gap-2 rounded-[10px] bg-raised text-sm font-medium ring-1 ring-border hover:bg-surface-3"
              >
                <Icon className="h-5 w-5 text-primary" />
                {label}
              </button>
            ))}
          </div>
          <button
            onClick={() => pick('history')}
            className="mt-2 flex min-h-11 w-full items-center gap-3 rounded-[10px] px-2 text-sm hover:bg-surface-3"
          >
            <History className="h-4 w-4 text-muted-foreground" /> Version history
          </button>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
