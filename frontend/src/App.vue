<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  ArrowDown, ArrowUpRight, BookOpen, BookPlus, Check, ChevronRight, CircleHelp, Copy,
  Ellipsis, FolderOpen, FileCheck2, History, Info, Layers3, MessageSquare, MessageSquareText, Monitor,
  Download, PanelLeftClose, PanelLeftOpen, PanelLeft, Pencil, Plus, Search, Send, Square, Trash2, UserRound, X, Zap,
} from 'lucide-vue-next'
import { useSessions, type Session } from './sessions'
import { downloadSession } from './export'
import Answer from './Answer.vue'
import DocumentLibrary from './DocumentLibrary.vue'
import KnowledgeForm from './KnowledgeForm.vue'

const store = useSessions()
const prompts = [
  { icon: Layers3, label: '技术栈', text: '项目使用什么 Java 版本？' },
  { icon: FileCheck2, label: '测试范围', text: '离线测试能证明什么？' },
  { icon: CircleHelp, label: '项目体验', text: '项目是否已有在线 Demo？' },
]
const search = ref('')
const searching = ref(false)
const finder = ref<HTMLInputElement>()
const drawer = ref(false)
const collapsed = ref(false)
const revision = ref('')
try { collapsed.value = localStorage.getItem('zhishu:collapsed') === '1' } catch { /* optional preference */ }
function toggleSidebar() {
  collapsed.value = !collapsed.value
  try { localStorage.setItem('zhishu:collapsed', collapsed.value ? '1' : '0') } catch { /* session only */ }
}
function editQuestion(prompt: string) {
  revision.value = prompt
  open('编辑问题')
  nextTick(() => dialog.value?.querySelector('textarea')?.focus())
}
function submitRevision() {
  if (store.pending !== null || !revision.value.trim() || revision.value.length > 8000) return
  close()
  atBottom.value = true
  void store.send(revision.value)
  nextTick(bottom)
}
function exportChat(session: Session) {
  try { downloadSession(session) }
  catch { notify('导出失败，请尝试复制对话') }
}
const menu = ref<Session>()
const position = ref({ left: '0px', top: '0px' })
const input = ref<HTMLTextAreaElement>()
const feed = ref<HTMLElement>()
const atBottom = ref(true)
const dialog = ref<HTMLDialogElement>()
const target = ref<Session>()
const title = ref('')
const modal = ref<'知识库' | '编辑问题' | '关于知枢' | '知识录入' | '重命名对话' | '删除对话' | ''>('')
const writing = ref(false)
const toast = ref('')
let timer: ReturnType<typeof setTimeout>
const busy = computed(() => store.pending !== null && store.activeId === store.pending)
const groups = computed(() => {
  const today = new Date().setHours(0, 0, 0, 0)
  const query = search.value.trim().toLowerCase()
  const matches = (s: string) => s.toLowerCase().includes(query)
  const map = new Map<string, Session[]>()
  for (const session of store.sessions) {
    if (!matches(session.title) && !session.turns.some(t => matches(t.prompt) || matches(t.answer))) continue
    const diff = (today - new Date(session.updated).setHours(0, 0, 0, 0)) / 86400000
    const label = diff <= 0 ? '今天' : diff === 1 ? '昨天' : diff < 7 ? '近 7 天' : '更早'
    if (!map.has(label)) map.set(label, [])
    map.get(label)!.push(session)
  }
  return map
})
function notify(text: string) {
  toast.value = text
  clearTimeout(timer)
  timer = setTimeout(() => { toast.value = '' }, 2400)
}
async function copy(text: string) {
  try { await navigator.clipboard.writeText(text); notify('已复制到剪贴板') }
  catch { notify('复制失败，请选中文字手动复制') }
}
function copySession(session: Session) {
  copy(session.turns.map(t => '我：' + t.prompt + '\n\n知枢：' + t.answer + (t.notice ? '\n' + t.notice : '')).join('\n\n'))
}
function showMenu(event: MouseEvent, session: Session) {
  const box = (event.currentTarget as HTMLElement).getBoundingClientRect()
  position.value = { left: Math.min(box.left, innerWidth - 198) + 'px', top: Math.max(6, Math.min(box.bottom + 4, innerHeight - 188)) + 'px' }
  menu.value = menu.value === session ? undefined : session
}
function open(kind: typeof modal.value, session?: Session) {
  toast.value = ''
  modal.value = kind
  target.value = session
  title.value = session?.title ?? ''
  nextTick(() => {
    dialog.value?.showModal()
    dialog.value?.querySelector('input')?.select()
  })
}
function close() {
  if (writing.value) return
  dialog.value?.close()
  modal.value = ''
}
function select(id: number | null) {
  store.select(id)
  if (id === null) {
    store.draft = ''
    searching.value = false
    search.value = ''
  }
  drawer.value = false
  nextTick(() => { bottom(); input.value?.focus() })
}
function toggleSearch() {
  searching.value = !searching.value
  search.value = ''
  nextTick(() => finder.value?.focus())
}
function bottom() {
  if (feed.value) feed.value.scrollTop = feed.value.scrollHeight
  atBottom.value = true
}
function scroll() {
  const el = feed.value!
  atBottom.value = el.scrollHeight - el.scrollTop - el.clientHeight < 64
}
function fill(text: string) {
  store.draft = text
  input.value?.focus()
}
function submit() {
  if (store.pending !== null) return
  if (!store.draft.trim()) return notify('请输入问题')
  if (store.draft.trim().length > 8000) return notify('问题请控制在 8000 字以内')
  atBottom.value = true
  void store.send()
  nextTick(bottom)
}
function onKey(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing && e.keyCode !== 229) {
    e.preventDefault()
    if (!e.repeat) submit()
  }
}
function escape(e: KeyboardEvent) {
  if (e.key !== 'Escape' || modal.value) return
  if (menu.value) menu.value = undefined
  else if (searching.value) toggleSearch()
  else drawer.value = false
}
watch(() => store.draft, () => {
  const el = input.value!
  el.style.height = 'auto'
  el.style.height = el.scrollHeight + 'px'
}, { flush: 'post' })
watch(() => [store.current?.turns.at(-1)?.answer, store.pending], () => {
  if (atBottom.value) bottom()
}, { flush: 'post' })
function savePartial() {
  if (store.pending !== null) store.save()
}
onMounted(() => {
  bottom()
  window.addEventListener('pagehide', savePartial)
  window.addEventListener('keydown', escape)
})
onUnmounted(() => {
  clearTimeout(timer)
  window.removeEventListener('pagehide', savePartial)
  window.removeEventListener('keydown', escape)
})
</script>

