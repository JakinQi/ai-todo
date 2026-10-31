<script setup>
import { computed } from 'vue'
import { Clock3, Sun } from '@lucide/vue'
import WheelColumn from './WheelColumn.vue'

const props = defineProps({ parts: { type: Object, required: true } })
const emit = defineEmits(['change'])
const now = new Date()
const pad = value => String(value).padStart(2, '0')
const year = computed(() => String(Number(props.parts.year) || now.getFullYear()))
const month = computed(() => pad(Math.min(12, Math.max(1, Number(props.parts.month) || now.getMonth() + 1))))
const daysInMonth = computed(() => new Date(Number(year.value), Number(month.value), 0).getDate())
const day = computed(() => pad(Math.min(daysInMonth.value, Math.max(1, Number(props.parts.day) || now.getDate()))))
const hour = computed(() => pad(Math.min(23, Math.max(0, Number(props.parts.hour) || 0))))
const minute = computed(() => pad(Math.min(59, Math.max(0, Number(props.parts.minute) || 0))))
const endOfDay = computed(() => (!props.parts.hour && !props.parts.minute) || (props.parts.hour === '23' && props.parts.minute === '59'))
const options = (count, start = 0, suffix = '') => Array.from({ length: count }, (_, index) => ({ value: pad(index + start), label: `${pad(index + start)}${suffix}` }))
const years = computed(() => {
  const start = Math.min(now.getFullYear() - 10, Number(year.value))
  const end = Math.max(now.getFullYear() + 50, Number(year.value))
  return Array.from({ length: end - start + 1 }, (_, index) => ({ value: String(start + index), label: `${start + index}` }))
})
const months = options(12, 1)
const days = computed(() => options(daysInMonth.value, 1))
const hours = options(24)
const minutes = options(60)

function change(part, value) {
  const next = { year: year.value, month: month.value, day: day.value, hour: endOfDay.value ? '23' : hour.value, minute: endOfDay.value ? '59' : minute.value, [part]: value }
  next.day = pad(Math.min(Number(next.day), new Date(Number(next.year), Number(next.month), 0).getDate()))
  emit('change', next)
}

function setMode(wholeDay) {
  emit('change', { year: year.value, month: month.value, day: day.value, hour: wholeDay ? '23' : '18', minute: wholeDay ? '59' : '00' })
}
</script>

<template>
  <div class="due-wheel-picker">
    <div class="due-mode-control" aria-label="截止方式">
      <button type="button" :class="{ active: endOfDay }" :aria-pressed="endOfDay" @click="setMode(true)"><Sun :size="14" />当天结束</button>
      <button type="button" :class="{ active: !endOfDay }" :aria-pressed="!endOfDay" @click="setMode(false)"><Clock3 :size="14" />指定时刻</button>
    </div>
    <div class="due-date-wheels">
      <WheelColumn :model-value="year" label="年" :options="years" @update:model-value="change('year', $event)" />
      <WheelColumn :model-value="month" label="月" :options="months" @update:model-value="change('month', $event)" />
      <WheelColumn :model-value="day" label="日" :options="days" @update:model-value="change('day', $event)" />
    </div>
    <div v-if="!endOfDay" class="due-time-wheels">
      <WheelColumn :model-value="hour" label="时" :options="hours" @update:model-value="change('hour', $event)" />
      <span aria-hidden="true">:</span>
      <WheelColumn :model-value="minute" label="分" :options="minutes" @update:model-value="change('minute', $event)" />
    </div>
  </div>
</template>
