import { RequestError } from './api.ts'

export interface KnowledgeDocument {
  id: string | null
  name: string
  bytes: number | null
  chunks: number
  status: 'ready' | 'processing' | 'failed' | 'legacy'
  created: number | null
}
export interface Library { enabled: boolean; items: KnowledgeDocument[] }

async function request(method: string, suffix = '', body?: FormData) {
  const response = await fetch('/api/documents' + suffix, {
    method, body, headers: { 'X-Zhishu-Local': '1' }, cache: 'no-store',
    signal: AbortSignal.timeout(method === 'POST' ? 180000 : 20000),
  })
  if (response.status === 204 && method === 'DELETE') return
  const data = await response.json().catch(() => null)
  if (!response.ok || data?.code) {
    if ([400, 403, 404, 409, 413, 502].includes(response.status) && data?.message && data.code === response.status) {
      throw new RequestError(data.message)
    }
    throw new RequestError('文档服务异常（' + (data?.code || response.status) + '），请检查后端版本与连接。')
  }
  if (!data || (method === 'GET' && !Array.isArray(data.items)) ||
      (method === 'POST' && data.status !== 'ready') || method === 'DELETE') {
    throw new RequestError('无法确认文档状态，请刷新列表。')
  }
  return data
}

export function listDocuments(): Promise<Library> { return request('GET') }
export function uploadDocument(file: File): Promise<KnowledgeDocument> {
  const body = new FormData()
  body.append('file', file)
  return request('POST', '', body)
}
export function removeDocument(id: string): Promise<void> {
  return request('DELETE', '/' + encodeURIComponent(id))
}
