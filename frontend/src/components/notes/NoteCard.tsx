import { useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  AlertTriangle, Archive, ArchiveRestore, Bell, BookOpen, CloudOff, FolderInput, Layers,
  MoreVertical, Paperclip, Pin, RotateCcw, Star, Trash2,
} from 'lucide-react'
import { cn } from '@/lib/utils'
import { checklistItems, notebookColor, previewText, shortTime, syncLabel } from '@/lib/compose'
import { useNotes } from '@/hooks/useNotes'
import { useNotesStore } from '@/stores/notesStore'
import type { Note } from '@/types'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'

interface Props {
  note: Note
  view?: 'grid' | 'list'
  draggable?: boolean
  isDragTarget?: boolean
  onDragStart?: () => void
  onDragOver?: (e: React.DragEvent<HTMLDivElement>) => void
  onDrop?: () => void
}

export function NoteCard({ note, view = 'grid', draggable, isDragTarget, onDragStart, onDragOver, onDrop }: Props) {
  const navigate = useNavigate()
  const { notebooks } = useNotesStore()
  const [menuOpen, setMenuOpen] = useState(false)
  const longPressTimer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const touchStart = useRef<{ x: number; y: number } | null>(null)
  const longPressed = useRef(false)

  const trashed = note.is_deleted
  const notebook = notebooks.find((item) => item.id === note.notebook_id)
  const items = view === 'grid' ? checklistItems(note.content) : null
  const preview = items ? '' : previewText(note)
  const title = note.title || 'Untitled'
  const sync = syncLabel(note.sync_status)
  const stuck = note.sync_status === 'conflict' || note.sync_status === 'error'
  const attachments = note.attachments?.length ?? 0

  function clearLongPress() {
    if (longPressTimer.current) clearTimeout(longPressTimer.current)
    longPressTimer.current = null
  }

  function handleTouchStart(event: React.TouchEvent) {
    const touch = event.touches[0]
    touchStart.current = { x: touch.clientX, y: touch.clientY }
    longPressed.current = false
    clearLongPress()
    longPressTimer.current = setTimeout(() => {
      longPressed.current = true
      setMenuOpen(true)
      if (navigator.vibrate) navigator.vibrate(12)
    }, 500)
  }

  function handleTouchMove(event: React.TouchEvent) {
    const start = touchStart.current
    if (!start) return
    const touch = event.touches[0]
    if (Math.abs(touch.clientX - start.x) > 10 || Math.abs(touch.clientY - start.y) > 10) clearLongPress()
  }

  function handleClick() {
    if (longPressed.current) {
      longPressed.current = false
      return
    }
    if (!trashed) navigate(`/notes/${note.id}`)
  }

  const titleNode = trashed ? (
    <span className="min-w-0 break-words">{title}</span>
  ) : (
    <Link
      to={`/notes/${note.id}`}
      draggable={false}
      onClick={(event) => {
        event.stopPropagation()
        if (longPressed.current) event.preventDefault()
      }}
      className="min-w-0 break-words rounded"
    >
      {title}
    </Link>
  )

  const flags = (
    <>
      {note.is_pinned && <Pin className="h-3.5 w-3.5 flex-shrink-0 text-primary" aria-label="Pinned" />}
      {note.is_favorite && <Star className="h-3.5 w-3.5 flex-shrink-0 fill-primary text-primary" aria-label="Favorite" />}
      {note.group_id && <Layers className="h-3.5 w-3.5 flex-shrink-0 text-muted-foreground" aria-label="Grouped" />}
      {note.reminder_at && <Bell className="h-3.5 w-3.5 flex-shrink-0 text-muted-foreground" aria-label="Has a reminder" />}
      {attachments > 0 && (
        <span className="inline-flex flex-shrink-0 items-center gap-0.5 text-xs text-muted-foreground">
          <Paperclip className="h-3.5 w-3.5" aria-label="Attachments" />
          {attachments}
        </span>
      )}
    </>
  )

  const categories = note.category_names.length > 0 && (
    <span className="truncate text-xs text-muted-foreground">{note.category_names.slice(0, 3).join(', ')}</span>
  )

  const syncNode = sync && (stuck ? (
    <Link
      to="/sync"
      onClick={(event) => event.stopPropagation()}
      className="inline-flex flex-shrink-0 items-center gap-1 text-xs font-medium text-destructive underline"
    >
      <AlertTriangle className="h-3.5 w-3.5" /> {sync}
    </Link>
  ) : (
    <span className="inline-flex flex-shrink-0 items-center gap-1 text-xs font-medium text-primary">
      <CloudOff className="h-3.5 w-3.5" /> {sync}
    </span>
  ))

  const shared = {
    draggable: draggable && !trashed,
    onDragStart,
    onDragOver,
    onDrop,
    onClick: handleClick,
    onContextMenu: (event: React.MouseEvent) => {
      event.preventDefault()
      setMenuOpen(true)
    },
    onTouchStart: handleTouchStart,
    onTouchMove: handleTouchMove,
    onTouchEnd: clearLongPress,
    onTouchCancel: clearLongPress,
    style: note.color
      ? { background: `color-mix(in srgb, ${note.color} 12%, var(--color-surface-1))` }
      : undefined,
  }

  const menu = <NoteMenu note={note} open={menuOpen} setOpen={setMenuOpen} />

  if (view === 'list') {
    return (
      <div
        {...shared}
        className={cn(
          'group flex items-center gap-4 rounded-[10px] bg-surface-1 py-3 pl-4 pr-2 transition-colors',
          !trashed && 'cursor-pointer hover:bg-surface-3',
          isDragTarget && 'ring-2 ring-primary',
        )}
      >
        <span
          className="h-2.5 w-2.5 flex-shrink-0 rounded-[3px]"
          style={{ background: notebook ? notebookColor(notebook) : 'var(--color-outline)' }}
          aria-hidden="true"
        />
        <div className="min-w-0 flex-1">
          <h3 className="flex items-center gap-2 text-base font-semibold">
            {titleNode}
            {flags}
          </h3>
          {preview && <p className="truncate text-sm text-muted-foreground">{preview}</p>}
          {(sync || note.category_names.length > 0) && (
            <div className="mt-1 flex items-center gap-3">{syncNode}{categories}</div>
          )}
        </div>
        <div className="flex flex-shrink-0 flex-col items-end text-xs text-muted-foreground">
          <span>{shortTime(note.updated_at)}</span>
          {notebook && <span className="max-w-28 truncate">{notebook.title}</span>}
        </div>
        {menu}
      </div>
    )
  }

  return (
    <div
      {...shared}
      className={cn(
        'group relative mb-2 flex break-inside-avoid flex-col gap-2 rounded-2xl bg-surface-1 p-3.5',
        !trashed && 'cursor-pointer',
        isDragTarget && 'ring-2 ring-primary',
      )}
    >
      <div className="flex items-start gap-1">
        <h3 className="min-w-0 flex-1 text-base font-semibold leading-snug">{titleNode}</h3>
        {menu}
      </div>
      {preview && <p className="line-clamp-5 break-words text-sm leading-snug text-muted-foreground">{preview}</p>}
      {items && items.length > 0 && (
        <ul className="space-y-1">
          {items.slice(0, 4).map((item, index) => (
            <li key={index} className="flex items-center gap-2 text-sm text-muted-foreground">
              <span
                className={cn('h-3 w-3 flex-shrink-0 rounded-[3px] border', item.checked ? 'border-primary bg-primary' : 'border-outline')}
                aria-label={item.checked ? 'Done' : 'Not done'}
                role="img"
              />
              <span className={cn('truncate', item.checked && 'line-through')}>{item.text}</span>
            </li>
          ))}
          {items.length > 4 && <li className="text-xs text-muted-foreground">{items.length - 4} more</li>}
        </ul>
      )}
      {categories}
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
        {notebook && (
          <span className="inline-flex min-w-0 items-center gap-1.5 text-xs text-muted-foreground">
            <span className="h-2.5 w-2.5 rounded-[3px]" style={{ background: notebookColor(notebook) }} aria-hidden="true" />
            <span className="truncate">{notebook.title}</span>
          </span>
        )}
        {flags}
      </div>
      {syncNode}
    </div>
  )
}

