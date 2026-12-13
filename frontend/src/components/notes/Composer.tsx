import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Calendar, Camera, FileText, Globe, LayoutTemplate, ListChecks, Mic, Paperclip, PenTool, Plus, Users, X,
} from 'lucide-react'
import { toast } from 'sonner'
import { cn } from '@/lib/utils'
import { splitDraft } from '@/lib/compose'
import { useNotes } from '@/hooks/useNotes'
import { createAttachment } from '@/db/vault'
import { extractSearchText } from '@/lib/attachmentProcessing'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'

const MORE_TYPES = [
  { label: 'Meeting note', icon: Users, to: '/notes/new?type=meeting' },
  { label: 'Web clip', icon: Globe, to: '/clip' },
  { label: 'Drawing', icon: PenTool, to: '/notes/new?type=drawing' },
  { label: 'File note', icon: FileText, to: '/notes/new?type=file' },
  { label: 'From a template', icon: LayoutTemplate, to: '/notes/new?type=rich&templates=1' },
]

const ICON_BUTTON =
  'flex h-11 w-11 flex-shrink-0 items-center justify-center rounded-[10px] text-muted-foreground hover:bg-surface-2 hover:text-foreground'

/** Draft text stays in memory only. It is never written to web storage unencrypted. */
export function Composer({ notebookId, wide }: { notebookId: string | null; wide: boolean }) {
  const navigate = useNavigate()
  const { createNote, updateNote } = useNotes()
  const [text, setText] = useState('')
  const [checklist, setChecklist] = useState(false)
  const [due, setDue] = useState('')
  const [busy, setBusy] = useState(false)
  const draft = useRef({ text: '', checklist: false, due: '', notebookId })
  const savedId = useRef<string | null>(null)
  const queue = useRef<Promise<string | null>>(Promise.resolve(null))
  const fileInput = useRef<HTMLInputElement>(null)
  const dateInput = useRef<HTMLInputElement>(null)

  useEffect(() => {
    draft.current = { text, checklist, due, notebookId }
  }, [text, checklist, due, notebookId])

  function reset() {
    savedId.current = null
    draft.current = { ...draft.current, text: '', checklist: false, due: '' }
    setText('')
    setChecklist(false)
    setDue('')
  }

  /**
   * Saves what is typed. `keep` leaves it in the box, and later saves update the same note.
   * Saves run one after another so one draft never becomes two notes.
   */
  function save(keep: boolean, fallbackTitle = ''): Promise<string | null> {
    const snapshot = { ...draft.current }
    if (!snapshot.text.trim() && !fallbackTitle) return queue.current.then(() => savedId.current)
    const id = savedId.current
    if (!keep) reset()

    queue.current = queue.current.then(async () => {
      const parts = splitDraft(snapshot.text, snapshot.checklist)
      const due_at = snapshot.due ? new Date(`${snapshot.due}T09:00`).toISOString() : null
      const existing = id ?? (keep ? savedId.current : null)
      try {
        const note = existing
          ? await updateNote(existing, { title: parts.title || fallbackTitle, content: parts.content, due_at })
          : await createNote({ ...parts, title: parts.title || fallbackTitle, notebook_id: snapshot.notebookId, due_at })
        if (keep) savedId.current = note.id
        return note.id
      } catch {
        // Put the words back rather than lose them.
        setText((current) => (current ? `${snapshot.text}\n${current}` : snapshot.text))
        toast.error('Could not save the note')
        return null
      }
    })
    return queue.current
  }

  const saveRef = useRef(save)
  useEffect(() => {
    saveRef.current = save
  })

  useEffect(() => {
    function onHidden() {
      if (document.visibilityState === 'hidden') void saveRef.current(true)
    }
    document.addEventListener('visibilitychange', onHidden)
    return () => {
      document.removeEventListener('visibilitychange', onHidden)
      void saveRef.current(false)
    }
  }, [])

  async function handleSave() {
    if (await save(false)) toast.success('Note saved')
  }

  async function handleFiles(files: File[]) {
    if (!files.length) return
    setBusy(true)
    try {
      const id = await save(false, files[0].name)
      if (!id) return
      for (const file of files) {
        let searchText = ''
        try {
          searchText = await extractSearchText(file)
        } catch {
          toast.warning(`Attached ${file.name}, but its text could not be read`)
        }
        await createAttachment({ note_id: id, file, search_text: searchText })
      }
      navigate(`/notes/${id}`)
    } catch {
      toast.error('Could not attach the file')
    } finally {
      setBusy(false)
    }
  }

  function pickFiles(accept: string, capture = false) {
    const input = fileInput.current
    if (!input) return
    input.accept = accept
    if (capture) input.setAttribute('capture', 'environment')
    else input.removeAttribute('capture')
    input.click()
  }

  const hasText = text.trim().length > 0

  return (
    <div
      className={cn(
        'fixed inset-x-3 bottom-3 z-30 rounded-2xl border border-outline bg-raised p-2 shadow-lg focus-within:border-primary',
        'lg:static lg:inset-auto lg:mb-6 lg:p-3 lg:shadow-none',
        !hasText && 'flex flex-wrap items-center lg:block',
      )}
      style={{ marginBottom: 'env(safe-area-inset-bottom, 0px)' }}
    >
      <textarea
        value={text}
        onChange={(event) => setText(event.target.value)}
        onKeyDown={(event) => {
          if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
            event.preventDefault()
            void handleSave()
          }
        }}
        rows={hasText ? 4 : 1}
        aria-label="Write a note"
        placeholder={checklist
          ? (wide ? 'Title, then one item per line' : 'Title, then items')
          : (wide ? 'Write a note. The first line becomes the title.' : 'Write a note')}
        className={cn(
          'block min-h-11 resize-none bg-transparent px-2 py-2.5 text-base text-foreground outline-none placeholder:text-muted-foreground',
          hasText ? 'max-h-60 w-full' : 'min-w-0 flex-1 truncate lg:w-full lg:min-h-14',
        )}
      />

      <div className="flex items-center gap-0.5">
        <button
          type="button"
          className={cn(ICON_BUTTON, checklist && 'bg-surface-2 text-primary')}
          aria-pressed={checklist}
          aria-label="Checklist"
          title="Checklist"
          onClick={() => setChecklist(!checklist)}
        >
          <ListChecks className="h-5 w-5" />
        </button>
        <button type="button" className={cn(ICON_BUTTON, 'lg:hidden')} aria-label="Take a photo" disabled={busy} onClick={() => pickFiles('image/*', true)}>
          <Camera className="h-5 w-5" />
        </button>
        <button type="button" className={ICON_BUTTON} aria-label="Attach a file" title="Attach a file" disabled={busy} onClick={() => pickFiles('')}>
          <Paperclip className="h-5 w-5" />
        </button>
        <button type="button" className={ICON_BUTTON} aria-label="Add audio" title="Add audio" disabled={busy} onClick={() => pickFiles('audio/*')}>
          <Mic className="h-5 w-5" />
        </button>
        <button
          type="button"
          className={cn(ICON_BUTTON, 'hidden lg:flex', due && 'text-primary')}
          aria-label="Set a due date"
          title="Set a due date"
          onClick={() => dateInput.current?.showPicker()}
        >
          <Calendar className="h-5 w-5" />
        </button>
        <input
          ref={dateInput}
          type="date"
          value={due}
          onChange={(event) => setDue(event.target.value)}
          tabIndex={-1}
          aria-hidden="true"
          className="sr-only"
        />
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <button type="button" className={ICON_BUTTON} aria-label="More note types" title="More note types">
              <Plus className="h-5 w-5" />
            </button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="start" className="w-52">
            {MORE_TYPES.map(({ label, icon: Icon, to }) => (
              <DropdownMenuItem key={to} onClick={() => navigate(to)}>
                <Icon className="h-4 w-4" /> {label}
              </DropdownMenuItem>
            ))}
          </DropdownMenuContent>
        </DropdownMenu>

        {due && (
          <button
            type="button"
            onClick={() => setDue('')}
            className="flex h-11 items-center gap-1 rounded-[10px] px-2 text-sm text-primary"
            aria-label="Remove the due date"
          >
            Due {new Date(`${due}T00:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}
            <X className="h-3.5 w-3.5" />
          </button>
        )}

        <Button className={cn('ml-auto h-11', !hasText && 'hidden lg:inline-flex')} disabled={!hasText} onClick={handleSave} title="Ctrl Enter">
          Save note
        </Button>
      </div>

      <input
        ref={fileInput}
        type="file"
        multiple
        className="hidden"
        onChange={(event) => {
          void handleFiles(Array.from(event.target.files ?? []))
          event.target.value = ''
        }}
      />
    </div>
  )
}
