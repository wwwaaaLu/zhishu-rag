<script setup lang="ts">
import { computed } from 'vue'
import { Copy, LoaderCircle } from 'lucide-vue-next'
import 'highlight.js/styles/atom-one-dark.css'
import { renderMarkdown } from './markdown'
import RetrievalPanel from './RetrievalPanel.vue'
import type { Turn } from './sessions'
const props = defineProps<{ turn: Turn; busy: boolean }>()
const emit = defineEmits<{ copy: [value: string] }>()
const html = computed(() => renderMarkdown(props.turn.answer))
function copyCode(e: MouseEvent) {
  const button = (e.target as HTMLElement).closest('button[data-copy]')
  const code = button?.closest('.snippet')?.querySelector('code')
  if (code) emit('copy', code.textContent ?? '')
}
</script>

<template>
  <div class="reply">
    <img src="/zhishu.svg" alt="知枢" width="34" height="34">
    <div class="paper">
      <div v-if="turn.answer" class="markdown" v-html="html" @click="copyCode"></div>
      <div v-if="busy" role="status" class="receiving"><LoaderCircle :size="15" />{{ turn.answer ? '正在接收' : '正在思考…' }}</div>
      <p v-else-if="turn.notice" class="warning" role="status">{{ turn.notice }}</p>
      <RetrievalPanel v-if="turn.trace && !busy" :trace="turn.trace" />
      <button v-if="turn.answer && !busy" class="copy" @click="emit('copy', turn.answer)"><Copy :size="14" />复制回答</button>
    </div>
  </div>
</template>
