<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { Pause, Play, Plus, Repeat2, Save, Square, X } from '@lucide/vue'
import GlassSelect from '../common/GlassSelect.vue'
import ConfirmationDialog from '../common/ConfirmationDialog.vue'
import RecurrenceSettings from './RecurrenceSettings.vue'
import { attachRecurrence, getRecurrence, updateRecurrence, updateRecurrenceStatus } from '../../services/planning'
import { listTaskSteps } from '../../services/api'
import { recurrenceBody, recurrenceDefaults, recurrenceError } from '../../utils/planning'

const props = defineProps({ ruleId: { type: [String, Number], default: null }, task: { type: Object, default: null }, disabled: Boolean })
const emit = defineEmits(['changed'])
const rule = ref(null)
const expanded = ref(false)
const loading = ref(false)
const ready = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const stopping = ref(false)
const settings = ref(recurrenceDefaults())
const draft = reactive({ title: '', description: '', priority: 'MEDIUM', steps: [] })
const pendingStep = ref('')
let generation = 0
const id = computed(() => props.ruleId || props.task?.recurrenceRuleId)
const statusLabels = { ACTIVE: '生效中', PAUSED: '已暂停', STOPPED: '已停止' }
const priorities = [{ value: 'LOW', label: '低优先级' }, { value: 'MEDIUM', label: '中优先级' }, { value: 'HIGH', label: '高优先级' }]
const editable = computed(() => rule.value?.status !== 'STOPPED')
const buttonLabel = computed(() => {
  if (id.value) return '编辑未来重复模板'
  return '设为重复任务'
})
const saveLabel = computed(() => {
  if (id.value) return '保存未来模板'
  return '保存重复计划'
})

async function open() {
  if (busy.value || props.disabled) return
  expanded.value = !expanded.value
  if (!expanded.value) return
  const requestId = ++generation
  loading.value = true
  ready.value = false
  error.value = ''
  message.value = ''
  try {
    let template
    if (id.value) {
      template = await getRecurrence(id.value)
    } else {
      const task = props.task
      const steps = await listTaskSteps(task.id)
      template = { ...task, stepTitles: steps.map(step => step.title), ...recurrenceDefaults() }
    }
    if (requestId !== generation) return
    if (id.value) rule.value = template
    draft.title = template.title
    draft.description = template.description || ''
    draft.priority = template.priority
    draft.steps = [...(template.stepTitles || [])]
    settings.value = { ...recurrenceDefaults(), ...template, weekdays: [...(template.weekdays || [])] }
    pendingStep.value = ''
    ready.value = true
  } catch (e) {
    if (requestId === generation) error.value = e.message
  } finally {
    if (requestId === generation) loading.value = false
  }
}

async function save() {
  if (busy.value || loading.value || !ready.value || props.disabled || !editable.value) return
  const titles = [...draft.steps]
  if (pendingStep.value.trim()) titles.push(pendingStep.value.trim())
  const body = recurrenceBody(draft, settings.value, titles)
  error.value = recurrenceError(body)
  if (error.value) return
  const requestId = generation
  const ruleId = id.value
  const taskId = props.task?.id
  busy.value = true
  message.value = ''
  try {
    let result
    if (ruleId) result = await updateRecurrence(ruleId, body)
    else result = await attachRecurrence(taskId, body)
    if (requestId !== generation) return
    rule.value = result.rule || result
    expanded.value = false
    message.value = '重复模板已保存'
    emit('changed', result)
  } catch (e) {
    if (requestId === generation) error.value = e.message
  } finally {
    if (requestId === generation) busy.value = false
  }
}

async function changeStatus(status) {
  if (busy.value || !id.value || !editable.value || props.disabled) return
  const requestId = generation
  busy.value = true
  error.value = ''
  try {
    const result = await updateRecurrenceStatus(id.value, status)
    if (requestId !== generation) return
    rule.value = result.rule || result
    stopping.value = false
    expanded.value = false
    message.value = `重复计划${statusLabels[status]}`
    emit('changed', result)
  } catch (e) {
    if (requestId === generation) error.value = e.message
  } finally {
    if (requestId === generation) busy.value = false
  }
}

