import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

export function useAnchoredPopover(open, anchor, width = 320) {
  const style = ref({})

  function reposition() {
    if (!open.value || !anchor.value) return
    if (window.innerWidth <= 620) {
      style.value = { position: 'fixed', left: '12px', right: '12px', bottom: 'max(12px, env(safe-area-inset-bottom))', top: 'auto', width: 'auto', maxHeight: 'min(60dvh, 420px)', '--popover-origin': 'bottom center' }
      return
    }
    const bounds = anchor.value.getBoundingClientRect()
    const actualWidth = Math.min(width, window.innerWidth - 24)
    const left = Math.max(12, Math.min(window.innerWidth - actualWidth - 12, bounds.right - actualWidth))
    const below = window.innerHeight - bounds.bottom - 24
    const above = bounds.top - 24
    const upward = below < 220 && above > below
    style.value = { position: 'fixed', left: `${left}px`, top: upward ? 'auto' : `${bounds.bottom + 10}px`, right: 'auto', bottom: upward ? `${window.innerHeight - bounds.top + 10}px` : 'auto', width: `${actualWidth}px`, maxHeight: `${Math.max(80, upward ? above : below)}px`, '--popover-origin': upward ? 'bottom right' : 'top right' }
  }

  // Position before the caller focuses or reveals options on its next tick.
  watch(open, (value) => { if (value) reposition() }, { flush: 'post' })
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