function NoteMenu({ note, open, setOpen }: { note: Note; open: boolean; setOpen: (value: boolean) => void }) {
  const navigate = useNavigate()
  const { notebooks } = useNotesStore()
  const { deleteNote, pinNote, favoriteNote, archiveNote, unarchiveNote, restoreNote, updateNote } = useNotes()

  return (
    // Clicks in the menu bubble through React to the card, which would open the note.
    <div className="flex-shrink-0" onClick={(event) => event.stopPropagation()}>
      <DropdownMenu open={open} onOpenChange={setOpen}>
        <DropdownMenuTrigger asChild>
          <button
            aria-label={`Actions for ${note.title || 'Untitled'}`}
            className={cn(
              'flex h-11 w-11 items-center justify-center rounded-[10px] text-muted-foreground hover:bg-surface-2 hover:text-foreground',
              // Touch screens use long press; the button stays reachable for screen readers.
              '[@media(hover:none)]:sr-only [@media(hover:hover)]:opacity-0 [@media(hover:hover)]:group-hover:opacity-100 focus-visible:!opacity-100 data-[state=open]:!opacity-100',
            )}
          >
            <MoreVertical className="h-4 w-4" />
          </button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" className="max-h-80 w-52 overflow-y-auto">
          {note.is_deleted ? (
            <DropdownMenuItem onClick={() => restoreNote(note.id)}>
              <RotateCcw className="h-4 w-4" /> Restore
            </DropdownMenuItem>
          ) : (
            <>
              <DropdownMenuItem onClick={() => navigate(`/notes/${note.id}`)}>
                <BookOpen className="h-4 w-4" /> Open
              </DropdownMenuItem>
              <DropdownMenuItem onClick={() => pinNote(note.id, !note.is_pinned)}>
                <Pin className="h-4 w-4" /> {note.is_pinned ? 'Unpin' : 'Pin'}
              </DropdownMenuItem>
              <DropdownMenuItem onClick={() => favoriteNote(note.id, !note.is_favorite)}>
                <Star className="h-4 w-4" /> {note.is_favorite ? 'Unfavorite' : 'Favorite'}
              </DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem onClick={() => updateNote(note.id, { notebook_id: null })}>
                <FolderInput className="h-4 w-4" /> Move to no notebook
              </DropdownMenuItem>
              {notebooks.filter((notebook) => !notebook.is_deleted).map((notebook) => (
                <DropdownMenuItem key={notebook.id} onClick={() => updateNote(note.id, { notebook_id: notebook.id })}>
                  <BookOpen className="h-4 w-4" /> Move to {notebook.title}
                </DropdownMenuItem>
              ))}
              {note.group_id && (
                <DropdownMenuItem onClick={() => updateNote(note.id, { group_id: null })}>
                  <Layers className="h-4 w-4" /> Remove from group
                </DropdownMenuItem>
              )}
              <DropdownMenuSeparator />
              {note.is_archived ? (
                <DropdownMenuItem onClick={() => unarchiveNote(note.id)}>
                  <ArchiveRestore className="h-4 w-4" /> Unarchive
                </DropdownMenuItem>
              ) : (
                <DropdownMenuItem onClick={() => archiveNote(note.id, true)}>
                  <Archive className="h-4 w-4" /> Archive
                </DropdownMenuItem>
              )}
              <DropdownMenuItem destructive onClick={() => deleteNote(note.id)}>
                <Trash2 className="h-4 w-4" /> Move to trash
              </DropdownMenuItem>
            </>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  )
}
