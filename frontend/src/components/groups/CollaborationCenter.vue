<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Archive, ArrowRight, ArrowRightLeft, Bell, Check, History, RefreshCw, UserPlus, X } from '@lucide/vue'
import { getGroup } from '../../services/api'
import { listArchivedGroups, listFormerGroups, listGroupNotifications, markGroupNotificationRead, listMyTransfers, listMyRejoinRequests, applyToRejoin, acceptOwnershipTransfer, rejectOwnershipTransfer } from '../../services/groupLifecycle'
import { formatFullDateTime } from '../../utils/dateTime'
import ConfirmationDialog from '../common/ConfirmationDialog.vue'
import { useDialogFocus } from '../../composables/useDialogFocus'

const props = defineProps({ open: Boolean, userId: { required: true }, groups: { type: Array, default: () => [] } })
const emit = defineEmits(['close', 'open-group', 'changed', 'unread-count'])
const tab = ref('messages')
const notifications = ref([])
const former = ref([])
const archived = ref([])
const transfers = ref([])
const rejoins = ref([])
const loading = ref(false)
const pending = ref(false)
const error = ref('')
const message = ref('')
const more = ref(false)
const confirmation = ref(null)
const dialogRef = ref(null)
const onKeydown = useDialogFocus(() => props.open, dialogRef, () => { if (!pending.value && !confirmation.value) emit('close') })
let generation = 0
const tabs = [{ key: 'messages', label: '动态通知', icon: Bell }, { key: 'requests', label: '申请与转让', icon: ArrowRightLeft }, { key: 'former', label: '曾加入的组', icon: History }, { key: 'archived', label: '已归档', icon: Archive }]
const unread = computed(() => notifications.value.filter(item => !item.readAt).length)
const groupName = id => [...props.groups, ...former.value, ...archived.value].find(group => String(group.id) === String(id))?.name || `工作组 #${id}`
const statusText = status => ({ PENDING: '待处理', APPROVED: '已批准', ACCEPTED: '已接受', REJECTED: '已拒绝', CANCELLED: '已取消' }[status] || status)
function snapshot(notification) { try { return JSON.parse(notification.payload || '{}') } catch { return {} } }

