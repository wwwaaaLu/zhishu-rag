import test from 'node:test'
import assert from 'node:assert/strict'
import { readEvents, chat, insert } from '../src/api.ts'
import { renderMarkdown } from '../src/markdown.ts'
import { createPinia, setActivePinia } from 'pinia'
import { useSessions } from '../src/sessions.ts'

function chunks(text) {
  return new ReadableStream({
    start(controller) {
      for (const byte of new TextEncoder().encode(text)) controller.enqueue(Uint8Array.of(byte))
      controller.close()
    },
  })
}
const question = { sessionId: 21, prompt: '版本' }
const signal = new AbortController().signal
test('SSE handles split Chinese, CRLF, CR, comments, empty data and meaningful spaces', async () => {
  const pieces = []
  await readEvents(chunks(':comment\r\nid: 3\r\ndata: 知枢\r\ndata:  问答\r\n\r\ndata:\ndata:\n\ndata:Z\r\r'), s => pieces.push(s))
  assert.deepEqual(pieces, ['知枢\n 问答', '\n', 'Z'])
})
test('SSE rejects empty, truncated and explicit error events', async () => {
  for (const s of [':hello\n\n','data: 半截\n','event:error\ndata:bad\n\n']) {
    await assert.rejects(readEvents(chunks(s), () => {}))
  }
})
test('plain text is preserved even when the model writes JSON', async t => {
  t.mock.method(globalThis, 'fetch', async () => new Response('{"code":42}'))
  let text = ''
  await chat(question, false, signal, s => { text += s })
  assert.equal(text, '{"code":42}')
})
test('HTTP 200 business errors, wrong content types, network and server failure', async t => {
  for (const [response, match] of [
    [Response.json({code:50000}), /50000/], [Response.json({code:40003}), /敏感词/],
    [new Response('', {status:502}), /502/],
    [new Response('<html>', {headers:{'Content-Type':'text/html'}}), /格式/],
    [new Response(''), /没有返回/],
  ]) {
    const mock = t.mock.method(globalThis, 'fetch', async () => response)
    await assert.rejects(chat(question, false, signal, () => {}),match)
    mock.mock.restore()
  }
})
test('knowledge responses distinguish 403, invalid input, partial and complete writes', async t => {
  const responses = [new Response('',{status:403}),new Response('插入失败：问题、答案或 Markdown 文件名无效'),
    new Response('插入部分成功：文件已写入，但向量库更新失败'),new Response('插入成功：已同步至 demo.md 及向量数据库')]
  t.mock.method(globalThis, 'fetch', async () => responses.shift())
  const data = {question:'Q', answer:'A'}
  await assert.rejects(insert(data),/403/)
  await assert.rejects(insert(data),/插入失败/)
  assert.equal((await insert(data)).partial,true)
  assert.equal((await insert(data)).partial,false)
})
test('Markdown renders common formats with highlighted escaped code and safe links', () => {
  const html = renderMarkdown(['# 标题','> 引用','','- 列表','','|A|B|','|-|-|','|1|2|','','~~~java','int a = 2;','~~~',
    '<script>alert(1)</script>','![x](https://example.org/x)','[x](javascript:alert(1))','[ok](https://example.org)',
    '~~~"><img/src=x>','</code><script>','~~~'].join('\n'))
  for (const tag of ['<h1>', '<blockquote>', '<ul>', '<table>', 'hljs-', 'data-copy', 'noopener']) assert.ok(html.includes(tag))
  assert.doesNotMatch(html, /<script|<img|href="javascript:/i)
})
function init() {
  setActivePinia(createPinia())
  return useSessions()
}
test('independent safe IDs, switching, persistence, rename and local-only deletion', async t => {
  let saved
  globalThis.localStorage = {getItem:()=>saved, setItem:(_,v)=>{saved=v}}
  const ids = []
  t.mock.method(globalThis,'fetch', async (url, opts) => {
    ids.push(JSON.parse(opts.body).sessionId)
    return Response.json({ answer: '回答', trace: { rows: [], tools: [] } })
  })
  const store = init()
  store.streaming = false
  for (const text of ['  ','一','二','三']) {
    if (text === '三') store.select(null)
    store.draft = text
    await store.send()
  }
  assert.equal(ids.length,3)
  assert.ok(ids.every(Number.isSafeInteger))
  assert.equal(ids[0],ids[1])
  assert.notEqual(ids[1],ids[2])
  store.select(ids[0])
  store.rename(store.current,'会话')
  const other = init()
  assert.equal(other.current.title,'会话')
  assert.equal(other.current.turns.length,2)
  other.remove(ids[0])
  assert.equal(init().sessions.length,1)
  store.save()
  assert.match(store.storageError,/其他标签页/)
  assert.equal(init().sessions.length,1)
  assert.equal(ids.length,3)
})
test('double send, switch while streaming and stop receiving without losing the partial answer', async t => {
  globalThis.localStorage = {getItem:()=>saved, setItem:(_,v)=>{saved=v}}
  let count = 0, saved
  t.mock.method(globalThis,'fetch',async (_, {signal})=>{
    count++
    return new Response(new ReadableStream({
      start(c) {
        c.enqueue(new TextEncoder().encode('data: {\"answer\":\"回答\"}\n\n'))
        signal.addEventListener('abort',()=>c.error(signal.reason))
      },
    }),{headers:{'Content-Type':'text/event-stream'}})
  })
  const store = init()
  store.draft = '开始'
  const done = store.send()
  store.select(null)
  store.draft = '另一条'
  await store.send()
  await new Promise(resolve=>setImmediate(resolve))
  store.stop()
  await done
  assert.equal(count,1)
  assert.equal(store.sessions[0].turns[0].answer,'回答')
  assert.match(store.sessions[0].turns[0].notice,/停止接收/)
  assert.equal(store.draft,'另一条')
  assert.equal(store.pending,null)
})
