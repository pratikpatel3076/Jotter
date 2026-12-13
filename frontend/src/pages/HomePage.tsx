import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { ArrowLeft, CloudOff, RefreshCw, SlidersHorizontal } from 'lucide-react'
import { toast } from 'sonner'
import { useNotesStore } from '@/stores/notesStore'
import { useNotes } from '@/hooks/useNotes'
import { getAllNotes } from '@/db/vault'
import { NoteCard } from '@/components/notes/NoteCard'
import { Composer } from '@/components/notes/Composer'
import { SidePanel } from '@/components/notes/SidePanel'
import { groupByDate, notebookColor, syncLabel } from '@/lib/compose'
import { cn, NOTE_TYPE_LABELS } from '@/lib/utils'
import type { Note, NoteType } from '@/types'

type SortKey = 'updated_desc' | 'created_desc' | 'created_asc' | 'title_asc' | 'title_desc'

const SORTS: Array<[SortKey, string]> = [
  ['updated_desc', 'Last updated'],
  ['created_desc', 'Newest first'],
  ['created_asc', 'Oldest first'],
  ['title_asc', 'Title A to Z'],
  ['title_desc', 'Title Z to A'],
]

const VIEWS = {
  favorites: { title: 'Favorites', empty: 'No favorites yet. Use a note’s menu to add one.' },
  archived: { title: 'Archive', empty: 'Nothing archived.' },
  trash: { title: 'Trash', empty: 'Trash is empty.' },
}

function compare(key: SortKey) {
  return (a: Note, b: Note) => {
    if (key === 'title_asc') return a.title.localeCompare(b.title)
    if (key === 'title_desc') return b.title.localeCompare(a.title)
    if (key === 'created_asc') return a.created_at.localeCompare(b.created_at)
    if (key === 'created_desc') return b.created_at.localeCompare(a.created_at)
    return b.updated_at.localeCompare(a.updated_at)
  }
}

function useWideScreen() {
  const [wide, setWide] = useState(() => window.matchMedia('(min-width: 1024px)').matches)
  useEffect(() => {
    const query = window.matchMedia('(min-width: 1024px)')
    const update = () => setWide(query.matches)
    query.addEventListener('change', update)
    return () => query.removeEventListener('change', update)
  }, [])
  return wide
}

/** Archived and trashed notes are kept out of the shared list, so search and links never show them. */
function useHiddenNotes(view: string | null, notes: Note[]) {
  const [hidden, setHidden] = useState<{ view: string; notes: Note[] } | null>(null)
  useEffect(() => {
    if (view !== 'archived' && view !== 'trash') return
    let current = true
    getAllNotes(view === 'trash' ? { deleted: true } : { archived: true })
      .then((loaded) => current && setHidden({ view, notes: loaded }))
      .catch(() => toast.error('Could not load notes'))
    return () => {
      current = false
    }
  }, [view, notes])
  return hidden?.view === view ? hidden.notes : null
}

