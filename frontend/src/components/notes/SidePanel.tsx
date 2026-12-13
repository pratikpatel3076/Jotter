import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { CheckCircle2, CloudOff, RefreshCw, Square } from 'lucide-react'
import { useAuthStore } from '@/stores/authStore'
import { useNotesStore } from '@/stores/notesStore'
import { useSyncStore } from '@/stores/syncStore'
import { useNotes } from '@/hooks/useNotes'
import { getTasksByUser, updateTask } from '@/db/tasksdb'
import { syncLabel } from '@/lib/compose'
import { Button } from '@/components/ui/button'
import type { Task } from '@/types/tasks'

function localDate(date: Date): string {
  return date.toLocaleDateString('en-CA')
}

export function SidePanel() {
  const userId = useAuthStore((s) => s.user?.id ?? '')
  const notes = useNotesStore((s) => s.notes)
  const { state, lastError } = useSyncStore()
  const { syncNow } = useNotes()
  const [tasks, setTasks] = useState<Task[]>([])
  const [done, setDone] = useState<string[]>([])

  useEffect(() => {
    if (!userId) return
    const today = localDate(new Date())
    getTasksByUser(userId)
      .then((all) => setTasks(all.filter((task) => task.status === 'open' && task.due_at && localDate(new Date(task.due_at)) <= today)))
      .catch(() => setTasks([]))
  }, [userId, notes])

  async function toggle(task: Task) {
    const isDone = done.includes(task.id)
    await updateTask(task.id, { status: isDone ? 'open' : 'done' })
    setDone(isDone ? done.filter((id) => id !== task.id) : [...done, task.id])
  }

  const waiting = notes.filter((note) => syncLabel(note.sync_status) === 'Waiting to sync').length
  const stuck = notes.filter((note) => note.sync_status === 'conflict' || note.sync_status === 'error').length

  return (
    <aside className="sticky top-0 hidden h-screen w-[300px] flex-shrink-0 overflow-y-auto bg-surface-1 px-5 py-7 xl:block" aria-label="Today">
      <h2 className="mb-3 text-lg font-semibold">Due today</h2>
      {tasks.length === 0 ? (
        <p className="text-sm text-muted-foreground">Nothing due today.</p>
      ) : (
        <ul>
          {tasks.map((task) => {
            const isDone = done.includes(task.id)
            const overdue = localDate(new Date(task.due_at as string)) < localDate(new Date())
            return (
              <li key={task.id}>
                <button
                  role="checkbox"
                  aria-checked={isDone}
                  onClick={() => toggle(task)}
                  className="flex min-h-11 w-full items-center gap-3 rounded-[10px] text-left text-sm"
                >
                  {isDone
                    ? <CheckCircle2 className="h-5 w-5 flex-shrink-0 text-primary" />
                    : <Square className="h-5 w-5 flex-shrink-0 text-outline" />}
                  <span className={isDone ? 'text-muted-foreground line-through' : ''}>
                    {task.title}
                    {overdue && !isDone && <span className="block text-xs text-destructive">Overdue</span>}
                  </span>
                </button>
              </li>
            )
          })}
        </ul>
      )}

      <div className="mt-6 rounded-2xl bg-raised p-4 ring-1 ring-border">
        {waiting > 0 ? (
          <>
            <p className="flex items-center gap-2 text-sm font-semibold">
              <CloudOff className="h-4 w-4 text-primary" />
              {waiting === 1 ? '1 note waiting to sync' : `${waiting} notes waiting to sync`}
            </p>
            <p className="mt-1 text-sm text-muted-foreground">
              Saved on this device. {navigator.onLine ? 'They upload on the next sync.' : 'They upload when you reconnect.'}
            </p>
          </>
        ) : (
          stuck === 0 && <p className="text-sm font-semibold">Nothing waiting to sync</p>
        )}
        {stuck > 0 && (
          <Link to="/sync" className="mt-2 block text-sm font-semibold text-destructive underline">
            {stuck === 1 ? '1 note failed to sync' : `${stuck} notes failed to sync`}
          </Link>
        )}
        {state === 'error' && lastError && <p className="mt-2 text-sm text-destructive">{lastError}</p>}
        <Button variant="outline" size="sm" className="mt-3 h-11 w-full" disabled={state === 'syncing'} onClick={() => syncNow()}>
          <RefreshCw className={state === 'syncing' ? 'h-4 w-4 animate-spin' : 'h-4 w-4'} /> Sync now
        </Button>
      </div>
    </aside>
  )
}
