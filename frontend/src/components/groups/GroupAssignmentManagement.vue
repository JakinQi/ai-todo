<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Archive, ArrowRight, Check, ChevronLeft, ChevronRight, RefreshCw, UserPlus, X } from '@lucide/vue'
import GlassSelect from '../common/GlassSelect.vue'
import { assignGroupItems, getGroupAssignmentTarget, listGroupAssignmentItems } from '../../services/groupLifecycle'
import { statusText } from '../../utils/tasks'

const props = defineProps({ group: { type: Object, required: true }, members: { type: Array, default: () => [] }, refreshKey: { type: Number, default: 0 }, disabled: Boolean })
const emit = defineEmits(['changed', 'open-task', 'busy'])
const items = ref([])
const kind = ref('ALL')
const assignment = ref('ALL')
const targetId = ref('')
const selected = ref([])
const page = ref(1)
const pages = ref(1)
const total = ref(0)
const loading = ref(false)
const pending = ref(false)
const opening = ref(false)
const error = ref('')
const message = ref('')
let generation = 0
let contextGeneration = 0
const canRead = computed(() => ['OWNER', 'ADMIN'].includes(props.group.currentUserRole) && (!props.group.membershipStatus || props.group.membershipStatus === 'ACTIVE'))
const canManage = computed(() => canRead.value && props.group.status !== 'ARCHIVED')
const activeMembers = computed(() => props.members.filter(member => !member.status || member.status === 'ACTIVE'))
const targetOptions = computed(() => [{ value: '', label: '选择在组成员' }, ...activeMembers.value.map(member => ({ value: member.userId, label: member.username }))])
const target = computed(() => activeMembers.value.find(member => String(member.userId) === String(targetId.value)))
const busy = computed(() => pending.value || opening.value || props.disabled)
const controlsDisabled = computed(() => busy.value || loading.value || !canRead.value)
const selectedItems = computed(() => items.value.filter(item => selected.value.includes(itemKey(item))))
const kinds = [{ value: 'ALL', label: '全部事项' }, { value: 'TASK', label: '团队任务' }, { value: 'STEP', label: '执行步骤' }]
const assignments = [{ value: 'ALL', label: '全部待分配' }, { value: 'LEFT', label: '负责人已离组' }, { value: 'UNASSIGNED', label: '未分配' }]
function itemKey(item) { return `${item.kind}-${item.id}` }
function kindLabel(item) { if (item.kind === 'STEP') return '步骤'; return '任务' }
function assigneeLabel(item) { if (item.assignmentStatus === 'LEFT') return `${item.assigneeName || '原负责人'} · 已离组`; return '未分配' }
function isCurrent(groupId, context) { return context === contextGeneration && String(groupId) === String(props.group.id) }

async function load(targetPage = page.value) {
  if (!canRead.value) return
  const id = ++generation
  const groupId = props.group.id
  const context = contextGeneration
  const filters = { kind: kind.value, assignment: assignment.value, size: 20 }
  let requestedPage = Math.max(1, Number(targetPage) || 1)
  loading.value = true
  error.value = ''
  selected.value = []
  try {
    let result
    while (true) {
      result = await listGroupAssignmentItems(groupId, { ...filters, page: requestedPage })
      if (id !== generation || !isCurrent(groupId, context)) return
      const lastPage = Math.max(1, Number(result.pages) || 1)
      if (Number(result.total) > 0 && requestedPage > lastPage) { requestedPage = lastPage; continue }
      break
    }
    items.value = result.records
    page.value = Math.max(1, Number(result.page) || requestedPage)
    if (Number(result.total) === 0) page.value = 1
    pages.value = Math.max(1, Number(result.pages) || 1)
    total.value = Number(result.total) || 0
  } catch (e) {
    if (id === generation && isCurrent(groupId, context)) {
      error.value = e.message
      items.value = []
      selected.value = []
      total.value = 0
      page.value = 1
      pages.value = 1
    }
  } finally {
    if (id === generation && isCurrent(groupId, context)) loading.value = false
  }
}
function filter() { selected.value = []; message.value = ''; void load(1) }
function changePage(nextPage) {
  if (controlsDisabled.value || nextPage < 1 || nextPage > pages.value) return
  selected.value = []; message.value = ''; void load(nextPage)
}
function selectAll() { selected.value = items.value.map(itemKey) }
async function assign(rows) {
  if (controlsDisabled.value || !canManage.value || !target.value || !rows.length || rows.length > 100) return
  const groupId = props.group.id
  const context = contextGeneration
  const assigneeId = target.value.userId
  const payload = { assigneeId, items: rows.map(item => ({ kind: item.kind, id: item.id, expectedAssigneeId: item.assigneeId ?? null })) }
  const submitted = new Set(rows.map(itemKey))
  pending.value = true
  error.value = ''; message.value = ''
  try {
    const result = await assignGroupItems(groupId, payload)
    if (!isCurrent(groupId, context)) return
    selected.value = selected.value.filter(key => !submitted.has(key))
    message.value = `已更新 ${result.updatedCount} 项分配。`
    await load()
    if (isCurrent(groupId, context)) emit('changed')
  } catch (e) {
    if (!isCurrent(groupId, context)) return
    if (e.status === 409) {
      selected.value = []
      await load()
      if (!isCurrent(groupId, context)) return
      const reloadError = error.value
      error.value = `${e.message || '事项或成员状态已变化'}。本次未更新，请重新选择并确认。${reloadError}`
    } else error.value = e.message
  } finally {
    if (isCurrent(groupId, context)) pending.value = false
  }
}
async function open(item) {
  if (busy.value || loading.value) return
  const groupId = props.group.id
  const context = contextGeneration
  opening.value = true
  error.value = ''
  try {
    const payload = await getGroupAssignmentTarget(groupId, item)
    if (isCurrent(groupId, context)) emit('open-task', payload)
  } catch (e) { if (isCurrent(groupId, context)) error.value = e.message }
  finally { if (isCurrent(groupId, context)) opening.value = false }
}
watch([pending, opening], () => emit('busy', pending.value || opening.value))
watch(() => props.members, () => { if (!target.value) targetId.value = '' }, { deep: true })
watch(() => props.refreshKey, () => { void load() })
watch([() => props.group.id, canRead, canManage], () => {
  generation++; contextGeneration++
  items.value = []; selected.value = []; targetId.value = ''; page.value = 1; pages.value = 1; total.value = 0
  kind.value = 'ALL'; assignment.value = 'ALL'; error.value = ''; message.value = ''; pending.value = false; opening.value = false; loading.value = false
  if (canRead.value) void load(1)
}, { immediate: true })
onBeforeUnmount(() => { generation++; contextGeneration++; emit('busy', false) })
</script>

