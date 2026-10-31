<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue'

const props = defineProps({
  modelValue: { type: String, required: true },
  label: { type: String, required: true },
  options: { type: Array, required: true }
})
const emit = defineEmits(['update:modelValue'])
const scroller = ref(null)
const id = useId()
const rowHeight = 34
let timer
let scrollTarget = null
let localSelection = false
const selectedIndex = computed(() => Math.max(0, props.options.findIndex(option => option.value === props.modelValue)))

function align() {
  scrollTarget = selectedIndex.value * rowHeight
  scroller.value?.scrollTo({ top: scrollTarget, behavior: 'instant' })
  window.clearTimeout(timer)
  timer = window.setTimeout(finishScroll, 160)
}

function select(index) {
  const safeIndex = Math.min(props.options.length - 1, Math.max(0, index))
  localSelection = props.options[safeIndex].value !== props.modelValue
  scrollTarget = safeIndex * rowHeight
  emit('update:modelValue', props.options[safeIndex].value)
  scroller.value?.scrollTo({ top: scrollTarget, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' })
  window.clearTimeout(timer)
  timer = window.setTimeout(finishScroll, 500)
}

function commitScroll() {
  const index = Math.min(props.options.length - 1, Math.max(0, Math.round(scroller.value.scrollTop / rowHeight)))
  if (props.options[index].value !== props.modelValue) emit('update:modelValue', props.options[index].value)
}

function finishScroll() {
  if (!scroller.value) return
  if (scrollTarget !== null) {
    const target = scrollTarget
    scrollTarget = null
    if (Math.abs(scroller.value.scrollTop - target) > 1) scroller.value.scrollTo({ top: target, behavior: 'instant' })
    return
  }
  commitScroll()
}

function cancelSelection() {
  scrollTarget = null
  window.clearTimeout(timer)
}

function onScroll() {
  window.clearTimeout(timer)
  timer = window.setTimeout(finishScroll, 160)
}

function onKeydown(event) {
  const keys = { ArrowUp: -1, ArrowDown: 1, PageUp: -5, PageDown: 5 }
  if (event.key in keys) { event.preventDefault(); select(selectedIndex.value + keys[event.key]) }
  else if (event.key === 'Home' || event.key === 'End') { event.preventDefault(); select(event.key === 'Home' ? 0 : props.options.length - 1) }
}

watch([() => props.modelValue, () => props.options], async () => {
  await nextTick()
  if (localSelection) { localSelection = false; return }
  align()
})
onMounted(align)
onBeforeUnmount(() => window.clearTimeout(timer))
</script>

<template>
  <div class="wheel-column">
    <span class="wheel-label">{{ label }}</span>
    <div class="wheel-window">
      <div class="wheel-selection" aria-hidden="true"></div>
      <div ref="scroller" class="wheel-scroller" role="listbox" :aria-label="label" :aria-activedescendant="`${id}-${selectedIndex}`" tabindex="0" @scroll.passive="onScroll" @scrollend="finishScroll" @wheel.passive="cancelSelection" @pointerdown="cancelSelection" @keydown="onKeydown">
        <div v-for="(option, index) in options" :id="`${id}-${index}`" :key="option.value" role="option" :aria-selected="modelValue === option.value" :class="{ selected: modelValue === option.value }" @click="select(index)">{{ option.label }}</div>
      </div>
    </div>
  </div>
</template>
