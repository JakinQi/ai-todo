<script setup>
import { computed, ref } from 'vue'
import { ArrowUpRight, BrainCircuit, Check, ChevronRight, Copy, History, RefreshCw, SendHorizontal } from '@lucide/vue'
import { useInlineExpansion } from '../../composables/useInlineExpansion'

const props = defineProps({
  open: Boolean,
  promptOptions: { type: Array, default: () => [] },
  unfinishedCount: { type: Number, default: 0 },
  stats: { type: Object, required: true },
  isSubmitting: Boolean,
  isValid: Boolean,
  errorMessage: { type: String, default: '' },
  advice: { type: String, default: '' },
  adviceBlocks: { type: Array, default: () => [] },
  history: { type: Array, default: () => [] },
  activeEntryId: { type: String, default: '' },
  copied: Boolean
})
const emit = defineEmits(['close', 'apply-prompt', 'submit', 'copy', 'select-history'])
const message = defineModel('message', { type: String, default: '' })
const tab = defineModel('tab', { type: String, default: 'plan' })
const messageInputRef = ref(null)
const motion = useInlineExpansion()
const selectedEntry = computed(() => props.history.find(entry => entry.id === props.activeEntryId))

function formatHistoryDate(value) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('zh-CN', {
    month: 'long', day: 'numeric', hour: '2-digit', minute: '2-digit'
  })
}

defineExpose({ focus: () => messageInputRef.value?.focus({ preventScroll: true }) })
</script>

<template>
  <Transition :css="false" @enter="motion.enter" @leave="motion.leave" @enter-cancelled="motion.cancel" @leave-cancelled="motion.cancel">
    <section v-if="open" id="ai-studio-panel" class="ai-studio-panel inline-ai-panel" aria-labelledby="ai-advisor-title">
      <h2 id="ai-advisor-title" class="sr-only">AI 规划详情</h2>

      <nav class="studio-tabs" aria-label="AI 规划视图">
        <button type="button" :class="{ active: tab === 'plan' }" :aria-pressed="tab === 'plan'" @click="tab = 'plan'">当前建议<ArrowUpRight :size="14" /></button>
        <button type="button" :class="{ active: tab === 'history' }" :aria-pressed="tab === 'history'" @click="tab = 'history'"><History :size="14" />对话记录<span>{{ history.length }}</span></button>
      </nav>

      <div class="studio-context"><span><b>{{ unfinishedCount }}</b> 未完成</span><span><b>{{ stats.inProgress }}</b> 进行中</span><span><b>{{ stats.dueToday }}</b> 今天截止</span></div>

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
        <div class="studio-conversation" aria-live="polite" :aria-busy="isSubmitting">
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
          <div class="studio-prompts"><button v-for="option in promptOptions" :key="option.label" type="button" :class="{ active: message === option.prompt }" @click="emit('apply-prompt', option.prompt)"><component :is="option.icon" :size="13" />{{ option.label }}</button></div>
          <label><span class="sr-only">咨询内容</span><textarea ref="messageInputRef" v-model="message" maxlength="1000" rows="3" placeholder="我有 40 分钟，想先推进最紧急的任务…" @keydown.ctrl.enter.prevent="emit('submit')" @keydown.meta.enter.prevent="emit('submit')"></textarea></label>
          <p v-if="errorMessage" class="notice error" role="alert">{{ errorMessage }}</p>
          <footer><small>{{ message.length }} / 1000</small><button class="studio-send" type="submit" :disabled="isSubmitting || !isValid"><RefreshCw v-if="isSubmitting" class="spin-icon" :size="15" /><SendHorizontal v-else :size="15" />{{ isSubmitting ? '正在规划' : '生成安排' }}</button></footer>
        </form>
      </template>
    </section>
  </Transition>
</template>
