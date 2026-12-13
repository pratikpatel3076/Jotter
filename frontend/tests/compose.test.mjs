import { test } from 'node:test'
import assert from 'node:assert/strict'
const { splitDraft, previewText, groupByDate, syncLabel } = await import('../src/lib/compose.ts')

test('first line is the title, the rest is the body, html escaped', () => {
  assert.deepEqual(splitDraft('Trip\n\n<b>pack</b> & go\nsoon', false),
    { title: 'Trip', content: '<p>&lt;b&gt;pack&lt;/b&gt; &amp; go</p><p>soon</p>', note_type: 'rich' })
})
test('a single line has an empty body', () => {
  assert.deepEqual(splitDraft('  Milk  \n', false), { title: 'Milk', content: '', note_type: 'rich' })
})
test('a long first line is kept whole in the body', () => {
  const long = 'x'.repeat(200)
  const r = splitDraft(long, false)
  assert.equal(r.title.length, 120)
  assert.equal(r.content, `<p>${long}</p>`)
})
test('checklist lines become items', () => {
  const r = splitDraft('Shop\nmilk\n\nbread', true)
  assert.equal(r.note_type, 'checklist')
  const items = JSON.parse(r.content).items
  assert.deepEqual(items.map((i) => [i.text, i.checked, i.order]), [['milk', false, 0], ['bread', false, 1]])
  assert.equal(previewText({ content: r.content }), '0 of 2 done: milk, bread')
})
test('preview strips tags', () => {
  assert.equal(previewText({ content: '<p>a &amp; <strong>b</strong></p><p>c</p>' }), 'a & b c')
})
test('notes group by day', () => {
  const now = new Date(2026, 11, 13, 12)
  const at = (d) => ({ updated_at: new Date(2026, 11, d, 9).toISOString() })
  assert.deepEqual(groupByDate([at(13), at(9), at(1)], now).map((g) => g.label), ['Today', 'Earlier this week', 'Older'])
})
test('only a queued change is called waiting', () => {
  assert.equal(syncLabel('synced'), null)
  assert.equal(syncLabel('pending_delete'), 'Waiting to sync')
  assert.equal(syncLabel('conflict'), 'Sync conflict')
  assert.equal(syncLabel('error'), 'Sync failed')
})
