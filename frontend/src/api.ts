export interface Question { prompt: string; sessionId: number }
export interface Evidence {
  file: string
  text: string
  index: number | null
  vectorRank: number | null
  bm25Rank: number | null
  fusionRank: number | null
  selected: number | null
  rrf: number | null
  score: number | null
}
export interface Trace {
  vector: string
  bm25: string
  k: number
  rerank: string
  threshold: number | null
  rows: Evidence[]
  tools: string[]
}
export interface Knowledge { question: string; answer: string; sourceName?: string }

export class RequestError extends Error {}

export function describeError(error: unknown) {
  if (error instanceof RequestError) return error.message
  if (error instanceof DOMException && error.name === 'TimeoutError') return '请求超时，请检查后端状态。'
  return '连接中断，请检查网络和本地后端服务。'
}

async function post(path: string, payload: object, signal: AbortSignal, stream = false) {
  const response = await fetch('/api/' + path, {
    method: 'POST', signal, body: JSON.stringify(payload),
    headers: {
      'Content-Type': 'application/json',
      'X-Zhishu-Local': '1',
      Accept: path === 'answer' ? 'application/json' : stream ? 'text/event-stream, application/json;q=0.8' : 'text/plain, application/json;q=0.8',
    },
  })
  const type = response.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase()
  if (response.status === 403 && path === 'insert') {
    throw new RequestError('后端未开放知识写入（403），请联系本机维护者。')
  }
  if (type === 'application/json' || type?.endsWith('+json')) {
    if (path === 'answer' && response.ok && type === 'application/json') return response
    const body = await response.json().catch(() => null)
    const code = Number(body?.code)
    if (code === 40003) throw new RequestError('问题包含敏感词，请修改后再发送。')
    if (code === 40000 || code === 50003) throw new RequestError('参数校验失败，请检查提交内容。')
    if (Number.isInteger(code) && code > 0) throw new RequestError('后端处理失败（' + code + '），请检查服务日志。')
    if (response.ok) throw new RequestError('收到非预期的 JSON 响应，请检查接口配置。')
  }
  if ([502, 503, 504].includes(response.status)) {
    throw new RequestError('问答服务暂不可用（HTTP ' + response.status + '），请检查后端是否启动。')
  }
  if (!response.ok) {
    throw new RequestError('请求失败（HTTP ' + response.status + '），请检查后端服务与代理地址。')
  }
  if (type !== (stream ? 'text/event-stream' : 'text/plain') || !response.body) {
    throw new RequestError('响应格式异常，请检查后端和代理配置。')
  }
  return response
}

// Keep partial UTF-8 characters, incomplete lines and unfinished events separate.
export async function readEvents(body: ReadableStream<Uint8Array>, append: (s: string) => void) {
  const reader = body.getReader()
  const decoder = new TextDecoder('utf-8', { fatal: true })
  let buffer = '', event = '', received = false
  let data: string[] = []
  function line(text: string) {
    if (text === '') {
      if (event === 'error') throw new RequestError('流式回答出错，已保留收到的内容。')
      if (data.length) {
        const piece = data.join('\n')
        append(piece)
        if (piece.trim()) received = true
      }
      data = []
      event = ''
      return
    }
    const colon = text.indexOf(':')
    const field = colon < 0 ? text : text.slice(0, colon)
    const value = colon < 0 ? '' : text.slice(colon + 1).replace(/^ /, '')
    if (field === 'data') data.push(value)
    if (field === 'event') event = value
  }
  try {
    while (true) {
      const { value, done } = await reader.read()
      buffer += decoder.decode(value, { stream: !done })
      let start = 0
      for (let i = 0; i < buffer.length; i++) {
        const ch = buffer[i]
        if (ch !== '\n' && ch !== '\r') continue
        if (ch === '\r' && i === buffer.length - 1 && !done) break
        line(buffer.slice(start, i))
        if (ch === '\r' && buffer[i + 1] === '\n') i++
        start = i + 1
      }
      buffer = buffer.slice(start)
      if (done) break
    }
    if (buffer || data.length || event) throw new RequestError('流式响应不完整，已保留收到的内容。')
    if (!received) throw new RequestError('后端没有返回回答。')
  } finally {
    await reader.cancel().catch(() => {})
    reader.releaseLock()
  }
}

export async function chat(question: Question, stream: boolean, signal: AbortSignal, append: (s: string) => void) {
  const deadline = AbortSignal.timeout(180000)
  const requestSignal = AbortSignal.any([signal, deadline])
  const response = await post(stream ? 'streamChat' : 'chat', { ...question, userId: 1 }, requestSignal, stream)
  if (stream) return readEvents(response.body!, append)
  const answer = await response.text()
  if (!answer.trim()) throw new RequestError('后端没有返回回答。')
  append(answer)
}

export async function answer(question: Question, stream: boolean, signal: AbortSignal, append: (s: string) => void): Promise<Trace> {
  const requestSignal = AbortSignal.any([signal, AbortSignal.timeout(180000)])
  const response = await post(stream ? 'streamAnswer' : 'answer', { ...question, userId: 1 }, requestSignal, stream)
  let report: Trace | undefined
  let received = false
  function consume(raw: string) {
    if (report) throw new RequestError('检索记录之后出现额外数据，回答可能不完整。')
    let frame
    try { frame = JSON.parse(raw) }
    catch { throw new RequestError('问答响应格式异常，请检查后端版本。') }
    if (frame?.code === 40003) throw new RequestError('问题包含敏感词，请修改后再发送。')
    if (typeof frame?.answer === 'string') {
      append(frame.answer)
      if (frame.answer.trim()) received = true
    } else if (!frame?.trace) {
      throw new RequestError('本次回答未完成，请检查输入及后端日志。')
    }
    if (Array.isArray(frame.trace?.rows) && Array.isArray(frame.trace.tools)) report = frame.trace
  }
  if (stream) await readEvents(response.body!, consume)
  else consume(await response.text())
  if (!received) throw new RequestError('后端没有返回回答。')
  if (!report) throw new RequestError('接收中断，未收到完整的检索记录。')
  return report
}

export async function insert(input: Knowledge) {
  const response = await post('insert', input, AbortSignal.timeout(90000))
  const result = (await response.text()).trim()
  if (result.startsWith('插入部分成功：')) return { partial: true, result }
  if (result.startsWith('插入成功：')) return { partial: false, result }
  if (result.startsWith('插入失败：')) throw new RequestError(result)
  throw new RequestError('无法确认写入结果。')
}
