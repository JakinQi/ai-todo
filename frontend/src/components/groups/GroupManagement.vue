<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { Archive, ArrowRightLeft, Check, RefreshCw, Save, UserMinus, UserPlus, X } from '@lucide/vue'
import ConfirmationDialog from '../common/ConfirmationDialog.vue'
import GroupWorkloadDialog from './GroupWorkloadDialog.vue'
import GroupAssignmentManagement from './GroupAssignmentManagement.vue'
import { createGroupInvitation, updateGroup } from '../../services/api'
import { archiveGroup, proposeOwnershipTransfer, getDeparturePreview, removeGroupMember, listPendingRejoinRequests, listFormerMembers, getRecoveryCandidates, approveRejoinRequest, rejectRejoinRequest, cancelGroupInvitation } from '../../services/groupLifecycle'

const props = defineProps({ group: { type: Object, required: true }, members: { type: Array, default: () => [] }, userId: { required: true } })
const emit = defineEmits(['changed', 'archived', 'updated', 'open-task'])
const profile = reactive({ name: '', description: '' })
watch(() => [props.group.id, props.group.name, props.group.description], () => {
  profile.name = props.group.name || ''
  profile.description = props.group.description || ''
}, { immediate: true })
const requests = ref([])
const former = ref([])
const loading = ref(false)
const operationPending = ref(false)
const assignmentBusy = ref(false)
const assignmentRefreshKey = ref(0)
const pending = computed(() => operationPending.value || assignmentBusy.value)
const error = ref('')
const message = ref('')
const action = ref(null)
const workload = ref(null)
const confirm = ref(null)
const sentInvitation = ref(null)
let generation = 0
const owner = computed(() => props.group.currentUserRole === 'OWNER')
const readonly = computed(() => props.group.status === 'ARCHIVED')
const canRemove = member => String(member.userId) !== String(props.userId) && member.role !== 'OWNER' && (owner.value || member.role === 'MEMBER')
const memberName = id => props.members.find(m => String(m.userId) === String(id))?.username || former.value.find(m => String(m.userId) === String(id))?.username || `成员 #${id}`

