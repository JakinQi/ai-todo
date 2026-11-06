<script setup>
import { computed, inject, nextTick, onMounted, ref, watch } from 'vue'
import { CalendarCheck, CalendarDays, ChevronDown, Circle, Flag, ListChecks, RefreshCw, Repeat2, UsersRound, X } from '@lucide/vue'
import { formatDueAt } from '../../utils/dateTime'
import { groupTodayRecords, todayItemKey } from '../../utils/planning'
import { priorityText, statusText } from '../../utils/tasks'
import PlanningDateButton from './PlanningDateButton.vue'
import RecurrencePanel from './RecurrencePanel.vue'

const props = defineProps({ query: { type: String, default: '' }, filters: { type: Object, required: true }, busy: Boolean })
const emit = defineEmits(['open', 'complete', 'recurrence-changed'])
const planning = inject('planningWeek')
const expanded = ref('')
const feedback = ref('')
const feedbackFailed = ref(false)
const weekNav = ref(null)
const groups = computed(() => groupTodayRecords(planning.selectedDay.value?.records || [], props.query, props.filters))
const selectedIndex = computed(() => Math.max(0, planning.data.value.days.findIndex(day => day.date === planning.selectedDate.value)))
const hasFilters = computed(() => Boolean(props.query.trim() || props.filters.status || props.filters.priority))
const labels = computed(() => {
  if (planning.selectedDate.value === planning.clockDate.value) return { OVERDUE: '已逾期', TODAY: '今天截止', RECURRENCE: '今日周期任务', MANUAL: '手动计划' }
  return { TODAY: '当天截止', RECURRENCE: '周期安排', MANUAL: '手动计划' }
})
function dayLabel(date, options) { return new Date(`${date}T12:00:00+08:00`).toLocaleDateString('zh-CN', { timeZone: 'Asia/Shanghai', ...options }) }
async function remove(item) {
  feedback.value = ''
  feedbackFailed.value = false
  const date = planning.selectedDate.value
  try {
    const saved = await planning.setManual(date, item.kind, item.id, false)
    if (saved && date === planning.selectedDate.value) feedback.value = '已移除该日手动计划；自动纳入的事项仍会显示。'
  } catch (e) {
    if (date !== planning.selectedDate.value) return
    feedbackFailed.value = true
    feedback.value = e.message
  }
}
function select(date) { planning.selectedDate.value = date }
function navigateDays(event, index) {
  const count = planning.data.value.days.length
  let next
  if (event.key === 'ArrowRight') next = (index + 1) % count
  else if (event.key === 'ArrowLeft') next = (index - 1 + count) % count
  else if (event.key === 'Home') next = 0
  else if (event.key === 'End') next = count - 1
  else return
  event.preventDefault()
  select(planning.data.value.days[next].date)
  nextTick(() => weekNav.value?.querySelectorAll('[role="tab"]')[next]?.focus())
}
function open(item) {
  if (item.preview) {
    const key = todayItemKey(item)
    if (expanded.value === key) expanded.value = ''
    else expanded.value = key
    return
  }
  emit('open', item)
}
function origin(item) {
  if (item.kind === 'GROUP_STEP') return `${item.groupName} · 团队步骤`
  return `${item.groupName} · 团队任务`
}
onMounted(() => { void planning.refresh() })
watch(planning.selectedDate, () => { expanded.value = ''; feedback.value = ''; feedbackFailed.value = false })
</script>
<template>
  <section class="planning-week" :aria-busy="planning.loading.value">
    <div class="planning-week-toolbar">
      <div v-if="planning.current.value" class="planning-range"><span class="planning-range-mark"><CalendarDays :size="18" /></span><div><strong>{{ dayLabel(planning.data.value.startDate, { month: 'long' }) }}</strong><span>{{ dayLabel(planning.data.value.startDate, { month: 'numeric', day: 'numeric' }) }} 至 {{ dayLabel(planning.data.value.endDate, { month: 'numeric', day: 'numeric' }) }}</span></div></div>
      <div class="planning-week-tools"><button v-if="planning.selectedDate.value !== planning.clockDate.value" class="planning-today-link" type="button" @click="select(planning.clockDate.value)"><CalendarCheck :size="14" />回到今天</button><button class="icon-button" type="button" title="刷新七日规划" aria-label="刷新七日规划" :disabled="planning.loading.value" @click="planning.refresh"><RefreshCw :size="16" :class="{ 'spin-icon': planning.loading.value }" /></button></div>
    </div>
    <p v-if="planning.error.value" class="notice error" role="alert">{{ planning.error.value }}<button type="button" @click="planning.refresh">重试</button></p>
    <p v-if="planning.loading.value && !planning.current.value" class="lifecycle-empty" role="status">正在读取七日规划…</p>
    <template v-if="planning.current.value">
      <div ref="weekNav" class="planning-week-days" role="tablist" aria-label="选择规划日期" :style="{ '--selected-day': selectedIndex }">
        <button v-for="(day, index) in planning.data.value.days" :id="`planning-tab-${day.date}`" :key="day.date" type="button" role="tab" :class="{ active: day.date === planning.selectedDate.value, today: day.date === planning.clockDate.value }" :aria-label="`${dayLabel(day.date, { month: 'long', day: 'numeric', weekday: 'long' }) }，${day.remaining} 项待办，${day.previewCount} 项预计生成`" :aria-selected="day.date === planning.selectedDate.value" aria-controls="planning-selected-day" :tabindex="day.date === planning.selectedDate.value ? 0 : -1" @click="select(day.date)" @keydown="navigateDays($event, index)">
          <span>{{ day.date === planning.clockDate.value ? '今天' : dayLabel(day.date, { weekday: 'short' }) }}</span><strong>{{ day.date.slice(-2) }}</strong><small>{{ day.remaining }} 项<span class="planning-day-preview" :class="{ empty: !day.previewCount }">{{ day.previewCount ? `预计 ${day.previewCount}` : '暂无预览' }}</span></small>
        </button>
      </div>
      <Transition name="planning-day" mode="out-in">
      <div id="planning-selected-day" :key="planning.selectedDate.value" class="planning-selected-day" role="tabpanel" :aria-labelledby="`planning-tab-${planning.selectedDate.value}`">
      <header class="planning-day-heading"><div><span class="planning-day-eyebrow">{{ dayLabel(planning.selectedDate.value, { weekday: 'long' }) }}</span><h2>{{ dayLabel(planning.selectedDate.value, { month: 'long', day: 'numeric' }) }}</h2></div><span>{{ planning.selectedDay.value?.remaining || 0 }} 项未完成<span v-if="planning.selectedDay.value?.previewCount" class="planning-preview-label"><Repeat2 :size="12" />{{ planning.selectedDay.value.previewCount }} 项预计生成</span></span></header>
      <p v-if="feedback" class="recurrence-feedback" :class="{ error: feedbackFailed }" role="status">{{ feedback }}</p>
      <div v-if="!groups.length" class="planning-empty"><CalendarCheck :size="26" /><strong>{{ hasFilters ? '没有符合条件的事项' : '这一天还没有安排' }}</strong></div>
      <section v-for="group in groups" :key="group.key" class="today-group" :class="`category-${group.key}`">
        <h2>{{ labels[group.key] || group.label }} <small>{{ group.records.length }}</small></h2>
        <template v-for="item in group.records" :key="todayItemKey(item)">
          <article class="today-row planning-row" :class="{ 'planning-preview': item.preview }">
            <Repeat2 v-if="item.preview" class="planning-preview-icon" :size="18" />
            <button v-else class="task-check" type="button" :disabled="busy || planning.loading.value" :aria-label="`完成 ${item.title}`" @click="emit('complete', item)"></button>
            <button class="today-row-content" type="button" :disabled="busy" :aria-expanded="item.preview ? expanded === todayItemKey(item) : undefined" @click="open(item)">
              <span class="today-row-origin"><Circle v-if="item.kind === 'PERSONAL'" :size="13" /><ListChecks v-else-if="item.kind === 'GROUP_STEP'" :size="13" /><UsersRound v-else :size="13" /><span v-if="item.preview">周期任务 · 预计生成</span><span v-else-if="item.kind === 'PERSONAL'">个人任务</span><span v-else>{{ origin(item) }}</span></span>
              <strong>{{ item.title }}</strong><small v-if="item.kind === 'GROUP_STEP'">{{ item.taskTitle }}</small><span v-if="item.recurrenceLabel" class="recurrence-badge">{{ item.recurrenceLabel }}</span>
            </button>
            <div class="today-row-meta"><div class="planning-item-tags"><span v-if="item.preview" class="planning-preview-label">预计生成</span><span v-else class="planning-item-status" :class="`status-${item.status}`"><RefreshCw v-if="item.status === 'IN_PROGRESS'" :size="11" /><Circle v-else :size="10" />{{ statusText(item.status) }}</span><span class="planning-item-priority" :class="`priority-${item.priority}`"><Flag :size="11" />{{ priorityText(item.priority) }}优先级</span></div><time :class="{ undated: !item.dueAt }"><CalendarDays :size="13" />{{ item.dueAt ? formatDueAt(item.dueAt) : '未设截止' }}</time></div>
            <div class="planning-row-actions"><button v-if="item.preview" class="icon-button planning-preview-toggle" type="button" :aria-label="`查看重复模板 ${item.title}`" :aria-expanded="expanded === todayItemKey(item)" @click="open(item)"><ChevronDown :size="16" :class="{ rotated: expanded === todayItemKey(item) }" /></button><template v-else><PlanningDateButton :kind="item.kind" :id="item.id" :disabled="busy" /><button v-if="item.manual" class="icon-button" type="button" title="移除该日手动计划" aria-label="移除该日手动计划" :disabled="busy || planning.loading.value || planning.pending.has(`${planning.selectedDate.value}:${item.kind}:${item.id}`)" @click="remove(item)"><X :size="15" /></button></template></div>
          </article>
          <Transition name="planning-detail"><div v-if="item.preview && expanded === todayItemKey(item)" class="planning-preview-editor"><div class="planning-preview-clip"><RecurrencePanel :rule-id="item.recurrenceRuleId" @changed="emit('recurrence-changed', $event)" /></div></div></Transition>
        </template>
      </section>
      </div>
      </Transition>
    </template>
  </section>
</template>
