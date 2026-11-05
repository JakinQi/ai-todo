<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ChevronDown, RefreshCw, Repeat2 } from '@lucide/vue'
import { listRecurrences } from '../../services/planning'
import RecurrencePanel from './RecurrencePanel.vue'

const emit = defineEmits(['changed'])
const rules = ref([])
const open = ref(false)
const loading = ref(false)
const error = ref('')
let generation = 0
let timer
const statusLabels = { ACTIVE: '生效中', PAUSED: '已暂停', STOPPED: '已停止' }
async function refresh() {
  const id = ++generation
  loading.value = true
  try {
    const result = await listRecurrences()
    if (id !== generation) return
    rules.value = result
    error.value = ''
  } catch (e) {
    if (id === generation) error.value = e.message
  } finally {
    if (id === generation) loading.value = false
  }
}
function afterWrite(event) {
  if (!event.detail.path.includes('recurrence')) return
  window.clearTimeout(timer)
  timer = window.setTimeout(refresh, 100)
}
function changed(result) { emit('changed', result); void refresh() }
onMounted(() => { void refresh(); window.addEventListener('ai-todo:write', afterWrite); window.addEventListener('focus', refresh) })
onBeforeUnmount(() => { generation++; window.clearTimeout(timer); window.removeEventListener('ai-todo:write', afterWrite); window.removeEventListener('focus', refresh) })
</script>
<template>
  <section class="recurrence-manager">
    <header><button class="recurrence-manager-toggle" type="button" :aria-expanded="open" @click="open = !open"><Repeat2 :size="16" /><span>个人重复计划</span><small>{{ rules.length }}</small><ChevronDown :size="15" :class="{ rotated: open }" /></button><button class="icon-button" type="button" aria-label="刷新重复计划" title="刷新重复计划" :disabled="loading" @click="refresh"><RefreshCw :size="14" /></button></header>
    <p v-if="error" class="notice error" role="alert">{{ error }}</p>
    <template v-if="open"><p v-if="loading" role="status">正在读取重复计划…</p><p v-else-if="!rules.length" class="lifecycle-empty">暂无重复计划。</p><article v-for="rule in rules" :key="rule.id" class="recurrence-rule"><div><strong>{{ rule.title }}</strong><small>{{ rule.label }} · {{ statusLabels[rule.status] }} · {{ rule.startDate }} 起</small></div><RecurrencePanel :rule-id="rule.id" @changed="changed" /></article></template>
  </section>
</template>
