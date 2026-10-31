export function useInlineExpansion() {
  const animations = new WeakMap()

  function animate(element, frames, done) {
    animations.get(element)?.cancel()
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      done()
      return
    }
    const animation = element.animate(frames, { duration: 420, easing: 'cubic-bezier(.22,.8,.18,1)' })
    animations.set(element, animation)
    animation.finished.then(() => { animations.delete(element); done() }).catch(() => {})
  }

  function enter(element, done) {
    animate(element, [
      { height: '0px', opacity: 0, overflow: 'hidden' },
      { height: `${element.scrollHeight}px`, opacity: 1, overflow: 'hidden' }
    ], done)
  }

  function leave(element, done) {
    animate(element, [
      { height: `${element.getBoundingClientRect().height}px`, opacity: 1, overflow: 'hidden' },
      { height: '0px', opacity: 0, overflow: 'hidden' }
    ], done)
  }

  function cancel(element) { animations.get(element)?.cancel(); animations.delete(element) }
  return { enter, leave, cancel }
}
