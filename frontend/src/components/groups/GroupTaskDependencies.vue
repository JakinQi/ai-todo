<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ArrowRight, Check, ChevronDown, ChevronLeft, ChevronRight, Circle, GitBranch, Pencil, Plus, RefreshCw, Save, Search, Unlink, X } from '@lucide/vue'
import { listGroupTasks } from '../../services/api'
import { getTaskDependencies, putTaskDependency, removeTaskDependency } from '../../services/groupDependencies'
import { statusText } from '../../utils/tasks'

const props = defineProps({ groupId: { required: true }, taskId: { required: true }, canManage: Boolean, readonly: Boolean, disabled: Boolean })
const emit = defineEmits(['changed', 'summary', 'open-task'])
const data = ref(null)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const editorOpen = ref(false)
const expanded = ref(false)
const keyword = ref('')
const candidates = ref([])
const page = ref(1)
const pages = ref(1)
const searching = ref(false)
const searchError = ref('')
const selected = ref(null)
const reason = ref('')
const editingId = ref(null)
const removingId = ref(null)
const ready = computed(() => data.value && String(data.value.taskId) === String(props.taskId))
const editable = computed(() => props.canManage && !props.readonly && !props.disabled)
const blockingCount = computed(() => data.value?.prerequisites.filter(item => item.blocking).length || 0)
let generation = 0
let scope = 0
let searchGeneration = 0
let timer
let writeTimer
let disposed = false

async function load() {
  const id = ++generation, groupId = props.groupId, taskId = props.taskId
  loading.value = true
  try {
    const result = await getTaskDependencies(groupId, taskId)
    if (disposed || id !== generation) return
    if (String(result.taskId) !== String(taskId) || !Array.isArray(result.prerequisites) || !Array.isArray(result.dependents)) throw new Error('依赖信息不完整，请重试。')
    if (!data.value) expanded.value = Boolean(result.prerequisites.length || result.dependents.length)
    data.value = result
    error.value = ''
    emit('summary', { groupId, ...result })
  } catch (e) {
    if (!disposed && id === generation) error.value = e.message
  } finally {
    if (!disposed && id === generation) loading.value = false
  }
}

async function search(target = 1) {
  const id = ++searchGeneration, groupId = props.groupId
  const text = keyword.value.trim()
  searching.value = true
  searchError.value = ''
  try {
    let result = await listGroupTasks(groupId, target, 10, { keyword: text })
    if (disposed || id !== searchGeneration) return
    const last = Math.max(1, Number(result.pages) || 1)
    if (result.total > 0 && target > last) {
      target = last
      result = await listGroupTasks(groupId, target, 10, { keyword: text })
      if (disposed || id !== searchGeneration) return
    }
    candidates.value = result.records.filter(task => String(task.id) !== String(props.taskId)
      && !data.value?.prerequisites.some(item => String(item.taskId) === String(task.id)))
    page.value = Number(result.total) === 0 ? 1 : target
    pages.value = Math.max(1, Number(result.pages) || 1)
  } catch (e) {
    if (!disposed && id === searchGeneration) { searchError.value = e.message; candidates.value = []; page.value = 1; pages.value = 1 }
  } finally {
    if (!disposed && id === searchGeneration) searching.value = false
  }
}

async function openEditor() {
  expanded.value = true
  editorOpen.value = !editorOpen.value
  selected.value = null
  editingId.value = null
  reason.value = ''
  if (editorOpen.value) { keyword.value = ''; await search() }
}
function choose(task) { selected.value = task; editingId.value = null; reason.value = '' }
function edit(item) { expanded.value = true; selected.value = { id: item.taskId, title: item.title }; editingId.value = item.taskId; reason.value = item.reason || ''; editorOpen.value = true }

async function save() {
  if (!editable.value || saving.value || loading.value || !selected.value || !ready.value) return
  const groupId = props.groupId, taskId = props.taskId, prerequisiteId = selected.value.id
  const version = scope
  saving.value = true
  error.value = ''
  try {
    await putTaskDependency(groupId, taskId, prerequisiteId, reason.value.trim())
    if (disposed || version !== scope) return
    selected.value = null
    editingId.value = null
    reason.value = ''
    editorOpen.value = false
    emit('changed')
    await load()
  } catch (e) {
    if (!disposed && version === scope) error.value = e.message
  } finally {
    if (!disposed && version === scope) saving.value = false
  }
}

