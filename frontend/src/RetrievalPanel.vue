<script setup lang="ts">
import { computed, ref } from 'vue'
import { BookOpen, ChevronRight, FileText, GitMerge, Wrench, X } from 'lucide-vue-next'
import type { Trace, Evidence } from './api'

const props = defineProps<{ trace: Trace }>()
const panel = ref<HTMLDialogElement>()
const ranking = ref(false)
const focus = ref<Evidence>()
const selected = computed(() => props.trace.rows.filter(r => r.selected).sort((a,b) => a.selected! - b.selected!))
const candidates = computed(() => [...props.trace.rows].sort((a,b) => (a.fusionRank ?? Infinity) - (b.fusionRank ?? Infinity)))
const sourceCount = computed(() => new Set(selected.value.map(row => row.file)).size)
const rerankLabel: Record<string,string> = {
  disabled: '精排未启用', skipped: '候选不足两条，跳过精排',
  fallback: '精排失败，回退到融合顺序', applied: '已按精排分数筛选',
  below: '全部低于阈值，保留得分最高的候选',
}
function route(field: 'vector' | 'bm25') {
  const status = props.trace[field]
  if (status !== 'ok') return ({ disabled: '关闭', failed: '失败' } as Record<string,string>)[status] ?? '无记录'
  return props.trace.rows.filter(r => field === 'vector' ? r.vectorRank : r.bm25Rank).length + ' 条'
}
function open(showRanking: boolean) {
  ranking.value = showRanking
  focus.value = undefined
  panel.value?.showModal()
}
function snippet(row: Evidence) {
  return row.text.startsWith(row.file + '\n') ? row.text.slice(row.file.length + 1) : row.text
}
</script>

<template>
  <div class="trace-actions">
    <button @click="open(false)"><BookOpen :size="15" />参考资料 · {{ selected.length }} 个片段</button>
    <button @click="open(true)"><GitMerge :size="15" />检索过程<ChevronRight :size="14" /></button>
    <button v-if="trace.tools.length" @click="open(true)"><Wrench :size="14" />工具 · {{ trace.tools.length }}</button>
  </div>
  <dialog ref="panel" aria-label="本轮检索" @click.self="panel?.close()">
    <section>
      <header><h2>本轮检索</h2><button class="icon" aria-label="关闭检索" @click="panel?.close()"><X /></button></header>
      <div class="tabs">
        <button :class="{ active: !ranking }" @click="ranking = false">参考资料</button>
        <button :class="{ active: ranking }" @click="ranking = true">检索过程</button>
      </div>
      <div v-if="!ranking">
        <p v-if="selected.length">本轮提供给模型的 {{ selected.length }} 个片段，来自 {{ sourceCount }} 个来源。模型可能只使用其中一部分，未标注逐句引用。</p>
        <p v-else>本轮没有返回参考片段。可切换到检索过程检查各路状态。</p>
        <details v-for="(row, i) in selected" :key="i" :open="i === 0">
          <summary><b>{{ row.selected }}</b>{{ row.file }}<small v-if="row.index != null">片段 {{ row.index + 1 }}</small></summary>
          <div class="excerpt">{{ snippet(row) }}</div>
        </details>
      </div>
      <div v-else>
        <h3>双路召回与融合</h3>
        <div class="routes">
          <span>向量召回<strong>{{ route('vector') }}</strong></span>
          <span>BM25<strong>{{ route('bm25') }}</strong></span>
          <span>RRF 保留<strong>{{ trace.rows.filter(r => r.fusionRank).length }} 条</strong></span>
          <span>最终入选<strong>{{ selected.length }} 条</strong></span>
        </div>
        <p>每路按文本去重。各路排名从 1 开始，每次命中贡献 1 / ({{ trace.k }} + 排名)，相加得到 RRF 分数。</p>
        <h3>候选排序</h3>
        <p>{{ rerankLabel[trace.rerank] || '未记录精排状态' }}<template v-if="trace.threshold != null">，阈值 {{ trace.threshold }}</template>。点击候选查看片段。</p>
        <div v-if="candidates.length" class="scroll">
          <table>
            <thead><tr><th>候选 / 融合排名</th><th>向量</th><th>BM25</th><th>RRF</th><th>精排分</th><th>入选</th></tr></thead>
            <tbody>
              <tr v-for="(row,i) in candidates" :key="i" :class="{ chosen: focus === row }" @click="focus = row">
                <td><button :title="row.file" @click="focus = row">{{ row.fusionRank ?? '–' }} · {{ row.file }}<template v-if="row.index != null"> #{{ row.index + 1 }}</template></button></td>
                <td>{{ row.vectorRank ?? '–' }}</td><td>{{ row.bm25Rank ?? '–' }}</td>
                <td>{{ row.rrf?.toFixed(5) ?? '–' }}</td><td>{{ row.score?.toFixed(4) ?? '–' }}</td>
                <td><b v-if="row.selected">{{ row.selected }}</b><template v-else>–</template></td>
              </tr>
            </tbody>
          </table>
        </div>
        <small>向量与 BM25 列为排名，入选列为最终顺序。横线表示没有对应数据。</small>
        <div v-if="focus" class="excerpt"><strong><FileText :size="15" /> {{ focus.file }}</strong>{{ snippet(focus) }}</div>
        <h3 v-if="trace.tools.length">已执行工具</h3>
        <p v-for="(name,i) in trace.tools" :key="i">{{ i + 1 }} · {{ name }}</p>
      </div>
    </section>
  </dialog>
