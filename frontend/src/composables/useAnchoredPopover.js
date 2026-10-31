import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

export function useAnchoredPopover(open, anchor, width = 320) {
  const style = ref({})

  function reposition() {
    if (!open.value || !anchor.value) return
    if (window.innerWidth <= 620) {
      style.value = { position: 'fixed', left: '12px', right: '12px', bottom: 'max(12px, env(safe-area-inset-bottom))', top: 'auto', width: 'auto' }
      return
    }
    const bounds = anchor.value.getBoundingClientRect()
    const left = Math.max(12, Math.min(window.innerWidth - width - 12, bounds.right - width))
    style.value = { position: 'fixed', left: `${left}px`, top: `${bounds.bottom + 10}px`, right: 'auto', bottom: 'auto', width: `${width}px`, maxHeight: `${Math.max(160, window.innerHeight - bounds.bottom - 24)}px` }
  }

  watch(open, async (value) => { if (value) { await nextTick(); reposition() } }, { flush: 'post' })
  onMounted(() => {
    window.addEventListener('resize', reposition)
    window.addEventListener('scroll', reposition, true)
  })
  onBeforeUnmount(() => {
    window.removeEventListener('resize', reposition)
    window.removeEventListener('scroll', reposition, true)
  })

  return style
}
