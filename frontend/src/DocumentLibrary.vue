<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { FileText, RefreshCw, Search, Trash2, Upload } from 'lucide-vue-next'
import { describeError } from './api'
import { listDocuments, removeDocument, uploadDocument, type KnowledgeDocument, type Library } from './documents'

const emit = defineEmits<{ busy: [value: boolean] }>()
const library = ref<Library>()
const loading = ref(false)
const query = ref('')
const error = ref('')
const message = ref('')
const busy = ref(false)
const selected = ref<File>()
const deleting = ref<KnowledgeDocument>()
const input = ref<HTMLInputElement>()
const labels = { ready: '已向量化', processing: '处理中', failed: '索引异常', legacy: '历史来源' }
const rows = computed(() => library.value?.items.filter(item =>
  item.name.toLowerCase().includes(query.value.trim().toLowerCase())) ?? [])
function size(bytes: number) {
  return bytes < 1024 ? bytes + ' B' : (bytes / 1024).toFixed(1) + ' KB'
}
async function refresh() {
  if (loading.value) return
  loading.value = true
  try {
    library.value = await listDocuments()
  } catch (e) {
    library.value = undefined
    error.value = describeError(e)
  } finally { loading.value = false }
}
function reset() {
  error.value = message.value = ''
  selected.value = deleting.value = undefined
}
function choose() {
  const file = input.value?.files?.[0]
  if (!file) return
  reset()
  input.value!.value = ''
  if (!/\.(md|txt)$/i.test(file.name) || !file.size || file.size > 65536) {
    error.value = '请选择非空的 Markdown 或 TXT 文件，最大 64 KB。'
    return
  }
  selected.value = file
}
async function confirm() {
  if (busy.value || loading.value) return
  busy.value = true
  emit('busy', true)
  error.value = message.value = ''
  try {
    if (selected.value) {
      const item = await uploadDocument(selected.value)
      message.value = item.name + ' 已入库，共 ' + item.chunks + ' 个片段。'
    } else if (deleting.value?.id) {
      await removeDocument(deleting.value.id)
      message.value = '已删除文档和关联向量。'
    }
    query.value = ''
  } catch (e) {
    error.value = describeError(e)
  } finally {
    selected.value = deleting.value = undefined
    await refresh()
    busy.value = false
    emit('busy', false)
  }
}
onMounted(refresh)
</script>

<template>
  <section class="library">
    <div class="bar">
      <label><Search :size="15"/><input v-model="query" type="search" aria-label="搜索文档" placeholder="搜索文档名称"></label>
      <button class="icon" title="刷新列表" aria-label="刷新列表" :disabled="loading || busy" @click="reset(); refresh()"><RefreshCw /></button>
      <input ref="input" type="file" accept=".md,.txt" hidden @change="choose">
      <button class="primary" :disabled="!library?.enabled || busy || loading" @click="input?.click()"><Upload />上传文档</button>
    </div>
    <p v-if="library && !library.enabled" class="warning">当前为只读模式。后端启用 RAG_DOCUMENTS_ENABLED 后可上传和删除。</p>
    <p v-else-if="library">支持 UTF-8 的 .md 或 .txt 文件，每份最多 64 KB、32 个片段。</p>
    <div v-if="selected || deleting" class="review">
      <strong>{{ selected ? selected.name + ' · ' + size(selected.size) : '删除「' + deleting?.name + '」？' }}</strong>
      <p v-if="selected">原文将保存在本地数据库，内容将发送给向量模型，可能产生费用。请确认有权使用。</p>
      <p v-else>原文和关联向量将永久删除。历史对话中的参考片段和模型会话记忆仍会保留。</p>
      <footer>
        <button :disabled="busy" @click="reset">取消</button>
        <button :class="selected ? 'primary' : 'danger'" :disabled="busy" @click="confirm">
          {{ selected ? (busy ? '正在上传并向量化…' : '确认上传') : (busy ? '正在删除…' : '确认删除') }}
        </button>
      </footer>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="message" class="success" role="status">{{ message }}</p>
    <div class="entries">
      <div v-if="loading" class="blank">正在读取知识库…</div>
      <div v-else-if="library && !rows.length" class="blank">{{ query ? '没有匹配的文档' : '暂无文档，上传后即可用于问答' }}</div>
      <div v-for="row in rows" v-else :key="row.id || 'legacy-' + row.name" class="entry">
        <FileText :size="20" />
        <div class="details"><b>{{ row.name }}</b>
          <small>{{ row.chunks }} 个片段<template v-if="row.bytes"> · {{ size(row.bytes) }}</template><template v-if="row.created"> · {{ new Date(row.created).toLocaleString('zh-CN', { hour12: false }) }}</template></small>
        </div>
        <span :class="row.status">{{ labels[row.status] }}</span>
        <button v-if="row.id && library?.enabled" class="icon remove" :aria-label="'删除 ' + row.name" title="删除文档" :disabled="busy || row.status === 'processing'" @click="reset(); deleting = row"><Trash2 /></button>
        <small v-else>只读</small>
      </div>
    </div>
    <small>历史来源按文件名汇总，无法单独删除。上传或删除后，建议在新对话中验证回答。</small>
  </section>
</template>

<style scoped>
.library { font-size: 14px }
.bar, .entry, label { display: flex; align-items: center; gap: 10px }
label { flex: 1; position: relative; min-width: 0 }
label svg { position: absolute; top: 12px; left: 12px; color: var(--muted) }
.bar label { margin: 0 }
.bar input[type=search] { padding: 7px 6px 7px 34px; margin: 0; min-width: 0 }
input[hidden] { display: none }
.bar .primary { padding: 8px 14px; flex-shrink: 0 }
.library p { font-size: 13px; margin: 10px 0 }
.entries { max-height: 42vh; overflow: auto; margin: 16px 0; border-block: 1px solid var(--line) }
.entry { gap: 13px; padding: 15px 6px }
.entry + .entry { border-top: 1px solid var(--line) }
.entry > svg { color: var(--blue) }
.details { flex: 1; min-width: 0 }
.details b { font-weight: 600 }
.details small { display: block; margin-top: 3px }
.entry span { font-size: 12px; color: var(--muted) }
.entry .ready { color: #157450 }
.entry .failed, .remove:hover:not(:disabled) { color: #bc3434 }
.entry .processing { color: var(--blue) }
.blank { text-align: center; padding: 42px 0; color: var(--muted) }
.review { padding: 14px; background: #f5f8ff; border-radius: 10px }
.review footer { margin-top: 8px }
@media(max-width:550px) {
  .entry { gap: 7px; padding-inline: 0 }
  .entry > svg { display: none }
  .bar { gap: 4px }
  .bar .primary { padding: 8px }
}
</style>
