<script setup>
import { ref } from 'vue'
import { AlignLeft, CalendarDays, Check, ChevronDown, Circle, Clock3, Flag, ListChecks, Minus, PencilLine, Plus, RefreshCw, SlidersHorizontal, X } from '@lucide/vue'
import DueWheelPicker from '../common/DueWheelPicker.vue'

const props = defineProps({
  open: Boolean,
  viewLabel: { type: String, required: true },
  submitting: Boolean,
  valid: Boolean,
  errorMessage: { type: String, default: '' },
  statusOptions: { type: Array, default: () => [] },
  priorityOptions: { type: Array, default: () => [] },
  dueLabel: { type: String, default: '未设置截止时间' },
  hasDueValue: Boolean,
  duePresets: { type: Array, default: () => [] },
  isDuePresetActive: { type: Function, required: true },
  customDueOpen: Boolean,
  dateParts: { type: Object, required: true },
  timeParts: { type: Object, required: true },
  stepDrafts: { type: Array, default: () => [] },
  recurring: Boolean
})
const emit = defineEmits(['open', 'close', 'activate', 'submit', 'clear-error', 'clear-due', 'apply-due-preset', 'toggle-custom-due', 'due-change', 'add-step', 'remove-step', 'update-step'])
const title = defineModel('title', { type: String, default: '' })
const description = defineModel('description', { type: String, default: '' })
const status = defineModel('status', { type: String, default: 'TODO' })
const priority = defineModel('priority', { type: String, default: 'MEDIUM' })
const stepDraft = defineModel('stepDraft', { type: String, default: '' })
const titleInput = ref(null)
let originalStep = null

function cancelStepEdit(step, event) {
  if (originalStep?.id === step.id) emit('update-step', step.id, originalStep.title)
  event.target.blur()
}

function onEscape(event) {
  if (!props.open) return
  event.stopPropagation()
  emit('close')
}

defineExpose({ focus: () => titleInput.value?.focus({ preventScroll: true }) })
</script>

