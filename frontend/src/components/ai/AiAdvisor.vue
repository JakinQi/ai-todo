<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowUpRight, BrainCircuit, Check, ChevronRight, Copy, History, Maximize2, Minimize2, RefreshCw, SendHorizontal } from '@lucide/vue'
import { advicePreview } from '../../utils/content'

const props = defineProps({
  open: Boolean,
  promptOptions: { type: Array, default: () => [] },
  unfinishedCount: { type: Number, default: 0 },
  isSubmitting: Boolean,
  isValid: Boolean,
  errorMessage: { type: String, default: '' },
  advice: { type: String, default: '' },
  adviceBlocks: { type: Array, default: () => [] },
  history: { type: Array, default: () => [] },
  activeEntryId: { type: String, default: '' },
  copied: Boolean
})
const emit = defineEmits(['open', 'close', 'open-history', 'apply-prompt', 'submit', 'copy', 'select-history'])
const message = defineModel('message', { type: String, default: '' })
const tab = defineModel('tab', { type: String, default: 'plan' })
const messageInputRef = ref(null)
const conversationRef = ref(null)
const fullContentRef = ref(null)
const cardRef = ref(null)
const toggleRef = ref(null)
const selectedEntry = computed(() => props.history.find(entry => entry.id === props.activeEntryId))
const preview = computed(() => advicePreview(props.history[0]?.advice || props.advice))
const latestDate = computed(() => formatHistoryDate(props.history[0]?.createdAt))
const previewText = computed(() => {
  if (props.isSubmitting) return '正在整理你的任务安排…'
  if (props.errorMessage) return '规划暂未完成 · 查看详情'
  return preview.value[0] || (props.unfinishedCount ? `${props.unfinishedCount} 个待办，下一步做什么？` : '今天，想先做什么？')
})
let expansion
let revision = 0
let settled = Promise.resolve()

// Animate the existing shell, preserving its position and the header throughout.
watch(() => props.open, async () => {
  const id = ++revision
  const before = cardRef.value?.getBoundingClientRect()
  expansion?.cancel()
  await nextTick()
  const card = cardRef.value
  if (!card || id !== revision || before == null) return
  const after = card.getBoundingClientRect()
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches || (Math.abs(after.height - before.height) < 1 && Math.abs(after.width - before.width) < 1)) {
    settled = Promise.resolve()
    return
  }
  expansion = card.animate([
    { height: `${before.height}px`, width: `${before.width}px` },
    { height: `${after.height}px`, width: `${after.width}px` }
  ], { duration: 520, easing: 'cubic-bezier(.22,.68,.2,1)' })
  settled = expansion.finished.catch(() => {})
}, { flush: 'pre' })
onBeforeUnmount(() => { revision++; expansion?.cancel() })

function collapse() {
  emit('close')
  nextTick(() => toggleRef.value?.focus({ preventScroll: true }))
}
watch(() => [props.advice, props.isSubmitting, tab.value, props.open], async () => {
  await nextTick()
  if (conversationRef.value) conversationRef.value.scrollTop = 0
  if (fullContentRef.value) fullContentRef.value.scrollTop = 0
})

function formatHistoryDate(value) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('zh-CN', {
    month: 'long', day: 'numeric', hour: '2-digit', minute: '2-digit'
  })
}

defineExpose({ focus: async ({ initial = false } = {}) => {
  await nextTick()
  const id = revision
  await settled
  if (!props.open || id !== revision || (initial && cardRef.value?.clientWidth < 700)) return
  messageInputRef.value?.focus({ preventScroll: true })
  messageInputRef.value?.scrollIntoView({ block: 'nearest' })
} })
</script>