<template>
  <div class="workspace" :class="{ collapsed }" @click="menu = undefined">
    <div v-if="drawer" class="veil" @click="drawer = false"></div>
    <aside :class="{ shown: drawer }">
      <nav>
        <div class="brand"><img src="/zhishu.svg" alt="" width="38"><div><strong>知枢</strong><small>企业知识问答 Agent</small></div></div>
        <button class="selected" @click="drawer = false; input?.focus()"><MessageSquareText />对话</button>
        <button @click="open('知识库')"><FolderOpen />知识库</button>
        <button @click="open('知识录入')"><BookPlus />知识录入</button>
        <button @click="open('关于知枢')"><Info />关于知枢</button>
        <button class="local" @click="open('关于知枢')"><Monitor />本地会话<ChevronRight :size="14" /></button>
      </nav>
      <section class="history">
        <button class="primary create" @click="select(null)"><Plus />新建对话</button>
        <div class="history-title">历史对话<button class="icon" :aria-label="searching ? '关闭搜索' : '搜索对话'" @click="toggleSearch"><X v-if="searching" /><Search v-else /></button></div>
        <input v-if="searching" ref="finder" v-model="search" type="search" aria-label="搜索本地对话" placeholder="搜索标题或内容">
        <div v-if="!groups.size" class="empty">
          <History :size="26" /><b>{{ search ? '未找到相关对话' : '暂无历史对话' }}</b>
          {{ search ? '试试其他关键词' : '发送问题后，对话会保存在这里' }}
        </div>
        <div class="list" @scroll="menu = undefined">
          <section v-for="[name, items] in groups" :key="name">
            <h3>{{ name }}</h3>
            <div v-for="s in items" :key="s.id" class="item" :class="{ active: s.id === store.activeId }">
              <button :title="s.title" @click="select(s.id)"><MessageSquare :size="15" /><span>{{ s.title }}</span><i v-if="store.pending === s.id"></i></button>
              <button class="icon" aria-label="对话菜单" @click.stop="showMenu($event, s)"><Ellipsis /></button>
            </div>
          </section>
        </div>
      </section>
    </aside>

    <main>
      <header>
        <button aria-label="展开导航" class="icon mobile" @click="drawer = true"><PanelLeft /></button>
        <button class="icon desktop" :aria-label="collapsed ? '展开侧栏' : '收起侧栏'" :title="collapsed ? '展开侧栏' : '收起侧栏'" @click="toggleSidebar">
          <PanelLeftOpen v-if="collapsed" /><PanelLeftClose v-else />
        </button>
        <button class="icon quick-new" aria-label="快速新建对话" title="新建对话" @click="select(null)"><Plus /></button>
        <h1 :title="store.current?.title">{{ store.current?.title || '新对话' }}</h1>
        <template v-if="store.current">
          <button class="icon" title="复制对话" :disabled="busy" aria-label="复制对话" @click="copySession(store.current)"><Copy /></button>
          <button class="icon" aria-label="更多操作" @click.stop="showMenu($event, store.current)"><Ellipsis /></button>
        </template>
        <button v-else class="icon" title="关于知枢" aria-label="关于知枢" @click="open('关于知枢')"><Info /></button>
      </header>
      <div v-if="store.storageError" class="error" role="alert">{{ store.storageError }}</div>
      <div ref="feed" class="feed" @scroll="scroll">
        <section v-if="!store.current" class="welcome">
          <div class="constellation" aria-hidden="true">
            <svg viewBox="0 0 340 100" fill="none">
              <path d="M20 56H94L110 40H234L251 57H322M61 19H107L138 52H204L230 22H276M88 85H120L154 52H190L221 83H268" stroke="#cbdcff" stroke-width="1.4"/>
              <g fill="#8cb2ff"><circle cx="61" cy="19" r="3"/><circle cx="88" cy="85" r="3"/><circle cx="276" cy="22" r="3"/><circle cx="268" cy="83" r="3"/></g>
            </svg>
            <BookOpen /><img src="/zhishu.svg" alt="" width="66"><MessageSquareText />
          </div>
          <h2>你好，我是<span>知枢</span></h2>
          <p>向我提问，一起从企业知识库中寻找答案。</p>
          <div class="suggestions">
            <button v-for="p in prompts" :key="p.label" @click="fill(p.text)">
              <span><component :is="p.icon" :size="18" />{{ p.label }}<ArrowUpRight :size="16" /></span>
              {{ p.text }}
            </button>
          </div>
        </section>
        <section v-else class="thread" :key="store.activeId ?? 0">
          <article v-for="(t, i) in store.current.turns" :key="i">
            <div class="question-row">
              <button class="icon edit" aria-label="编辑问题" title="编辑后在新对话中发送" @click="editQuestion(t.prompt)"><Pencil :size="15" /></button>
              <div class="question"><UserRound :size="18" />{{ t.prompt }}</div>
            </div>
            <Answer :turn="t" :busy="busy && i === store.current.turns.length - 1" @copy="copy" />
          </article>
        </section>
      </div>
      <div class="bottom">
        <button v-if="!atBottom" class="jump icon" aria-label="回到底部" @click="bottom"><ArrowDown /></button>
        <div class="composer">
          <textarea ref="input" v-model="store.draft" rows="1" aria-label="输入问题" placeholder="输入问题，或从企业知识库中进行提问…" @keydown="onKey"></textarea>
          <div class="tools">
            <button class="mode" role="switch" :aria-checked="store.streaming" :disabled="store.pending !== null" @click="store.streaming = !store.streaming; store.save()">
              <Zap :size="15" />流式回答<span></span>
            </button>
            <small v-if="store.draft.length > 7500" :class="{ error: store.draft.length > 8000 }">{{ store.draft.length }} / 8000</small>
            <small v-else>Enter 发送 · Shift + Enter 换行</small>
            <button v-if="busy" class="primary send" aria-label="停止接收" title="停止接收" @click="store.stop"><Square fill="currentColor" :size="15" /></button>
            <button v-else class="primary send" aria-label="发送" title="发送" :disabled="!store.draft.trim() || store.pending !== null" @click="submit"><Send :size="18" /></button>
          </div>
        </div>
        <button v-if="store.pending && !busy" class="return" @click="select(store.pending)">另一对话正在接收回答，点击返回</button>
        <small v-else>内容由 AI 生成，请核实重要信息</small>
      </div>
    </main>

    <div v-if="menu" class="menu" :style="position">
      <button @click="open('重命名对话', menu)"><Pencil />重命名</button>
      <button :disabled="menu.id === store.pending" @click="exportChat(menu)"><Download />导出 Markdown</button>
      <button :disabled="menu.id === store.pending" @click="copySession(menu)"><Copy />复制对话</button>
      <button class="error" :disabled="menu.id === store.pending" @click="open('删除对话', menu)"><Trash2 />删除对话</button>
    </div>
    <dialog ref="dialog" :class="{ libraryDialog: modal === '知识库' }"  @cancel.prevent="close">
      <header><h2>{{ modal }}</h2><button class="icon" aria-label="关闭" :disabled="writing" @click="close"><X /></button></header>
      <form v-if="modal === '编辑问题'" @submit.prevent="submitRevision">
        <textarea v-model="revision" aria-label="修改问题" rows="6" maxlength="8000"></textarea>
        <p>发送后将创建独立对话，不携带原对话的上下文。原记录和草稿都会保留。</p>
        <p v-if="store.pending !== null" class="warning">请等待当前回答结束或先停止接收。</p>
        <footer>
          <button type="button" @click="close">取消</button>
          <button class="primary" :disabled="store.pending !== null || !revision.trim() || revision.length > 8000">在新对话中发送</button>
        </footer>
      </form>
      <DocumentLibrary v-if="modal === '知识库'" @busy="writing = $event" />
      <KnowledgeForm v-if="modal === '知识录入'" @busy="writing = $event" @close="close" />
      <div v-if="modal === '关于知枢'">
        <h3>知枢 · 企业知识问答 Agent</h3>
        <p>基于知识库检索与大语言模型回答问题。关闭「流式回答」后，将一次显示完整回答。</p>
        <h3>本地记录与会话记忆</h3>
        <p>对话和本轮检索片段保存在当前浏览器。删除知识库文档不会清除历史片段。删除本地记录不会清除服务端记忆。模型窗口最多 20 条消息，Redis 默认有效期为 1 小时，具体以服务端配置为准。</p>
        <p>提问和相关知识可能发送给模型服务，请勿输入密钥或未经授权的敏感资料。</p>
      </div>
      <form v-if="modal === '重命名对话' && target" @submit.prevent="store.rename(target, title); close()">
        <input v-model="title" maxlength="100" aria-label="对话名称" required>
        <footer><button type="button" @click="close">取消</button><button class="primary" :disabled="!title.trim()"><Check />保存</button></footer>
      </form>
      <div v-if="modal === '删除对话' && target">
        <p>确定从此浏览器删除「{{ target.title }}」？本地记录无法恢复，服务端会话记忆不会被清除。</p>
        <footer><button @click="close">取消</button><button class="danger" @click="store.remove(target.id); close()">删除本地记录</button></footer>
      </div>
    </dialog>
    <div v-if="toast" class="toast" role="status">{{ toast }}</div>
  </div>
</template>