watch([id, () => props.task?.id], () => {
  generation++
  expanded.value = false
  rule.value = null
  loading.value = false
  ready.value = false
  busy.value = false
  stopping.value = false
  error.value = ''
  message.value = ''
})
onBeforeUnmount(() => { generation++ })
</script>
<template>
  <section class="recurrence-panel">
    <div class="recurrence-panel-toolbar">
      <button class="tool-button" type="button" :disabled="busy || disabled" :aria-expanded="expanded" @click="open"><Repeat2 :size="15" />{{ buttonLabel }}</button>
      <span v-if="task?.recurrenceLabel" class="recurrence-badge">{{ task.recurrenceLabel }}</span>
      <span v-if="rule">{{ statusLabels[rule.status] }}</span>
    </div>
    <p v-if="error && !stopping" class="notice error" role="alert">{{ error }}</p>
    <p v-if="message" class="recurrence-feedback" role="status">{{ message }}</p>
    <div v-if="expanded" class="recurrence-template-editor">
      <p v-if="loading" role="status">正在读取模板…</p>
      <fieldset v-else-if="ready" :disabled="busy || disabled || !editable" class="recurrence-template-fields">
        <label><span>模板标题</span><input v-model="draft.title" maxlength="100" aria-label="重复模板标题" /></label>
        <label><span>模板描述</span><textarea v-model="draft.description" maxlength="100" rows="2" aria-label="重复模板描述"></textarea></label>
        <GlassSelect v-model="draft.priority" :options="priorities" label="重复模板优先级" :disabled="busy || disabled || !editable" />
        <div class="recurrence-template-steps"><label v-for="(_, index) in draft.steps" :key="index"><span>{{ index + 1 }}</span><input v-model="draft.steps[index]" maxlength="100" :aria-label="`模板步骤 ${index + 1}`" /><button class="icon-button" type="button" title="移除模板步骤" aria-label="移除模板步骤" @click="draft.steps.splice(index, 1)"><X :size="14" /></button></label><label><Plus :size="14" /><input v-model="pendingStep" maxlength="100" aria-label="新模板步骤" placeholder="添加模板步骤" @keydown.enter.prevent="pendingStep.trim() && (draft.steps.push(pendingStep.trim()), pendingStep = '')" /><button class="icon-button" type="button" title="添加模板步骤" aria-label="添加模板步骤" :disabled="!pendingStep.trim()" @click="draft.steps.push(pendingStep.trim()); pendingStep = ''"><Plus :size="14" /></button></label></div>
        <RecurrenceSettings v-model="settings" :disabled="busy || disabled || !editable" />
        <button class="tool-button" type="button" @click="save"><Save :size="15" />{{ saveLabel }}</button>
      </fieldset>
      <div v-if="rule && rule.status !== 'STOPPED'" class="recurrence-status-actions">
        <button v-if="rule.status === 'ACTIVE'" class="tool-button" type="button" :disabled="busy || disabled" @click="changeStatus('PAUSED')"><Pause :size="14" />暂停</button>
        <button v-else class="tool-button" type="button" :disabled="busy || disabled" @click="changeStatus('ACTIVE')"><Play :size="14" />恢复</button>
        <button class="tool-button" type="button" :disabled="busy || disabled" @click="stopping = true"><Square :size="14" />停止重复</button>
      </div>
    </div>
    <ConfirmationDialog :open="stopping" :pending="busy" :error-message="error" :content="{ kind: 'stop-recurrence', icon: Square, warningIcon: Repeat2, eyebrow: '重复计划', title: '停止这个重复计划？', description: rule?.title, warning: '停止后无法恢复，已生成的任务会保留。', confirmLabel: '停止重复', busyLabel: '停止中' }" @close="!busy && (stopping = false)" @confirm="changeStatus('STOPPED')" />
  </section>
</template>