export default function HomePage() {
  const [params] = useSearchParams()
  const requested = params.get('view')
  const view = requested && requested in VIEWS ? (requested as keyof typeof VIEWS) : null
  const { notes, notebooks, activeNotebook, setActiveNotebook, isLoading } = useNotesStore()
  const { refreshAll, syncNow, updateNote } = useNotes()
  const hidden = useHiddenNotes(view, notes)
  const wide = useWideScreen()
  const [type, setType] = useState<NoteType | ''>('')
  const [category, setCategory] = useState('')
  const [sort, setSort] = useState<SortKey>('updated_desc')
  const [filtersOpen, setFiltersOpen] = useState(false)
  const [dragged, setDragged] = useState<string | null>(null)
  const [target, setTarget] = useState<string | null>(null)
  const [pull, setPull] = useState(0)
  const pullStart = useRef<number | null>(null)

  useEffect(() => {
    refreshAll()
  }, [refreshAll])

  const source = view === 'archived' || view === 'trash'
    ? hidden ?? []
    : view === 'favorites' ? notes.filter((note) => note.is_favorite) : notes
  const categories = Array.from(new Set(source.flatMap((note) => note.category_names))).sort((a, b) => a.localeCompare(b))
  const types = Array.from(new Set(source.map((note) => note.note_type)))
  const shown = source
    .filter((note) => view || !activeNotebook || note.notebook_id === activeNotebook)
    .filter((note) => !type || note.note_type === type)
    .filter((note) => !category || note.category_names.includes(category))
    .sort(compare(sort))

  const pinned = view ? [] : shown.filter((note) => note.is_pinned)
  const grouped = view ? [] : shown.filter((note) => !note.is_pinned && note.group_id)
  const rest = view ? shown : shown.filter((note) => !note.is_pinned && !note.group_id)
  const byDate = sort === 'updated_desc'
  const sections = [
    { label: 'Pinned', notes: pinned },
    { label: 'Grouped', notes: grouped },
    ...(byDate ? groupByDate(rest) : [{ label: view || !(pinned.length || grouped.length) ? '' : 'Other notes', notes: rest }]),
  ].filter((section) => section.notes.length > 0)

  const waiting = notes.filter((note) => syncLabel(note.sync_status) === 'Waiting to sync').length
  const stuck = notes.filter((note) => note.sync_status === 'conflict' || note.sync_status === 'error').length
  const filtered = Boolean(type || category || sort !== 'updated_desc')
  const loading = view === 'archived' || view === 'trash' ? hidden === null : isLoading && notes.length === 0

  async function drop(targetId: string) {
    setTarget(null)
    if (!dragged || dragged === targetId) return
    await updateNote(dragged, { group_id: targetId })
    setDragged(null)
    toast.success('Note grouped')
  }

  function card(note: Note) {
    return (
      <NoteCard
        key={note.id}
        note={note}
        view={wide ? 'list' : 'grid'}
        draggable={wide && !view}
        isDragTarget={target === note.id}
        onDragStart={() => setDragged(note.id)}
        onDragOver={(event) => {
          event.preventDefault()
          if (dragged && dragged !== note.id) setTarget(note.id)
        }}
        onDrop={() => drop(note.id)}
      />
    )
  }

  return (
    <div
      className="flex min-h-screen"
      onTouchStart={(event) => {
        pullStart.current = window.scrollY === 0 ? event.touches[0].clientY : null
      }}
      onTouchMove={(event) => {
        if (pullStart.current === null) return
        setPull(Math.max(0, event.touches[0].clientY - pullStart.current))
      }}
      onTouchEnd={() => {
        if (pull > 130) void syncNow()
        pullStart.current = null
        setPull(0)
      }}
    >
      {pull > 40 && (
        <div role="status" className="fixed left-1/2 top-2 z-40 flex -translate-x-1/2 items-center gap-2 rounded-full bg-raised px-3 py-1.5 text-xs shadow-lg">
          <RefreshCw className="h-3.5 w-3.5 text-primary" />
          {pull > 130 ? 'Release to sync' : 'Pull to sync'}
        </div>
      )}

      <div className="min-w-0 flex-1">
        <div className="mx-auto max-w-[752px] px-3 pb-28 pt-2 lg:px-4 lg:pb-10 lg:pt-7">
          {view ? (
            <div className="mb-4 flex items-center gap-3">
              <Link to="/dashboard" className="flex h-11 items-center gap-2 rounded-[10px] pr-3 text-sm text-muted-foreground hover:text-foreground">
                <ArrowLeft className="h-4 w-4" /> All notes
              </Link>
              <h1 className="text-lg font-semibold">{VIEWS[view].title}</h1>
            </div>
          ) : (
            <h1 className="sr-only">Notes</h1>
          )}

          <div className="mb-3 flex gap-2 overflow-x-auto pb-1 scrollbar-none">
            {!view && (
              <>
                <Chip active={!activeNotebook} onClick={() => setActiveNotebook(null)}>All</Chip>
                {notebooks.filter((notebook) => !notebook.is_deleted).map((notebook) => (
                  <Chip key={notebook.id} active={activeNotebook === notebook.id} onClick={() => setActiveNotebook(notebook.id)}>
                    <span className="h-2.5 w-2.5 rounded-[3px]" style={{ background: notebookColor(notebook) }} aria-hidden="true" />
                    {notebook.title}
                  </Chip>
                ))}
              </>
            )}
            <button
              onClick={() => setFiltersOpen(!filtersOpen)}
              aria-expanded={filtersOpen}
              className={cn(
                'ml-auto flex h-11 flex-shrink-0 items-center gap-2 rounded-lg border px-3 text-sm font-medium',
                filtered ? 'border-primary text-primary' : 'border-outline text-muted-foreground',
              )}
            >
              <SlidersHorizontal className="h-4 w-4" /> {filtered ? 'Filtered' : 'Filter'}
            </button>
          </div>

          {filtersOpen && (
            <div className="mb-4 grid gap-3 rounded-2xl bg-surface-1 p-3 sm:grid-cols-3">
              <Select label="Note type" value={type} onChange={(value) => setType(value as NoteType | '')}>
                <option value="">All types</option>
                {types.map((item) => <option key={item} value={item}>{NOTE_TYPE_LABELS[item] ?? item}</option>)}
              </Select>
              <Select label="Category" value={category} onChange={setCategory}>
                <option value="">All categories</option>
                {categories.map((item) => <option key={item} value={item}>{item}</option>)}
              </Select>
              <Select label="Sort" value={sort} onChange={(value) => setSort(value as SortKey)}>
                {SORTS.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
              </Select>
            </div>
          )}

          {!view && <Composer notebookId={activeNotebook} wide={wide} />}

          {!view && waiting > 0 && (
            <Link to="/sync" className="mb-3 flex min-h-11 items-center gap-2 text-sm font-medium text-primary xl:hidden">
              <CloudOff className="h-4 w-4" />
              {waiting === 1 ? '1 note waiting to sync' : `${waiting} notes waiting to sync`}
            </Link>
          )}

          {!view && stuck > 0 && (
            <Link to="/sync" className="mb-3 flex min-h-11 items-center text-sm font-medium text-destructive underline xl:hidden">
              {stuck === 1 ? '1 note failed to sync' : `${stuck} notes failed to sync`}
            </Link>
          )}

          {loading && <p role="status" className="py-10 text-center text-sm text-muted-foreground">Loading notes…</p>}

          {!loading && sections.length === 0 && (
            <p className="py-16 text-center text-sm text-muted-foreground">
              {filtered || (!view && activeNotebook)
                ? 'No notes match.'
                : view ? VIEWS[view].empty : 'No notes yet. Write your first one.'}
            </p>
          )}

          {sections.map((section) => (
            <section key={section.label} className="mb-5">
              {section.label && <h2 className="mb-2 text-sm font-semibold text-muted-foreground">{section.label}</h2>}
              <div className={wide ? 'space-y-1.5' : 'columns-2 gap-2'}>{section.notes.map(card)}</div>
            </section>
          ))}
        </div>
      </div>

      {!view && <SidePanel />}
    </div>
  )
}

function Chip({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      onClick={onClick}
      aria-pressed={active}
      className={cn(
        'flex h-11 flex-shrink-0 items-center gap-2 rounded-lg border px-3 text-sm font-medium',
        active ? 'border-primary bg-raised text-foreground' : 'border-outline text-muted-foreground hover:text-foreground',
      )}
    >
      {children}
    </button>
  )
}

function Select({ label, value, onChange, children }: { label: string; value: string; onChange: (value: string) => void; children: React.ReactNode }) {
  return (
    <label className="text-xs text-muted-foreground">
      {label}
      <select
        value={value}
        onChange={(event) => onChange(event.target.value)}
        className="mt-1 h-11 w-full rounded-lg border border-outline bg-surface-1 px-2 text-sm text-foreground"
      >
        {children}
      </select>
    </label>
  )
}
