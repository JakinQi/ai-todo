import { ref, watch } from 'vue'

const MAX_ENTRIES = 20

export function useAiHistory(user) {
  const history = ref([])
  const storageKey = () => user.value?.id != null ? `aiTodoAdviceHistory:${user.value.id}` : null

  watch(() => user.value?.id, () => {
    history.value = []
    const key = storageKey()
    if (!key) return
    try {
      const entries = JSON.parse(localStorage.getItem(key) || '[]')
      if (Array.isArray(entries)) {
        history.value = entries.filter(entry => (
          typeof entry?.id === 'string' && typeof entry.message === 'string' &&
          typeof entry.advice === 'string' && typeof entry.createdAt === 'string'
        )).slice(0, MAX_ENTRIES)
      }
    } catch {
      history.value = []
    }
  }, { immediate: true, flush: 'sync' })

  function record(message, advice) {
    const entry = { id: crypto.randomUUID(), message, advice, createdAt: new Date().toISOString() }
    history.value = [entry, ...history.value].slice(0, MAX_ENTRIES)
    try {
      const key = storageKey()
      if (key) localStorage.setItem(key, JSON.stringify(history.value))
    } catch {
      // The current session remains usable when browser storage is unavailable.
    }
    return entry
  }

  return { history, record }
}
