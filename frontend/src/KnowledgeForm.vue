<script setup lang="ts">
import { reactive, ref } from 'vue'
import { describeError, insert } from './api'

const emit = defineEmits<{ busy: [value: boolean]; close: [] }>()
const fields = reactive({ question: '', answer: '', sourceName: '' })
const busy = ref(false)
const result = ref('')
const blocked = ref(false)
const status = ref<'success' | 'warning' | 'error'>('error')
async function submit() {
  if (blocked.value || busy.value || status.value !== 'error') return
  const { question, answer, sourceName } = fields
  const file = sourceName && !sourceName.endsWith('.md') ? sourceName + '.md' : sourceName
  if (!question || !answer) { result.value = '请填写问题和答案。'; return }
  if (file.length > 200 || /^\.|[\\/:*?"<>|]/.test(file)) {
    result.value = '请填写有效的 Markdown 文件名，不含路径，最多 200 个字符。'
    return
  }
  busy.value = true
  emit('busy', true)
  result.value = ''
  try {
    const outcome = await insert({ question, answer, sourceName: file || undefined })
    result.value = outcome.result + (outcome.partial ? '。请勿重复提交。' : '')
    status.value = outcome.partial ? 'warning' : 'success'
  } catch (e) {
    result.value = describeError(e)
    blocked.value = !result.value.startsWith('插入失败')
    if (blocked.value && !result.value.includes('403')) {
      result.value += ' 重试前请核对文件，避免重复写入。'
    }
  } finally {
    busy.value = false
    emit('busy', false)
  }
}
</script>

<template>
  <form @submit.prevent="submit">
    <p>追加到本地 Markdown 文件并更新向量库。需后端已开启知识写入，向量化会调用模型。</p>
    <fieldset :disabled="busy || status !== 'error'">
      <label>问题<input v-model.trim="fields.question" required placeholder="输入一条常见问题"></label>
      <label>答案<textarea v-model.trim="fields.answer" required rows="5" placeholder="填写经过核实的答案"></textarea></label>
      <label>来源文件名（选填）<input v-model.trim="fields.sourceName" placeholder="默认 InfiniteChat.md"></label>
    </fieldset>
    <p v-if="result" role="status" :class="status">{{ result }}</p>
    <footer>
      <button type="button" :disabled="busy" @click="emit('close')">{{ blocked ? '关闭' : status === 'error' ? '取消' : '完成' }}</button>
      <button v-if="!blocked && status === 'error'" class="primary" :disabled="busy">{{ busy ? '正在写入…' : '确认录入' }}</button>
    </footer>
  </form>
</template>