<template>
    <aside ref="cardRef" class="task-assistant-card" :class="{ expanded: open }" aria-labelledby="ai-advisor-title" @keydown.esc="open && (collapse(), $event.stopPropagation())">
      <header class="assistant-card-heading">
        <button ref="toggleRef" class="assistant-toggle" type="button" :aria-expanded="open" aria-controls="ai-studio-panel" :aria-label="open ? '收起 AI 规划' : '展开 AI 规划'" :title="open ? '收起规划' : '展开规划'" @click="open ? collapse() : emit('open')">
          <span class="assistant-card-mark"><RefreshCw v-if="isSubmitting" class="spin-icon" :size="18" /><BrainCircuit v-else :size="18" /></span>
          <strong id="ai-advisor-title" class="assistant-card-title">AI 规划</strong>
          <span class="assistant-inline-preview" :class="{ thinking: isSubmitting, failed: errorMessage }" aria-live="polite">{{ previewText }}</span>
          <Minimize2 v-if="open" class="assistant-resize-icon" :size="15" /><Maximize2 v-else class="assistant-resize-icon" :size="15" />
        </button>
        <button v-if="history.length" class="assistant-history-shortcut" type="button" aria-label="查看 AI 规划历史" :title="latestDate ? `最近规划：${latestDate}` : '查看规划历史'" @click="emit('open-history')"><History :size="15" /><span>{{ history.length }}</span></button>
      </header>

      <div class="assistant-card-stage">
      <div ref="fullContentRef" id="ai-studio-panel" class="assistant-full-content ai-studio-panel" :inert="!open" :aria-hidden="!open">

      <nav class="studio-tabs" aria-label="AI 规划视图">
        <button type="button" :class="{ active: tab === 'plan' }" :aria-pressed="tab === 'plan'" @click="tab = 'plan'">当前建议<ArrowUpRight :size="14" /></button>
        <button type="button" :class="{ active: tab === 'history' }" :aria-pressed="tab === 'history'" @click="tab = 'history'"><History :size="14" />对话记录<span>{{ history.length }}</span></button>
      </nav>

      <section v-if="tab === 'history'" class="studio-history" aria-label="对话记录">
        <div class="studio-history-heading"><h3>你的规划足迹</h3><small>最近 20 条 · 仅保存在此浏览器</small></div>
        <button v-for="entry in history" :key="entry.id" class="studio-history-entry" type="button" :class="{ selected: entry.id === activeEntryId }" @click="emit('select-history', entry)">
          <time>{{ formatHistoryDate(entry.createdAt) }}</time>
          <strong>{{ entry.message }}</strong>
          <p>{{ entry.advice }}</p>
          <ChevronRight :size="17" />
        </button>
        <div v-if="!history.length" class="studio-empty"><History :size="30" /><h3>还没有对话记录</h3><p>每一次生成的建议都会留在这里。</p><button type="button" @click="tab = 'plan'">开始一次规划<ArrowUpRight :size="15" /></button></div>
      </section>

      <template v-else>
        <div ref="conversationRef" class="studio-conversation" aria-live="polite" :aria-busy="isSubmitting">
          <p v-if="selectedEntry" class="studio-question">{{ selectedEntry.message }}</p>
          <div v-if="isSubmitting" class="studio-thinking" role="status"><span><RefreshCw class="spin-icon" :size="18" />正在梳理任务与进度</span><div class="thinking-lines" aria-hidden="true"><span></span><span></span><span></span></div><small>可以收起，完成后建议会留在工作台。</small></div>
          <article v-else-if="advice" class="studio-answer">
            <header><span><BrainCircuit :size="17" />这一次的安排</span><button class="icon-button" type="button" :aria-label="copied ? '已复制建议' : '复制建议'" :title="copied ? '已复制' : '复制建议'" @click="emit('copy')"><Check v-if="copied" :size="15" /><Copy v-else :size="15" /></button></header>
            <template v-for="(block, index) in adviceBlocks" :key="`${block.type}-${index}`">
              <h4 v-if="block.type === 'heading'">{{ block.text }}</h4>
              <ol v-else-if="block.type === 'ordered'"><li v-for="item in block.items" :key="item">{{ item }}</li></ol>
              <ul v-else-if="block.type === 'unordered'"><li v-for="item in block.items" :key="item">{{ item }}</li></ul>
              <p v-else>{{ block.text }}</p>
            </template>
          </article>
          <div v-else class="studio-empty"><span class="studio-empty-mark"><BrainCircuit :size="32" /></span><h3>现在，先做什么？</h3><p>告诉我你有多少时间，<br />一起把今天安排得轻松一点。</p></div>
        </div>

        <form class="studio-compose" @submit.prevent="emit('submit')">
          <div class="studio-prompts"><button v-for="option in promptOptions" :key="option.label" type="button" :disabled="isSubmitting" :class="{ active: message === option.prompt }" @click="emit('apply-prompt', option.prompt)"><component :is="option.icon" :size="13" />{{ option.label }}</button></div>
          <label><span class="sr-only">咨询内容</span><textarea ref="messageInputRef" v-model="message" :disabled="isSubmitting" maxlength="1000" rows="3" placeholder="我有 40 分钟，想先推进最紧急的任务…" @keydown.ctrl.enter.prevent="emit('submit')" @keydown.meta.enter.prevent="emit('submit')"></textarea></label>
          <p v-if="errorMessage" class="notice error" role="alert">{{ errorMessage }}</p>
          <footer><small>{{ message.length }} / 1000</small><button class="studio-send" type="submit" :disabled="isSubmitting || !isValid"><RefreshCw v-if="isSubmitting" class="spin-icon" :size="15" /><SendHorizontal v-else :size="15" />{{ isSubmitting ? '正在规划' : '生成安排' }}</button></footer>
        </form>
      </template>
      </div>
      </div>
    </aside>
</template>
