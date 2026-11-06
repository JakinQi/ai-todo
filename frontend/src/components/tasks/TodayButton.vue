<script setup>
import { computed, inject, ref, watch } from 'vue'
import { CalendarCheck, CalendarPlus, RefreshCw } from '@lucide/vue'
import PlanningDateButton from './PlanningDateButton.vue'

const props = defineProps({ kind: { type: String, required: true }, id: { type: [Number, String], required: true }, disabled: Boolean })
const plan = inject('todayPlan')
const feedback = ref('')
const failed = ref(false)
const item = computed(() => plan.record(props.kind, props.id))
const busy = computed(() => plan.pending.has(`${props.kind}:${props.id}`))
const label = computed(() => {
  if (busy.value) return '正在更新今日计划'
  if (item.value?.manual) return '移出今日计划'
  if (item.value) return '已在今日待办 · 加入今日计划'
  return '加入今日计划'
})
watch([() => props.kind, () => props.id, plan.clockDate], () => { feedback.value = ''; failed.value = false })
async function toggle() {
  feedback.value = ''
  failed.value = false
  const kind = props.kind, id = props.id, date = plan.clockDate.value
  const removing = Boolean(item.value?.manual)
  try {
    let manual = true
    if (removing) manual = false
    const saved = await plan.setManual(kind, id, manual)
    if (!saved || kind !== props.kind || id !== props.id || date !== plan.clockDate.value) return
    feedback.value = '已加入今日计划'
    if (removing) feedback.value = '已移出手动计划；自动纳入的事项仍会显示'
  } catch (e) {
    if (kind !== props.kind || id !== props.id || date !== plan.clockDate.value) return
    failed.value = true
    feedback.value = e.message
  }
}
</script>
<template>
  <span class="today-action" @click.stop @keydown.enter.stop>
    <button class="icon-button today-plan-button" type="button" :class="{ active: item }" :disabled="disabled || busy || plan.loading.value || !plan.current.value" :title="label" :aria-label="label" :aria-pressed="Boolean(item?.manual)" @click="toggle">
      <RefreshCw v-if="busy" class="spin-icon" :size="16" /><CalendarCheck v-else-if="item" :size="16" /><CalendarPlus v-else :size="16" />
    </button>
    <PlanningDateButton :kind="kind" :id="id" :disabled="disabled || busy" />
    <small v-if="feedback" class="today-action-feedback" :class="{ error: failed }" role="status">{{ feedback }}</small>
  </span>
</template>
