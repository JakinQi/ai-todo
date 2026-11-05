<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { Check, ListChecks, Pencil, Plus, RefreshCw, Save, Trash2, X } from '@lucide/vue'
import MemberPicker from '../common/MemberPicker.vue'
import TodayButton from '../tasks/TodayButton.vue'
import ConfirmationDialog from '../common/ConfirmationDialog.vue'
import { listGroupTaskSteps, createGroupTaskStep, updateGroupTaskStep, assignGroupTaskStep, completeGroupTaskStep, deleteGroupTaskStep } from '../../services/groupLifecycle'

const props = defineProps({ groupId: { required: true }, task: { type: Object, required: true }, userId: { required: true }, members: { type: Array, default: () => [] }, canManage: Boolean, readonly: Boolean, focusStepId: { type: [String, Number], default: null } })
const emit = defineEmits(['assignment-changed', 'changed'])
const steps = ref([])
const loading = ref(false)
const pending = ref(false)
const error = ref('')
const title = ref('')
const assignee = ref(null)
const editing = ref(null)
const editTitle = ref('')
const editOrder = ref(0)
const deleting = ref(null)
const root = ref(null)
let requestId = 0
const completed = computed(() => steps.value.filter(step => step.completed).length)
const progress = computed(() => steps.value.length ? Math.round(completed.value / steps.value.length * 100) : 0)
const canToggle = step => !props.readonly && (props.canManage || String(step.assigneeId) === String(props.userId))