async function load() {
  const id = ++generation
  loading.value = true
  error.value = ''
  try {
    const values = await Promise.all([listGroupNotifications(), listFormerGroups(), listArchivedGroups(), listMyTransfers(), listMyRejoinRequests()])
    if (id !== generation) return
    ;[notifications.value, former.value, archived.value, transfers.value, rejoins.value] = values
    more.value = values[0].length === 50
  } catch (e) { if (id === generation) error.value = e.message }
  finally { if (id === generation) loading.value = false }
}
async function run(operation) {
  if (pending.value) return
  pending.value = true; error.value = ''; message.value = ''
  try { await operation() }
  catch (e) { error.value = e.message }
  finally { pending.value = false }
}
function read(notification) {
  if (notification.readAt) return
  void run(async () => { await markGroupNotificationRead(notification.id); notification.readAt = new Date().toISOString() })
}
function openGroup(groupId) {
  void run(async () => { const group = await getGroup(groupId); emit('open-group', group); emit('close') })
}
function apply(group) {
  void run(async () => { await applyToRejoin(group.id); await load(); message.value = '申请已提交，等待负责人或管理员处理。' })
}
function loadMore() {
  void run(async () => {
    const rows = await listGroupNotifications(notifications.value.at(-1)?.id || 0)
    const seen = new Set(notifications.value.map(item => item.id))
    notifications.value.push(...rows.filter(row => !seen.has(row.id)))
    more.value = rows.length === 50
  })
}
function processTransfer() {
  const { item, accept } = confirmation.value
  void run(async () => {
    if (accept) await acceptOwnershipTransfer(item.id)
    else await rejectOwnershipTransfer(item.id)
    confirmation.value = null; await load(); emit('changed')
    message.value = accept ? '已接任工作组负责人，权限已更新。' : '已拒绝本次转让。'
  })
}
const confirmContent = computed(() => ({ kind: 'ownership-transfer', icon: ArrowRightLeft, warningIcon: ArrowRightLeft, eyebrow: 'OWNERSHIP TRANSFER', title: confirmation.value?.accept ? '接任工作组负责人？' : '拒绝这次转让？', description: groupName(confirmation.value?.item.groupId), warning: confirmation.value?.accept ? '确认后你将成为唯一负责人，原负责人变为普通成员。' : '拒绝不会改变任何成员角色。', confirmLabel: confirmation.value?.accept ? '确认接任' : '确认拒绝', busyLabel: '处理中' }))
function onFocus() { if (!pending.value) void load() }
watch(unread, count => emit('unread-count', count))
watch(() => props.open, open => { if (open) void load() })
watch(() => props.userId, () => { notifications.value = []; former.value = []; archived.value = []; transfers.value = []; rejoins.value = []; void load() }, { immediate: true })
onMounted(() => window.addEventListener('focus', onFocus))
onBeforeUnmount(() => { generation++; window.removeEventListener('focus', onFocus) })
defineExpose({ refresh: load })
</script>
<template>
  <Teleport to="body"><Transition name="delete-dialog"><div v-if="open" class="collaboration-overlay" @click.self="!pending && emit('close')"><section ref="dialogRef" class="collaboration-dialog collaboration-center" role="dialog" aria-modal="true" aria-labelledby="collaboration-center-title" @keydown="onKeydown">
    <header><div><span>WORKSPACE INBOX</span><h2 id="collaboration-center-title">协作动态</h2></div><button class="icon-button" type="button" :disabled="pending" aria-label="刷新协作动态" @click="load"><RefreshCw :size="17" /></button><button class="icon-button" type="button" :disabled="pending" aria-label="关闭协作动态" @click="emit('close')"><X :size="18" /></button></header>
    <nav class="collaboration-tabs" aria-label="协作动态分类"><button v-for="item in tabs" :key="item.key" type="button" :class="{ active: tab === item.key }" :aria-pressed="tab === item.key" @click="tab = item.key"><component :is="item.icon" :size="14" />{{ item.label }}<b v-if="item.key === 'messages' && unread">{{ unread }}</b></button></nav>
    <div class="collaboration-dialog-body">
      <p v-if="error" class="notice error" role="alert">{{ error }}</p><p v-if="message" class="lifecycle-success"><Check :size="14" />{{ message }}</p><p v-if="loading" class="lifecycle-empty">正在更新协作状态…</p>
      <section v-if="tab === 'messages'" aria-label="动态通知">
        <article v-for="notification in notifications" :key="notification.id" class="notification-row" :class="{ unread: !notification.readAt }"><span class="notification-mark"><Bell :size="17" /></span><div><strong>{{ notification.message }}</strong><time>{{ formatFullDateTime(notification.createdAt) }}</time><details v-if="snapshot(notification).tasks?.length || snapshot(notification).steps?.length"><summary>查看当时的事项</summary><p v-for="task in snapshot(notification).tasks || []" :key="`t-${task.id}`">{{ task.title }}</p><p v-for="step in snapshot(notification).steps || []" :key="`s-${step.id}`">{{ step.title }}</p></details><div class="notification-actions"><button v-if="!notification.readAt" type="button" :disabled="pending" @click="read(notification)"><Check :size="12" />标为已读</button><button type="button" :disabled="pending" @click="openGroup(notification.groupId)">打开工作组<ArrowRight :size="12" /></button></div></div></article>
        <p v-if="!notifications.length && !loading" class="lifecycle-empty">暂无协作动态</p><button v-if="more" class="lifecycle-load-more" type="button" :disabled="pending" @click="loadMore">读取更早的通知</button>
      </section>
      <section v-else-if="tab === 'requests'">
        <h3>所有权转让</h3><article v-for="item in transfers" :key="item.id" class="lifecycle-row"><div><strong>{{ groupName(item.groupId) }}</strong><small>{{ String(item.toUserId) === String(userId) ? '邀请你接任负责人' : `已向成员 #${item.toUserId} 发起转让` }} · {{ statusText(item.status) }}</small></div><template v-if="item.status === 'PENDING' && String(item.toUserId) === String(userId)"><button type="button" :disabled="pending" @click="confirmation = { item, accept: false }">拒绝</button><button type="button" :disabled="pending" @click="confirmation = { item, accept: true }">接任负责人</button></template></article><p v-if="!transfers.length" class="lifecycle-empty">暂无转让记录</p>
        <h3>我的重新加入申请</h3><article v-for="item in rejoins" :key="item.id" class="lifecycle-row"><div><strong>{{ groupName(item.groupId) }}</strong><small>{{ formatFullDateTime(item.createdAt) }}</small></div><span>{{ statusText(item.status) }}</span></article><p v-if="!rejoins.length" class="lifecycle-empty">暂无申请记录</p>
      </section>
      <section v-else-if="tab === 'former'">
        <article v-for="group in former" :key="group.id" class="lifecycle-row"><div><strong>{{ group.name }}</strong><small>{{ group.membershipStatus === 'REMOVED' ? '已被移出工作组' : '已退出工作组' }}</small></div><span v-if="rejoins.some(item => String(item.groupId) === String(group.id) && item.status === 'PENDING')">等待审核</span><button v-else type="button" :disabled="pending" @click="apply(group)"><UserPlus :size="13" />申请重新加入</button></article><p v-if="!former.length" class="lifecycle-empty">暂无曾离开的活跃工作组</p>
      </section>
      <section v-else>
        <p class="lifecycle-note">已解散工作组的数据会保留，可以查看，但不能继续修改。</p><article v-for="group in archived" :key="group.id" class="lifecycle-row"><div><strong>{{ group.name }}</strong><small>{{ formatFullDateTime(group.archivedAt) }}归档</small></div><button type="button" :disabled="pending" @click="openGroup(group.id)">查看历史<ArrowRight :size="13" /></button></article><p v-if="!archived.length" class="lifecycle-empty">暂无归档工作组</p>
      </section>
    </div>
    <ConfirmationDialog :open="Boolean(confirmation)" :content="confirmContent" :pending="pending" :error-message="error" @close="!pending && (confirmation = null)" @confirm="processTransfer" />
  </section></div></Transition></Teleport>
</template>
