import { nextTick, onBeforeUnmount, watch } from 'vue'

const dialogLocks = new Set()

export function useDialogFocus(isOpen, element, close) {
  let opener = null
  const lock = Symbol('dialog')
  function unlock() {
    dialogLocks.delete(lock)
    document.body.classList.toggle('dialog-layer-open', dialogLocks.size > 0)
  }
  watch(isOpen, async open => {
    if (open) {
      dialogLocks.add(lock)
      document.body.classList.add('dialog-layer-open')
      opener = document.activeElement
      await nextTick()
      element.value?.querySelector('button:not(:disabled), input:not(:disabled), textarea:not(:disabled)')?.focus({ preventScroll: true })
    } else {
      unlock()
      if (opener?.isConnected && (document.activeElement === document.body || element.value?.contains(document.activeElement))) opener.focus({ preventScroll: true })
    }
  }, { flush: 'post', immediate: true })
  onBeforeUnmount(unlock)

  return function onKeydown(event) {
    if (event.key === 'Escape') { event.stopPropagation(); close(); return }
    if (event.key !== 'Tab') return
    const controls = [...(element.value?.querySelectorAll('button:not(:disabled), input:not(:disabled), textarea:not(:disabled), [tabindex="0"]') || [])].filter(control => control.getClientRects().length)
    if (!controls.length) { event.preventDefault(); return }
    if (event.shiftKey && document.activeElement === controls[0]) { event.preventDefault(); controls.at(-1).focus() }
    else if (!event.shiftKey && document.activeElement === controls.at(-1)) { event.preventDefault(); controls[0].focus() }
  }
}
