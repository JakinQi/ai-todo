<script setup>
import { computed, inject } from 'vue'
import { CalendarDays, Circle, Flag, ListChecks, RefreshCw, Repeat2, UsersRound } from '@lucide/vue'
import TodayButton from './TodayButton.vue'
import { groupTodayRecords } from '../../utils/planning'
import { formatDueAt } from '../../utils/dateTime'
import { priorityText, statusText } from '../../utils/tasks'

const props = defineProps({ query: { type: String, default: '' }, filters: { type: Object, required: true }, busy: Boolean })
const emit = defineEmits(['open', 'complete'])
const plan = inject('todayPlan')
const groups = computed(() => {
  if (!plan.current.value) return []
  return groupTodayRecords(plan.data.value.records, props.query, props.filters)
})
</script>
<template>
  <div class="today-list" :aria-busy="plan.loading.value">
    <div v-if="plan.error.value" class="notice error" role="alert">{{ plan.error.value }}<button type="button" @click="plan.refresh">重试</button></div>
    <p v-if="plan.loading.value && !plan.data.value.date" class="lifecycle-empty" role="status">正在读取今日待办…</p>
    <p v-else-if="!groups.length && !plan.error.value" class="lifecycle-empty">当前没有未完成的今日事项。</p>
    <section v-for="group in groups" :key="group.key" class="today-group" :class="`category-${group.key}`">
      <h2>{{ group.label }} <small>{{ group.records.length }}</small></h2>
      <article v-for="item in group.records" :key="`${item.kind}:${item.id}`" class="today-row" :class="`priority-${item.priority}`">
        <button class="task-check" type="button" :disabled="busy || plan.loading.value || !plan.current.value" :aria-label="`完成 ${item.title}`" @click="emit('complete', item)"></button>
        <button class="today-row-content" type="button" :disabled="busy" @click="emit('open', item)">
          <span class="today-row-origin"><Circle v-if="item.kind === 'PERSONAL'" :size="13" /><ListChecks v-else-if="item.kind === 'GROUP_STEP'" :size="13" /><UsersRound v-else :size="13" /><span v-if="item.kind === 'PERSONAL'">个人任务</span><span v-else>{{ item.groupName }}</span><span v-if="item.kind === 'GROUP_STEP'"> · 团队步骤</span><span v-else-if="item.kind === 'GROUP_TASK'"> · 团队任务</span></span>
          <strong>{{ item.title }}</strong><small v-if="item.kind === 'GROUP_STEP'">{{ item.taskTitle }}</small>
          <span v-if="item.recurrenceLabel" class="recurrence-badge"><Repeat2 :size="12" />{{ item.recurrenceLabel }}</span>
        </button>
        <div class="today-row-meta"><div class="planning-item-tags"><span class="planning-item-status" :class="`status-${item.status}`"><RefreshCw v-if="item.status === 'IN_PROGRESS'" :size="11" /><Circle v-else :size="10" />{{ statusText(item.status) }}</span><span class="planning-item-priority" :class="`priority-${item.priority}`"><Flag :size="11" />{{ priorityText(item.priority) }}优先级</span></div><time :class="{ undated: !item.dueAt }"><CalendarDays :size="13" />{{ item.dueAt ? formatDueAt(item.dueAt) : '未设截止' }}</time></div>
        <TodayButton :kind="item.kind" :id="item.id" :disabled="busy" />
      </article>
    </section>
  </div>
</template>
