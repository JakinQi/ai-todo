<script setup>
import { ArrowDownRight, BrainCircuit, CalendarDays, History, ListChecks, Plus, RefreshCw, ChevronUp } from '@lucide/vue'
import { computed } from 'vue'
import { parseAdvice } from '../../utils/content'

const props = defineProps({
  advice: { type: String, default: '' },
  historyCount: { type: Number, default: 0 },
  history: { type: Array, default: () => [] },
  draftSteps: { type: Array, default: () => [] },
  aiOpen: Boolean,
  aiPending: Boolean,
  unfinishedCount: { type: Number, default: 0 },
  draftTitle: { type: String, default: '' },
  draftDescription: { type: String, default: '' },
  draftStepCount: { type: Number, default: 0 },
  dueLabel: { type: String, default: '' },
  hasDue: Boolean,
  composerOpen: Boolean,
  creating: Boolean
})
const emit = defineEmits(['open-ai', 'open-history', 'open-composer'])
const preview = computed(() => {
  const blocks = parseAdvice(props.advice)
  const content = blocks.find(block => block.type !== 'heading') || blocks[0]
  return content?.text || content?.items?.[0] || ''
})
</script>

<template>
  <section class="workspace-modules" aria-label="工作台模块">
    <article class="workspace-module ai-module" :class="{ expanded: aiOpen }">
      <button class="module-main" data-workspace-module="ai" type="button" :aria-expanded="aiOpen" :aria-label="aiOpen ? '收起 AI 规划' : '展开 AI 规划'" aria-controls="ai-studio-panel" @click="emit('open-ai')">
        <span class="module-symbol"><RefreshCw v-if="aiPending" class="spin-icon" :size="21" /><BrainCircuit v-else :size="21" /></span>
        <span class="module-copy">
          <span class="module-label">AI 规划 <small v-if="aiPending">正在思考</small></span>
          <strong v-if="preview">{{ preview }}</strong>
          <strong v-else>{{ unfinishedCount ? `${unfinishedCount} 个未完成任务，安排下一步` : '当前没有未完成任务' }}</strong>
          <span v-if="preview" class="module-caption">上一次的建议</span>
          <span v-else class="module-caption">{{ historyCount ? `${historyCount} 次规划记录` : '从此刻的时间与精力开始' }}</span>
        </span>
        <ChevronUp v-if="aiOpen" class="module-open-icon" :size="18" /><ArrowDownRight v-else class="module-open-icon" :size="18" />
      </button>
      <div v-if="!aiOpen && history.length" class="module-recent"><p v-for="entry in history.slice(0, 2)" :key="entry.id"><History :size="12" /><span>{{ entry.message }}</span></p></div>
      <button v-if="!aiOpen && historyCount" class="module-history-link" type="button" @click="emit('open-history')"><History :size="13" />{{ historyCount }} 条对话记录</button>
      <slot name="ai" />
    </article>

    <article class="workspace-module compose-module" :class="{ expanded: composerOpen }">
      <button class="module-main" data-workspace-module="compose" type="button" :aria-expanded="composerOpen" :aria-label="composerOpen ? '收起新建任务' : '展开新建任务'" aria-controls="task-create-panel" @click="emit('open-composer')">
        <span class="module-symbol"><RefreshCw v-if="creating" class="spin-icon" :size="21" /><Plus v-else :size="23" /></span>
        <span class="module-copy">
          <span class="module-label">{{ draftTitle ? '任务草稿' : '新建任务' }}</span>
          <strong>{{ draftTitle || '写下接下来要做的事' }}</strong>
          <span v-if="draftTitle" class="module-caption"><ListChecks :size="12" />{{ draftStepCount }} 个步骤 <template v-if="hasDue"><CalendarDays :size="12" />{{ dueLabel }}</template></span>
          <span v-else class="module-caption">{{ draftDescription || '留住想法，慢慢补全细节' }}</span>
        </span>
        <ChevronUp v-if="composerOpen" class="module-open-icon" :size="18" /><ArrowDownRight v-else class="module-open-icon" :size="18" />
      </button>
      <div v-if="!composerOpen && (draftDescription || draftSteps.length)" class="module-recent"><p v-if="draftDescription">{{ draftDescription }}</p><p v-for="step in draftSteps.slice(0, 2)" :key="step.id"><ListChecks :size="12" /><span>{{ step.title }}</span></p></div>
      <slot name="compose" />
    </article>
  </section>
</template>
