import { computed, onBeforeUnmount, onMounted, provide, reactive, ref, watch } from 'vue'
import { addPlannedItem, getPlanningWeek, removePlannedItem } from '../services/planning'
import { shanghaiDate } from '../utils/planning'

export function usePlanning(user) {
  const data = ref({ startDate: '', endDate: '', days: [] })
  const loading = ref(false)
  const error = ref('')
  const selectedDate = ref(shanghaiDate())
  const clockDate = ref(shanghaiDate())
  const pending = reactive(new Set())
  const current = computed(() => data.value.startDate === clockDate.value)
  const selectedDay = computed(() => {
    if (!current.value) return null
    return data.value.days.find(day => day.date === selectedDate.value) || null
  })
  let enabled = false
  let generation = 0
  let timer
  let writeTimer

  async function refresh() {
    if (!user.value) return
    enabled = true
    const id = ++generation
    const owner = user.value.id
    loading.value = true
    try {
      const result = await getPlanningWeek()
      if (id !== generation || owner !== user.value?.id) return
      clockDate.value = shanghaiDate()
      if (result.startDate !== clockDate.value) throw new Error('日期已变化，请重新读取七日规划。')
      if (!Array.isArray(result.days) || result.days.length !== 7
          || result.days.some(day => !Array.isArray(day.records))) {
        throw new Error('七日规划数据不完整，请重试。')
      }
      data.value = result
      if (!result.days.some(day => day.date === selectedDate.value)) selectedDate.value = result.startDate
      error.value = ''
    } catch (e) {
      if (id === generation && owner === user.value?.id) error.value = e.message
    } finally {
      if (id === generation) loading.value = false
    }
  }

  function record(date, kind, id) {
    if (!current.value) return null
    const day = data.value.days.find(day => day.date === date)
    return day?.records.find(item => !item.preview && item.kind === kind && String(item.id) === String(id)) || null
  }

  async function setManual(date, kind, id, manual) {
    const key = `${date}:${kind}:${id}`
    if (!user.value || pending.has(key)) return false
    const owner = user.value.id
    pending.add(key)
    try {
      if (manual) await addPlannedItem(date, kind, id)
      else await removePlannedItem(date, kind, id)
      if (owner !== user.value?.id) return false
      await refresh()
      return true
    } finally {
      if (owner === user.value?.id) pending.delete(key)
    }
  }

  function afterWrite() {
    if (!enabled || !user.value) return
    window.clearTimeout(writeTimer)
    writeTimer = window.setTimeout(refresh, 100)
  }
  function checkDate() {
    const date = shanghaiDate()
    clockDate.value = date
    if (!enabled || !user.value || loading.value) return
    const today = data.value.days.find(day => day.date === date)
    const overdue = today?.records.some(item => !item.preview && item.dueAt
      && item.category !== 'OVERDUE' && Date.parse(`${item.dueAt}+08:00`) < Date.now())
    const awaitingGeneration = today?.records.some(item => item.preview)
    if (!current.value || overdue || awaitingGeneration) void refresh()
  }
  function onFocus() {
    clockDate.value = shanghaiDate()
    if (enabled) void refresh()
  }
  watch(clockDate, date => {
    if (data.value.startDate !== date) {
      generation++
      loading.value = false
      data.value = { startDate: '', endDate: '', days: [] }
      selectedDate.value = date
    }
  }, { flush: 'sync' })
  watch(() => user.value?.id, () => {
    generation++
    enabled = false
    loading.value = false
    error.value = ''
    pending.clear()
    window.clearTimeout(writeTimer)
    data.value = { startDate: '', endDate: '', days: [] }
    selectedDate.value = shanghaiDate()
    clockDate.value = shanghaiDate()
  }, { flush: 'sync' })
  onMounted(() => {
    timer = window.setInterval(checkDate, 15000)
    window.addEventListener('focus', onFocus)
    window.addEventListener('ai-todo:write', afterWrite)
  })
  onBeforeUnmount(() => {
    generation++
    window.clearInterval(timer)
    window.clearTimeout(writeTimer)
    window.removeEventListener('focus', onFocus)
    window.removeEventListener('ai-todo:write', afterWrite)
  })
  const planning = { data, loading, error, selectedDate, selectedDay, clockDate, current, pending, refresh, record, setManual }
  provide('planningWeek', planning)
  return planning
}
