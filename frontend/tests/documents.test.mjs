import test from 'node:test'
import assert from 'node:assert/strict'
import { listDocuments, uploadDocument, removeDocument } from '../src/documents.ts'

test('local document client sends multipart and handles 204 deletion', async t => {
  const calls = []
  const replies = [Response.json({ enabled: true, items: [] }),
    Response.json({ status: 'ready', id: 'id' }, { status: 201 }), new Response(null, { status: 204 })]
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    calls.push({url, ...init})
    return replies.shift()
  })
  assert.deepEqual((await listDocuments()).items, [])
  await uploadDocument(new File(['知识'], '测试.md'))
  await removeDocument('id')
  assert.equal(calls[1].body.get('file').name, '测试.md')
  assert.equal(calls[2].url, '/api/documents/id')
  assert.deepEqual(calls.map(c => c.method), ['GET','POST','DELETE'])
  assert.ok(calls.every(c => c.headers['X-Zhishu-Local'] === '1'))
})

test('duplicate, server business error and invalid responses are never reported as success', async t => {
  const replies = [Response.json({ code:409,message:'同名文档' }, {status:409}),
    Response.json({code:50000}), new Response('<html>')]
  t.mock.method(globalThis, 'fetch', async () => replies.shift())
  await assert.rejects(uploadDocument(new File(['a'],'a.txt')), /同名文档/)
  await assert.rejects(removeDocument('id'), /50000/)
  await assert.rejects(listDocuments(), /无法确认/)
})
