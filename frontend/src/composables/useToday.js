import { computed, onBeforeUnmount, onMounted, provide, reactive, ref, watch } from 'vue'
import { addTodayItem, getToday, removeTodayItem } from '../services/planning'
import { shanghaiDate, todayItemKey } from '../utils/planning'

export function useToday(user) {
  const data = ref({ date: '', total: 0, completed: 0, remaining: 0, records: [] })
  const loading = ref(false)
  const error = ref('')
  const clockDate = ref(shanghaiDate())
  const pending = reactive(new Set())
  let generation = 0
  let timer
  let writeTimer
  const current = computed(() => data.value.date === clockDate.value)

  async function refresh() {
    if (!user.value) return
    const id = ++generation
    const owner = user.value.id
    loading.value = true
    try {
      const result = await getToday()
      if (id !== generation || user.value?.id !== owner) return
      if (!Array.isArray(result.records) || !result.date) throw new Error('今日待办数据不完整，请重试。')
      clockDate.value = shanghaiDate()
      if (result.date !== clockDate.value) throw new Error('日期已变化，请重新读取今日待办。')
      data.value = result
      error.value = ''
    } catch (e) {
      if (id === generation && user.value?.id === owner) error.value = e.message
    } finally {
      if (id === generation) loading.value = false
    }
  }

  function record(kind, id) {
    if (!current.value) return null
    return data.value.records.find(item => todayItemKey(item) === `${kind}:${id}`)
  }

  async function setManual(kind, id, manual) {
    const key = `${kind}:${id}`
    if (pending.has(key) || !user.value) return false
    const owner = user.value.id
    pending.add(key)
    try {
      if (manual) await addTodayItem(kind, id)
      else await removeTodayItem(kind, id)
      if (owner !== user.value?.id) return false
      await refresh()
      return true
    } finally {
      if (owner === user.value?.id) pending.delete(key)
    }
  }

  function afterWrite() {
    window.clearTimeout(writeTimer)
    writeTimer = window.setTimeout(refresh, 100)
  }
  function checkToday() {
    const date = shanghaiDate()
    if (date !== clockDate.value || (user.value && data.value.date !== date)) {
      clockDate.value = date
      void refresh()
      return
    }
    if (!user.value || loading.value) return
    const now = Date.now()
    const crossedDeadline = data.value.records.some(item => {
      if (!item.dueAt || item.category === 'OVERDUE') return false
      // API deadlines use Shanghai wall time, independent of the browser's timezone.
      return Date.parse(`${item.dueAt}+08:00`) < now
    })
    if (crossedDeadline) {
      void refresh()
    }
  }
  function onFocus() { clockDate.value = shanghaiDate(); void refresh() }

  watch(clockDate, date => {
    if (data.value.date !== date) {
      data.value = { date: '', total: 0, completed: 0, remaining: 0, records: [] }
    }
  }, { flush: 'sync' })

  watch(() => user.value?.id, () => {
    generation++
    data.value = { date: '', total: 0, completed: 0, remaining: 0, records: [] }
    pending.clear()
    error.value = ''
    loading.value = false
    window.clearTimeout(writeTimer)
    if (user.value) void refresh()
  }, { flush: 'sync' })
  onMounted(() => {
    window.addEventListener('focus', onFocus)
    window.addEventListener('ai-todo:write', afterWrite)
    timer = window.setInterval(checkToday, 15000)
  })
  onBeforeUnmount(() => {
    generation++
    window.clearInterval(timer)
    window.clearTimeout(writeTimer)
    window.removeEventListener('focus', onFocus)
    window.removeEventListener('ai-todo:write', afterWrite)
  })

  const plan = { data, loading, error, current, clockDate, pending, refresh, record, setManual }
  provide('todayPlan', plan)
  return plan
}
