import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { answer, describeError, type Trace } from './api.ts'

export interface Turn {
  prompt: string
  answer: string
  notice?: string
  trace?: Trace
}
export interface Session {
  id: number
  title: string
  updated: number
  turns: Turn[]
}
const key = 'zhishu:v1:history'

function newId(sessions: Session[]) {
  let id: number
  do {
    const [high, low] = crypto.getRandomValues(new Uint32Array(2))
    id = (high & 0x1fffff) * 2 ** 32 + low
  } while (!id || sessions.some(s => s.id === id))
  return id
}

export const useSessions = defineStore('sessions', () => {
  const sessions = ref<Session[]>([])
  const activeId = ref<number | null>(null)
  const current = computed(() => sessions.value.find(s => s.id === activeId.value))
  const streaming = ref(true)
  const pending = ref<number | null>(null)
  const storageError = ref('')
  const drafts = ref<Record<number, string>>({})
  const draft = computed({
    get: () => drafts.value[activeId.value ?? 0] ?? '',
    set: value => { drafts.value[activeId.value ?? 0] = value },
  })
  let controller: AbortController | null = null
  let corrupt = false
  let snapshot: string | null = null
  try {
    snapshot = localStorage.getItem(key)
    const saved = JSON.parse(snapshot || 'null')
    if (saved) {
      const valid = Array.isArray(saved.sessions) && saved.sessions.every((s: Session) =>
        Number.isSafeInteger(s.id) && s.id > 0 && typeof s.title === 'string' && Number.isFinite(s.updated) &&
        Array.isArray(s.turns) && s.turns.every(t => typeof t.prompt === 'string' && typeof t.answer === 'string'))
      if (!valid) throw new Error()
      sessions.value = saved.sessions
      activeId.value = saved.activeId
      streaming.value = saved.streaming !== false
    }
  } catch {
    corrupt = true
    storageError.value = '无法读取本地历史，已暂停保存。请检查浏览器存储。'
  }

  function save() {
    if (corrupt) return
    try {
      // Avoid overwriting changes saved by another tab.
      if (localStorage.getItem(key) !== snapshot) {
        storageError.value = '其他标签页已更改本地记录，本页更改未保存。请复制所需内容后刷新。'
        return
      }
      const next = JSON.stringify({
        sessions: sessions.value, activeId: activeId.value, streaming: streaming.value,
      })
      localStorage.setItem(key, next)
      snapshot = next
      storageError.value = ''
    } catch {
      storageError.value = '本地存储不可用或已满，最新更改未保存。'
    }
  }

  function select(id: number | null) {
    activeId.value = id
    save()
  }
  function rename(session: Session, title: string) {
    if (title.trim()) session.title = title.trim()
    save()
  }
  function remove(id: number) {
    if (id === pending.value) return
    sessions.value = sessions.value.filter(s => s.id !== id)
    delete drafts.value[id]
    if (id === activeId.value) activeId.value = null
    save()
  }

  async function send(editedPrompt?: string) {
    const prompt = (editedPrompt ?? draft.value).trim()
    if (!prompt || pending.value !== null || prompt.length > 8000) return
    if (editedPrompt === undefined) draft.value = ''
    const previous = editedPrompt === undefined ? current.value : undefined
    const session = previous ?? { id: newId(sessions.value), title: Array.from(prompt).slice(0, 48).join(''), updated: 0, turns: [] }
    session.updated = Date.now()
    sessions.value = [session, ...sessions.value.filter(s => s.id !== session.id)]
    activeId.value = session.id
    const turns = current.value!.turns
    turns.push({ prompt, answer: '', notice: '上次接收中断，回答可能不完整。' })
    const turn = turns[turns.length - 1]
    pending.value = session.id
    controller = new AbortController()
    const signal = controller.signal
    save()
    try {
      turn.trace = await answer({ sessionId: session.id, prompt }, streaming.value, signal, s => { turn.answer += s })
      signal.throwIfAborted()
      delete turn.notice
    } catch (e) {
      turn.notice = signal.aborted ? '已停止接收，服务端可能仍在生成。' : describeError(e)
    } finally {
      pending.value = null
      controller = null
      save()
    }
  }
  function stop() { controller?.abort() }

  return { sessions, current, activeId, draft, pending, streaming, storageError, select, save, rename, remove, send, stop }
})
