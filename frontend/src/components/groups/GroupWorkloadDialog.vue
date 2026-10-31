<script setup>
import { computed, ref, watch } from 'vue'
import { Check, RefreshCw, X } from '@lucide/vue'
import { useDialogFocus } from '../../composables/useDialogFocus'
const props = defineProps({ open: Boolean, title: { type: String, default: '确认协作变更' }, workload: { type: Object, default: null }, selecting: Boolean, pending: Boolean, error: { type: String, default: '' }, confirmLabel: { type: String, default: '确认' } })
const emit = defineEmits(['close', 'confirm', 'reload'])
const dialogRef = ref(null)
const onKeydown = useDialogFocus(() => props.open, dialogRef, () => { if (!props.pending) emit('close') })
const taskIds = ref([])
const stepIds = ref([])
const total = computed(() => (props.workload?.tasks.length || 0) + (props.workload?.steps.length || 0))
const chosen = computed(() => taskIds.value.length + stepIds.value.length)
watch(() => props.workload, () => { taskIds.value = []; stepIds.value = [] })
function all() { taskIds.value = props.workload.tasks.map(task => task.id); stepIds.value = props.workload.steps.map(step => step.id) }
</script>
<template>
  <Teleport to="body"><Transition name="delete-dialog"><div v-if="open" class="delete-dialog-overlay" @click.self="!pending && emit('close')"><section ref="dialogRef" class="collaboration-dialog workload-dialog" role="dialog" aria-modal="true" aria-labelledby="workload-dialog-title" @keydown="onKeydown">
    <header><div><span>COLLABORATION</span><h2 id="workload-dialog-title">{{ title }}</h2></div><button class="icon-button" type="button" :disabled="pending" aria-label="关闭事项确认" @click="emit('close')"><X :size="18" /></button></header>
    <div class="collaboration-dialog-body">
      <p v-if="!workload" class="lifecycle-empty">正在读取未完成事项…</p>
      <template v-else>
        <p class="lifecycle-note">{{ selecting ? '勾选需要继续由这位成员负责的事项。未选择的未完成事项将解除分配；重新加入后身份为普通成员。' : '离组后访问权限会撤销，现有任务和步骤的负责人及完成状态保留，不会自动转交。' }}</p>
        <div v-if="selecting" class="recovery-toolbar"><button type="button" :disabled="pending" @click="all">全选</button><button type="button" :disabled="pending" @click="taskIds = []; stepIds = []">清空</button><strong>恢复 {{ chosen }} 项 · 解除分配 {{ total - chosen }} 项</strong></div>
        <h3>未完成任务 · {{ workload.tasks.length }}</h3>
        <label v-for="task in workload.tasks" :key="task.id" class="workload-item"><input v-if="selecting" v-model="taskIds" :value="task.id" type="checkbox" :disabled="pending" /><span>{{ task.title }}</span></label>
        <p v-if="!workload.tasks.length" class="lifecycle-empty">没有未完成任务</p>
        <h3>未完成步骤 · {{ workload.steps.length }}</h3>
        <label v-for="step in workload.steps" :key="step.id" class="workload-item"><input v-if="selecting" v-model="stepIds" :value="step.id" type="checkbox" :disabled="pending" /><span>{{ step.title }}<small>{{ step.taskTitle }}</small></span></label>
        <p v-if="!workload.steps.length" class="lifecycle-empty">没有未完成步骤</p>
      </template>
      <p v-if="error" class="notice error" role="alert">{{ error }}<button type="button" :disabled="pending" @click="emit('reload')">刷新事项</button></p>
    </div>
    <footer><button type="button" :disabled="pending" @click="emit('close')">取消</button><button class="primary-button" type="button" :disabled="pending || !workload" @click="emit('confirm', { snapshot: workload.snapshot, restoreTaskIds: taskIds, restoreStepIds: stepIds })"><RefreshCw v-if="pending" class="spin-icon" :size="14" /><Check v-else :size="14" />{{ pending ? '处理中' : confirmLabel }}</button></footer>
  </section></div></Transition></Teleport>
</template>
