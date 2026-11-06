<script setup>
import { inject, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue'
import { CalendarRange, Check, Plus, RefreshCw, X } from '@lucide/vue'
import { useAnchoredPopover } from '../../composables/useAnchoredPopover'

const props = defineProps({ kind: { type: String, required: true }, id: { type: [Number, String], required: true }, disabled: Boolean })
const planning = inject('planningWeek', null)
const open = ref(false)
const anchor = ref(null)
const panel = ref(null)
const feedback = ref('')
const failed = ref(false)
const panelId = useId()
const style = useAnchoredPopover(open, anchor, 310)
watch([() => props.kind, () => props.id], () => { open.value = false; feedback.value = '' })
watch(() => planning?.clockDate.value, () => { open.value = false; feedback.value = '' })
watch(() => props.disabled, value => { if (value) open.value = false })

function label(date) {
  return new Date(`${date}T12:00:00+08:00`).toLocaleDateString('zh-CN', { timeZone: 'Asia/Shanghai', month: 'numeric', day: 'numeric', weekday: 'short' })
}
function relativeLabel(date, index) {
  if (date === planning.clockDate.value) return '今天'
  if (index === 1) return '明天'
  return new Date(`${date}T12:00:00+08:00`).toLocaleDateString('zh-CN', { timeZone: 'Asia/Shanghai', weekday: 'long' })
}
function close(restoreFocus = false) {
  open.value = false
  if (restoreFocus) anchor.value?.focus({ preventScroll: true })
}
function busy(date) { return planning.pending.has(`${date}:${props.kind}:${props.id}`) }
function manual(date) { return Boolean(planning.record(date, props.kind, props.id)?.manual) }
async function toggle() {
  if (props.disabled) return
  open.value = !open.value
  feedback.value = ''
  failed.value = false
  if (!open.value) return
  await nextTick()
  panel.value?.focus({ preventScroll: true })
  await planning.refresh()
}
function navigate(event) {
  const options = [...(panel.value?.querySelectorAll('.planning-date-options > button:not(:disabled)') || [])]
  if (!options.length) return
  const current = options.indexOf(document.activeElement)
  let index
  if (event.key === 'ArrowDown') index = (current + 1) % options.length
  else if (event.key === 'ArrowUp') index = current <= 0 ? options.length - 1 : current - 1
  else if (event.key === 'Home') index = 0
  else if (event.key === 'End') index = options.length - 1
  else return
  event.preventDefault()
  options[index].focus({ preventScroll: true })
  options[index].scrollIntoView({ block: 'nearest' })
}
async function assign(date) {
  const kind = props.kind, id = props.id
  const removing = manual(date)
  feedback.value = ''
  failed.value = false
  try {
    const saved = await planning.setManual(date, kind, id, !removing)
    if (!saved || kind !== props.kind || id !== props.id) return
    feedback.value = `已安排在 ${label(date)}`
    if (removing) feedback.value = '已移除该日手动计划；自动纳入的事项仍会显示。'
  } catch (e) {
    if (kind !== props.kind || id !== props.id) return
    failed.value = true
    feedback.value = e.message
  }
}
function outside(event) {
  if (!anchor.value?.contains(event.target) && !panel.value?.contains(event.target)) open.value = false
}
function escape(event) {
  if (!open.value || event.key !== 'Escape') return
  event.preventDefault()
  event.stopPropagation()
  close(true)
}
onMounted(() => { document.addEventListener('pointerdown', outside); document.addEventListener('focusin', outside); document.addEventListener('keydown', escape, true) })
onBeforeUnmount(() => { document.removeEventListener('pointerdown', outside); document.removeEventListener('focusin', outside); document.removeEventListener('keydown', escape, true) })
</script>
<template>
  <span v-if="planning" class="planning-date-action" @click.stop @keydown.enter.stop @keydown.esc.stop.prevent="close(true)">
    <button ref="anchor" class="icon-button today-plan-button" type="button" title="安排日期" aria-label="安排日期" :aria-controls="panelId" :aria-expanded="open" :disabled="disabled" @click="toggle"><CalendarRange :size="16" /></button>
    <Teleport to="body">
      <Transition name="planning-popover">
      <div v-if="open" :id="panelId" ref="panel" class="workspace-popover planning-date-popover" :style="style" role="region" aria-label="安排日期" tabindex="-1" @click.stop @keydown="navigate" @keydown.enter.stop @keydown.esc.stop.prevent="close(true)">
        <header><span class="planning-date-mark"><CalendarRange :size="18" /></span><div><strong>安排日期</strong><small>未来 7 天</small></div><button class="icon-button" type="button" aria-label="关闭日期安排" @click="close(true)"><X :size="15" /></button></header>
        <p v-if="planning.error.value" class="notice error" role="alert">{{ planning.error.value }}<button type="button" @click="planning.refresh">重试</button></p>
        <p v-if="planning.loading.value" role="status">正在读取计划…</p>
        <div v-if="planning.current.value" class="planning-date-options">
          <button v-for="(day, index) in planning.data.value.days" :key="day.date" type="button" :class="{ active: manual(day.date) }" :disabled="disabled || planning.loading.value || busy(day.date)" :aria-pressed="manual(day.date)" @click="assign(day.date)">
            <span class="planning-date-day"><strong>{{ day.date.slice(-2) }}</strong></span><span class="planning-date-copy"><strong>{{ relativeLabel(day.date, index) }}</strong><small>{{ label(day.date) }}</small></span><RefreshCw v-if="busy(day.date)" :size="14" class="spin-icon" /><Check v-else-if="manual(day.date)" :size="14" /><Plus v-else :size="14" />
          </button>
        </div>
        <p v-if="feedback" class="planning-date-feedback" :class="{ error: failed }" role="status">{{ feedback }}</p>
      </div>
      </Transition>
    </Teleport>
  </span>
</template>
