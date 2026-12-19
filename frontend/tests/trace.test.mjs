import test from 'node:test'
import assert from 'node:assert/strict'
import { answer } from '../src/api.ts'

const report = { rows: [], tools: ['time'] }
const request = { sessionId: 123, prompt: '问题' }
const signal = new AbortController().signal

test('stream decodes escaped Markdown with a separate final trace', async t => {
  const text = '中文\n  代码'
  const wire = [{answer:text}, {trace:report}].map(data => 'data:' + JSON.stringify(data) + '\n\n').join('')
  const body = new ReadableStream({start(c){
    for (const b of new TextEncoder().encode(wire)) c.enqueue(Uint8Array.of(b))
    c.close()
  }})
  t.mock.method(globalThis,'fetch', async () => new Response(body,{headers:{'Content-Type':'text/event-stream'}}))
  let content = ''
  assert.deepEqual(await answer(request,true,signal,s=>{content+=s}),report)
  assert.equal(content,text)
})

test('no silent success on missing final trace or stream errors', async t => {
  const frames = ['{"answer":"abc"}','{"answer":null,"trace":null}']
  t.mock.method(globalThis,'fetch',async()=>new Response('data:'+frames.shift()+'\n\n',{headers:{'Content-Type':'text/event-stream'}}))
  await assert.rejects(answer(request,true,signal,()=>{}),/接收中断/)
  await assert.rejects(answer(request,true,signal,()=>{}),/未完成/)
})

test('plain answer reports business errors and accepts empty source lists',async t=>{
  const responses = [{code:40003},{answer:'你好',trace:report}]
  t.mock.method(globalThis,'fetch',async()=>Response.json(responses.shift()))
  await assert.rejects(answer(request,false,signal,()=>{}),/敏感词/)
  assert.deepEqual(await answer(request,false,signal,()=>{}),report)
})
