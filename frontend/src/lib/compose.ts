// Pure helpers for the composer and the note list. Type-only imports from the app, so node can run this file.
import { v4 as uuidv4 } from 'uuid'
import type { Note, NoteType } from '@/types'

const MAX_TITLE = 120

function escapeHtml(text: string): string {
  return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}

/** The first line becomes the title and the rest the body. Nothing typed is dropped. */
export function splitDraft(text: string, checklist: boolean): { title: string; content: string; note_type: NoteType } {
  const lines = text.replace(/\r\n?/g, '\n').replace(/^\s*\n/, '').trimEnd().split('\n')
  const first = (lines[0] ?? '').trim()
  // A first line too long for a title is kept whole in the body as well.
  const tooLong = first.length > MAX_TITLE
  const title = tooLong ? `${first.slice(0, MAX_TITLE - 1)}…` : first
  const body = tooLong ? lines : lines.slice(1)

  if (checklist) {
    const items = body
      .map((line) => line.trim())
      .filter(Boolean)
      .map((line, order) => ({ id: uuidv4(), text: line, checked: false, order }))
    return { title, content: JSON.stringify({ type: 'checklist', items }), note_type: 'checklist' }
  }

  while (body.length && !body[0].trim()) body.shift()
  const content = body.map((line) => `<p>${escapeHtml(line)}</p>`).join('')
  return { title, content, note_type: 'rich' }
}

export interface ChecklistPreviewItem {
  text: string
  checked: boolean
}

export function checklistItems(content: string): ChecklistPreviewItem[] | null {
  try {
    const parsed = JSON.parse(content)
    return parsed?.type === 'checklist' && Array.isArray(parsed.items) ? parsed.items : null
  } catch {
    return null
  }
}

export function previewText(note: Pick<Note, 'content' | 'note_type'>): string {
  const items = checklistItems(note.content)
  if (items) {
    if (!items.length) return ''
    const done = items.filter((item) => item.checked)
    const names = (done.length ? done : items).map((item) => item.text).filter(Boolean).slice(0, 3).join(', ')
    return `${done.length} of ${items.length} done${names ? `: ${names}` : ''}`
  }
  if (note.content.startsWith('data:')) return 'Drawing'
  return note.content
    .replace(/<\/(p|h[1-6]|li|div|blockquote|pre)>|<br\s*\/?>/gi, ' ')
    .replace(/<[^>]*>/g, '')
    .replace(/&nbsp;/g, ' ')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 240)
}

function daysBefore(date: Date, now: Date): number {
  const day = (value: Date) => Date.UTC(value.getFullYear(), value.getMonth(), value.getDate())
  return Math.round((day(now) - day(date)) / 86_400_000)
}

export function groupByDate<T extends { updated_at: string }>(notes: T[], now = new Date()): Array<{ label: string; notes: T[] }> {
  const groups = [
    { label: 'Today', notes: [] as T[] },
    { label: 'Earlier this week', notes: [] as T[] },
    { label: 'Older', notes: [] as T[] },
  ]
  for (const note of notes) {
    const age = daysBefore(new Date(note.updated_at), now)
    groups[age <= 0 ? 0 : age < 7 ? 1 : 2].notes.push(note)
  }
  return groups.filter((group) => group.notes.length > 0)
}

export function shortTime(value: string, now = new Date()): string {
  const date = new Date(value)
  const age = daysBefore(date, now)
  if (age <= 0) return date.toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })
  if (age < 7) return date.toLocaleDateString(undefined, { weekday: 'short' })
  return date.toLocaleDateString(undefined, {
    day: 'numeric',
    month: 'short',
    year: date.getFullYear() === now.getFullYear() ? undefined : 'numeric',
  })
}

/** What to say about a note that is not synced. Only a queued change is "waiting". */
export function syncLabel(status: Note['sync_status']): string | null {
  if (status === 'synced') return null
  if (status === 'conflict') return 'Sync conflict'
  if (status === 'error') return 'Sync failed'
  return 'Waiting to sync'
}

const NOTEBOOK_COLORS = ['#E2B04A', '#8AB4F8', '#5FBFA5', '#E8999B']

/** A notebook keeps its own colour; one without gets a steady colour from the palette. */
export function notebookColor(notebook: { id: string; color?: string | null }): string {
  if (notebook.color) return notebook.color
  let hash = 0
  for (const char of notebook.id) hash = (hash * 31 + char.charCodeAt(0)) >>> 0
  return NOTEBOOK_COLORS[hash % NOTEBOOK_COLORS.length]
}