async function remove(item) {
  if (!editable.value || saving.value || loading.value) return
  const groupId = props.groupId, taskId = props.taskId
  const version = scope
  saving.value = true
  removingId.value = item.taskId
  error.value = ''
  try {
    await removeTaskDependency(groupId, taskId, item.taskId)
    if (disposed || version !== scope) return
    emit('changed')
    await load()
    if (editorOpen.value && !selected.value) await search(page.value)
  } catch (e) {
    if (!disposed && version === scope) error.value = e.message
  } finally {
    if (!disposed && version === scope) { saving.value = false; removingId.value = null }
  }
}

function openTask(item) {
  if (saving.value || props.disabled) return
  emit('open-task', { id: item.taskId })
}
function refreshQuietly() { if (!saving.value && !loading.value && !props.disabled && !document.hidden) void load() }
function afterWrite(event) {
  if (saving.value || !event.detail?.path?.startsWith(`/groups/${props.groupId}/`)) return
  window.clearTimeout(writeTimer)
  writeTimer = window.setTimeout(refreshQuietly, 100)
}
watch([() => props.groupId, () => props.taskId], () => {
  scope++
  generation++
  searchGeneration++
  data.value = null
  loading.value = false
  searching.value = false
  saving.value = false
  error.value = ''
  editorOpen.value = false
  expanded.value = false
  selected.value = null
  editingId.value = null
  candidates.value = []
  void load()
}, { immediate: true })
watch(editable, value => { if (!value && !saving.value) editorOpen.value = false })
onMounted(() => {
  timer = window.setInterval(refreshQuietly, 15000)
  window.addEventListener('focus', refreshQuietly)
  window.addEventListener('ai-todo:write', afterWrite)
})
onBeforeUnmount(() => {
  disposed = true
  generation++
  searchGeneration++
  window.clearInterval(timer)
  window.clearTimeout(writeTimer)
  window.removeEventListener('focus', refreshQuietly)
  window.removeEventListener('ai-todo:write', afterWrite)
})
</script>
<template>
  <section class="task-dependencies" :aria-busy="loading || saving" aria-label="任务依赖">
    <header><button class="dependency-heading" type="button" :disabled="disabled || saving" :aria-expanded="expanded" aria-label="展开或收起任务依赖" @click="expanded = !expanded"><span class="dependency-heading-mark"><GitBranch :size="18" /></span><span><strong>任务依赖</strong><small v-if="ready">{{ data.prerequisites.length }} 个前置 · {{ data.dependents.length }} 个后续</small><small v-else>前置与后续事项</small></span><ChevronDown :size="15" :class="{ rotated: expanded }" /></button><span v-if="ready && data.blocked" class="dependency-count">等待 {{ blockingCount }} 项</span><div><button class="icon-button" type="button" title="刷新任务依赖" aria-label="刷新任务依赖" :disabled="loading || saving" @click="load"><RefreshCw :size="15" :class="{ 'spin-icon': loading }" /></button><button v-if="editable" class="icon-button" type="button" title="添加前置任务" aria-label="添加前置任务" :disabled="loading || saving || !ready" :aria-expanded="editorOpen" @click="openEditor"><Plus :size="16" /></button></div></header>
    <p v-if="error" class="notice error" role="alert">{{ error }}</p>
    <p v-if="loading && !ready" class="dependency-empty" role="status">正在读取任务依赖…</p>
    <Transition name="dependency-expand">
    <div v-if="ready && expanded" class="dependency-body-motion"><div class="dependency-body">
      <div v-if="data.blocked" class="dependency-warning" role="status"><GitBranch :size="16" /><span>等待 {{ blockingCount }} 个前置任务完成</span></div>
      <p v-else class="dependency-ready"><Check :size="14" />当前无前置阻塞</p>
      <h4 v-if="data.prerequisites.length" class="dependency-section-label">前置任务 <small>{{ data.prerequisites.length }}</small></h4>
      <p v-if="!data.prerequisites.length" class="dependency-empty">尚未设置前置任务。</p>
      <article v-for="item in data.prerequisites" :key="item.taskId" class="dependency-row" :class="{ blocking: item.blocking }">
        <span class="dependency-node" :class="{ done: item.status === 'DONE' }"><Check v-if="item.status === 'DONE'" :size="13" /><RefreshCw v-else-if="item.status === 'IN_PROGRESS'" :size="13" /><Circle v-else :size="12" /></span><button class="dependency-task-link" type="button" :disabled="disabled || saving" @click="openTask(item)"><strong>{{ item.title }}<ArrowRight :size="12" /></strong><small>{{ statusText(item.status) }}<span v-if="item.blocking"> · 等待完成</span></small><span v-if="item.reason" class="dependency-reason">{{ item.reason }}</span></button>
        <div v-if="editable" class="dependency-actions"><button class="icon-button" type="button" title="编辑依赖原因" aria-label="编辑依赖原因" :disabled="saving || loading" @click="edit(item)"><Pencil :size="14" /></button><button class="icon-button" type="button" title="解除依赖" aria-label="解除依赖" :disabled="saving || loading" @click="remove(item)"><RefreshCw v-if="removingId === item.taskId" :size="14" class="spin-icon" /><Unlink v-else :size="14" /></button></div>
      </article>
      <Transition name="dependency-editor"><div v-if="editorOpen && editable" class="dependency-editor">
        <div class="dependency-editor-heading"><strong v-if="editingId">编辑依赖原因</strong><strong v-else>添加前置任务</strong><button class="icon-button" type="button" aria-label="关闭依赖编辑" :disabled="saving" @click="editorOpen = false"><X :size="14" /></button></div>
        <template v-if="!selected">
          <div class="dependency-search"><input v-model="keyword" type="search" aria-label="搜索前置任务" placeholder="搜索任务标题" :disabled="saving" @keydown.enter.prevent="search()" /><button class="icon-button" type="button" title="搜索前置任务" aria-label="搜索前置任务" :disabled="searching" @click="search()"><Search :size="15" /></button></div>
          <p v-if="searchError" class="notice error" role="alert">{{ searchError }}</p>
          <p v-if="searching" class="dependency-empty" role="status">正在查询…</p>
          <template v-else><button v-for="task in candidates" :key="task.id" class="dependency-candidate" type="button" @click="choose(task)"><span>{{ task.title }}</span><small>{{ statusText(task.status) }}</small><Plus :size="14" /></button><p v-if="!candidates.length" class="dependency-empty">本页没有可添加的任务，可调整搜索或翻页。</p></template>
          <nav v-if="pages > 1" class="dependency-pagination" aria-label="前置任务候选分页"><button class="icon-button" type="button" aria-label="上一页前置任务" :disabled="searching || page <= 1" @click="search(page - 1)"><ChevronLeft :size="15" /></button><span>{{ page }} / {{ pages }}</span><button class="icon-button" type="button" aria-label="下一页前置任务" :disabled="searching || page >= pages" @click="search(page + 1)"><ChevronRight :size="15" /></button></nav>
        </template>
        <template v-else><div class="dependency-selected"><GitBranch :size="15" /><strong>{{ selected.title }}</strong><button v-if="!editingId" class="icon-button" type="button" aria-label="重新选择前置任务" :disabled="saving" @click="selected = null"><X :size="14" /></button></div><label><span>等待原因 <small>{{ reason.length }} / 200</small></span><textarea v-model="reason" maxlength="200" rows="2" aria-label="依赖原因" placeholder="例如：等待接口完成后再开展联调" :disabled="saving"></textarea></label><button class="tool-button dependency-save" type="button" :disabled="saving || loading" @click="save"><RefreshCw v-if="saving" :size="14" class="spin-icon" /><Save v-else :size="14" />保存依赖</button></template>
      </div></Transition>
      <section v-if="data.dependents.length" class="dependency-downstream"><h4 class="dependency-section-label">后续依赖链 <small>{{ data.dependents.length }}</small></h4><button v-for="item in data.dependents" :key="item.taskId" class="dependency-dependent" type="button" :disabled="disabled || saving" :style="{ '--dependency-depth': Math.min(Math.max(item.distance - 1, 0), 2) }" @click="openTask(item)"><ArrowRight :size="14" /><span><strong>{{ item.title }}</strong><small><span v-if="item.distance === 1">直接依赖</span><span v-else>间接依赖 · {{ item.distance }} 层</span> · {{ statusText(item.status) }}<span v-if="item.blocked" class="dependency-waiting"> · 等待前置</span></small></span></button></section>
    </div></div>
    </Transition>
  </section>
</template>
