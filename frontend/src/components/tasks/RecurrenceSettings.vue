<script setup>
import { computed } from 'vue'
import GlassSelect from '../common/GlassSelect.vue'

const settings = defineModel({ type: Object, required: true })
defineProps({ disabled: Boolean })
const frequencies = [
  { value: 'DAILY', label: '每天' }, { value: 'WEEKLY', label: '每周' },
  { value: 'MONTHLY', label: '每月' }, { value: 'CUSTOM_WEEKDAYS', label: '自定义星期' }
]
const days = ['一', '二', '三', '四', '五', '六', '日']
const hasWeekdays = computed(() => ['WEEKLY', 'CUSTOM_WEEKDAYS'].includes(settings.value.frequency))
function update(field, value) { settings.value = { ...settings.value, [field]: value } }
function frequency(value) {
  let weekdays = [...settings.value.weekdays]
  if (value === 'WEEKLY') weekdays = [weekdays[0] || 1]
  let monthDay = settings.value.monthDay
  if (!monthDay) monthDay = 1
  settings.value = { ...settings.value, frequency: value, weekdays, monthDay }
}
function toggleDay(day) {
  if (settings.value.frequency === 'WEEKLY') { update('weekdays', [day]); return }
  let weekdays = [...settings.value.weekdays, day]
  if (settings.value.weekdays.includes(day)) weekdays = settings.value.weekdays.filter(value => value !== day)
  update('weekdays', weekdays.sort((a, b) => a - b))
}
</script>
<template>
  <fieldset class="recurrence-settings" :disabled="disabled">
    <label><span>重复频率</span><GlassSelect :model-value="settings.frequency" :options="frequencies" label="重复频率" :disabled="disabled" @update:model-value="frequency" /></label>
    <div v-if="hasWeekdays" class="recurrence-weekdays" role="group" aria-label="重复星期"><button v-for="(day, index) in days" :key="day" type="button" :class="{ active: settings.weekdays.includes(index + 1) }" :aria-pressed="settings.weekdays.includes(index + 1)" :aria-label="`星期${day}`" @click="toggleDay(index + 1)">{{ day }}</button></div>
    <label v-if="settings.frequency === 'MONTHLY'"><span>每月几号</span><input :value="settings.monthDay" type="number" min="1" max="31" step="1" aria-label="每月几号" @input="update('monthDay', Number($event.target.value))" /></label>
    <label><span>开始日期</span><input :value="settings.startDate" type="date" required aria-label="重复开始日期" @input="update('startDate', $event.target.value)" /></label>
    <label><span>截止时间（可选）</span><input :value="settings.dueTime" type="time" aria-label="重复任务截止时间" @input="update('dueTime', $event.target.value)" /></label>
    <label><span>结束日期（可选）</span><input :value="settings.endDate" type="date" :min="settings.startDate" aria-label="重复结束日期" @input="update('endDate', $event.target.value)" /></label>
  </fieldset>
</template>