async function load() {
  const id = ++requestId
  loading.value = true
  error.value = ''
  try {
    const result = await listGroupTaskSteps(props.groupId, props.task.id)
    if (id === requestId) {
      steps.value = result
      await focusRequestedStep()
    }
  }
  catch (e) { if (id === requestId) error.value = e.message }
  finally { if (id === requestId) loading.value = false }
}
async function mutate(action, assignmentChanged = false) {
  if (pending.value || props.readonly) return
  pending.value = true
  error.value = ''
  const groupId = props.groupId, taskId = props.task.id
  try {
    await action(groupId, taskId)
    emit('changed')
    if (groupId === props.groupId && taskId === props.task.id) {
      if (assignmentChanged) emit('assignment-changed')
      await load()
    }
  } catch (e) { if (groupId === props.groupId && taskId === props.task.id) error.value = e.message }
  finally { pending.value = false }
}
function create() {
  if (!title.value.trim() || !props.canManage) return
  const payload = { title: title.value.trim(), assigneeId: assignee.value, stepOrder: Math.max(-1, ...steps.value.map(step => step.stepOrder)) + 1 }
  void mutate(async (g, t) => { await createGroupTaskStep(g, t, payload); title.value = ''; assignee.value = null }, true)
}
function startEdit(step) { editing.value = step.id; editTitle.value = step.title; editOrder.value = step.stepOrder }
function save(step) {
  if (!editTitle.value.trim() || !Number.isInteger(editOrder.value) || editOrder.value < 0) return
  void mutate(async (g, t) => { await updateGroupTaskStep(g, t, step.id, { title: editTitle.value.trim(), stepOrder: editOrder.value }); editing.value = null })
}
async function focusRequestedStep() {
  await nextTick()
  if (props.focusStepId == null) return
  const step = root.value?.querySelector(`[id="team-step-${props.focusStepId}"]`)
  step?.scrollIntoView({ block: 'nearest', behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })
  step?.focus({ preventScroll: true })
}
watch(() => props.focusStepId, focusRequestedStep)
onBeforeUnmount(() => { requestId++ })
watch([() => props.groupId, () => props.task.id], () => { steps.value = []; editing.value = null; deleting.value = null; title.value = ''; void load() }, { immediate: true })
</script>
<template>
  <section ref="root" class="team-steps">
    <header><span><ListChecks :size="17" /><strong>执行步骤</strong></span><small>{{ completed }} / {{ steps.length }} 已完成 · {{ progress }}%</small></header>
    <div class="team-step-progress" role="progressbar" :aria-valuenow="progress" aria-valuemin="0" aria-valuemax="100" aria-label="团队任务步骤进度"><span :style="{ width: `${progress}%` }"></span></div>
    <p v-if="error" class="notice error" role="alert">{{ error }}<button type="button" @click="load">重试</button></p>
    <p v-if="loading" class="team-step-empty">正在读取步骤…</p>
    <p v-else-if="!steps.length" class="team-step-empty">{{ canManage && !readonly ? '还没有步骤，添加第一步吧。' : '暂无执行步骤' }}</p>
    <article v-for="step in steps" :id="`team-step-${step.id}`" :key="step.id" class="team-step-row" tabindex="-1" :class="{ 'focused-step': String(focusStepId) === String(step.id) }">
      <button class="task-check" :class="{ done: step.completed }" type="button" :disabled="pending || !canToggle(step)" :aria-label="`${step.completed ? '重新打开' : '完成'}步骤 ${step.title}`" @click="mutate((g,t) => completeGroupTaskStep(g,t,step.id,!step.completed))"><Check v-if="step.completed" :size="13" /></button>
      <div class="team-step-content">
        <template v-if="editing === step.id"><input v-model="editTitle" maxlength="100" aria-label="步骤标题" @keydown.enter.stop.prevent="save(step)" /><label class="step-order-label">顺序<input v-model.number="editOrder" type="number" min="0" step="1" aria-label="步骤顺序" /></label></template>
        <template v-else><strong :class="{ done: step.completed }">{{ step.title }}</strong><small>顺序 {{ step.stepOrder + 1 }} · {{ step.assigneeName || '未分配' }}{{ step.assigneeLeft ? ' · 已退出' : '' }}</small></template>
        <MemberPicker v-if="canManage && !readonly" :model-value="step.assigneeId" :members="members" :fallback-name="step.assigneeLeft ? `${step.assigneeName} · 已退出` : ''" :disabled="pending" :label="`分配步骤 ${step.title}`" @update:model-value="mutate((g,t) => assignGroupTaskStep(g,t,step.id,$event), true)" />
      </div>
      <TodayButton v-if="!readonly && !step.completed && String(step.assigneeId) === String(userId)" kind="GROUP_STEP" :id="step.id" :disabled="pending || loading" />
      <div v-if="canManage && !readonly" class="team-step-actions">
        <button v-if="editing === step.id" type="button" aria-label="保存步骤" :disabled="pending || !editTitle.trim()" @click="save(step)"><Save :size="14" /></button>
        <button v-else type="button" :aria-label="`编辑步骤 ${step.title}`" :disabled="pending" @click="startEdit(step)"><Pencil :size="14" /></button>
        <button v-if="editing === step.id" type="button" aria-label="取消编辑步骤" @click="editing = null"><X :size="14" /></button>
        <button v-else type="button" :aria-label="`删除步骤 ${step.title}`" :disabled="pending" @click="deleting = step"><Trash2 :size="14" /></button>
      </div>
    </article>
    <div v-if="canManage && !readonly" class="team-step-create"><input v-model="title" maxlength="100" placeholder="添加执行步骤" aria-label="新团队步骤" @keydown.enter.prevent="create" /><MemberPicker v-model="assignee" :members="members" :disabled="pending" label="新步骤负责人" /><button type="button" :disabled="pending || !title.trim()" aria-label="添加团队步骤" @click="create"><RefreshCw v-if="pending" class="spin-icon" :size="14" /><Plus v-else :size="16" /></button></div>
    <ConfirmationDialog :open="Boolean(deleting)" :pending="pending" :content="{ kind: 'delete-step', icon: Trash2, warningIcon: Trash2, eyebrow: '执行步骤', title: '删除这个步骤？', description: deleting?.title, warning: '删除后无法恢复。', confirmLabel: '删除步骤', busyLabel: '删除中' }" :error-message="error" @close="!pending && (deleting = null)" @confirm="mutate(async (g,t) => { await deleteGroupTaskStep(g,t,deleting.id); deleting = null })" />
  </section>
</template>
