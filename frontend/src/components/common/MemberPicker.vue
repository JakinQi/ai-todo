<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Check, ChevronDown, UserRound } from '@lucide/vue'
const props = defineProps({ modelValue: { default: null }, members: { type: Array, default: () => [] }, label: { type: String, default: '选择负责人' }, fallbackName: { type: String, default: '' }, disabled: Boolean })
const emit = defineEmits(['update:modelValue'])
const open = ref(false)
const root = ref(null)
const selected = computed(() => props.members.find(member => String(member.userId) === String(props.modelValue)))
function choose(value) { emit('update:modelValue', value); open.value = false }
function outside(event) { if (!root.value?.contains(event.target)) open.value = false }
onMounted(() => document.addEventListener('pointerdown', outside))
onBeforeUnmount(() => document.removeEventListener('pointerdown', outside))
</script>
<template>
  <div ref="root" class="member-picker" @keydown.esc.stop="open = false">
    <button type="button" :aria-label="label" :aria-expanded="open" :disabled="disabled" @click="open = !open"><UserRound :size="13" /><span>{{ selected?.username || fallbackName || '未分配' }}</span><ChevronDown :size="12" /></button>
    <div v-if="open" class="member-picker-menu">
      <button type="button" @click="choose(null)">未分配<Check v-if="modelValue == null" :size="12" /></button>
      <button v-for="member in members" :key="member.userId" type="button" @click="choose(member.userId)">{{ member.username }}<Check v-if="String(modelValue) === String(member.userId)" :size="12" /></button>
    </div>
  </div>
</template>