</template>

<style scoped>
.trace-actions { margin-top: 12px; display: flex; flex-wrap: wrap; gap: 5px 14px }
.trace-actions button { font-size: 13px; gap: 5px; color: #385fa8; padding: 3px 0 }
dialog { width: min(630px,100vw); height: 100dvh; max-width: 100vw; max-height: 100dvh; margin: 0 0 0 auto; border: 0; border-radius: 0; padding: 0; font-size: 14px }
section { min-height: 100%; padding: 22px clamp(15px,4vw,28px) }
.tabs { display: flex; gap: 24px; border-bottom: 1px solid var(--line); margin-bottom: 18px }
.tabs button { color: var(--muted); padding: 10px 0; border-radius: 0; border-bottom: 2px solid transparent }
.tabs .active { color: var(--blue); border-color: var(--blue); font-weight: 600 }
h3 { margin: 24px 0 9px }
details { border-bottom: 1px solid var(--line); padding: 14px 0 }
summary { cursor: pointer; font-weight: 600 }
summary small { font-weight: 400; margin-left: 9px }
b { display: inline-block; text-align: center; background: var(--wash); color: #245ad3; border-radius: 6px; min-width: 23px; margin-right: 7px }
.excerpt { padding: 14px 16px; background: #f5f8fd; border-radius: 9px; white-space: pre-wrap; line-height: 1.85; margin: 12px 0; max-height: 50vh; overflow: auto }
.excerpt strong { display: block; margin-bottom: 8px }
.routes { display: grid; grid-template-columns: repeat(4,1fr); background: #f4f7ff; padding: 14px 5px; border-radius: 10px }
.routes span { color: var(--muted); font-size: 12px; text-align: center }
.routes strong { display: block; font-size: 16px; color: var(--ink); margin-top: 3px }
.scroll { overflow-x: auto; margin: 10px 0 }
table { width: 100%; border-collapse: collapse; font-size: 13px; font-variant-numeric: tabular-nums }
th, td { text-align: left; padding: 10px 6px; white-space: nowrap; border-bottom: 1px solid var(--line) }
th { background: #f5f7fb; font-weight: 500; color: #536581 }
tbody tr { cursor: pointer }
tbody tr:hover, .chosen { background: var(--wash) }
td button { display: block; text-overflow: ellipsis; overflow: hidden; max-width: 175px; color: #2c5fc6 }
</style>