<template>
  <section v-if="canRead" class="assignment-management" :class="{ readonly: !canManage }" aria-label="待分配事项管理" :aria-busy="loading || pending">
    <header class="lifecycle-section-heading"><h4>分配管理 · {{ total }}</h4><button type="button" :disabled="controlsDisabled" title="刷新待分配事项" aria-label="刷新待分配事项" @click="load()"><RefreshCw :size="15" /></button></header>
    <p v-if="!canManage" class="assignment-readonly"><Archive :size="14" />已归档，仅查看历史分配</p>
    <div class="assignment-filters">
      <div class="team-filter-field"><span>事项类型</span><GlassSelect v-model="kind" :options="kinds" label="筛选分配事项类型" :disabled="controlsDisabled" @update:model-value="filter" /></div>
      <div class="team-filter-field"><span>分配状态</span><GlassSelect v-model="assignment" :options="assignments" label="筛选分配状态" :disabled="controlsDisabled" @update:model-value="filter" /></div>
    </div>
    <p v-if="error" class="notice error" role="alert">{{ error }}<button type="button" :disabled="busy || loading" @click="load()">重试</button></p>
    <p v-if="message" class="lifecycle-success" role="status"><Check :size="14" />{{ message }}</p>
    <div v-if="canManage" class="assignment-toolbar">
      <button type="button" :disabled="controlsDisabled || !items.length" @click="selectAll"><Check :size="14" />全选本页</button>
      <button type="button" :disabled="controlsDisabled || !selected.length" @click="selected = []"><X :size="14" />清空选择</button>
      <span>已选 {{ selected.length }} 项</span>
      <GlassSelect v-model="targetId" :options="targetOptions" label="待分配事项目标成员" :disabled="controlsDisabled || !activeMembers.length" />
      <button type="button" :disabled="controlsDisabled || !target || !selectedItems.length" @click="assign(selectedItems)"><UserPlus :size="14" />批量分配</button>
    </div>
    <p v-if="loading" class="lifecycle-empty" role="status">正在读取待分配事项…</p>
    <p v-else-if="!items.length && !error" class="lifecycle-empty">暂无需要分配的未完成事项</p>
    <div v-for="item in loading ? [] : items" :key="itemKey(item)" class="assignment-row">
      <input v-if="canManage" v-model="selected" type="checkbox" :value="itemKey(item)" :disabled="controlsDisabled" :aria-label="`选择${kindLabel(item)} ${item.title}`" />
      <div class="assignment-copy"><small>{{ kindLabel(item) }} · {{ statusText(item.status) }} · {{ assigneeLabel(item) }}</small><button type="button" class="assignment-item-link" :disabled="busy" @click="open(item)">{{ item.title }}<ArrowRight :size="13" /></button><small v-if="item.kind === 'STEP'">{{ item.taskTitle }} · 父任务{{ statusText(item.taskStatus) }}</small></div>
      <button v-if="canManage" type="button" :disabled="controlsDisabled || !target" :aria-label="`分配${kindLabel(item)} ${item.title}`" @click="assign([item])"><UserPlus :size="14" />分配</button>
    </div>
    <nav v-if="pages > 1" class="collaboration-pagination" aria-label="待分配事项分页"><button type="button" :disabled="controlsDisabled || page <= 1" aria-label="待分配事项上一页" @click="changePage(page - 1)"><ChevronLeft :size="17" /></button><span>{{ page }} / {{ pages }}</span><button type="button" :disabled="controlsDisabled || page >= pages" aria-label="待分配事项下一页" @click="changePage(page + 1)"><ChevronRight :size="17" /></button></nav>
  </section>
</template>
