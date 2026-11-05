<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'
import { ArrowRight, CalendarDays, ChevronLeft, ChevronRight, ListChecks, Menu, RefreshCw, UsersRound } from '@lucide/vue'
import { listMyCollaborations } from '../../services/api'
import { getGroupAssignmentTarget } from '../../services/groupLifecycle'
import { formatDueAt } from '../../utils/dateTime'
import { statusText, priorityText } from '../../utils/tasks'
import TodayButton from '../tasks/TodayButton.vue'

const emit = defineEmits(['open-sidebar', 'open-task'])
const items = ref([])
const page = ref(1)
const pages = ref(0)
const total = ref(0)
const loading = ref(false)
const opening = ref(false)
const error = ref('')
let generation = 0

async function load(target = page.value) {
  const id = ++generation
  loading.value = true
  error.value = ''
  try {
    const result = await listMyCollaborations(target, 20)
    if (id !== generation) return
    if (target > 1 && result.records.length === 0) {
      await load(1)
      return
    }
    items.value = result.records
    page.value = result.page
    pages.value = result.pages
    total.value = result.total
  } catch (e) {
    if (id === generation) { error.value = e.message; items.value = [] }
  } finally {
    if (id === generation) loading.value = false
  }
}

async function open(item) {
  if (opening.value) return
  opening.value = true
  error.value = ''
  const id = generation
  try {
    const target = await getGroupAssignmentTarget(item.groupId, item)
    if (id === generation) emit('open-task', target)
  } catch (e) {
    if (id !== generation) return
    if ([403, 404, 409].includes(e.status)) await load()
    error.value = e.message
  } finally { opening.value = false }
}
function onFocus() { if (!opening.value) void load() }
function todayKind(item) {
  if (item.kind === 'STEP') return 'GROUP_STEP'
  return 'GROUP_TASK'
}
onMounted(() => { void load(); window.addEventListener('focus', onFocus) })
onBeforeUnmount(() => { generation++; window.removeEventListener('focus', onFocus) })
</script>

<template>
  <header class="board-header"><div class="board-title"><button class="mobile-menu-button" type="button" aria-label="打开导航" @click="emit('open-sidebar')"><Menu :size="20" /></button><p class="date-line">团队协作</p><h1>我的协作事项</h1></div><button class="icon-button" type="button" :disabled="loading" title="刷新事项" aria-label="刷新协作事项" @click="load()"><RefreshCw :size="18" /></button></header>
  <div class="board-summary"><span><b>{{ total }}</b> 项未完成事项</span></div>
  <div class="collaboration-list-scroll">
  <div v-if="error" class="notice error" role="alert">{{ error }}<button type="button" @click="load()">重试</button></div>
  <p v-if="loading" class="lifecycle-empty" role="status">正在读取协作事项…</p>
  <p v-else-if="!items.length && !error" class="lifecycle-empty">当前没有分配给你的未完成协作事项。</p>
  <section v-else class="my-collaborations" aria-label="未完成协作事项">
    <article v-for="item in items" :key="`${item.kind}-${item.id}`" class="collaboration-planning-row">
    <button type="button" class="collaboration-work-row" :disabled="opening" @click="open(item)">
      <ListChecks v-if="item.kind === 'STEP'" :size="18" /><UsersRound v-else :size="18" />
      <span class="collaboration-work-copy"><small>{{ item.groupName }} · {{ item.kind === 'STEP' ? '步骤' : '团队任务' }}</small><strong>{{ item.title }}</strong><small v-if="item.kind === 'STEP'">{{ item.taskTitle }} · 父任务{{ statusText(item.taskStatus) }}</small></span>
      <span class="collaboration-work-meta"><span>{{ statusText(item.status) }} · {{ priorityText(item.priority) }}优先级</span><span><CalendarDays :size="13" />{{ formatDueAt(item.dueAt) }}</span></span><ArrowRight :size="16" />
    </button>
    <TodayButton :kind="todayKind(item)" :id="item.id" :disabled="opening" />
    </article>
  </section>
  </div>
  <nav v-if="pages > 1" class="collaboration-pagination" aria-label="协作事项分页"><button type="button" :disabled="page <= 1 || loading" aria-label="上一页" @click="load(page - 1)"><ChevronLeft :size="17" /></button><span>{{ page }} / {{ pages }}</span><button type="button" :disabled="page >= pages || loading" aria-label="下一页" @click="load(page + 1)"><ChevronRight :size="17" /></button></nav>
</template>
