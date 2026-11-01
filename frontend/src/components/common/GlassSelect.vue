<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue'
import { Check, ChevronDown } from '@lucide/vue'
import { useAnchoredPopover } from '../../composables/useAnchoredPopover'

const props = defineProps({
  modelValue: { type: [String, Number], default: '' },
  options: { type: Array, required: true },
  label: { type: String, required: true },
  disabled: Boolean
})
const emit = defineEmits(['update:modelValue'])
const open = ref(false)
const trigger = ref(null)
const panel = ref(null)
const active = ref(0)
const id = useId()
const style = useAnchoredPopover(open, trigger, 260)
const selectedIndex = computed(() => props.options.findIndex(option => String(option.value) === String(props.modelValue)))
const selected = computed(() => props.options[selectedIndex.value])
let search = ''
let searchTimer

function close(restore = false) {
  open.value = false
  if (restore) trigger.value?.focus({ preventScroll: true })
}
async function show() {
  if (props.disabled || !props.options.length) return
  if (open.value) { close(true); return }
  active.value = Math.max(0, selectedIndex.value)
  open.value = true
  await nextTick()
  panel.value?.focus({ preventScroll: true })
  reveal()
}
function reveal() { panel.value?.querySelector(`[data-option-index="${active.value}"]`)?.scrollIntoView({ block: 'nearest' }) }
function choose(index) {
  const option = props.options[index]
  if (!option) return
  emit('update:modelValue', option.value)
  close(true)
}
function keydown(event) {
  if (event.key === 'Escape') { event.preventDefault(); event.stopPropagation(); close(true); return }
  if (event.key === 'Tab') { close(true); return }
  if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); choose(active.value); return }
  const direction = { ArrowDown: 1, ArrowUp: -1 }[event.key]
  if (direction || event.key === 'Home' || event.key === 'End') {
    event.preventDefault()
    active.value = direction ? (active.value + direction + props.options.length) % props.options.length : event.key === 'Home' ? 0 : props.options.length - 1
    nextTick(reveal)
  } else if (event.key.length === 1 && !event.ctrlKey && !event.metaKey) {
    search += event.key.toLocaleLowerCase()
    window.clearTimeout(searchTimer)
    searchTimer = window.setTimeout(() => { search = '' }, 600)
    const index = props.options.findIndex(option => option.label.toLocaleLowerCase().startsWith(search))
    if (index >= 0) { active.value = index; nextTick(reveal) }
  }
}
function outside(event) { if (open.value && !trigger.value?.contains(event.target) && !panel.value?.contains(event.target)) close() }
watch(() => props.disabled, disabled => { if (disabled) close() })
onMounted(() => document.addEventListener('pointerdown', outside))
onBeforeUnmount(() => { document.removeEventListener('pointerdown', outside); window.clearTimeout(searchTimer) })
</script>

<template>
  <button ref="trigger" class="glass-select-trigger" :class="{ open }" type="button" role="combobox" :aria-label="label" :aria-expanded="open" aria-haspopup="listbox" :aria-controls="`${id}-options`" :disabled="disabled" @click="show" @keydown.down.prevent="show" @keydown.up.prevent="show">
    <span>{{ selected?.label || '请选择' }}</span><ChevronDown :size="14" />
  </button>
  <Teleport to="body">
    <Transition name="glass-option">
      <div v-if="open" :id="`${id}-options`" ref="panel" class="glass-select-menu" :style="style" role="listbox" :aria-label="`${label}选项`" :aria-activedescendant="`${id}-option-${active}`" tabindex="-1" @keydown="keydown">
        <div v-for="(option, index) in options" :id="`${id}-option-${index}`" :key="option.value" class="glass-select-option" :class="{ selected: index === selectedIndex, highlighted: index === active }" :data-option-index="index" role="option" :aria-selected="index === selectedIndex" @pointermove="active = index" @click="choose(index)"><span><strong>{{ option.label }}</strong><small v-if="option.description">{{ option.description }}</small></span><Check v-if="index === selectedIndex" :size="15" /></div>
      </div>
    </Transition>
  </Teleport>
</template>
