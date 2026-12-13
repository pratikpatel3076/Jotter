import { useCallback, useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  Archive, ArrowLeft, Check, Download, FileCode, FileJson, FileText, LayoutTemplate,
  MoreVertical, Pin, Plus, Save, Star, Trash2,
} from 'lucide-react'
import { toast } from 'sonner'
import { useNotes } from '@/hooks/useNotes'
import { useNotesStore } from '@/stores/notesStore'
import { RichTextEditor } from '@/components/editor/RichTextEditor'
import { ChecklistEditor } from '@/components/editor/ChecklistEditor'
import { DrawingCanvas } from '@/components/editor/DrawingCanvas'
import { AttachmentPanel } from '@/components/editor/AttachmentPanel'
import { VersionHistory } from '@/components/notes/VersionHistory'
import { TemplatesGallery } from '@/components/notes/TemplatesGallery'
import type { NoteTemplate } from '@/components/notes/TemplatesGallery'
import { NoteTasksPanel } from '@/components/notes/NoteTasksPanel'
import { ShareNoteDialog } from '@/components/notes/ShareNoteDialog'
import { AddSheet, type AddAction } from '@/components/notes/AddSheet'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { cn, NOTE_COLORS } from '@/lib/utils'
import { checklistItems, notebookColor } from '@/lib/compose'
import { exportAsHTML, exportAsJSON, exportAsMarkdown, exportAsPDF } from '@/lib/exportNote'
import { createAttachment } from '@/db/vault'
import { createNoteVersion, getTasksByNote } from '@/db/tasksdb'
import { extractSearchText } from '@/lib/attachmentProcessing'
import type { Note, NoteType } from '@/types'
import type { NoteVersion } from '@/types/tasks'

const AUTO_SAVE_MS = 1500

interface Draft {
  title: string
  content: string
  color: string | null
  notebookId: string | null
  categories: string
}

function parseCategories(value: string): string[] {
  return Array.from(new Set(value.split(',').map((item) => item.trim()).filter(Boolean))).slice(0, 12)
}

function countWords(content: string): number {
  if (content.startsWith('data:')) return 0
  const items = checklistItems(content)
  const text = items ? items.map((item) => item.text).join(' ') : content.replace(/<[^>]*>/g, ' ')
  return text.trim().split(/\s+/).filter(Boolean).length
}

export default function NoteEditorPage() {
  // A new editor for each visit, so one note's text never carries into another.
  const { key } = useLocation()
  return <Editor key={key} />
}