<template>
  <section class="task-compose-dock" :class="{ expanded: open }" aria-label="新建任务" @keydown.esc="onEscape">
    <form @submit.prevent="emit('submit')">
      <fieldset class="dock-fieldset" :disabled="submitting">
        <Transition name="composer-details">
          <div v-if="open" id="task-create-details" class="dock-details-motion">
            <div class="dock-details-clip">
              <header class="dock-details-heading">
                <div><span class="dock-heading-mark"><Plus :size="16" /></span><strong>任务详情</strong><small>{{ viewLabel }}</small></div>
                <button class="icon-button" type="button" aria-label="收起任务详情" title="收起详情" @click="emit('close')"><Minus :size="17" /></button>
              </header>
              <div class="dock-details-scroll">
                <div class="dock-details-grid">
                  <div class="dock-basic-fields">
                    <label class="dock-description">
                      <span><AlignLeft :size="15" />描述<small>{{ description.length }} / 100</small></span>
                      <textarea v-model="description" maxlength="100" rows="2" placeholder="补充目标、背景或注意事项" @input="emit('clear-error')"></textarea>
                    </label>

                    <div class="dock-choice-row">
                      <span>状态</span>
                      <div class="dock-choices" aria-label="新任务状态">
                        <button v-for="option in statusOptions" :key="option.value" type="button" :class="{ active: status === option.value }" :disabled="recurring" :aria-pressed="status === option.value" @click="status = option.value">
                          <Circle v-if="option.value === 'TODO'" :size="13" /><RefreshCw v-else-if="option.value === 'IN_PROGRESS'" :size="13" /><Check v-else :size="13" />{{ option.label }}
                        </button>
                      </div>
                    </div>
                    <div class="dock-choice-row">
                      <span>优先级</span>
                      <div class="dock-choices priority-choices" aria-label="新任务优先级">
                        <button v-for="option in priorityOptions" :key="option.value" type="button" :class="[option.tone, { active: priority === option.value }]" :aria-pressed="priority === option.value" @click="priority = option.value"><Flag :size="13" />{{ option.label }}</button>
                      </div>
                    </div>

                    <slot name="repeat" />
                    <section v-if="!recurring" class="dock-due-fields">
                      <header><span><CalendarDays :size="15" />截止时间</span><button v-if="hasDueValue" type="button" @click="emit('clear-due')">清除</button><small>{{ dueLabel }}</small></header>
                      <div class="dock-due-presets">
                        <button v-for="preset in duePresets" :key="preset.value" type="button" :class="{ active: isDuePresetActive(preset.value) }" :aria-pressed="isDuePresetActive(preset.value)" @click="emit('apply-due-preset', preset.value)">{{ preset.label }}</button>
                      </div>
                      <button class="dock-custom-date" type="button" :aria-expanded="customDueOpen" @click="emit('toggle-custom-due')"><Clock3 :size="14" /><span>{{ customDueOpen ? '收起自定义日期' : '自定义日期与时间' }}</span><ChevronDown :size="14" :class="{ rotated: customDueOpen }" /></button>
                      <DueWheelPicker v-if="customDueOpen" :parts="{ ...dateParts, ...timeParts }" @change="emit('due-change', $event)" />
                    </section>
                  </div>

                  <section class="dock-steps-fields" aria-labelledby="draft-steps-title">
                    <header><ListChecks :size="17" /><strong id="draft-steps-title">执行步骤</strong><small>{{ stepDrafts.length }} 个步骤</small></header>
                    <TransitionGroup name="create-step" tag="div" class="draft-step-list">
                      <div v-for="(step, index) in stepDrafts" :key="step.id" class="draft-step-row" :class="{ empty: !step.title.trim() }">
                        <span class="draft-step-number">{{ index + 1 }}</span>
                        <div class="draft-step-input"><input :value="step.title" :aria-label="`第 ${index + 1} 个步骤`" maxlength="100" placeholder="填写步骤内容" @focus="originalStep = { id: step.id, title: step.title }" @input="emit('update-step', step.id, $event.target.value)" @keydown.enter.prevent="$event.target.blur()" @keydown.esc.stop.prevent="cancelStepEdit(step, $event)" /><PencilLine :size="13" aria-hidden="true" /></div>
                        <button type="button" :aria-label="`移除第 ${index + 1} 个步骤`" title="移除步骤" @click="emit('remove-step', step.id)"><X :size="15" /></button>
                      </div>
                    </TransitionGroup>
                    <div class="draft-step-add">
                      <Plus :size="15" /><input v-model="stepDraft" aria-label="添加一个执行步骤" maxlength="100" placeholder="添加一个执行步骤" @input="emit('clear-error')" @keydown.enter.prevent="emit('add-step')" />
                      <button type="button" :disabled="!stepDraft.trim()" aria-label="添加执行步骤" title="添加步骤" @click="emit('add-step')"><Plus :size="16" /></button>
                    </div>
                  </section>
                </div>
              </div>
            </div>
          </div>
        </Transition>

        <slot name="today-plan" />
        <p v-if="errorMessage" class="notice error dock-create-error" role="alert">{{ errorMessage }}</p>
        <div class="dock-capture-row">
          <span class="dock-capture-mark"><RefreshCw v-if="submitting" class="spin-icon" :size="19" /><Plus v-else :size="21" /></span>
          <label class="dock-title-input"><span class="sr-only">任务标题</span><input ref="titleInput" v-model="title" aria-label="任务标题" type="text" autocomplete="off" maxlength="100" placeholder="添加任务" @focus="emit('activate')" @input="emit('clear-error')" /></label>
          <span v-if="!open && stepDrafts.length" class="dock-draft-count"><ListChecks :size="14" />{{ stepDrafts.length }}</span>
          <button class="dock-details-toggle" type="button" :class="{ active: open }" :aria-expanded="open" aria-controls="task-create-details" :aria-label="open ? '收起任务详情' : '展开任务详情'" :title="open ? '收起详情' : '任务详情'" @click="emit(open ? 'close' : 'open')"><SlidersHorizontal :size="17" /><span>详情</span></button>
          <button class="dock-submit" type="submit" :disabled="submitting || !valid" :aria-label="submitting ? '正在添加任务' : '添加任务'" title="添加任务"><Plus :size="17" /><span>{{ submitting ? '添加中' : '添加任务' }}</span></button>
        </div>
      </fieldset>
    </form>
  </section>
</template>