async function load() {
  const id = ++generation
  if (readonly.value) {
    loading.value = false
    assignmentRefreshKey.value++
    return
  }
  loading.value = true
  error.value = ''
  try {
    const [pendingRequests, formerMembers] = await Promise.all([listPendingRejoinRequests(props.group.id), listFormerMembers(props.group.id)])
    if (id === generation) { requests.value = pendingRequests; former.value = formerMembers; assignmentRefreshKey.value++ }
  } catch (e) { if (id === generation) error.value = e.message }
  finally { if (id === generation) loading.value = false }
}
async function preview(kind, member, request = null) {
  action.value = { kind, member, request }
  workload.value = null
  error.value = ''
  const groupId = props.group.id
  try {
    const data = kind === 'remove' ? await getDeparturePreview(groupId, member.userId) : await getRecoveryCandidates(groupId, member.userId)
    if (action.value?.member.userId === member.userId && groupId === props.group.id) workload.value = data
  } catch (e) { error.value = e.message }
}
async function run(actionFn) {
  if (pending.value || readonly.value) return
  operationPending.value = true
  error.value = ''; message.value = ''
  try { await actionFn() }
  catch (e) { error.value = e.message }
  finally { operationPending.value = false }
}
function saveProfile() {
  if (!profile.name.trim() || props.group.status === 'ARCHIVED') return
  const groupId = props.group.id
  void run(async () => {
    const updated = await updateGroup(groupId, { name: profile.name.trim(), description: profile.description.trim() })
    if (props.group.id !== groupId) return
    emit('updated', updated)
    message.value = '工作组资料已更新。'
  })
}
function confirmWorkload(selection) {
  const current = action.value
  void run(async () => {
    try {
      if (current.kind === 'remove') await removeGroupMember(props.group.id, current.member.userId)
      else if (current.kind === 'approve') await approveRejoinRequest(props.group.id, current.request.id, selection)
      else sentInvitation.value = await createGroupInvitation(props.group.id, { account: current.member.username, recoverySnapshot: selection.snapshot, restoreTaskIds: selection.restoreTaskIds, restoreStepIds: selection.restoreStepIds })
      action.value = null; workload.value = null; message.value = current.kind === 'invite' ? '邀请已发送，可在对方接受前撤销。' : '协作信息已更新。'
      await load()
      if (current.kind !== 'invite') emit('changed')
    } catch (e) {
      if (e.status === 409) {
        await preview(current.kind, current.member, current.request)
        error.value = '事项已变化，已刷新清单。请重新选择并确认。'
      } else throw e
    }
  })
}
function ask(kind, member = null, request = null) { confirm.value = { kind, member, request }; error.value = '' }
const confirmationContent = computed(() => {
  const a = confirm.value
  if (a?.kind === 'archive') return { kind: 'archive-group', icon: Archive, warningIcon: Archive, eyebrow: 'ARCHIVE WORKSPACE', title: '解散并归档这个工作组？', description: props.group.name, warning: '保留历史数据，所有组内操作变为只读；待处理邀请、申请和转让会取消。不可恢复。', confirmLabel: '确认解散', busyLabel: '归档中' }
  if (a?.kind === 'reject') return { kind: 'reject-rejoin', icon: X, warningIcon: UserPlus, eyebrow: 'REJOIN REQUEST', title: `拒绝 ${memberName(a.request.userId)} 的申请？`, description: '这次申请将被标记为已拒绝。', warning: '申请人会收到处理结果。', confirmLabel: '拒绝申请', busyLabel: '处理中' }
  return { kind: 'transfer-owner', icon: ArrowRightLeft, warningIcon: ArrowRightLeft, eyebrow: 'TRANSFER OWNERSHIP', title: `向 ${a?.member?.username || ''} 发起所有权转让？`, description: '对方接受后成为唯一负责人，你将变为普通成员并继续留在组内。', warning: '同一工作组同时只能有一条待处理转让。', confirmLabel: '发起转让', busyLabel: '发送中' }
})
function executeConfirmation() {
  const a = confirm.value
  void run(async () => {
    if (a.kind === 'archive') { await archiveGroup(props.group.id); confirm.value = null; emit('archived'); return }
    if (a.kind === 'reject') await rejectRejoinRequest(props.group.id, a.request.id)
    else await proposeOwnershipTransfer(props.group.id, a.member.userId)
    confirm.value = null; message.value = a.kind === 'reject' ? '申请已拒绝。' : '转让已发起，等待对方确认。'
    await load(); emit('changed')
  })
}
watch(() => [props.group.id, props.group.status], () => { requests.value = []; former.value = []; action.value = null; confirm.value = null; sentInvitation.value = null; error.value = ''; message.value = ''; void load() }, { immediate: true })
onBeforeUnmount(() => { generation++ })
</script>
<template>
  <section class="group-management">
    <header class="lifecycle-section-heading"><h3>协作管理</h3><button type="button" :disabled="pending || loading" aria-label="刷新协作管理" @click="load"><RefreshCw :size="15" /></button></header>
    <p v-if="error && !action && !confirm" class="notice error" role="alert">{{ error }}</p><p v-if="message" class="lifecycle-success"><Check :size="14" />{{ message }}</p>
    <p v-if="loading" class="lifecycle-empty">正在读取协作状态…</p>
    <GroupAssignmentManagement :group="group" :members="members" :refresh-key="assignmentRefreshKey" :disabled="operationPending" @busy="assignmentBusy = $event" @changed="emit('changed')" @open-task="emit('open-task', $event)" />
    <template v-if="!readonly">
    <form class="group-profile-edit" @submit.prevent="saveProfile">
      <h4>工作组资料</h4>
      <label>名称<input v-model="profile.name" required maxlength="100" :disabled="pending" aria-label="工作组名称" /></label>
      <label>描述<textarea v-model="profile.description" maxlength="500" rows="3" :disabled="pending" aria-label="工作组描述"></textarea></label>
      <button type="submit" :disabled="pending || !profile.name.trim()"><Save :size="14" />保存资料</button>
    </form>
    <section><h4>重新加入申请 · {{ requests.length }}</h4><div v-for="request in requests" :key="request.id" class="lifecycle-row"><div><strong>{{ memberName(request.userId) }}</strong><small>申请重新加入工作组</small></div><button type="button" :disabled="pending" @click="ask('reject', null, request)">拒绝</button><button type="button" :disabled="pending" @click="preview('approve', { userId: request.userId, username: memberName(request.userId) }, request)">审阅事项并批准</button></div><p v-if="!requests.length" class="lifecycle-empty">暂无待处理申请</p></section>
    <section><h4>成员权限与离组</h4><div v-for="member in members.filter(canRemove)" :key="member.userId" class="lifecycle-row"><div><strong>{{ member.username }}</strong><small>{{ member.role === 'ADMIN' ? '管理员' : '成员' }}</small></div><button v-if="owner" type="button" :disabled="pending" @click="ask('transfer', member)"><ArrowRightLeft :size="13" />转让负责人</button><button class="lifecycle-danger" type="button" :disabled="pending" @click="preview('remove', member)"><UserMinus :size="13" />移除</button></div></section>
    <section><h4>历史成员 · {{ former.length }}</h4><div v-for="member in former" :key="member.userId" class="lifecycle-row"><div><strong>{{ member.username }}</strong><small>{{ member.status === 'REMOVED' ? '已移除' : '已退出' }}</small></div><button type="button" :disabled="pending" @click="preview('invite', member)"><UserPlus :size="13" />重新邀请</button></div><p v-if="!former.length" class="lifecycle-empty">暂无历史成员</p></section>
    <p v-if="sentInvitation" class="lifecycle-success">已发送给 {{ sentInvitation.inviteeName }}<button type="button" :disabled="pending" @click="run(async () => { await cancelGroupInvitation(group.id, sentInvitation.id); sentInvitation = null; message = '邀请已撤销。' })">撤销邀请</button></p>
    <section v-if="owner" class="archive-control"><div><h4>解散工作组</h4><p>保留历史数据，并冻结所有组内操作。</p></div><button class="lifecycle-danger" type="button" :disabled="pending" @click="ask('archive')"><Archive :size="14" />解散并归档</button></section>
    <GroupWorkloadDialog :open="Boolean(action)" :title="action ? `${action.kind === 'remove' ? '移除' : action.kind === 'approve' ? '批准' : '重新邀请'} ${action.member.username}` : ''" :workload="workload" :selecting="action?.kind !== 'remove'" :pending="pending" :error="error" :confirm-label="action?.kind === 'remove' ? '确认移除' : action?.kind === 'approve' ? '批准并应用选择' : '发送邀请'" @close="!pending && (action = null)" @reload="preview(action.kind, action.member, action.request)" @confirm="confirmWorkload" />
    <ConfirmationDialog :open="Boolean(confirm)" :content="confirmationContent" :pending="pending" :error-message="error" @close="!pending && (confirm = null)" @confirm="executeConfirmation" />
    </template>
  </section>
</template>
