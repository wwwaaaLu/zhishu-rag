import test from 'node:test'
import assert from 'node:assert/strict'
import { createPinia, setActivePinia } from 'pinia'
import { useSessions } from '../src/sessions.ts'
import { asMarkdown } from '../src/export.ts'

test('revision preserves original session and draft, never replays history', async t => {
  let saved = null
  globalThis.localStorage = { getItem: () => saved, setItem: (_, value) => { saved = value } }
  setActivePinia(createPinia())
  const store = useSessions()
  const calls = []
  t.mock.method(globalThis, 'fetch', async (_, init) => {
    calls.push(JSON.parse(init.body))
    return Response.json({ answer: '回答', trace: { rows: [], tools: [] } })
  })
  store.streaming = false
  store.draft = '第一问'
  await store.send()
  const original = store.activeId
  store.draft = '待发送'
  await store.send('  ')
  await store.send('新问题')
  assert.equal(calls.length, 2)
  assert.notEqual(original, store.activeId)
  assert.equal(calls[1].prompt, '新问题')
  assert.equal(store.current.turns.length, 1)
  store.select(original)
  assert.equal(store.draft, '待发送')
  assert.equal(store.current.turns[0].prompt, '第一问')
})

test('export retains source Markdown, warnings and no internal IDs', () => {
  const md = asMarkdown({ id: 123456, title: '示例', turns: [
    { prompt: '<tag>', answer: '~~~java\nint i;\n~~~', notice: '中断' },
  ] })
  assert.match(md, /# 示例/)
  assert.match(md, /&lt;tag/)
  assert.match(md, /~~~java\nint i;\n~~~/)
  assert.match(md, /> 中断/)
  assert.doesNotMatch(md, /123456/)
})