function Editor() {
  const { id } = useParams<{ id: string }>()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const isNew = id === 'new'

  const { createNote, updateNote, deleteNote, pinNote, favoriteNote, archiveNote, unarchiveNote, getNoteById } = useNotes()
  const { notebooks } = useNotesStore()

  const [doc, setDocState] = useState<Draft>({
    title: '', content: '', color: null, notebookId: params.get('notebook'), categories: '',
  })
  const [note, setNote] = useState<Note | null>(null)
  const [noteId, setNoteId] = useState<string | null>(isNew ? null : id ?? null)
  const [loaded, setLoaded] = useState(isNew)
  const [revision, setRevision] = useState(0)
  const [status, setStatus] = useState<'idle' | 'saving' | 'saved'>('idle')
  const [attachmentsRevision, setAttachmentsRevision] = useState(0)
  const [showTasks, setShowTasks] = useState(false)
  const [showAdd, setShowAdd] = useState(false)
  const [showHistory, setShowHistory] = useState(false)
  const [showShare, setShowShare] = useState(false)
  const [showTemplates, setShowTemplates] = useState(params.get('templates') === '1')
  const [keyboardInset, setKeyboardInset] = useState(0)

  const noteType = note?.note_type ?? ((params.get('type') ?? 'rich') as NoteType)
  const docRef = useRef(doc)
  const idRef = useRef(noteId)
  const dirty = useRef(false)
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const queue = useRef<Promise<string | null>>(Promise.resolve(null))
  const fileInput = useRef<HTMLInputElement>(null)

  function setDoc(patch: Partial<Draft>) {
    docRef.current = { ...docRef.current, ...patch }
    setDocState(docRef.current)
  }

  /**
   * Writes the latest text. Reads from refs, so it never saves a stale copy, and runs
   * one save after another, so a new note is only created once.
   */
  const persist = useCallback((force = false): Promise<string | null> => {
    if (timer.current) clearTimeout(timer.current)
    if (!dirty.current && !force) return queue.current.then(() => idRef.current)
    dirty.current = false
    const snapshot = docRef.current
    queue.current = queue.current.then(async () => {
      setStatus('saving')
      try {
        const fields = {
          title: snapshot.title,
          content: snapshot.content,
          color: snapshot.color,
          notebook_id: snapshot.notebookId,
          category_names: parseCategories(snapshot.categories),
        }
        if (idRef.current) {
          const updated = await updateNote(idRef.current, fields)
          setNote((current) => ({ ...updated, attachments: current?.attachments }))
          await createNoteVersion(idRef.current, snapshot.title, snapshot.content)
        } else {
          const created = await createNote({ ...fields, note_type: noteType })
          idRef.current = created.id
          setNoteId(created.id)
          setNote(created)
          // Change the address without reloading the editor.
          window.history.replaceState(window.history.state, '', `/notes/${created.id}`)
        }
        setStatus('saved')
      } catch {
        dirty.current = true
        setStatus('idle')
        toast.error('Could not save the note')
      }
      return idRef.current
    })
    return queue.current
  }, [createNote, updateNote, noteType])

  function change(patch: Partial<Draft>) {
    setDoc(patch)
    dirty.current = true
    setStatus('idle')
    if (timer.current) clearTimeout(timer.current)
    timer.current = setTimeout(() => void persistRef.current(), AUTO_SAVE_MS)
  }

  const persistRef = useRef(persist)
  useEffect(() => {
    persistRef.current = persist
  }, [persist])

  // Save when the tab is hidden and when leaving the editor.
  useEffect(() => {
    function onHidden() {
      if (document.visibilityState === 'hidden') void persistRef.current()
    }
    document.addEventListener('visibilitychange', onHidden)
    return () => {
      document.removeEventListener('visibilitychange', onHidden)
      void persistRef.current()
    }
  }, [])

  useEffect(() => {
    if (isNew || !id) return
    getNoteById(id)
      .then((found) => {
        if (!found) {
          toast.error('That note does not exist on this device')
          navigate('/dashboard', { replace: true })
          return
        }
        setNote(found)
        setDoc({
          title: found.title,
          content: found.content,
          color: found.color,
          notebookId: found.notebook_id,
          categories: found.category_names.join(', '),
        })
        setLoaded(true)
      })
      .catch(() => toast.error('Could not open the note'))
    getTasksByNote(id).then((tasks) => setShowTasks(tasks.length > 0)).catch(() => {})
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id])

  useEffect(() => {
    const viewport = window.visualViewport
    if (!viewport) return
    function update() {
      setKeyboardInset(Math.max(0, window.innerHeight - viewport!.height - viewport!.offsetTop))
    }
    viewport.addEventListener('resize', update)
    viewport.addEventListener('scroll', update)
    return () => {
      viewport.removeEventListener('resize', update)
      viewport.removeEventListener('scroll', update)
    }
  }, [])

  async function attach(files: File[]) {
    if (!files.length) return
    const target = await persist(!idRef.current)
    if (!target) return
    try {
      for (const file of files) {
        let searchText = ''
        try {
          searchText = await extractSearchText(file)
        } catch {
          toast.warning(`Attached ${file.name}, but its text could not be read`)
        }
        await createAttachment({ note_id: target, file, search_text: searchText })
      }
      setAttachmentsRevision((value) => value + 1)
      toast.success(files.length === 1 ? 'Attachment added' : `${files.length} attachments added`)
    } catch {
      toast.error('Could not attach the file')
    }
  }

  function pickFiles(accept: string) {
    if (!fileInput.current) return
    fileInput.current.accept = accept
    fileInput.current.click()
  }

  async function handleAdd(action: AddAction) {
    if (action === 'photo') return pickFiles('image/*')
    if (action === 'file') return pickFiles('')
    if (action === 'audio') return pickFiles('audio/*')
    // Tasks, sharing and history belong to a saved note.
    if (!(await persist(!idRef.current))) return
    if (action === 'task') setShowTasks(true)
    if (action === 'share') setShowShare(true)
    if (action === 'history') setShowHistory(true)
  }

  async function handleColor(color: string | null) {
    change({ color })
    await persist()
  }

  async function handleDelete() {
    if (timer.current) clearTimeout(timer.current)
    // Nothing may save after the delete, or the note would be uploaded again.
    dirty.current = false
    await queue.current
    if (idRef.current) await deleteNote(idRef.current)
    navigate('/dashboard')
  }

  async function handleArchive() {
    const target = await persist()
    if (!target) return
    if (note?.is_archived) await unarchiveNote(target)
    else await archiveNote(target, true)
    navigate('/dashboard')
  }

  async function handlePin() {
    const target = await persist(!idRef.current)
    if (!target) return
    const pinned = !note?.is_pinned
    await pinNote(target, pinned)
    setNote((current) => (current ? { ...current, is_pinned: pinned } : current))
  }

  async function handleFavorite() {
    const target = await persist(!idRef.current)
    if (!target) return
    const favorite = !note?.is_favorite
    await favoriteNote(target, favorite)
    setNote((current) => (current ? { ...current, is_favorite: favorite } : current))
  }

  function replaceText(title: string, content: string) {
    change({ title, content })
    // The editors keep their own state, so rebuild them.
    setRevision((value) => value + 1)
  }

  const notebook = notebooks.find((item) => item.id === doc.notebookId)
  const words = countWords(doc.content)
  const attachmentCount = note?.attachments?.length ?? 0
  const exportable: Note | null = note ? { ...note, title: doc.title, content: doc.content } : null
  const empty = !doc.title.trim() && !doc.content.trim()

  return (
    <div
      className="min-h-screen"
      style={doc.color ? { background: `color-mix(in srgb, ${doc.color} 10%, var(--color-background))` } : undefined}
      onDragOver={(event) => event.preventDefault()}
      onDrop={(event) => {
        event.preventDefault()
        void attach(Array.from(event.dataTransfer.files))
      }}
    >
      <div className="sticky top-0 z-30 flex items-center gap-1 bg-background/95 px-2 py-2 backdrop-blur-md lg:px-4">
        <button
          onClick={() => navigate('/dashboard')}
          className="flex h-11 min-w-11 items-center justify-center gap-2 rounded-[10px] px-2 text-sm text-muted-foreground hover:bg-surface-2 hover:text-foreground"
          aria-label="All notes"
        >
          <ArrowLeft className="h-5 w-5" />
          <span className="hidden sm:inline">All notes</span>
        </button>

        <label className="flex h-11 min-w-0 items-center gap-2 rounded-lg border border-outline px-3 text-sm focus-within:border-primary focus-within:ring-1 focus-within:ring-primary">
          <span
            className="h-2.5 w-2.5 flex-shrink-0 rounded-[3px]"
            style={{ background: notebook ? notebookColor(notebook) : 'var(--color-outline)' }}
            aria-hidden="true"
          />
          <select
            value={doc.notebookId ?? ''}
            onChange={(event) => {
              change({ notebookId: event.target.value || null })
              if (idRef.current) void persist()
            }}
            className="min-w-0 max-w-40 truncate bg-transparent text-foreground outline-none [&>option]:bg-surface-1"
            aria-label="Notebook"
          >
            <option value="">No notebook</option>
            {notebooks.filter((item) => !item.is_deleted).map((item) => (
              <option key={item.id} value={item.id}>{item.title}</option>
            ))}
          </select>
        </label>

        <span role="status" className="ml-2 flex-1 truncate text-xs text-muted-foreground">
          {status === 'saving' && 'Saving…'}
          {status === 'saved' && <span className="inline-flex items-center gap-1"><Check className="h-3 w-3" /> Saved</span>}
        </span>

        <Button variant="outline" className="h-11 gap-1 px-3" onClick={() => setShowAdd(true)}>
          <Plus className="h-4 w-4" /> Add
        </Button>
        <Button
          variant="ghost"
          className="h-11 w-11 p-0"
          onClick={handlePin}
          aria-label={note?.is_pinned ? 'Unpin' : 'Pin'}
          aria-pressed={Boolean(note?.is_pinned)}
        >
          <Pin className={cn('h-5 w-5', note?.is_pinned && 'fill-primary text-primary')} />
        </Button>

        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <Button variant="ghost" className="h-11 w-11 p-0" aria-label="More actions">
              <MoreVertical className="h-5 w-5" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="max-h-[70vh] w-56 overflow-y-auto">
            <div className="grid grid-cols-5 gap-1 p-1">
              {NOTE_COLORS.map((item) => (
                <DropdownMenuItem
                  key={item.name}
                  onSelect={() => void handleColor(item.value)}
                  aria-label={`${item.name} colour`}
                  title={item.name}
                  className="h-9 w-9 justify-center p-0"
                >
                  <span
                    className={cn('h-6 w-6 rounded-md border-2', doc.color === item.value ? 'border-foreground' : 'border-outline')}
                    style={{ background: item.value ?? 'transparent' }}
                  />
                </DropdownMenuItem>
              ))}
            </div>
            <DropdownMenuSeparator />
            <DropdownMenuItem onClick={handleFavorite}>
              <Star className="h-4 w-4" /> {note?.is_favorite ? 'Unfavorite' : 'Favorite'}
            </DropdownMenuItem>
            <DropdownMenuItem onClick={() => void persist(true)}>
              <Save className="h-4 w-4" /> Save now
            </DropdownMenuItem>
            {(isNew || empty) && (
              <DropdownMenuItem onClick={() => setShowTemplates(true)}>
                <LayoutTemplate className="h-4 w-4" /> Templates
              </DropdownMenuItem>
            )}
            {exportable && (
              <>
                <DropdownMenuSeparator />
                <DropdownMenuItem onClick={() => exportAsJSON([exportable])}>
                  <FileJson className="h-4 w-4" /> Export JSON
                </DropdownMenuItem>
                <DropdownMenuItem onClick={() => exportAsHTML(exportable)}>
                  <FileCode className="h-4 w-4" /> Export HTML
                </DropdownMenuItem>
                <DropdownMenuItem onClick={() => exportAsMarkdown(exportable)}>
                  <FileText className="h-4 w-4" /> Export Markdown
                </DropdownMenuItem>
                <DropdownMenuItem onClick={() => exportAsPDF(exportable)}>
                  <Download className="h-4 w-4" /> Export PDF
                </DropdownMenuItem>
              </>
            )}
            <DropdownMenuSeparator />
            <DropdownMenuItem onClick={handleArchive}>
              <Archive className="h-4 w-4" /> {note?.is_archived ? 'Unarchive' : 'Archive'}
            </DropdownMenuItem>
            <DropdownMenuItem destructive onClick={handleDelete}>
              <Trash2 className="h-4 w-4" /> Move to trash
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>

      <div className="mx-auto max-w-[720px] px-4 py-4" style={{ paddingBottom: keyboardInset ? keyboardInset + 32 : undefined }}>
        <input
          type="text"
          value={doc.title}
          maxLength={120}
          autoFocus={isNew}
          onChange={(event) => change({ title: event.target.value })}
          placeholder="Title"
          aria-label="Title"
          className="w-full bg-transparent text-2xl font-semibold text-foreground outline-none placeholder:text-muted-foreground"
        />
        <p className="mt-1 text-xs text-muted-foreground">
          {words === 1 ? '1 word' : `${words} words`}
          {title120(doc.title)}
        </p>
        <input
          value={doc.categories}
          onChange={(event) => change({ categories: event.target.value })}
          placeholder="Add categories, separated by commas"
          aria-label="Categories"
          className="mb-4 h-11 w-full bg-transparent text-sm text-foreground outline-none placeholder:text-muted-foreground"
        />

        {!loaded && <p role="status" className="py-10 text-center text-sm text-muted-foreground">Opening note…</p>}

        {loaded && (noteType === 'rich' || noteType === 'text' || noteType === 'meeting' || noteType === 'webclip') && (
          <RichTextEditor
            key={revision}
            content={doc.content}
            onChange={(html) => change({ content: html })}
            placeholder={noteType === 'meeting' ? 'Meeting notes. Type / for commands, [[ to link notes' : 'Type / for commands, [[ to link notes'}
          />
        )}

        {loaded && (noteType === 'checklist' || noteType === 'task') && (
          <ChecklistEditor key={revision} content={doc.content} onChange={(raw) => change({ content: raw })} />
        )}

        {loaded && noteType === 'drawing' && (
          <DrawingCanvas key={revision} content={doc.content} onChange={(dataUrl) => change({ content: dataUrl })} />
        )}

        {loaded && attachmentCount === 0 && ['audio', 'photo', 'file', 'pdf'].includes(noteType) && (
          <Button
            variant="outline"
            className="my-4 h-11 w-full"
            onClick={() => pickFiles(noteType === 'audio' ? 'audio/*' : noteType === 'photo' ? 'image/*' : '')}
          >
            <Plus className="h-4 w-4" /> Attach {noteType === 'audio' ? 'audio' : noteType === 'photo' ? 'a photo' : 'a file'}
          </Button>
        )}

        {noteId && (
          <div className={attachmentCount === 0 ? 'hidden' : undefined}>
            <AttachmentPanel
              key={attachmentsRevision}
              noteId={noteId}
              onChanged={(attachments) => setNote((current) => (current ? { ...current, attachments } : current))}
            />
          </div>
        )}

        {noteId && showTasks && <NoteTasksPanel noteId={noteId} />}
      </div>

      <input
        ref={fileInput}
        type="file"
        multiple
        className="hidden"
        onChange={(event) => {
          void attach(Array.from(event.target.files ?? []))
          event.target.value = ''
        }}
      />

      <AddSheet open={showAdd} onClose={() => setShowAdd(false)} onPick={(action) => void handleAdd(action)} />

      {noteId && (
        <VersionHistory
          noteId={noteId}
          open={showHistory}
          onClose={() => setShowHistory(false)}
          onRestore={(version: NoteVersion) => {
            replaceText(version.title, version.content)
            toast.success('Version restored')
          }}
        />
      )}

      <TemplatesGallery
        open={showTemplates}
        onClose={() => setShowTemplates(false)}
        onSelect={(template: NoteTemplate) =>
          replaceText(template.title.replace('{Date}', new Date().toLocaleDateString()), template.content)
        }
      />

      {noteId && <ShareNoteDialog noteId={noteId} open={showShare} onClose={() => setShowShare(false)} />}
    </div>
  )
}

function title120(title: string): string {
  return title.length > 80 ? `, title ${title.length} of 120 characters` : ''
}
