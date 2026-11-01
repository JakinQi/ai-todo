<script setup>
import { computed, reactive, watch } from 'vue'
import { Search } from '@lucide/vue'
import { groupTaskFilters } from '../../utils/taskEditing'
import GlassSelect from '../common/GlassSelect.vue'

const props = defineProps({ members: { type: Array, default: () => [] }, filters: { type: Object, default: () => ({}) } })
const emit = defineEmits(['change'])
const query = reactive({ keyword: '', status: '', assignee: 'ALL', sort: 'CREATED_AT:DESC' })
watch(() => ({ ...props.filters }), filters => {
  query.keyword = filters.keyword || ''
  query.status = filters.status || ''
  query.assignee = filters.assigneeFilter || 'ALL'
  if (filters.assigneeFilter === 'MEMBER') query.assignee = `member:${filters.assigneeId}`
  query.sort = `${filters.sortBy || 'CREATED_AT'}:${filters.sortDirection || 'DESC'}`
}, { immediate: true })
function submit() { emit('change', groupTaskFilters(query)) }
const statuses = [{ value: '', label: '全部状态' }, { value: 'TODO', label: '待办' }, { value: 'IN_PROGRESS', label: '进行中' }, { value: 'DONE', label: '已完成' }]
const assignees = computed(() => [{ value: 'ALL', label: '全部负责人' }, { value: 'UNASSIGNED', label: '未分配' }, { value: 'LEFT', label: '负责人已退出' }, ...props.members.map(member => ({ value: `member:${member.userId}`, label: member.username }))])
const sorts = [{ value: 'CREATED_AT:DESC', label: '最新创建' }, { value: 'CREATED_AT:ASC', label: '最早创建' }, { value: 'DUE_AT:ASC', label: '截止时间从近到远' }, { value: 'DUE_AT:DESC', label: '截止时间从远到近' }, { value: 'PRIORITY:DESC', label: '优先级从高到低' }, { value: 'PRIORITY:ASC', label: '优先级从低到高' }]
</script>

<template>
  <form class="team-task-filters" aria-label="团队任务筛选" @submit.prevent="submit">
    <div class="team-task-search"><input v-model="query.keyword" aria-label="搜索团队任务标题" placeholder="搜索任务标题" type="search" /><button class="icon-button" type="submit" title="搜索" aria-label="搜索团队任务"><Search :size="17" /></button></div>
    <div class="team-filter-field"><span>状态</span><GlassSelect v-model="query.status" :options="statuses" label="筛选团队任务状态" @update:model-value="submit" /></div>
    <div class="team-filter-field"><span>负责人</span><GlassSelect v-model="query.assignee" :options="assignees" label="筛选团队任务负责人" @update:model-value="submit" /></div>
    <div class="team-filter-field"><span>排序</span><GlassSelect v-model="query.sort" :options="sorts" label="团队任务排序" @update:model-value="submit" /></div>
  </form>
</template>
