<script setup>
import { computed, defineAsyncComponent, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import AiAdvisor from './components/ai/AiAdvisor.vue'
import AuthView from './components/auth/AuthView.vue'
import ConfirmationDialog from './components/common/ConfirmationDialog.vue'
import GroupComposer from './components/groups/GroupComposer.vue'
import GroupTaskComposer from './components/groups/GroupTaskComposer.vue'
import GroupWorkloadDialog from './components/groups/GroupWorkloadDialog.vue'
import GroupWorkspace from './components/groups/GroupWorkspace.vue'
import InvitationCenter from './components/groups/InvitationCenter.vue'
import AppSidebar from './components/layout/AppSidebar.vue'
import TaskWorkspace from './components/tasks/TaskWorkspace.vue'
import TaskComposer from './components/tasks/TaskComposer.vue'
import TodayList from './components/tasks/TodayList.vue'
import TodayButton from './components/tasks/TodayButton.vue'
import { useToday } from './composables/useToday'
import { usePlanning } from './composables/usePlanning'
import { createRecurrence } from './services/planning'
import { assignmentFromToday, recurrenceBody, recurrenceDefaults, recurrenceError } from './utils/planning'
import DueWheelPicker from './components/common/DueWheelPicker.vue'
import { useResizablePanel } from './composables/useResizablePanel'
import { useAiHistory } from './composables/useAiHistory'
import { getDeparturePreview, cancelGroupInvitation, completeGroupTaskStep, getGroupAssignmentTarget } from './services/groupLifecycle'
import {
  AlignLeft,
  BatteryMedium,
  CalendarDays,
  Check,
  ChevronDown,
  Circle,
  Clock3,
  Flag,
  GripVertical,
  History,
  ListChecks,
  ListTodo,
  LogOut,
  Pencil,
  Plus,
  RefreshCw,
  Save,
  ShieldCheck,
  Sparkles,
  Star,
  Trash2,
  UsersRound,
  WandSparkles,
  X
} from '@lucide/vue'
import {
  acceptGroupInvitation,
  createGroup,
  createGroupInvitation,
  createGroupTask,
  createTaskStep,
  createTaskStepsBatch,
  createTask,
  deleteGroupTask,
  deleteTaskStep,
  deleteTask,
  generateTaskStepDrafts,
  getCurrentUser,
  getGroup,
  getGroupTask,
  getTask,
  getTaskAdvice,
  getTaskReminders,
  getTaskStats,
  listTaskSteps,
  listPendingGroupInvitations,
  listTasks,
  listGroupMembers,
  listGroupTasks,
  listGroups,
  leaveGroup,
  loginUser,
  rejectGroupInvitation,
  registerUser,
  updateTaskStep,
  updateTask,
  updateTaskStatus,
  updateGroupTask,
  updateGroupTaskAssignee,
  updateGroupTaskStatus,
  updateGroupMemberRole
} from './services/api'
import { parseAdvice } from './utils/content'
import { dueUpdate } from './utils/taskEditing'
import { getTaskCompletionPreview, getGroupTaskCompletionPreview } from './services/api'
import {
  END_OF_DAY_TIME,
  formatDateKey,
  formatDueAt,
  formatFullDateTime,
  formatShortDate,
  getNextWeekEndDate,
  parseLocalDateTime,
  resolveDuePartValues,
  resolveDuePresetDate,
  splitDateParts,
  splitTimeParts,
  toLocalDateKey
} from './utils/dateTime'
import { groupRoleLabel } from './utils/groups'
import { priorityText, statusText } from './utils/tasks'

const GroupManagement = defineAsyncComponent(() => import('./components/groups/GroupManagement.vue'))
const GroupTaskDetail = defineAsyncComponent(() => import('./components/groups/GroupTaskDetail.vue'))
const CollaborationCenter = defineAsyncComponent(() => import('./components/groups/CollaborationCenter.vue'))
const MyCollaborations = defineAsyncComponent(() => import('./components/groups/MyCollaborations.vue'))
const PlanningWeek = defineAsyncComponent(() => import('./components/tasks/PlanningWeek.vue'))
const RecurrenceSettings = defineAsyncComponent(() => import('./components/tasks/RecurrenceSettings.vue'))
const RecurrenceManager = defineAsyncComponent(() => import('./components/tasks/RecurrenceManager.vue'))
const RecurrencePanel = defineAsyncComponent(() => import('./components/tasks/RecurrencePanel.vue'))
const completionCandidate = ref(null)
const completionSubmitting = ref(false)
const completionError = ref('')
const completionDialogContent = computed(() => ({
  kind: 'complete-task', icon: Check, warningIcon: ListChecks, eyebrow: '完成任务',
  title: '仍有步骤未完成，继续完成任务？',
  description: completionCandidate.value?.task.title || '',
  warning: `还有 ${completionCandidate.value?.count || 0} 个未完成步骤。继续后，步骤将保留原有状态。`,
  confirmLabel: '继续完成任务', busyLabel: '保存中'
}))
const completionChecking = ref(false)
const personalStatusSaving = ref(false)
let completionCheckId = 0
const collaborationFocusStepId = ref(null)
const groupTaskFilters = reactive({ keyword: '', status: '', assigneeFilter: 'ALL', sortBy: 'CREATED_AT', sortDirection: 'DESC' })

const authMode = ref('login')
const user = ref(null)
const todayPlan = useToday(user)
const planningWeek = usePlanning(user)
const todayBusy = ref(false)
let todayActionId = 0
const recurrenceEnabled = ref(false)
const createRecurrenceSettings = ref(recurrenceDefaults())
const addCreatedToToday = ref(true)
const { history: aiHistory, record: recordAiHistory } = useAiHistory(user)
const aiView = ref('plan')
const aiActiveEntryId = ref('')
const tasks = ref([])
const activeView = ref('all')
const query = ref('')
const errorMessage = ref('')
const successMessage = ref('')
const isBooting = ref(true)
const isAuthSubmitting = ref(false)
const isTaskSubmitting = ref(false)
const isTaskListLoading = ref(false)
const isCompletedGroupOpen = ref(true)
const isComposerOpen = ref(false)
const isFilterOpen = ref(false)
const isReminderOpen = ref(false)
const isSidebarOpen = ref(false)
const isAiAdvisorOpen = ref(false)
const deleteCandidate = ref(null)
const isLogoutConfirmOpen = ref(false)
const groupLeaveCandidate = ref(null)
const groupLeavePreview = ref(null)
const isCollaborationOpen = ref(false)
const collaborationRef = ref(null)
const collaborationUnread = ref(0)
const sentGroupInvitation = ref(null)
const memberRoleCandidate = ref(null)
const groupTaskDeleteCandidate = ref(null)
const isTaskDeleting = ref(false)
const isGroupTaskDeleting = ref(false)
const isGroupLeaving = ref(false)
const deleteDialogError = ref('')
const selectedTask = ref(null)
const expandedDetailSection = ref(null)
const taskSteps = ref([])
const taskStepStatsById = reactive(new Map())
const stepDraft = ref('')
const isAiStepDraftOpen = ref(false)
const isAiStepDraftLoading = ref(false)
const isAiStepDraftSaving = ref(false)
const aiStepInstruction = ref('')
const aiStepDrafts = ref([])
const aiStepDraftError = ref('')
const aiStepDraftMessage = ref('')
const editingStepId = ref(null)
const editingStepTitle = ref('')
const stepDeleteCandidateId = ref(null)
const reminders = ref([])
const allTasksSnapshot = ref([])
const groups = ref([])
const selectedGroup = ref(null)
const groupMembers = ref([])
const isGroupListLoading = ref(false)
const isGroupDetailLoading = ref(false)
const isGroupComposerOpen = ref(false)
const isGroupSubmitting = ref(false)
const isGroupTaskComposerOpen = ref(false)
const isGroupTaskSubmitting = ref(false)
const isGroupTaskCustomDueOpen = ref(false)
const groupTaskFormError = ref('')
const createdGroupTask = ref(null)
const groupTasks = ref([])
const selectedGroupTask = ref(null)
const isGroupTaskListLoading = ref(false)
const isGroupTaskDetailLoading = ref(false)
const isGroupTaskSaving = ref(false)
const isGroupTaskStatusSaving = ref(false)
const isGroupTaskAssigneeSaving = ref(false)
const groupTaskListError = ref('')
const groupTaskDetailError = ref('')
const groupListError = ref('')
const groupDetailError = ref('')
const memberRoleError = ref('')
const memberRoleMessage = ref('')
const memberRolePendingUserId = ref(null)
const groupFormError = ref('')
const isGroupInviteOpen = ref(false)
const isGroupInviteSubmitting = ref(false)
const invitationAccount = ref('')
const invitationError = ref('')
const invitationMessage = ref('')
const pendingInvitations = ref([])
const isInvitationCenterOpen = ref(false)
const isInvitationListLoading = ref(false)
const invitationListError = ref('')
const acceptingInvitationId = ref(null)
const rejectingInvitationId = ref(null)
const rejectConfirmationId = ref(null)
const invitationActionMessage = ref('')
const acceptedInvitationGroup = ref(null)
const detailError = ref('')
const isDetailLoading = ref(false)
const isDetailSaving = ref(false)
const isStepListLoading = ref(false)
const isStepSubmitting = ref(false)
const isAiSubmitting = ref(false)
const aiMessage = ref('')
const aiAdvice = ref('')
const aiError = ref('')
const aiCopied = ref(false)
const stepPendingIds = reactive(new Set())
const filterMenuRef = ref(null)
const detailPropertiesRef = ref(null)
const groupInvitePanelRef = ref(null)
const invitationCenterCloseRef = ref(null)
const aiMessageInputRef = ref(null)
const taskComposerRef = ref(null)
const deleteCancelButtonRef = ref(null)
const TASK_ORDER_STORAGE_PREFIX = 'aiTodoTaskOrder'
const TASK_STEP_BATCH_SIZE = 10
const {
  width: detailPanelWidth,
  bounds: detailPanelBounds,
  isResizing: isDetailResizing,
  startResize: startDetailResize,
  resetWidth: resetDetailPanelWidth,
  handleResizeKeydown: handleDetailResizeKeydown
} = useResizablePanel()
const isTaskDragging = ref(false)
const draggingTaskId = ref(null)
let searchTimer
let aiCopyTimer
let taskStepStatsRequestId = 0
let createStepDraftId = 0
let groupDetailRequestId = 0
let groupTaskListRequestId = 0
let groupTaskDetailRequestId = 0
let groupTaskReceiptTimer
let suppressTaskClickUntil = 0

const vFocus = {
  mounted(element) {
    element.focus()
    element.select()
  }
}

const authForm = reactive({
  account: '',
  username: '',
  email: '',
  password: ''
})

const groupForm = reactive({
  name: '',
  description: ''
})

const groupTaskForm = reactive({
  title: '',
  description: '',
  assigneeId: '',
  priority: 'MEDIUM'
})

const groupTaskDueParts = reactive({
  year: '',
  month: '',
  day: '',
  hour: '',
  minute: ''
})

const taskForm = reactive({
  title: '',
  description: '',
  status: 'TODO',
  priority: 'MEDIUM',
  dueDate: '',
  dueTime: ''
})

const createDueParts = reactive({
  year: '',
  month: '',
  day: '',
  hour: '',
  minute: ''
})
const composerError = ref('')
const createStepDraft = ref('')
const createStepDrafts = ref([])
const isCreateCustomDueOpen = ref(false)

const editForm = reactive({
  title: '',
  description: '',
  priority: 'MEDIUM',
  dueDate: '',
  dueTime: ''
})

const editDueParts = reactive({
  year: '',
  month: '',
  day: '',
  hour: '',
  minute: ''
})
const isEditCustomDueOpen = ref(false)

const listFilters = reactive({
  status: '',
  priority: ''
})

const taskPage = reactive({
  page: 1,
  size: 10,
  total: 0,
  pages: 1
})

const groupTaskPage = reactive({
  page: 1,
  size: 5,
  total: 0,
  pages: 1
})

const taskStats = reactive({
  total: 0,
  todo: 0,
  inProgress: 0,
  done: 0,
  highPriority: 0,
  dueToday: 0,
  overdue: 0
})

const editDateParts = computed(() => ({
  year: editDueParts.year,
  month: editDueParts.month,
  day: editDueParts.day
}))
const createDateParts = computed(() => ({
  year: createDueParts.year,
  month: createDueParts.month,
  day: createDueParts.day
}))
const createTimeParts = computed(() => ({
  hour: createDueParts.hour,
  minute: createDueParts.minute
}))
const groupTaskDateParts = computed(() => ({
  year: groupTaskDueParts.year,
  month: groupTaskDueParts.month,
  day: groupTaskDueParts.day
}))
const groupTaskTimeParts = computed(() => ({
  hour: groupTaskDueParts.hour,
  minute: groupTaskDueParts.minute
}))
const hasGroupTaskDueValue = computed(() => Object.values(groupTaskDueParts).some(Boolean))
const groupTaskDueLabel = computed(() => {
  const due = resolveGroupTaskDueValues()

  if (due.error) {
    return '日期或时间填写中'
  }

  if (!due.date) {
    return '未设置截止时间'
  }

  return formatDueAt(`${due.date}T${due.time}`)
})
const hasCreateDueValue = computed(() => Object.values(createDueParts).some(Boolean))
const createDueLabel = computed(() => {
  const due = resolveCreateDueValues()

  if (due.error) {
    return '日期或时间填写中'
  }

  if (!due.date) {
    return '未设置截止时间'
  }

  return formatDueAt(`${due.date}T${due.time}`)
})
const editTimeParts = computed(() => ({
  hour: editDueParts.hour,
  minute: editDueParts.minute
}))
const editDescriptionSummary = computed(() => editForm.description.trim() || '添加任务描述')
const editDueLabel = computed(() => {
  const due = resolveEditDueValues()

  if (due.error) {
    return '日期或时间填写中'
  }

  if (!due.date) {
    return '未设置'
  }

  return formatDueAt(`${due.date}T${due.time}`)
})
const completedStepCount = computed(() => taskSteps.value.filter((step) => step.completed).length)
const taskStepSummary = computed(() => {
  if (isStepListLoading.value) {
    return '正在读取步骤'
  }

  if (!taskSteps.value.length) {
    return '添加执行步骤'
  }

  return `${completedStepCount.value} / ${taskSteps.value.length} 已完成`
})
const taskStepProgress = computed(() => {
  if (!taskSteps.value.length) {
    return 0
  }

  return Math.round((completedStepCount.value / taskSteps.value.length) * 100)
})
const selectedAiStepDrafts = computed(() => aiStepDrafts.value.filter((draft) => draft.selected))
const areAllAiStepDraftsSelected = computed(() => (
  aiStepDrafts.value.length > 0 && selectedAiStepDrafts.value.length === aiStepDrafts.value.length
))
const canGenerateAiStepDraft = computed(() => (
  !isAiStepDraftLoading.value && aiStepInstruction.value.length <= 500
))
const unfinishedTaskCount = computed(() => Math.max(0, taskStats.total - taskStats.done))
const isAiMessageValid = computed(() => {
  const message = aiMessage.value.trim()

  return message.length > 0 && message.length <= 1000
})
const aiAdviceBlocks = computed(() => parseAdvice(aiAdvice.value))
const isGroupFormValid = computed(() => {
  const nameLength = groupForm.name.trim().length
  return nameLength > 0 && nameLength <= 100 && groupForm.description.length <= 500
})
const selectedGroupRole = computed(() => groupRoleLabel(selectedGroup.value?.currentUserRole))
const isSelectedGroupArchived = computed(() => selectedGroup.value?.status === 'ARCHIVED')
const canViewGroupManagement = computed(() => (
  ['OWNER', 'ADMIN'].includes(selectedGroup.value?.currentUserRole) &&
  (!selectedGroup.value?.membershipStatus || selectedGroup.value.membershipStatus === 'ACTIVE')
))
const canInviteGroupMember = computed(() => (
  !isSelectedGroupArchived.value && canViewGroupManagement.value
))
const canCreateGroupTask = computed(() => canInviteGroupMember.value)
const canManageSelectedGroupTask = computed(() => canCreateGroupTask.value)
const canUpdateSelectedGroupTaskStatus = computed(() => (
  !isSelectedGroupArchived.value && (canManageSelectedGroupTask.value || (
    selectedGroupTask.value?.assigneeId != null &&
    String(selectedGroupTask.value.assigneeId) === String(user.value?.id)
  ))
))
const isInvitationValid = computed(() => {
  const accountLength = invitationAccount.value.trim().length
  return accountLength > 0 && accountLength <= 100
})
const pendingInvitationCount = computed(() => pendingInvitations.value.length)

const aiPromptOptions = [
  {
    label: '只有 30 分钟',
    prompt: '我现在只有 30 分钟，请根据任务情况告诉我最适合先完成什么。',
    icon: Clock3
  },
  {
    label: '精力比较一般',
    prompt: '我现在精力比较一般，请安排一些容易推进、又不会耽误重要进度的任务。',
    icon: BatteryMedium
  },
  {
    label: '安排今天剩余时间',
    prompt: '请综合截止时间、优先级和当前进度，帮我安排今天剩余时间要处理的任务。',
    icon: WandSparkles
  }
]

const aiStepInstructionPresets = [
  '拆成 3 到 5 个最关键步骤',
  '优先给出可以立即开始的步骤',
  '每一步尽量控制在 30 分钟内'
]

const priorityOptions = [
  { value: 'LOW', label: '低', tone: 'priority-LOW' },
  { value: 'MEDIUM', label: '中', tone: 'priority-MEDIUM' },
  { value: 'HIGH', label: '高', tone: 'priority-HIGH' }
]

const statusOptions = [
  { value: 'TODO', label: '待办' },
  { value: 'IN_PROGRESS', label: '进行中' },
  { value: 'DONE', label: '已完成' }
]

const activeTaskSnapshot = computed(() => allTasksSnapshot.value.filter((task) => task.status !== 'DONE'))
const plannedTaskSnapshot = computed(() => activeTaskSnapshot.value.filter((task) => Boolean(task.dueAt)))
const importantTaskSnapshot = computed(() => activeTaskSnapshot.value.filter((task) => task.priority === 'HIGH'))
const inProgressTaskSnapshot = computed(() => allTasksSnapshot.value.filter((task) => task.status === 'IN_PROGRESS'))
const doneTaskSnapshot = computed(() => allTasksSnapshot.value.filter((task) => task.status === 'DONE'))

const views = computed(() => [
  { key: 'all', label: '全部任务', icon: ListTodo, count: allTasksSnapshot.value.length },
  { key: 'today', label: '今日待办', icon: Sparkles, count: todayPlan.data.value.remaining },
  { key: 'week', label: '未来 7 天', icon: CalendarDays, count: null },
  { key: 'planned', label: '计划内', icon: CalendarDays, count: plannedTaskSnapshot.value.length },
  { key: 'important', label: '重要', icon: Star, count: importantTaskSnapshot.value.length },
  { key: 'progress', label: '进行中', icon: RefreshCw, count: inProgressTaskSnapshot.value.length },
  { key: 'done', label: '已完成', icon: Check, count: doneTaskSnapshot.value.length },
  { key: 'collaboration', label: '我的协作事项', icon: UsersRound, count: null }
])

const todayKey = computed(() => todayPlan.clockDate.value)
const duePresetOptions = computed(() => [
  {
    value: 'today',
    label: '今天结束',
    meta: '当天完成即可'
  },
  {
    value: 'tomorrow',
    label: '明天结束',
    meta: '明天完成即可'
  },
  {
    value: 'next-week',
    label: '下周内',
    meta: `${formatShortDate(getNextWeekEndDate())}结束`
  }
])
const currentViewTaskSnapshot = computed(() => filterTasksForCurrentView(allTasksSnapshot.value))
const currentViewStats = computed(() => createTaskStats(currentViewTaskSnapshot.value))
const visibleTasks = computed(() => tasks.value)
const isGroupLeaveConfirmOpen = computed(() => Boolean(groupLeaveCandidate.value))
const isMemberRoleConfirmOpen = computed(() => Boolean(memberRoleCandidate.value))
const isGroupTaskDeleteConfirmOpen = computed(() => Boolean(groupTaskDeleteCandidate.value))
const isConfirmationDialogOpen = computed(() => (
  Boolean(deleteCandidate.value) ||
  isLogoutConfirmOpen.value ||
  isMemberRoleConfirmOpen.value ||
  isGroupTaskDeleteConfirmOpen.value
))
const isConfirmationPending = computed(() => (
  isTaskDeleting.value ||
  isGroupTaskDeleting.value ||
  isGroupLeaving.value ||
  Boolean(memberRolePendingUserId.value)
))
const confirmationDialogContent = computed(() => {
  if (isLogoutConfirmOpen.value) {
    return {
      kind: 'logout',
      eyebrow: 'SIGN OUT',
      title: '退出当前账号？',
      description: '退出后将清除本机的登录状态，你的任务数据仍会保留在账户中。',
      warning: '重新登录后可继续管理任务',
      confirmLabel: '退出登录',
      busyLabel: '退出登录',
      icon: LogOut,
      warningIcon: LogOut
    }
  }

  if (isGroupLeaveConfirmOpen.value) {
    return {
      kind: 'leave-group',
      eyebrow: 'LEAVE WORKSPACE',
      title: '退出这个工作组？',
      description: `退出后，你将无法继续访问“${groupLeaveCandidate.value?.name || '该工作组'}”的成员信息。`,
      warning: '再次加入需要负责人重新邀请',
      confirmLabel: '确认退出',
      busyLabel: '正在退出',
      icon: LogOut,
      warningIcon: UsersRound
    }
  }

  if (isMemberRoleConfirmOpen.value) {
    const targetRole = memberRoleCandidate.value?.role
    const targetRoleLabel = groupRoleLabel(targetRole)

    return {
      kind: 'member-role',
      eyebrow: 'MEMBER ACCESS',
      title: `将“${memberRoleCandidate.value?.username || '该成员'}”设为${targetRoleLabel}？`,
      description: `确认调整其在“${memberRoleCandidate.value?.groupName || '当前工作组'}”中的协作角色。`,
      warning: targetRole === 'ADMIN'
        ? '管理员可以邀请新成员，角色调整仍由负责人操作'
        : '调整后，该成员将不能再发起工作组邀请',
      confirmLabel: '确认调整',
      busyLabel: '正在调整',
      icon: targetRole === 'ADMIN' ? ShieldCheck : UsersRound,
      warningIcon: targetRole === 'ADMIN' ? ShieldCheck : UsersRound
    }
  }

  if (isGroupTaskDeleteConfirmOpen.value) {
    return {
      kind: 'delete-group-task',
      eyebrow: 'DELETE TEAM TASK',
      title: '删除这个团队任务？',
      description: `“${groupTaskDeleteCandidate.value?.title || '该团队任务'}”将从工作组中永久移除。`,
      warning: '团队成员将无法再查看此任务，此操作无法撤销',
      confirmLabel: '确认删除',
      busyLabel: '正在删除',
      icon: Trash2,
      warningIcon: UsersRound
    }
  }

  return {
    kind: 'delete-task',
    eyebrow: 'DELETE TASK',
    title: '删除这个任务？',
    description: `“${deleteCandidate.value?.title || '该任务'}”将从任务列表中永久移除。`,
    warning: '此操作无法撤销',
    confirmLabel: '确认删除',
    busyLabel: '正在删除',
    icon: Trash2,
    warningIcon: History
  }
})
const isInvitationOperationPending = computed(() => Boolean(
  acceptingInvitationId.value || rejectingInvitationId.value
))
const shouldSeparateCompletedTasks = computed(() => (
  activeView.value === 'all' && listFilters.status !== 'DONE'
))
const visibleTaskGroups = computed(() => {
  if (!visibleTasks.value.length) {
    return []
  }

  if (!shouldSeparateCompletedTasks.value) {
    return [{
      key: 'primary',
      completed: false,
      tasks: visibleTasks.value
    }]
  }

  const pendingTasks = visibleTasks.value.filter((task) => task.status !== 'DONE')
  const completedTasks = visibleTasks.value.filter((task) => task.status === 'DONE')
  const groups = []

  if (pendingTasks.length) {
    groups.push({
      key: 'pending',
      completed: false,
      tasks: pendingTasks
    })
  }

  if (completedTasks.length) {
    groups.push({
      key: 'completed',
      completed: true,
      tasks: completedTasks
    })
  }

  return groups
})

const currentView = computed(() => views.value.find((item) => item.key === activeView.value) || views.value[0])
const workspaceToday = computed(() => {
  if (activeView.value !== 'today') return null
  return { ...todayPlan.data.value, date: todayPlan.data.value.date || todayPlan.clockDate.value }
})
const workspaceWeek = computed(() => {
  if (activeView.value !== 'week' || !planningWeek.current.value) return null
  return planningWeek.data.value.days.reduce((summary, day) => ({
    remaining: summary.remaining + day.remaining,
    completed: summary.completed + day.completed,
    previewCount: summary.previewCount + day.previewCount
  }), { remaining: 0, completed: 0, previewCount: 0 })
})
const isLogin = computed(() => authMode.value === 'login')
const isAuthValid = computed(() => {
  if (isLogin.value) {
    return authForm.account.trim() && authForm.password.trim()
  }

  return (
    authForm.username.trim().length >= 3 &&
    authForm.username.trim().length <= 20 &&
    authForm.email.includes('@') &&
    authForm.password.length >= 6 &&
    authForm.password.length <= 50
  )
})

const isTaskValid = computed(() => taskForm.title.trim().length > 0 && taskForm.title.trim().length <= 100)
const isGroupTaskValid = computed(() => {
  const titleLength = groupTaskForm.title.trim().length
  return titleLength > 0 && titleLength <= 100 && groupTaskForm.description.length <= 1000
})
const hasListFilters = computed(() => Boolean(listFilters.status || listFilters.priority))
const hasServerQuery = computed(() => Boolean(listFilters.status || listFilters.priority || query.value.trim()))
const emptyState = computed(() => {
  if (query.value.trim()) {
    return {
      title: '没有找到匹配任务',
      description: `没有与“${query.value.trim()}”相关的结果。`,
      action: '清除搜索'
    }
  }

  if (hasListFilters.value) {
    return {
      title: '当前筛选下没有任务',
      description: '调整状态或优先级筛选后再看看。',
      action: '清除筛选'
    }
  }

  return {
    title: `${currentView.value.label}还没有内容`,
    description: '创建一个任务，把下一步安排清楚。',
    action: '创建第一个任务'
  }
})

watch(query, () => {
  window.clearTimeout(searchTimer)

  if (!user.value) {
    return
  }

  searchTimer = window.setTimeout(() => {
    applyKeywordSearch()
  }, 320)
})

watch(recurrenceEnabled, enabled => {
  if (enabled) taskForm.status = 'TODO'
})

watch(aiMessage, () => {
  if (aiError.value) {
    aiError.value = ''
  }
}, { flush: 'sync' })

watch(() => user.value?.id, () => {
  const latest = aiHistory.value[0]
  aiAdvice.value = latest?.advice || ''
  aiActiveEntryId.value = latest?.id || ''
  aiMessage.value = ''
  aiView.value = 'plan'
}, { flush: 'sync' })

onMounted(async () => {
  document.addEventListener('pointerdown', handleDocumentPointerDown)
  document.addEventListener('keydown', handleDocumentKeydown)

  const token = localStorage.getItem('aiTodoToken')

  if (!token) {
    isBooting.value = false
    return
  }

  try {
    user.value = await getCurrentUser()
    await Promise.all([refreshTasks(), refreshGroups(), refreshPendingInvitations()])
  } catch (error) {
    localStorage.removeItem('aiTodoToken')
    errorMessage.value = error.message || '登录状态已失效，请重新登录。'
  } finally {
    isBooting.value = false
  }
})

onBeforeUnmount(() => {
  todayActionId++
  document.removeEventListener('pointerdown', handleDocumentPointerDown)
  document.removeEventListener('keydown', handleDocumentKeydown)
  window.clearTimeout(searchTimer)
  window.clearTimeout(aiCopyTimer)
  window.clearTimeout(groupTaskReceiptTimer)
  document.body.classList.remove('modal-open')
})

function handleDocumentKeydown(event) {
  if (event.key !== 'Escape') {
    return
  }

  if (completionCandidate.value) {
    if (!completionSubmitting.value) cancelCompletionPreview()
    return
  }

  if (isConfirmationDialogOpen.value) {
    closeConfirmationDialog()
    return
  }

  if (groupLeaveCandidate.value && !isGroupLeaving.value) {
    groupLeaveCandidate.value = null
    syncBodyModalState()
    return
  }
  if (isCollaborationOpen.value) { isCollaborationOpen.value = false; syncBodyModalState(); return }

  if (isInvitationCenterOpen.value && rejectConfirmationId.value && !isInvitationOperationPending.value) {
    rejectConfirmationId.value = null
    return
  }

  if (isInvitationCenterOpen.value && !isInvitationOperationPending.value) {
    closeInvitationCenter()
    return
  }

  if (isFilterOpen.value || isReminderOpen.value) {
    isFilterOpen.value = false
    isReminderOpen.value = false
    return
  }

  if (isAiAdvisorOpen.value) {
    closeAiAdvisor()
    return
  }

  if (isGroupInviteOpen.value && !isGroupInviteSubmitting.value) {
    closeGroupInvite()
    return
  }

  if (isComposerOpen.value) {
    closeComposer()
    return
  }

  if (isGroupComposerOpen.value && !isGroupSubmitting.value) {
    closeGroupComposer()
    return
  }

  if (isGroupTaskComposerOpen.value && !isGroupTaskSubmitting.value) {
    closeGroupTaskComposer()
    return
  }

  if (selectedGroupTask.value) {
    closeGroupTaskDetail()
    return
  }

  if (selectedTask.value) {
    closeTaskDetail()
  }
}

function syncBodyModalState() {
  document.body.classList.toggle(
    'modal-open',
    isConfirmationDialogOpen.value || isInvitationCenterOpen.value || isCollaborationOpen.value || Boolean(groupLeaveCandidate.value) || Boolean(completionCandidate.value)
  )
}

function handleDeleteDialogKeydown(event) {
  if (event.key !== 'Tab') {
    return
  }

  const buttons = [...event.currentTarget.querySelectorAll('button:not(:disabled)')]

  if (!buttons.length) {
    return
  }

  const firstButton = buttons[0]
  const lastButton = buttons[buttons.length - 1]

  if (event.shiftKey && document.activeElement === firstButton) {
    event.preventDefault()
    lastButton.focus()
  } else if (!event.shiftKey && document.activeElement === lastButton) {
    event.preventDefault()
    firstButton.focus()
  }
}

function handleDocumentPointerDown(event) {
  const path = event.composedPath()

  if (isFilterOpen.value && filterMenuRef.value && !filterMenuRef.value.isInsideFilter(event.target)) {
    isFilterOpen.value = false
  }

  if (isReminderOpen.value && filterMenuRef.value && !filterMenuRef.value.isInsideReminder(event.target)) {
    isReminderOpen.value = false
  }

  if (expandedDetailSection.value && detailPropertiesRef.value && !path.includes(detailPropertiesRef.value)) {
    expandedDetailSection.value = null
    stepDeleteCandidateId.value = null
  }


  if (isGroupInviteOpen.value && groupInvitePanelRef.value && !groupInvitePanelRef.value.contains(event.target)) {
    closeGroupInvite()
  }
}

async function handleAuthSubmit() {
  errorMessage.value = ''
  successMessage.value = ''

  if (!isAuthValid.value) {
    errorMessage.value = isLogin.value ? '请输入账号和密码。' : '请按后端校验规则填写注册信息。'
    return
  }

  isAuthSubmitting.value = true

  try {
    if (isLogin.value) {
      const result = await loginUser({
        account: authForm.account.trim(),
        password: authForm.password
      })

      localStorage.setItem('aiTodoToken', result.token)
      user.value = result.user
      await Promise.all([refreshTasks(), refreshGroups(), refreshPendingInvitations()])
    } else {
      await registerUser({
        username: authForm.username.trim(),
        email: authForm.email.trim(),
        password: authForm.password
      })

      authMode.value = 'login'
      authForm.account = authForm.username.trim()
      authForm.password = ''
      successMessage.value = '注册成功，请登录。'
    }
  } catch (error) {
    errorMessage.value = error.message || '请求失败，请稍后重试。'
  } finally {
    isAuthSubmitting.value = false
  }
}

async function handleCreateTask() {
  if (isTaskSubmitting.value || completionCandidate.value || completionSubmitting.value) return
  composerError.value = ''
  errorMessage.value = ''
  successMessage.value = ''

  if (!isTaskValid.value) {
    composerError.value = '任务标题不能为空，且不能超过 100 个字符。'
    return
  }

  const due = resolveCreateDueValues()

  if (due.error && !recurrenceEnabled.value) {
    composerError.value = due.error
    isComposerOpen.value = true
    isCreateCustomDueOpen.value = true
    return
  }

  const pendingStepTitle = createStepDraft.value.trim()

  if (pendingStepTitle.length > 100) {
    composerError.value = '执行步骤不能超过 100 个字符。'
    return
  }

  const requestedStatus = taskForm.status
  const draftTitles = createStepDrafts.value.map(step => step.title.trim())
  const invalidStepIndex = draftTitles.findIndex(title => !title || title.length > 100)
  if (invalidStepIndex !== -1) {
    composerError.value = `请填写第 ${invalidStepIndex + 1} 个执行步骤，且不能超过 100 个字符。`
    isComposerOpen.value = true
    return
  }
  const stepTitles = [
    ...draftTitles,
    ...(pendingStepTitle ? [pendingStepTitle] : [])
  ]
  const creation = {
    payload: {
      title: taskForm.title.trim(),
      description: taskForm.description.trim() || null,
      priority: taskForm.priority,
      dueAt: due.date ? `${due.date}T${due.time}` : null
    },
    requestedStatus,
    stepTitles
  }

  creation.addToToday = activeView.value === 'today' && addCreatedToToday.value
  if (recurrenceEnabled.value) {
    const body = recurrenceBody(taskForm, createRecurrenceSettings.value, stepTitles)
    composerError.value = recurrenceError(body)
    if (composerError.value) { isComposerOpen.value = true; return }
    return submitRecurrenceCreation(body, creation.addToToday)
  }

  if (requestedStatus === 'DONE' && stepTitles.length > 0) {
    completionCheckId++
    completionChecking.value = false
    completionError.value = ''
    completionCandidate.value = {
      kind: 'PERSONAL_CREATE',
      task: { title: creation.payload.title },
      count: stepTitles.length,
      creation
    }
    syncBodyModalState()
    return
  }

  return submitTaskCreation(creation)
}

async function submitTaskCreation({ payload, requestedStatus, stepTitles, addToToday }) {
  if (isTaskSubmitting.value) return false

  isTaskSubmitting.value = true

  try {
    const created = await createTask(payload)

    // Once persisted, this confirmation must not create the task again on retry.
    if (completionCandidate.value?.kind === 'PERSONAL_CREATE') {
      completionCandidate.value = null
      syncBodyModalState()
    }

    const statusRequest = requestedStatus !== 'TODO'
      ? updateTaskStatus(created.id, { status: requestedStatus })
      : null
    const [statusResult, stepBatchResult] = await Promise.all([
      statusRequest
        ? Promise.allSettled([statusRequest]).then(([result]) => result)
        : Promise.resolve(null),
      createTaskStepBatches(created.id, stepTitles)
    ])
    const createdSteps = stepBatchResult.createdSteps
    const failedStatus = statusResult?.status === 'rejected'
    const failedSteps = Boolean(stepBatchResult.error)
    let todayFailure = ''
    if (addToToday && requestedStatus !== 'DONE') {
      try { await todayPlan.setManual('PERSONAL', created.id, true) }
      catch (error) { todayFailure = error.message }
    }

    syncTaskStepStats(created.id, createdSteps)
    resetTaskForm()
    isComposerOpen.value = false
    taskPage.page = 1
    await refreshTasks()
    await nextTick()
    filterMenuRef.value?.scrollToTop()

    if (failedStatus || failedSteps || todayFailure) {
      const failures = [
        ...(failedStatus ? [`状态未保存：${statusResult.reason?.message || '请稍后重试'}`] : []),
        ...(failedSteps
          ? [`还有 ${stepBatchResult.unsavedStepCount} 个执行步骤未保存：${stepBatchResult.error.message || '请稍后重试'}`]
          : [])
      ]
      if (todayFailure) failures.push(`今日计划未保存：${todayFailure}`)
      errorMessage.value = `任务已创建，但${failures.join('；')}。请打开任务后补充。`
    }
    return true
  } catch (error) {
    composerError.value = error.message || '创建任务失败。'
    return false
  } finally {
    isTaskSubmitting.value = false
  }
}

async function submitRecurrenceCreation(body, addToToday) {
  if (isTaskSubmitting.value) return false
  const owner = user.value?.id
  isTaskSubmitting.value = true
  try {
    const result = await createRecurrence(body)
    if (owner !== user.value?.id) return false
    // The atomic rule creation is already saved; a failed Today request must not retry it.
    resetTaskForm()
    isComposerOpen.value = false
    let todayFailure = ''
    if (result.task && addToToday) {
      try { await todayPlan.setManual('PERSONAL', result.task.id, true) }
      catch (error) { todayFailure = error.message }
    }
    if (owner !== user.value?.id) return false
    await refreshTasks()
    if (owner !== user.value?.id) return false
    successMessage.value = '重复计划已创建'
    if (!result.task) successMessage.value = '重复计划已创建，将从下一次有效日期生成任务。'
    if (result.rule?.status === 'STOPPED') successMessage.value = '重复计划已保存为已停止，日期范围内没有待生成的任务。'
    if (todayFailure) errorMessage.value = `重复计划已创建，但今日计划未保存：${todayFailure}`
    return true
  } catch (error) {
    if (owner === user.value?.id) composerError.value = error.message
    return false
  } finally {
    if (owner === user.value?.id) isTaskSubmitting.value = false
  }
}

async function openTodayItem(item) {
  if (item.preview) return
  if (todayBusy.value) return
  if (item.kind === 'PERSONAL') return openTaskDetail(item)
  const id = ++todayActionId
  const owner = user.value?.id
  todayBusy.value = true
  errorMessage.value = ''
  try {
    const target = await getGroupAssignmentTarget(item.groupId, assignmentFromToday(item))
    if (id !== todayActionId || owner !== user.value?.id) return
    await openCollaborationTask(target)
  } catch (error) {
    if (id === todayActionId && owner === user.value?.id) {
      errorMessage.value = error.message
      void todayPlan.refresh()
    }
  } finally {
    if (id === todayActionId) todayBusy.value = false
  }
}

async function completeTodayItem(item, confirmed = false) {
  if (item.preview) return false
  if (todayBusy.value || completionChecking.value || personalStatusSaving.value) return false
  if (item.kind === 'PERSONAL') return handleStatusChange(item, 'DONE', confirmed)
  if (item.kind === 'GROUP_TASK' && !confirmed && !await checkCompletion('TODAY_GROUP', item, item.groupId)) return false
  const owner = user.value?.id
  todayBusy.value = true
  errorMessage.value = ''
  try {
    if (item.kind === 'GROUP_STEP') await completeGroupTaskStep(item.groupId, item.taskId, item.id, true)
    else await updateGroupTaskStatus(item.groupId, item.id, 'DONE')
    if (owner !== user.value?.id) return false
    await todayPlan.refresh()
    if (activeView.value === 'week') await planningWeek.refresh()
    return true
  } catch (error) {
    if (owner === user.value?.id) {
      errorMessage.value = error.message
      void todayPlan.refresh()
    }
    return false
  } finally {
    if (owner === user.value?.id) todayBusy.value = false
  }
}

async function handleRecurrenceChanged(result) {
  const owner = user.value?.id
  const taskId = selectedTask.value?.id
  if (result?.task && result.task.id === taskId) selectedTask.value = result.task
  await refreshTasks()
  if (owner !== user.value?.id) return
  if (taskId && selectedTask.value?.id === taskId) await openTaskDetail(selectedTask.value)
}

async function createTaskStepBatches(taskId, titles) {
  const createdSteps = []

  for (let index = 0; index < titles.length; index += TASK_STEP_BATCH_SIZE) {
    const batchTitles = titles.slice(index, index + TASK_STEP_BATCH_SIZE)

    try {
      const result = await createTaskStepsBatch(taskId, { titles: batchTitles })
      createdSteps.push(...(Array.isArray(result) ? result : []))
    } catch (error) {
      return {
        createdSteps,
        error,
        unsavedStepCount: titles.length - createdSteps.length
      }
    }
  }

  return {
    createdSteps,
    error: null,
    unsavedStepCount: 0
  }
}

async function fetchAllTaskRecords() {
  const pageSize = 50
  const firstPage = await listTasks({ page: 1, size: pageSize })

  if (Array.isArray(firstPage)) {
    return firstPage
  }

  const records = [...(firstPage.records || [])]
  const pages = Math.max(1, Number(firstPage.pages) || 1)

  for (let page = 2; page <= pages; page += 1) {
    const result = await listTasks({ page, size: pageSize })
    records.push(...(Array.isArray(result) ? result : result.records || []))
  }

  return records
}

function getTaskOrderStorageKey() {
  const identity = user.value?.id || user.value?.email || user.value?.username

  return identity ? `${TASK_ORDER_STORAGE_PREFIX}:${identity}` : ''
}

function readStoredTaskOrder() {
  const storageKey = getTaskOrderStorageKey()

  if (!storageKey) {
    return []
  }

  try {
    const value = JSON.parse(localStorage.getItem(storageKey) || '[]')

    return Array.isArray(value) ? value.map(String) : []
  } catch {
    return []
  }
}

function applyStoredTaskOrder(source) {
  const storedOrder = readStoredTaskOrder()

  if (!storedOrder.length) {
    return source
  }

  const taskById = new Map(source.map((task) => [String(task.id), task]))
  const orderedIds = new Set(storedOrder)
  const newTasks = source.filter((task) => !orderedIds.has(String(task.id)))
  const orderedTasks = storedOrder
    .map((taskId) => taskById.get(taskId))
    .filter(Boolean)

  return [...newTasks, ...orderedTasks]
}

function persistTaskOrder() {
  const storageKey = getTaskOrderStorageKey()

  if (!storageKey) {
    return
  }

  try {
    localStorage.setItem(
      storageKey,
      JSON.stringify(allTasksSnapshot.value.map((task) => String(task.id)))
    )
  } catch {
    // Dragging still works for the current session when storage is unavailable.
  }
}

function commitVisibleTaskOrder(orderedTasks) {
  const orderedIds = new Set(orderedTasks.map((task) => String(task.id)))
  let visibleIndex = 0

  allTasksSnapshot.value = allTasksSnapshot.value.map((task) => (
    orderedIds.has(String(task.id)) ? orderedTasks[visibleIndex++] : task
  ))
  persistTaskOrder()
  paginateCurrentView()
}

function handleTaskDragStart(event) {
  isTaskDragging.value = true
  draggingTaskId.value = event.item?.dataset.taskId || null
}

function handleTaskDragEnd(orderedTasks) {
  commitVisibleTaskOrder(orderedTasks)
  isTaskDragging.value = false
  draggingTaskId.value = null
  suppressTaskClickUntil = Date.now() + 220
}

function moveTaskWithKeyboard(task, orderedTasks, direction) {
  const currentIndex = orderedTasks.findIndex((item) => item.id === task.id)
  const targetIndex = currentIndex + direction

  if (currentIndex < 0 || targetIndex < 0 || targetIndex >= orderedTasks.length) {
    return
  }

  const reorderedTasks = [...orderedTasks]
  const [movedTask] = reorderedTasks.splice(currentIndex, 1)
  reorderedTasks.splice(targetIndex, 0, movedTask)
  commitVisibleTaskOrder(reorderedTasks)
}

function handleTaskItemClick(task) {
  if (isTaskDragging.value || Date.now() < suppressTaskClickUntil) {
    return
  }

  openTaskDetail(task)
}

function filterTasksForCurrentView(source) {
  let filtered = [...source]

  if (activeView.value === 'today') {
    filtered = filtered.filter((task) => task.status !== 'DONE' && isTaskDueToday(task))
  } else if (activeView.value === 'planned') {
    filtered = filtered.filter((task) => task.status !== 'DONE' && Boolean(task.dueAt))
  } else if (activeView.value === 'important') {
    filtered = filtered.filter((task) => task.status !== 'DONE' && task.priority === 'HIGH')
  } else if (activeView.value === 'progress') {
    filtered = filtered.filter((task) => task.status === 'IN_PROGRESS')
  } else if (activeView.value === 'done') {
    filtered = filtered.filter((task) => task.status === 'DONE')
  }

  if (listFilters.status) {
    filtered = filtered.filter((task) => task.status === listFilters.status)
  }

  if (listFilters.priority) {
    filtered = filtered.filter((task) => task.priority === listFilters.priority)
  }

  const keyword = query.value.trim().toLocaleLowerCase()

  if (keyword) {
    filtered = filtered.filter((task) => (
      task.title?.toLocaleLowerCase().includes(keyword) ||
      task.description?.toLocaleLowerCase().includes(keyword)
    ))
  }

  return filtered
}

function paginateCurrentView() {
  const filtered = filterTasksForCurrentView(allTasksSnapshot.value)
  const pages = Math.max(1, Math.ceil(filtered.length / taskPage.size))

  taskPage.page = Math.min(Math.max(1, taskPage.page), pages)
  taskPage.total = filtered.length
  taskPage.pages = pages

  const start = (taskPage.page - 1) * taskPage.size
  tasks.value = filtered.slice(start, start + taskPage.size)
}

function removeOrphanedTaskStepStats() {
  const taskIds = new Set(allTasksSnapshot.value.map((task) => task.id))

  for (const taskId of taskStepStatsById.keys()) {
    if (!taskIds.has(taskId)) {
      taskStepStatsById.delete(taskId)
    }
  }
}

function isTaskDueToday(task) {
  return formatDateKey(task?.dueAt) === todayKey.value
}

function createTaskStats(source) {
  const list = Array.isArray(source) ? source : []
  const now = Date.now()

  return {
    total: list.length,
    todo: list.filter((task) => task.status === 'TODO').length,
    inProgress: list.filter((task) => task.status === 'IN_PROGRESS').length,
    done: list.filter((task) => task.status === 'DONE').length,
    highPriority: list.filter((task) => task.priority === 'HIGH').length,
    dueToday: list.filter(isTaskDueToday).length,
    overdue: list.filter((task) => {
      const due = parseLocalDateTime(task.dueAt)
      return task.status !== 'DONE' && Boolean(due && due.getTime() < now)
    }).length
  }
}

async function refreshTasks() {
  isTaskListLoading.value = true
  errorMessage.value = ''

  try {
    allTasksSnapshot.value = applyStoredTaskOrder(await fetchAllTaskRecords())
    paginateCurrentView()

    void refreshTaskStepStats(tasks.value)
    removeOrphanedTaskStepStats()

    if (selectedTask.value) {
      const latest = allTasksSnapshot.value.find((task) => task.id === selectedTask.value.id)
      selectedTask.value = latest || null
    }

    await Promise.all([
      refreshTaskStats(),
      refreshTaskReminders(),
      todayPlan.refresh()
    ])
  } catch (error) {
    errorMessage.value = error.message || '任务加载失败，请稍后重试。'
  } finally {
    isTaskListLoading.value = false
  }
}

function normalizeGroup(group) {
  if (!group || typeof group !== 'object') {
    return group
  }

  const responseRole = group.currentUserRole || group.currentUsserRole || group.role
  const inferredRole = String(group.ownerId) === String(user.value?.id) ? 'OWNER' : 'MEMBER'

  return {
    ...group,
    currentUserRole: responseRole || inferredRole
  }
}

async function refreshGroups() {
  isGroupListLoading.value = true
  groupListError.value = ''

  try {
    const result = await listGroups()
    groups.value = Array.isArray(result) ? result.map(normalizeGroup) : []

    if (selectedGroup.value) {
      const current = groups.value.find((group) => String(group.id) === String(selectedGroup.value.id))
      selectedGroup.value = current || selectedGroup.value
    }
  } catch (error) {
    groupListError.value = error.message || '工作组加载失败，请稍后重试。'
  } finally {
    isGroupListLoading.value = false
  }
}

function resetGroupTaskCollection() {
  collaborationFocusStepId.value = null
  Object.keys(groupTaskFilters).forEach(key => delete groupTaskFilters[key])
  Object.assign(groupTaskFilters, { keyword: '', status: '', assigneeFilter: 'ALL', sortBy: 'CREATED_AT', sortDirection: 'DESC' })
  groupTaskListRequestId += 1
  groupTaskDetailRequestId += 1
  groupTasks.value = []
  selectedGroupTask.value = null
  isGroupTaskListLoading.value = false
  isGroupTaskDetailLoading.value = false
  isGroupTaskSaving.value = false
  isGroupTaskStatusSaving.value = false
  isGroupTaskAssigneeSaving.value = false
  groupTaskListError.value = ''
  groupTaskDetailError.value = ''
  Object.assign(groupTaskPage, {
    page: 1,
    total: 0,
    pages: 1
  })
}

async function refreshGroupTasks(page = groupTaskPage.page) {
  const groupId = selectedGroup.value?.id

  if (!groupId) {
    resetGroupTaskCollection()
    return
  }

  const requestId = ++groupTaskListRequestId
  let targetPage = Math.max(1, Number(page) || 1)
  const pageSize = groupTaskPage.size
  const filters = { ...groupTaskFilters }
  isGroupTaskListLoading.value = true
  groupTaskListError.value = ''

  try {
    let result

    while (true) {
      result = await listGroupTasks(groupId, targetPage, pageSize, filters)

      if (
        requestId !== groupTaskListRequestId ||
        String(selectedGroup.value?.id) !== String(groupId)
      ) {
        return
      }

      const lastPage = Math.max(1, Number(result?.pages) || 1)
      if (Number(result?.total) > 0 && targetPage > lastPage) {
        targetPage = lastPage
        continue
      }
      break
    }

    const total = Number(result?.total) || 0
    let resolvedPage = Number(result?.page) || targetPage
    if (total === 0) resolvedPage = 1

    groupTasks.value = Array.isArray(result?.records) ? result.records : []
    Object.assign(groupTaskPage, {
      page: resolvedPage,
      size: Number(result?.size) || pageSize,
      total,
      pages: Math.max(1, Number(result?.pages) || 1)
    })
  } catch (error) {
    if (
      requestId === groupTaskListRequestId &&
      String(selectedGroup.value?.id) === String(groupId)
    ) {
      groupTaskListError.value = error.message || '团队任务加载失败，请稍后重试。'
      groupTasks.value = []
    }
  } finally {
    if (requestId === groupTaskListRequestId) {
      isGroupTaskListLoading.value = false
    }
  }
}

function changeGroupTaskPage(page) {
  if (
    isGroupTaskListLoading.value ||
    page < 1 ||
    page > groupTaskPage.pages ||
    page === groupTaskPage.page
  ) {
    return
  }

  return refreshGroupTasks(page)
}

function filterGroupTasks(filters) {
  Object.keys(groupTaskFilters).forEach(key => delete groupTaskFilters[key])
  Object.assign(groupTaskFilters, filters)
  return refreshGroupTasks(1)
}

function changeGroupTaskPageSize(size) {
  if (isGroupTaskListLoading.value || groupTaskPage.size === size) {
    return
  }

  groupTaskPage.size = size
  return refreshGroupTasks(1)
}

async function refreshPendingInvitations(showLoading = false) {
  if (showLoading) {
    isInvitationListLoading.value = true
  }

  invitationListError.value = ''

  try {
    const result = await listPendingGroupInvitations()
    pendingInvitations.value = Array.isArray(result) ? result : []
  } catch (error) {
    invitationListError.value = error.message || '工作组邀请加载失败，请稍后重试。'
  } finally {
    isInvitationListLoading.value = false
  }
}

async function refreshTaskStats() {
  try {
    Object.assign(taskStats, await getTaskStats())
  } catch {
    Object.assign(taskStats, createTaskStats(allTasksSnapshot.value))
  }
}

async function refreshTaskReminders() {
  try {
    const result = await getTaskReminders(60)
    reminders.value = Array.isArray(result) ? result : []
  } catch {
    reminders.value = []
  }
}

function switchAuthMode(mode) {
  authMode.value = mode
  errorMessage.value = ''
  successMessage.value = ''
}

function logout() {
  todayActionId++
  todayBusy.value = false
  cancelCompletionPreview()
  closeAiAdvisor()
  isComposerOpen.value = false
  resetTaskForm()
  isCollaborationOpen.value = false
  collaborationUnread.value = 0
  groupLeavePreview.value = null
  sentGroupInvitation.value = null
  resetGroupInvitation()
  isInvitationCenterOpen.value = false
  pendingInvitations.value = []
  invitationListError.value = ''
  acceptingInvitationId.value = null
  rejectingInvitationId.value = null
  rejectConfirmationId.value = null
  invitationActionMessage.value = ''
  acceptedInvitationGroup.value = null
  groupLeaveCandidate.value = null
  memberRoleCandidate.value = null
  groupTaskDeleteCandidate.value = null
  isGroupTaskDeleting.value = false
  isGroupLeaving.value = false
  groupDetailRequestId += 1
  localStorage.removeItem('aiTodoToken')
  user.value = null
  activeView.value = 'all'
  tasks.value = []
  allTasksSnapshot.value = []
  taskStepStatsById.clear()
  reminders.value = []
  groups.value = []
  selectedGroup.value = null
  groupMembers.value = []
  groupListError.value = ''
  groupDetailError.value = ''
  memberRoleError.value = ''
  memberRoleMessage.value = ''
  memberRolePendingUserId.value = null
  isGroupComposerOpen.value = false
  isGroupTaskComposerOpen.value = false
  isGroupTaskSubmitting.value = false
  createdGroupTask.value = null
  resetGroupTaskCollection()
  Object.assign(taskStats, {
    total: 0,
    todo: 0,
    inProgress: 0,
    done: 0,
    highPriority: 0,
    dueToday: 0,
    overdue: 0
  })
  authForm.password = ''
  errorMessage.value = ''
  successMessage.value = ''
}

async function openLogoutConfirm() {
  isLogoutConfirmOpen.value = true
  isSidebarOpen.value = false
  deleteDialogError.value = ''
  syncBodyModalState()

  await nextTick()
  deleteCancelButtonRef.value?.focus()
}

function confirmLogout() {
  isLogoutConfirmOpen.value = false
  syncBodyModalState()
  logout()
}

function confirmDialogAction() {
  if (isLogoutConfirmOpen.value) {
    confirmLogout()
    return
  }

  if (isGroupLeaveConfirmOpen.value) {
    return confirmLeaveGroup()
  }

  if (isMemberRoleConfirmOpen.value) {
    return confirmUpdateGroupMemberRole()
  }

  if (isGroupTaskDeleteConfirmOpen.value) {
    return confirmDeleteGroupTask()
  }

  return confirmDeleteTask()
}

async function selectView(key) {
  todayActionId++
  todayBusy.value = false
  cancelCompletionPreview()
  if (isGroupTaskSubmitting.value) {
    return
  }

  groupDetailRequestId += 1
  isGroupDetailLoading.value = false
  selectedGroup.value = null
  groupMembers.value = []
  groupDetailError.value = ''
  memberRoleError.value = ''
  memberRoleMessage.value = ''
  resetGroupInvitation()
  closeGroupTaskComposer()
  createdGroupTask.value = null
  resetGroupTaskCollection()
  closeGroupComposer()
  activeView.value = key
  isSidebarOpen.value = false
  taskPage.page = 1
  query.value = ''

  if (key === 'important') {
    listFilters.status = ''
    listFilters.priority = 'HIGH'
  } else if (key === 'progress') {
    listFilters.status = 'IN_PROGRESS'
    listFilters.priority = ''
  } else if (key === 'done') {
    listFilters.status = 'DONE'
    listFilters.priority = ''
  } else {
    listFilters.status = ''
    listFilters.priority = ''
  }

  if (key === 'collaboration' || key === 'week') {
    closeTaskDetail()
    closeComposer()
    closeAiAdvisor()
    return
  }
  await refreshTasks()
}

async function setListStatus(status) {
  listFilters.status = status
  if (activeView.value === 'today' || activeView.value === 'week') return
  activeView.value = 'all'
  taskPage.page = 1
  await refreshTasks()
}

async function setListPriority(priority) {
  listFilters.priority = priority
  if (activeView.value === 'today' || activeView.value === 'week') return
  activeView.value = 'all'
  taskPage.page = 1
  await refreshTasks()
}

async function clearListFilters() {
  listFilters.status = ''
  listFilters.priority = ''
  query.value = ''
  if (activeView.value === 'today' || activeView.value === 'week') return
  activeView.value = 'all'
  taskPage.page = 1
  await refreshTasks()
}

async function applyKeywordSearch() {
  if (activeView.value === 'today' || activeView.value === 'week') return
  activeView.value = 'all'
  taskPage.page = 1
  await refreshTasks()
}

function clearSearch() {
  query.value = ''
}

function handleEmptyAction() {
  if (query.value.trim()) {
    clearSearch()
    return
  }

  if (hasListFilters.value) {
    clearListFilters()
    return
  }

  openComposer()
}

async function changePage(page) {
  if (page < 1 || page > taskPage.pages || page === taskPage.page) {
    return
  }

  taskPage.page = page
  await refreshTasks()
}

function changePageSize(size) {
  if (taskPage.size === size) {
    return
  }

  taskPage.size = size
  taskPage.page = 1
  return refreshTasks()
}

function getTaskStepStats(taskId) {
  return taskStepStatsById.get(taskId) || {
    total: 0,
    completed: 0,
    progress: 0,
    loading: true,
    error: false
  }
}

function taskStepListLabel(taskId) {
  const stats = getTaskStepStats(taskId)

  if (stats.loading) {
    return '正在读取步骤'
  }

  if (stats.error) {
    return '步骤暂不可用'
  }

  return `${stats.completed} / ${stats.total} 个步骤`
}

function createTaskStepStats(steps, requestId = ++taskStepStatsRequestId) {
  const list = Array.isArray(steps) ? steps : []
  const completed = list.filter((step) => step.completed).length
  const total = list.length

  return {
    total,
    completed,
    progress: total ? Math.round((completed / total) * 100) : 0,
    loading: false,
    error: false,
    requestId
  }
}

function syncTaskStepStats(taskId, steps) {
  if (taskId == null) {
    return
  }

  taskStepStatsById.set(taskId, createTaskStepStats(steps))
}

async function refreshTaskStepStats(taskList) {
  const pendingTasks = Array.isArray(taskList) ? [...taskList] : []

  async function loadTaskStepStats(task) {
    const requestId = ++taskStepStatsRequestId
    const current = taskStepStatsById.get(task.id)

    taskStepStatsById.set(task.id, {
      total: current?.total || 0,
      completed: current?.completed || 0,
      progress: current?.progress || 0,
      loading: !current,
      error: false,
      requestId
    })

    try {
      const steps = await listTaskSteps(task.id)

      if (taskStepStatsById.get(task.id)?.requestId === requestId) {
        taskStepStatsById.set(task.id, createTaskStepStats(steps, requestId))
      }
    } catch {
      if (taskStepStatsById.get(task.id)?.requestId === requestId) {
        taskStepStatsById.set(task.id, {
          total: current?.total || 0,
          completed: current?.completed || 0,
          progress: current?.progress || 0,
          loading: false,
          error: true,
          requestId
        })
      }
    }
  }

  const workerCount = Math.min(6, pendingTasks.length)
  const workers = Array.from({ length: workerCount }, async () => {
    while (pendingTasks.length) {
      await loadTaskStepStats(pendingTasks.shift())
    }
  })

  await Promise.allSettled(workers)
}

function applyCreateDuePreset(preset) {
  setCreateDueParts(toLocalDateKey(resolveDuePresetDate(preset)), END_OF_DAY_TIME)
  isCreateCustomDueOpen.value = false
}

function isCreateDuePresetActive(preset) {
  const due = resolveCreateDueValues()
  return !due.error
    && due.date === toLocalDateKey(resolveDuePresetDate(preset))
    && due.time === END_OF_DAY_TIME
}

function clearCreateDue() {
  taskForm.dueDate = ''
  taskForm.dueTime = ''
  setCreateDueParts('', '')
  composerError.value = ''
}

function toggleCreateCustomDue() {
  isCreateCustomDueOpen.value = !isCreateCustomDueOpen.value

  if (isCreateCustomDueOpen.value) {
    nextTick(() => {
      document.querySelector('.dock-due-fields .due-wheel-picker')?.scrollIntoView({
        behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth',
        block: 'nearest'
      })
    })
  }
}

function setCreateDueParts(date, time) {
  const dateParts = splitDateParts(date)
  const timeParts = splitTimeParts(time)

  Object.assign(createDueParts, {
    year: dateParts.year,
    month: dateParts.month,
    day: dateParts.day,
    hour: timeParts.hour,
    minute: timeParts.minute
  })
  taskForm.dueDate = date
  taskForm.dueTime = time
  composerError.value = ''
}

function resolveCreateDueValues() {
  return resolveDuePartValues(createDueParts)
}

function applyGroupTaskDuePreset(preset) {
  setGroupTaskDueParts(toLocalDateKey(resolveDuePresetDate(preset)), END_OF_DAY_TIME)
  isGroupTaskCustomDueOpen.value = false
}

function isGroupTaskDuePresetActive(preset) {
  const due = resolveGroupTaskDueValues()
  return !due.error
    && due.date === toLocalDateKey(resolveDuePresetDate(preset))
    && due.time === END_OF_DAY_TIME
}

function clearGroupTaskDue() {
  setGroupTaskDueParts('', '')
  groupTaskFormError.value = ''
}

function toggleGroupTaskCustomDue() {
  isGroupTaskCustomDueOpen.value = !isGroupTaskCustomDueOpen.value

  if (isGroupTaskCustomDueOpen.value) {
    nextTick(() => {
      document.querySelector('.group-task-due-section .due-custom-fields')?.scrollIntoView({
        behavior: 'smooth',
        block: 'nearest'
      })
    })
  }
}

function updateGroupTaskDatePart(part, value) {
  const maxLength = part === 'year' ? 4 : 2
  groupTaskDueParts[part] = String(value).replace(/\D/g, '').slice(0, maxLength)
  groupTaskFormError.value = ''
}

function updateGroupTaskTimePart(part, value) {
  groupTaskDueParts[part] = String(value).replace(/\D/g, '').slice(0, 2)
  groupTaskFormError.value = ''
}

function setGroupTaskDueParts(date, time) {
  const dateParts = splitDateParts(date)
  const timeParts = splitTimeParts(time)

  Object.assign(groupTaskDueParts, {
    year: dateParts.year,
    month: dateParts.month,
    day: dateParts.day,
    hour: timeParts.hour,
    minute: timeParts.minute
  })
  groupTaskFormError.value = ''
}

function resolveGroupTaskDueValues() {
  return resolveDuePartValues(groupTaskDueParts)
}

function applyEditDuePreset(preset) {
  setEditDueParts(toLocalDateKey(resolveDuePresetDate(preset)), END_OF_DAY_TIME)
  isEditCustomDueOpen.value = false
}

function isEditDuePresetActive(preset) {
  const due = resolveEditDueValues()
  return !due.error
    && due.date === toLocalDateKey(resolveDuePresetDate(preset))
    && due.time === END_OF_DAY_TIME
}

function toggleEditCustomDue() {
  isEditCustomDueOpen.value = !isEditCustomDueOpen.value

  if (isEditCustomDueOpen.value) {
    nextTick(() => {
      detailPropertiesRef.value?.querySelector('.due-custom-fields')?.scrollIntoView({
        behavior: 'smooth',
        block: 'nearest'
      })
    })
  }
}

function updateEditDatePart(part, value) {
  const maxLength = part === 'year' ? 4 : 2
  editDueParts[part] = String(value).replace(/\D/g, '').slice(0, maxLength)
}

function updateEditTimePart(part, value) {
  editDueParts[part] = String(value).replace(/\D/g, '').slice(0, 2)
}

function setEditDueParts(date, time) {
  const dateParts = splitDateParts(date)
  const timeParts = splitTimeParts(time)

  Object.assign(editDueParts, {
    year: dateParts.year,
    month: dateParts.month,
    day: dateParts.day,
    hour: timeParts.hour,
    minute: timeParts.minute
  })
}

function resolveEditDueValues() {
  return resolveDuePartValues(editDueParts)
}

async function openTaskDetail(task) {
  cancelCompletionPreview()
  const taskId = task.id
  selectedTask.value = task
  expandedDetailSection.value = null
  isEditCustomDueOpen.value = false
  taskSteps.value = []
  stepDraft.value = ''
  resetAiStepDraft()
  stepPendingIds.clear()
  resetStepEditor()
  isReminderOpen.value = false
  detailError.value = ''
  fillEditForm(task)
  isDetailLoading.value = true
  isStepListLoading.value = true

  const [taskResult, stepsResult] = await Promise.allSettled([
    getTask(taskId),
    listTaskSteps(taskId)
  ])

  if (selectedTask.value?.id !== taskId) {
    return
  }

  if (taskResult.status === 'fulfilled') {
    selectedTask.value = taskResult.value
    fillEditForm(taskResult.value)
  } else {
    detailError.value = taskResult.reason?.message || '读取任务详情失败。'
  }

  if (stepsResult.status === 'fulfilled') {
    taskSteps.value = Array.isArray(stepsResult.value) ? stepsResult.value : []
    syncTaskStepStats(taskId, taskSteps.value)
  } else {
    detailError.value = stepsResult.reason?.message || detailError.value || '读取任务步骤失败。'
  }

  if (selectedTask.value?.id === taskId) {
    isDetailLoading.value = false
    isStepListLoading.value = false
  }
}

async function handleUpdateTask() {
  if (!selectedTask.value) {
    return
  }

  detailError.value = ''

  if (!editForm.title.trim()) {
    detailError.value = '任务标题不能为空。'
    return
  }

  const due = resolveEditDueValues()

  if (due.error) {
    detailError.value = due.error
    expandedDetailSection.value = 'due'
    isEditCustomDueOpen.value = true
    nextTick(() => {
      detailPropertiesRef.value?.querySelector('.due-item')?.scrollIntoView({
        behavior: 'smooth',
        block: 'nearest'
      })
    })
    return
  }

  isDetailSaving.value = true

  try {
    const payload = {
      title: editForm.title.trim(),
      description: editForm.description.trim(),
      priority: editForm.priority,
      ...dueUpdate(selectedTask.value.dueAt, due)
    }

    const updated = await updateTask(selectedTask.value.id, payload)
    selectedTask.value = updated
    fillEditForm(updated)
    await refreshTasks()
  } catch (error) {
    detailError.value = error.message || '更新任务失败。'
  } finally {
    isDetailSaving.value = false
  }
}

async function openDeleteConfirm() {
  const task = selectedTask.value

  if (!task) {
    return
  }

  deleteCandidate.value = {
    id: task.id,
    title: task.title
  }
  deleteDialogError.value = ''
  syncBodyModalState()

  await nextTick()
  deleteCancelButtonRef.value?.focus()
}

function closeConfirmationDialog() {
  if (isConfirmationPending.value) {
    return
  }

  deleteCandidate.value = null
  isLogoutConfirmOpen.value = false
  groupLeaveCandidate.value = null
  memberRoleCandidate.value = null
  groupTaskDeleteCandidate.value = null
  deleteDialogError.value = ''
  syncBodyModalState()
}

async function confirmDeleteTask() {
  const task = deleteCandidate.value

  if (!task || isTaskDeleting.value) {
    return
  }

  deleteDialogError.value = ''
  isTaskDeleting.value = true

  try {
    await deleteTask(task.id)
  } catch (error) {
    deleteDialogError.value = error.message || '删除任务失败，请稍后重试。'
    isTaskDeleting.value = false
    return
  }

  taskStepStatsById.delete(task.id)
  isTaskDeleting.value = false
  deleteCandidate.value = null
  syncBodyModalState()
  closeTaskDetail()
  await refreshTasks()
}

async function handleStatusChange(task, status, confirmed = false) {
  if (!task || task.status === status) {
    return
  }

  if (completionChecking.value || personalStatusSaving.value) return false
  if (status === 'DONE' && !confirmed && !await checkCompletion('PERSONAL', task)) return false

  errorMessage.value = ''
  detailError.value = ''
  personalStatusSaving.value = true

  try {
    const updated = await updateTaskStatus(task.id, { status })

    if (selectedTask.value?.id === updated.id) {
      selectedTask.value = updated
      fillEditForm(updated)
    }

    await refreshTasks()

    return true

  } catch (error) {
    const message = error.message || '更新任务状态失败。'

    if (selectedTask.value?.id === task.id) {
      detailError.value = message
    } else {
      errorMessage.value = message
    }
    return false
  } finally {
    personalStatusSaving.value = false
  }
}

function cancelCompletionPreview() {
  completionCheckId++
  completionChecking.value = false
  completionCandidate.value = null
  completionError.value = ''
  syncBodyModalState()
}

async function checkCompletion(kind, task, groupId = null) {
  const id = ++completionCheckId
  const currentUserId = user.value?.id
  completionChecking.value = true
  completionError.value = ''
  try {
    let preview
    if (kind === 'GROUP' || kind === 'TODAY_GROUP') preview = await getGroupTaskCompletionPreview(groupId, task.id)
    else preview = await getTaskCompletionPreview(task.id)
    if (id !== completionCheckId || user.value?.id !== currentUserId) return false
    if (String(preview?.taskId) !== String(task.id) || !Number.isInteger(preview?.unfinishedStepCount) || preview.unfinishedStepCount < 0) {
      throw new Error('步骤状态读取不完整，请刷新后重试。')
    }
    if (preview.unfinishedStepCount > 0) {
      completionCandidate.value = { kind, task: { ...task }, groupId, count: preview.unfinishedStepCount }
      syncBodyModalState()
      return false
    }
    return true
  } catch (e) {
    if (id === completionCheckId) {
      if (kind === 'GROUP') groupTaskDetailError.value = e.message
      else if (selectedTask.value?.id === task.id) detailError.value = e.message
      else errorMessage.value = e.message
    }
    return false
  } finally {
    if (id === completionCheckId) completionChecking.value = false
  }
}

async function confirmTaskCompletion() {
  const candidate = completionCandidate.value
  if (!candidate || completionSubmitting.value) return
  completionSubmitting.value = true
  completionError.value = ''
  try {
    let success = false
    if (candidate.kind === 'PERSONAL_CREATE') {
      success = await submitTaskCreation(candidate.creation)
      completionError.value = composerError.value
    } else if (candidate.kind === 'TODAY_GROUP') {
      success = await completeTodayItem(candidate.task, true)
      completionError.value = errorMessage.value
    } else if (candidate.kind === 'GROUP') {
      if (selectedGroup.value?.id !== candidate.groupId || selectedGroupTask.value?.id !== candidate.task.id) {
        completionCandidate.value = null
        return
      }
      success = await handleUpdateGroupTaskStatus('DONE', true)
      completionError.value = groupTaskDetailError.value
    } else {
      success = await handleStatusChange(candidate.task, 'DONE', true)
      completionError.value = detailError.value || errorMessage.value
    }
    if (success) completionCandidate.value = null
  } finally {
    completionSubmitting.value = false
    syncBodyModalState()
  }
}

function toggleTaskDone(task) {
  const nextStatus = task.status === 'DONE' ? 'TODO' : 'DONE'

  return handleStatusChange(task, nextStatus)
}

function fillEditForm(task) {
  editForm.title = task?.title || ''
  editForm.description = task?.description || ''
  editForm.priority = task?.priority || 'MEDIUM'

  const due = splitDueAt(task?.dueAt)
  editForm.dueDate = due.date
  editForm.dueTime = due.time
  setEditDueParts(due.date, due.time)
}

function splitDueAt(value) {
  if (!value) {
    return { date: '', time: '' }
  }

  const [date, time = ''] = String(value).split('T')

  return {
    date,
    time: time.slice(0, 5)
  }
}

function closeTaskDetail() {
  cancelCompletionPreview()
  selectedTask.value = null
  expandedDetailSection.value = null
  isEditCustomDueOpen.value = false
  taskSteps.value = []
  stepDraft.value = ''
  resetAiStepDraft()
  stepPendingIds.clear()
  resetStepEditor()
  isDetailLoading.value = false
  isStepListLoading.value = false
  detailError.value = ''
}

function toggleDetailSection(section) {
  expandedDetailSection.value = expandedDetailSection.value === section ? null : section
  stepDeleteCandidateId.value = null
}

async function selectDetailStatus(status) {
  await handleStatusChange(selectedTask.value, status)
  expandedDetailSection.value = null
}

function selectDetailPriority(priority) {
  editForm.priority = priority
  expandedDetailSection.value = null
}

function resetStepEditor() {
  editingStepId.value = null
  editingStepTitle.value = ''
  stepDeleteCandidateId.value = null
}

function replaceTaskStep(updatedStep) {
  taskSteps.value = taskSteps.value.map((step) => (step.id === updatedStep.id ? updatedStep : step))
  syncTaskStepStats(selectedTask.value?.id, taskSteps.value)
}

async function handleCreateStep() {
  const taskId = selectedTask.value?.id
  const title = stepDraft.value.trim()

  detailError.value = ''

  if (!taskId || isStepSubmitting.value) {
    return
  }

  if (!title || title.length > 100) {
    detailError.value = '步骤标题不能为空，且不能超过 100 个字符。'
    return
  }

  isStepSubmitting.value = true

  try {
    const created = await createTaskStep(taskId, { title })

    if (selectedTask.value?.id === taskId) {
      taskSteps.value = [...taskSteps.value, created]
      syncTaskStepStats(taskId, taskSteps.value)
      stepDraft.value = ''
    }
  } catch (error) {
    detailError.value = error.message || '创建任务步骤失败。'
  } finally {
    isStepSubmitting.value = false
  }
}

async function toggleTaskStep(step) {
  const taskId = selectedTask.value?.id

  if (!taskId || stepPendingIds.has(step.id)) {
    return
  }

  const previous = { ...step }
  const optimistic = { ...step, completed: !step.completed }
  detailError.value = ''
  stepPendingIds.add(step.id)
  replaceTaskStep(optimistic)

  try {
    const updated = await updateTaskStep(taskId, step.id, { completed: optimistic.completed })

    if (selectedTask.value?.id === taskId) {
      replaceTaskStep(updated)
    }
  } catch (error) {
    if (selectedTask.value?.id === taskId) {
      replaceTaskStep(previous)
      detailError.value = error.message || '更新任务步骤失败。'
    }
  } finally {
    stepPendingIds.delete(step.id)
  }
}

function startStepEditing(step) {
  editingStepId.value = step.id
  editingStepTitle.value = step.title
  stepDeleteCandidateId.value = null
}

async function saveStepTitle(step) {
  const taskId = selectedTask.value?.id
  const title = editingStepTitle.value.trim()

  detailError.value = ''

  if (!taskId || stepPendingIds.has(step.id)) {
    return
  }

  if (!title) {
    detailError.value = '步骤标题不能为空。'
    return
  }

  if (title === step.title) {
    resetStepEditor()
    return
  }

  stepPendingIds.add(step.id)

  try {
    const updated = await updateTaskStep(taskId, step.id, { title })

    if (selectedTask.value?.id === taskId) {
      replaceTaskStep(updated)
      resetStepEditor()
    }
  } catch (error) {
    detailError.value = error.message || '修改步骤标题失败。'
  } finally {
    stepPendingIds.delete(step.id)
  }
}

async function handleDeleteStep(step) {
  const taskId = selectedTask.value?.id

  if (!taskId || stepPendingIds.has(step.id)) {
    return
  }

  detailError.value = ''
  stepPendingIds.add(step.id)

  try {
    await deleteTaskStep(taskId, step.id)

    if (selectedTask.value?.id === taskId) {
      taskSteps.value = taskSteps.value.filter((item) => item.id !== step.id)
      syncTaskStepStats(taskId, taskSteps.value)
      resetStepEditor()
    }
  } catch (error) {
    detailError.value = error.message || '删除任务步骤失败。'
  } finally {
    stepPendingIds.delete(step.id)
  }
}

function resetAiStepDraft() {
  isAiStepDraftOpen.value = false
  isAiStepDraftLoading.value = false
  isAiStepDraftSaving.value = false
  aiStepInstruction.value = ''
  aiStepDrafts.value = []
  aiStepDraftError.value = ''
  aiStepDraftMessage.value = ''
}

function toggleAiStepDraftPanel() {
  isAiStepDraftOpen.value = !isAiStepDraftOpen.value
  aiStepDraftError.value = ''
  aiStepDraftMessage.value = ''
}

function applyAiStepInstructionPreset(instruction) {
  aiStepInstruction.value = instruction
  aiStepDraftError.value = ''
}

async function handleGenerateAiStepDrafts() {
  const taskId = selectedTask.value?.id
  const instruction = aiStepInstruction.value.trim()

  aiStepDraftError.value = ''
  aiStepDraftMessage.value = ''

  if (!taskId || isAiStepDraftLoading.value) {
    return
  }

  if (instruction.length > 500) {
    aiStepDraftError.value = '任务拆解要求不能超过 500 个字符。'
    return
  }

  isAiStepDraftLoading.value = true

  try {
    const result = await generateTaskStepDrafts(taskId, {
      instruction: instruction || null
    })
    const steps = Array.isArray(result?.steps) ? result.steps : []

    if (!steps.length) {
      throw new Error('AI 服务没有返回可用的步骤草稿。')
    }

    aiStepDrafts.value = steps.map((title, index) => ({
      id: `${Date.now()}-${index}`,
      title: String(title).trim(),
      selected: true
    }))
  } catch (error) {
    aiStepDrafts.value = []
    aiStepDraftError.value = error.message || '生成步骤草稿失败。'
  } finally {
    isAiStepDraftLoading.value = false
  }
}

function toggleAiStepDraft(draft) {
  draft.selected = !draft.selected
  aiStepDraftError.value = ''
  aiStepDraftMessage.value = ''
}

function toggleAllAiStepDrafts() {
  const nextSelected = !areAllAiStepDraftsSelected.value

  aiStepDrafts.value.forEach((draft) => {
    draft.selected = nextSelected
  })
}

function removeAiStepDraft(draftId) {
  aiStepDrafts.value = aiStepDrafts.value.filter((draft) => draft.id !== draftId)
  aiStepDraftError.value = ''
  aiStepDraftMessage.value = ''
}

async function handleSaveAiStepDrafts() {
  const taskId = selectedTask.value?.id

  aiStepDraftError.value = ''
  aiStepDraftMessage.value = ''

  if (!taskId || isAiStepDraftSaving.value) {
    return
  }

  if (!selectedAiStepDrafts.value.length) {
    aiStepDraftError.value = '请至少选择一个需要保存的步骤。'
    return
  }

  const candidates = []

  for (const draft of selectedAiStepDrafts.value) {
    const title = draft.title.trim()

    if (!title || title.length > 100) {
      aiStepDraftError.value = '步骤标题不能为空，且不能超过 100 个字符。'
      return
    }

    candidates.push({ ...draft, title })
  }

  isAiStepDraftSaving.value = true

  try {
    const batchResult = await createTaskStepBatches(taskId, candidates.map((draft) => draft.title))
    const createdSteps = batchResult.createdSteps
    const savedDraftIds = new Set(
      candidates.slice(0, createdSteps.length).map((draft) => draft.id)
    )

    if (createdSteps.length && selectedTask.value?.id === taskId) {
      taskSteps.value = [...taskSteps.value, ...createdSteps]
      syncTaskStepStats(taskId, taskSteps.value)
    } else if (createdSteps.length) {
      void refreshTaskStepStats([{ id: taskId }])
    }

    aiStepDrafts.value = aiStepDrafts.value
      .filter((draft) => !savedDraftIds.has(draft.id))

    if (createdSteps.length) {
      aiStepDraftMessage.value = `已加入 ${createdSteps.length} 个执行步骤。`
    }

    if (batchResult.error) {
      aiStepDraftError.value = `还有 ${batchResult.unsavedStepCount} 个步骤未保存：${batchResult.error.message || '请重试。'}`
    }
  } catch (error) {
    aiStepDraftError.value = error.message || '批量保存步骤失败，请重试。'
  } finally {
    isAiStepDraftSaving.value = false
  }
}

async function openAiAdvisor() {
  if (isAiAdvisorOpen.value) { closeAiAdvisor(); return }
  closeComposer()
  isAiAdvisorOpen.value = true
  isFilterOpen.value = false
  isReminderOpen.value = false
  isSidebarOpen.value = false
  syncBodyModalState()

  await nextTick()
  aiMessageInputRef.value?.focus({ initial: true })
}

function openAiHistory() {
  aiView.value = 'history'
  if (!isAiAdvisorOpen.value) void openAiAdvisor()
}

function selectAiHistory(entry) {
  aiAdvice.value = entry.advice
  aiActiveEntryId.value = entry.id
  aiView.value = 'plan'
  aiCopied.value = false
  aiError.value = ''
}

function closeAiAdvisor() {
  isAiAdvisorOpen.value = false
  aiCopied.value = false
  syncBodyModalState()
}

function applyAiPrompt(prompt) {
  aiMessage.value = prompt
  aiError.value = ''
  nextTick(() => aiMessageInputRef.value?.focus())
}

async function handleAiAdviceSubmit() {
  if (isAiSubmitting.value) return
  const message = aiMessage.value.trim()
  const requestingUserId = user.value?.id

  aiError.value = ''
  aiCopied.value = false

  if (!message) {
    aiError.value = '请先写下你现在的时间、精力或安排目标。'
    return
  }

  if (message.length > 1000) {
    aiError.value = '咨询内容不能超过 1000 个字符。'
    return
  }

  isAiSubmitting.value = true
  aiMessage.value = ''

  try {
    const result = await getTaskAdvice({ message })
    if (user.value?.id !== requestingUserId) return
    const advice = result?.advice?.trim()

    if (!advice) {
      throw new Error('AI 暂时没有返回可用的规划建议。')
    }

    aiAdvice.value = advice
    aiActiveEntryId.value = recordAiHistory(message, advice).id
  } catch (error) {
    if (user.value?.id === requestingUserId) {
      if (!aiMessage.value.trim()) aiMessage.value = message
      aiError.value = error.message || '获取 AI 规划建议失败。'
    }
  } finally {
    isAiSubmitting.value = false
  }
}

async function copyAiAdvice() {
  if (!aiAdvice.value) {
    return
  }

  try {
    await navigator.clipboard.writeText(aiAdvice.value)
  } catch {
    const textarea = document.createElement('textarea')
    textarea.value = aiAdvice.value
    textarea.style.position = 'fixed'
    textarea.style.opacity = '0'
    document.body.appendChild(textarea)
    textarea.select()
    document.execCommand('copy')
    textarea.remove()
  }

  aiCopied.value = true
  window.clearTimeout(aiCopyTimer)
  aiCopyTimer = window.setTimeout(() => {
    aiCopied.value = false
  }, 1800)
}

async function openInvitationCenter() {
  acceptedInvitationGroup.value = null
  rejectConfirmationId.value = null
  invitationActionMessage.value = ''
  isInvitationCenterOpen.value = true
  isSidebarOpen.value = false
  isFilterOpen.value = false
  isReminderOpen.value = false
  syncBodyModalState()

  await nextTick()
  invitationCenterCloseRef.value?.focus()
  await refreshPendingInvitations(true)
}

function closeInvitationCenter() {
  if (isInvitationOperationPending.value) {
    return
  }

  isInvitationCenterOpen.value = false
  acceptedInvitationGroup.value = null
  rejectConfirmationId.value = null
  invitationActionMessage.value = ''
  syncBodyModalState()
}

async function handleAcceptInvitation(invitation) {
  if (!invitation?.id || isInvitationOperationPending.value) {
    return
  }

  invitationListError.value = ''
  invitationActionMessage.value = ''
  rejectConfirmationId.value = null
  acceptingInvitationId.value = invitation.id

  try {
    const acceptedGroup = normalizeGroup(await acceptGroupInvitation(invitation.id))

    pendingInvitations.value = pendingInvitations.value.filter(
      (item) => String(item.id) !== String(invitation.id)
    )
    groups.value = [
      acceptedGroup,
      ...groups.value.filter((group) => String(group.id) !== String(acceptedGroup.id))
    ]
    acceptedInvitationGroup.value = acceptedGroup
  } catch (error) {
    invitationListError.value = error.message || '接受邀请失败，请稍后重试。'
  } finally {
    acceptingInvitationId.value = null
  }
}

function requestInvitationRejection(invitationId) {
  if (!invitationId || isInvitationOperationPending.value) {
    return
  }

  rejectConfirmationId.value = invitationId
  invitationListError.value = ''
  invitationActionMessage.value = ''
}

function cancelInvitationRejection() {
  if (rejectingInvitationId.value) {
    return
  }

  rejectConfirmationId.value = null
}

async function handleRejectInvitation(invitation) {
  if (!invitation?.id || isInvitationOperationPending.value) {
    return
  }

  invitationListError.value = ''
  invitationActionMessage.value = ''
  rejectingInvitationId.value = invitation.id

  try {
    await rejectGroupInvitation(invitation.id)
    pendingInvitations.value = pendingInvitations.value.filter(
      (item) => String(item.id) !== String(invitation.id)
    )
    rejectConfirmationId.value = null
    invitationActionMessage.value = `已拒绝“${invitation.groupName || '该工作组'}”的邀请。`
  } catch (error) {
    invitationListError.value = error.message || '拒绝邀请失败，请稍后重试。'
  } finally {
    rejectingInvitationId.value = null
  }
}

async function openAcceptedInvitationGroup() {
  const group = acceptedInvitationGroup.value

  if (!group) {
    return
  }

  closeInvitationCenter()
  await selectGroup(group)
}

function resetGroupInvitation() {
  isGroupInviteOpen.value = false
  invitationAccount.value = ''
  invitationError.value = ''
  invitationMessage.value = ''
  sentGroupInvitation.value = null
}

function toggleGroupInvite() {
  if (!canInviteGroupMember.value || isGroupInviteSubmitting.value) {
    return
  }

  if (isGroupInviteOpen.value) {
    closeGroupInvite()
    return
  }

  invitationAccount.value = ''
  invitationError.value = ''
  invitationMessage.value = ''
  isGroupInviteOpen.value = true
}

function closeGroupInvite() {
  if (isGroupInviteSubmitting.value) {
    return
  }

  resetGroupInvitation()
}

async function handleCreateInvitation() {
  invitationError.value = ''
  invitationMessage.value = ''

  if (!selectedGroup.value || !canInviteGroupMember.value || !isInvitationValid.value) {
    invitationError.value = '请输入不超过 100 个字符的用户名或邮箱。'
    return
  }

  isGroupInviteSubmitting.value = true

  try {
    const invitation = await createGroupInvitation(selectedGroup.value.id, {
      account: invitationAccount.value.trim()
    })
    sentGroupInvitation.value = invitation

    invitationAccount.value = ''
    invitationMessage.value = `已向 ${invitation.inviteeName || '该用户'} 发送邀请，等待对方处理。`
  } catch (error) {
    invitationError.value = error.message || '邀请发送失败，请稍后重试。'
  } finally {
    isGroupInviteSubmitting.value = false
  }
}

async function openGroupLeaveConfirm() {
  if (!selectedGroup.value || selectedGroup.value.currentUserRole === 'OWNER') {
    return
  }

  closeGroupInvite()
  groupLeaveCandidate.value = {
    id: selectedGroup.value.id,
    name: selectedGroup.value.name
  }
  groupLeavePreview.value = null
  deleteDialogError.value = ''
  syncBodyModalState()

  await nextTick()
  try {
    groupLeavePreview.value = await getDeparturePreview(selectedGroup.value.id, user.value.id)
  } catch (error) { deleteDialogError.value = error.message }
}

async function confirmLeaveGroup() {
  const group = groupLeaveCandidate.value

  if (!group || isGroupLeaving.value) {
    return
  }

  deleteDialogError.value = ''
  isGroupLeaving.value = true

  try {
    await leaveGroup(group.id)
  } catch (error) {
    deleteDialogError.value = error.message || '退出工作组失败，请稍后重试。'
    isGroupLeaving.value = false
    return
  }

  groups.value = groups.value.filter((item) => String(item.id) !== String(group.id))
  selectedGroup.value = null
  groupMembers.value = []
  createdGroupTask.value = null
  groupLeaveCandidate.value = null
  isGroupLeaving.value = false
  syncBodyModalState()
  await selectView('all')
}

async function openGroupTaskDetail(task) {
  cancelCompletionPreview()
  collaborationFocusStepId.value = null
  if (!selectedGroup.value || !task) {
    return
  }

  if (isGroupTaskComposerOpen.value) {
    closeGroupTaskComposer()
  }

  if (isGroupComposerOpen.value) {
    closeGroupComposer()
  }

  if (isComposerOpen.value) {
    closeComposer()
  }

  if (selectedTask.value) {
    closeTaskDetail()
  }

  const groupId = selectedGroup.value.id
  const taskId = task.id
  const requestId = ++groupTaskDetailRequestId
  // Dependency links only carry an id; hydrate the editor after the full task arrives.
  if (typeof task.title === 'string' && typeof task.status === 'string') {
    selectedGroupTask.value = task
  }
  groupTaskDetailError.value = ''
  isGroupTaskDetailLoading.value = true

  try {
    const detail = await getGroupTask(groupId, taskId)

    if (
      requestId === groupTaskDetailRequestId &&
      String(selectedGroup.value?.id) === String(groupId)
    ) {
      selectedGroupTask.value = detail
    }
  } catch (error) {
    if (requestId === groupTaskDetailRequestId) {
      groupTaskDetailError.value = error.message || '团队任务详情加载失败，请稍后重试。'
    }
  } finally {
    if (requestId === groupTaskDetailRequestId) {
      isGroupTaskDetailLoading.value = false
    }
  }
}

function closeGroupTaskDetail() {
  cancelCompletionPreview()
  groupTaskDetailRequestId += 1
  selectedGroupTask.value = null
  groupTaskDetailError.value = ''
  isGroupTaskDetailLoading.value = false
}

function retryGroupTaskDetail() {
  if (selectedGroupTask.value) {
    return openGroupTaskDetail(selectedGroupTask.value)
  }
}

function replaceGroupTask(updatedTask) {
  if (!updatedTask) {
    return
  }

  groupTasks.value = groupTasks.value.map((task) => (
    String(task.id) === String(updatedTask.id) ? updatedTask : task
  ))

  if (String(selectedGroupTask.value?.id) === String(updatedTask.id)) {
    selectedGroupTask.value = updatedTask
  }

  if (String(createdGroupTask.value?.id) === String(updatedTask.id)) {
    createdGroupTask.value = updatedTask
  }
}

function applyDependencySummary(summary) {
  if (String(summary.groupId) !== String(selectedGroup.value?.id)) return
  const blockerCount = summary.prerequisites.filter(item => item.blocking).length
  groupTasks.value = groupTasks.value.map(task => {
    if (String(task.id) === String(summary.taskId)) return { ...task, blocked: summary.blocked, blockerCount }
    return task
  })
  if (String(selectedGroupTask.value?.id) === String(summary.taskId)) {
    selectedGroupTask.value = { ...selectedGroupTask.value, blocked: summary.blocked, blockerCount }
  }
}

async function handleUpdateGroupTask(payload) {
  const groupId = selectedGroup.value?.id
  const taskId = selectedGroupTask.value?.id

  if (!groupId || !taskId || !canManageSelectedGroupTask.value || isGroupTaskSaving.value) {
    return
  }

  groupTaskDetailError.value = ''
  isGroupTaskSaving.value = true

  try {
    const updated = await updateGroupTask(groupId, taskId, payload)

    if (String(selectedGroup.value?.id) === String(groupId)) {
      replaceGroupTask(updated)
      await refreshGroupTasks()
    }
  } catch (error) {
    groupTaskDetailError.value = error.message || '团队任务更新失败，请稍后重试。'
  } finally {
    isGroupTaskSaving.value = false
  }
}

async function handleUpdateGroupTaskStatus(status, confirmed = false) {
  const groupId = selectedGroup.value?.id
  const taskId = selectedGroupTask.value?.id

  if (
    !groupId ||
    !taskId ||
    !canUpdateSelectedGroupTaskStatus.value ||
    isGroupTaskStatusSaving.value ||
    selectedGroupTask.value?.status === status
  ) {
    return
  }

  if (completionChecking.value) return false
  if (status === 'DONE' && !confirmed && !await checkCompletion('GROUP', selectedGroupTask.value, groupId)) return false

  groupTaskDetailError.value = ''
  isGroupTaskStatusSaving.value = true

  try {
    const updated = await updateGroupTaskStatus(groupId, taskId, status)

    if (String(selectedGroup.value?.id) === String(groupId)) {
      replaceGroupTask(updated)
      await refreshGroupTasks()
    }
    return true
  } catch (error) {
    groupTaskDetailError.value = error.message || '团队任务状态更新失败，请稍后重试。'
    return false
  } finally {
    isGroupTaskStatusSaving.value = false
  }
}

async function handleUpdateGroupTaskAssignee(assigneeId) {
  const groupId = selectedGroup.value?.id
  const taskId = selectedGroupTask.value?.id

  if (!groupId || !taskId || !canManageSelectedGroupTask.value || isGroupTaskAssigneeSaving.value) {
    return
  }

  groupTaskDetailError.value = ''
  isGroupTaskAssigneeSaving.value = true

  try {
    const updated = await updateGroupTaskAssignee(groupId, taskId, assigneeId)
    void collaborationRef.value?.refresh()

    if (String(selectedGroup.value?.id) === String(groupId)) {
      replaceGroupTask(updated)
      await refreshGroupTasks()
    }
  } catch (error) {
    groupTaskDetailError.value = error.message || '任务负责人更新失败，请稍后重试。'
  } finally {
    isGroupTaskAssigneeSaving.value = false
  }
}

async function openGroupTaskDeleteConfirm() {
  const task = selectedGroupTask.value
  const group = selectedGroup.value

  if (!task || !group || !canManageSelectedGroupTask.value) {
    return
  }

  groupTaskDeleteCandidate.value = {
    id: task.id,
    title: task.title,
    groupId: group.id
  }
  deleteDialogError.value = ''
  syncBodyModalState()

  await nextTick()
  deleteCancelButtonRef.value?.focus()
}

async function confirmDeleteGroupTask() {
  const task = groupTaskDeleteCandidate.value

  if (!task || isGroupTaskDeleting.value) {
    return
  }

  deleteDialogError.value = ''
  isGroupTaskDeleting.value = true

  try {
    await deleteGroupTask(task.groupId, task.id)
  } catch (error) {
    deleteDialogError.value = error.message || '删除团队任务失败，请稍后重试。'
    isGroupTaskDeleting.value = false
    return
  }

  const isCurrentGroup = String(selectedGroup.value?.id) === String(task.groupId)
  const targetPage = groupTasks.value.length <= 1 && groupTaskPage.page > 1
    ? groupTaskPage.page - 1
    : groupTaskPage.page

  if (String(createdGroupTask.value?.id) === String(task.id)) {
    createdGroupTask.value = null
  }

  isGroupTaskDeleting.value = false
  groupTaskDeleteCandidate.value = null
  syncBodyModalState()

  if (isCurrentGroup) {
    closeGroupTaskDetail()
    await refreshGroupTasks(targetPage)
  }
}

async function selectGroup(group) {
  cancelCompletionPreview()
  closeAiAdvisor()
  if (isGroupTaskSubmitting.value) {
    return
  }

  const normalizedGroup = normalizeGroup(group)
  const requestId = ++groupDetailRequestId

  resetGroupInvitation()

  if (selectedTask.value) {
    closeTaskDetail()
  }

  if (isComposerOpen.value) {
    closeComposer()
  }

  if (isGroupComposerOpen.value) {
    closeGroupComposer()
  }

  if (isGroupTaskComposerOpen.value) {
    closeGroupTaskComposer()
  }

  resetGroupTaskCollection()
  selectedGroup.value = normalizedGroup
  groupMembers.value = []
  createdGroupTask.value = null
  groupDetailError.value = ''
  memberRoleError.value = ''
  memberRoleMessage.value = ''
  isGroupDetailLoading.value = true
  isSidebarOpen.value = false
  isFilterOpen.value = false
  isReminderOpen.value = false

  void refreshGroupTasks(1)

  const [detailResult, membersResult] = await Promise.allSettled([
    getGroup(normalizedGroup.id),
    listGroupMembers(normalizedGroup.id)
  ])

  if (requestId !== groupDetailRequestId) {
    return
  }

  if (detailResult.status === 'fulfilled') {
    const detail = normalizeGroup(detailResult.value)
    selectedGroup.value = detail
    groups.value = [
      detail,
      ...groups.value.filter((item) => String(item.id) !== String(detail.id))
    ]
  } else {
    groupDetailError.value = detailResult.reason?.message || '工作组详情加载失败。'
  }

  if (membersResult.status === 'fulfilled') {
    groupMembers.value = Array.isArray(membersResult.value) ? membersResult.value : []
  } else {
    const message = membersResult.reason?.message || '成员列表加载失败。'
    groupDetailError.value = groupDetailError.value
      ? `${groupDetailError.value}；${message}`
      : message
  }

  isGroupDetailLoading.value = false
}

async function openCollaborationTask({ group, task, stepId }) {
  await selectGroup(group)
  if (String(selectedGroup.value?.id) !== String(group.id)) return
  await openGroupTaskDetail(task)
  if (String(selectedGroup.value?.id) === String(group.id) && String(selectedGroupTask.value?.id) === String(task.id)) collaborationFocusStepId.value = stepId
}

function applyGroupProfile(updated) {
  if (String(selectedGroup.value?.id) === String(updated.id)) selectedGroup.value = normalizeGroup(updated)
  groups.value = groups.value.map(group => {
    if (String(group.id) === String(updated.id)) return normalizeGroup(updated)
    return group
  })
}

async function openMemberRoleConfirm(member, role) {
  if (
    !selectedGroup.value ||
    selectedGroup.value.currentUserRole !== 'OWNER' ||
    member.role === 'OWNER' ||
    member.role === role ||
    memberRolePendingUserId.value
  ) {
    return
  }

  memberRoleError.value = ''
  memberRoleMessage.value = ''
  deleteDialogError.value = ''
  memberRoleCandidate.value = {
    groupId: selectedGroup.value.id,
    groupName: selectedGroup.value.name,
    userId: member.userId,
    username: member.username,
    role
  }
  syncBodyModalState()

  await nextTick()
  deleteCancelButtonRef.value?.focus()
}

async function confirmUpdateGroupMemberRole() {
  const candidate = memberRoleCandidate.value

  if (!candidate || memberRolePendingUserId.value) {
    return
  }

  const groupId = candidate.groupId
  memberRoleError.value = ''
  memberRoleMessage.value = ''
  deleteDialogError.value = ''
  memberRolePendingUserId.value = candidate.userId

  try {
    const updatedMember = await updateGroupMemberRole(groupId, candidate.userId, candidate.role)

    if (String(selectedGroup.value?.id) !== String(groupId)) {
      memberRoleCandidate.value = null
      syncBodyModalState()
      return
    }

    groupMembers.value = groupMembers.value.map((item) => (
      String(item.userId) === String(updatedMember.userId) ? updatedMember : item
    ))
    memberRoleMessage.value = `已将 ${updatedMember.username} 设为${groupRoleLabel(updatedMember.role)}。`
    memberRoleCandidate.value = null
    syncBodyModalState()
  } catch (error) {
    deleteDialogError.value = error.message || '成员角色修改失败，请稍后重试。'

    if (String(selectedGroup.value?.id) === String(groupId)) {
      memberRoleError.value = deleteDialogError.value
    }
  } finally {
    memberRolePendingUserId.value = null
  }
}

function resetGroupForm() {
  groupForm.name = ''
  groupForm.description = ''
  groupFormError.value = ''
}

function openGroupComposer() {
  closeAiAdvisor()
  if (selectedGroupTask.value) {
    closeGroupTaskDetail()
  }

  if (selectedTask.value) {
    closeTaskDetail()
  }

  if (isComposerOpen.value) {
    closeComposer()
  }

  if (isGroupTaskComposerOpen.value) {
    closeGroupTaskComposer()
  }

  resetGroupForm()
  isGroupComposerOpen.value = true
  isSidebarOpen.value = false
}

function closeGroupComposer() {
  if (isGroupSubmitting.value) {
    return
  }

  isGroupComposerOpen.value = false
  resetGroupForm()
}

async function handleCreateGroup() {
  groupFormError.value = ''

  if (!isGroupFormValid.value) {
    groupFormError.value = '请填写 1 到 100 个字符的工作组名称，并将描述控制在 500 个字符内。'
    return
  }

  isGroupSubmitting.value = true

  try {
    const created = normalizeGroup(await createGroup({
      name: groupForm.name.trim(),
      description: groupForm.description.trim() || null
    }))

    groups.value = [
      created,
      ...groups.value.filter((group) => String(group.id) !== String(created.id))
    ]
    isGroupComposerOpen.value = false
    resetGroupForm()
    await selectGroup(created)
  } catch (error) {
    groupFormError.value = error.message || '工作组创建失败，请稍后重试。'
  } finally {
    isGroupSubmitting.value = false
  }
}

function resetGroupTaskForm() {
  groupTaskForm.title = ''
  groupTaskForm.description = ''
  groupTaskForm.assigneeId = ''
  groupTaskForm.priority = 'MEDIUM'
  setGroupTaskDueParts('', '')
  isGroupTaskCustomDueOpen.value = false
  groupTaskFormError.value = ''
}

function openGroupTaskComposer() {
  if (!selectedGroup.value || !canCreateGroupTask.value || isGroupTaskSubmitting.value) {
    return
  }

  if (selectedTask.value) {
    closeTaskDetail()
  }

  if (selectedGroupTask.value) {
    closeGroupTaskDetail()
  }

  if (isComposerOpen.value) {
    closeComposer()
  }

  if (isGroupComposerOpen.value) {
    closeGroupComposer()
  }

  resetGroupTaskForm()
  isGroupTaskComposerOpen.value = true
  isSidebarOpen.value = false
}

function closeGroupTaskComposer() {
  if (isGroupTaskSubmitting.value) {
    return
  }

  isGroupTaskComposerOpen.value = false
  resetGroupTaskForm()
}

async function handleCreateGroupTask() {
  groupTaskFormError.value = ''

  if (!selectedGroup.value || !canCreateGroupTask.value) {
    groupTaskFormError.value = '只有负责人和管理员可以创建团队任务。'
    return
  }

  if (!isGroupTaskValid.value) {
    groupTaskFormError.value = '请填写 1 到 100 个字符的标题，并将描述控制在 1000 个字符内。'
    return
  }

  const due = resolveGroupTaskDueValues()

  if (due.error) {
    groupTaskFormError.value = due.error
    return
  }

  const assignee = groupTaskForm.assigneeId
    ? groupMembers.value.find((member) => String(member.userId) === String(groupTaskForm.assigneeId))
    : null

  if (groupTaskForm.assigneeId && !assignee) {
    groupTaskFormError.value = '请选择当前工作组中的成员作为负责人。'
    return
  }

  const groupId = selectedGroup.value.id
  const payload = {
    title: groupTaskForm.title.trim(),
    description: groupTaskForm.description.trim() || null,
    assigneeId: assignee?.userId ?? null,
    priority: groupTaskForm.priority
  }

  if (due.date) {
    payload.dueAt = `${due.date}T${due.time}`
  }

  isGroupTaskSubmitting.value = true

  try {
    const created = await createGroupTask(groupId, payload)
    void collaborationRef.value?.refresh()

    if (String(selectedGroup.value?.id) === String(groupId)) {
      createdGroupTask.value = created
      window.clearTimeout(groupTaskReceiptTimer)
      groupTaskReceiptTimer = window.setTimeout(() => {
        if (String(createdGroupTask.value?.id) === String(created.id)) {
          createdGroupTask.value = null
        }
      }, 5000)
    }

    isGroupTaskComposerOpen.value = false
    resetGroupTaskForm()
    await refreshGroupTasks(1)
  } catch (error) {
    groupTaskFormError.value = error.message || '团队任务创建失败，请稍后重试。'
  } finally {
    isGroupTaskSubmitting.value = false
  }
}

async function openComposer() {
  closeAiAdvisor()
  groupDetailRequestId += 1
  isGroupDetailLoading.value = false
  selectedGroup.value = null
  groupMembers.value = []
  closeGroupComposer()
  closeGroupTaskComposer()
  prepareTaskDraft()

  isComposerOpen.value = true
  isFilterOpen.value = false
  isReminderOpen.value = false
  isSidebarOpen.value = false
  await nextTick()
  taskComposerRef.value?.focus()
}

function prepareTaskDraft() {
  // A Today plan is independent of the task deadline.
}

function closeComposer() {
  isComposerOpen.value = false
}

function openCollaborationCenter() {
  isCollaborationOpen.value = true
  isSidebarOpen.value = false
  isFilterOpen.value = false
  isReminderOpen.value = false
  syncBodyModalState()
}

function closeCollaborationCenter() {
  isCollaborationOpen.value = false
  syncBodyModalState()
}

async function refreshCurrentGroup() {
  const groupId = selectedGroup.value?.id
  const requestId = ++groupDetailRequestId
  await refreshGroups()
  void collaborationRef.value?.refresh()
  if (!groupId || requestId !== groupDetailRequestId || String(selectedGroup.value?.id) !== String(groupId)) return
  const [detailResult, membersResult] = await Promise.allSettled([getGroup(groupId), listGroupMembers(groupId), refreshGroupTasks()])
  if (requestId !== groupDetailRequestId || String(selectedGroup.value?.id) !== String(groupId)) return
  const errors = []
  if (detailResult.status === 'fulfilled') applyGroupProfile(detailResult.value)
  else errors.push(detailResult.reason?.message || '工作组详情加载失败。')
  if (membersResult.status === 'fulfilled') groupMembers.value = membersResult.value
  else errors.push(membersResult.reason?.message || '成员列表加载失败。')
  groupDetailError.value = errors.join('；')
  isGroupDetailLoading.value = false
}

async function handleGroupArchived() {
  await refreshGroups()
  await selectView('all')
  void collaborationRef.value?.refresh()
}

async function handleCancelSentInvitation() {
  if (!sentGroupInvitation.value || isGroupInviteSubmitting.value) return
  isGroupInviteSubmitting.value = true
  invitationError.value = ''
  try {
    await cancelGroupInvitation(selectedGroup.value.id, sentGroupInvitation.value.id)
    sentGroupInvitation.value = null
    invitationMessage.value = '邀请已撤销。'
  } catch (error) { invitationError.value = error.message }
  finally { isGroupInviteSubmitting.value = false }
}

function resetTaskForm() {
  recurrenceEnabled.value = false
  createRecurrenceSettings.value = recurrenceDefaults()
  addCreatedToToday.value = true
  taskForm.title = ''
  taskForm.description = ''
  taskForm.status = 'TODO'
  taskForm.priority = 'MEDIUM'
  taskForm.dueDate = ''
  taskForm.dueTime = ''
  setCreateDueParts('', '')
  createStepDraft.value = ''
  createStepDrafts.value = []
  isCreateCustomDueOpen.value = false
  composerError.value = ''
}

function addCreateStep() {
  const title = createStepDraft.value.trim()
  composerError.value = ''

  if (!title) {
    return
  }

  if (title.length > 100) {
    composerError.value = '执行步骤不能超过 100 个字符。'
    return
  }

  createStepDraftId += 1
  createStepDrafts.value.push({ id: createStepDraftId, title })
  createStepDraft.value = ''
}

function removeCreateStep(stepId) {
  createStepDrafts.value = createStepDrafts.value.filter((step) => step.id !== stepId)
  composerError.value = ''
}

function updateCreateStep(stepId, title) {
  if (isTaskSubmitting.value) return
  const step = createStepDrafts.value.find(item => item.id === stepId)
  if (step) step.title = title
  composerError.value = ''
}

</script>

<template>
  <main v-if="isBooting" class="loading-screen">
    <div class="loader"></div>
  </main>

  <AuthView
    v-else-if="!user"
    v-model:account="authForm.account"
    v-model:username="authForm.username"
    v-model:email="authForm.email"
    v-model:password="authForm.password"
    :is-login="isLogin"
    :is-submitting="isAuthSubmitting"
    :is-valid="isAuthValid"
    :error-message="errorMessage"
    :success-message="successMessage"
    @mode-change="switchAuthMode"
    @submit="handleAuthSubmit"
  />

  <main
    v-else
    class="todo-app"
    :class="{
      'has-detail': selectedTask || selectedGroupTask || isGroupComposerOpen || isGroupTaskComposerOpen,
      'is-detail-resizing': isDetailResizing
    }"
    :style="{ '--detail-panel-width': `${detailPanelWidth}px` }"
  >
    <AppSidebar
      :open="isSidebarOpen"
      :user="user"
      :views="views"
      :active-view="activeView"
      :selected-group="selectedGroup"
      :groups="groups"
      :is-group-list-loading="isGroupListLoading"
      :group-list-error="groupListError"
      :pending-invitation-count="pendingInvitationCount"
      :collaboration-unread="collaborationUnread"
      @close="isSidebarOpen = false"
      @select-view="selectView"
      @select-group="selectGroup"
      @open-invitations="openInvitationCenter"
      @create-group="openGroupComposer"
      @retry-groups="refreshGroups"
      @logout="openLogoutConfirm"
      @open-collaboration="openCollaborationCenter"
    />

    <CollaborationCenter ref="collaborationRef" :open="isCollaborationOpen" :user-id="user.id" :groups="groups" @close="closeCollaborationCenter" @open-group="selectGroup" @open-task="openCollaborationTask" @changed="refreshCurrentGroup" @unread-count="collaborationUnread = $event" />

    <GroupWorkloadDialog :open="Boolean(groupLeaveCandidate)" :title="`退出 ${groupLeaveCandidate?.name || '工作组'}`" :workload="groupLeavePreview" :pending="isGroupLeaving" :error="deleteDialogError" confirm-label="确认退出" @reload="openGroupLeaveConfirm" @close="groupLeaveCandidate = null; syncBodyModalState()" @confirm="confirmLeaveGroup" />

    <InvitationCenter
      ref="invitationCenterCloseRef"
      :open="isInvitationCenterOpen"
      :invitations="pendingInvitations"
      :pending-count="pendingInvitationCount"
      :is-loading="isInvitationListLoading"
      :error-message="invitationListError"
      :accepted-group="acceptedInvitationGroup"
      :action-message="invitationActionMessage"
      :operation-pending="isInvitationOperationPending"
      :accepting-id="acceptingInvitationId"
      :rejecting-id="rejectingInvitationId"
      :reject-confirmation-id="rejectConfirmationId"
      @close="closeInvitationCenter"
      @open-accepted="openAcceptedInvitationGroup"
      @retry="refreshPendingInvitations(true)"
      @cancel-rejection="cancelInvitationRejection"
      @request-rejection="requestInvitationRejection"
      @reject="handleRejectInvitation"
      @accept="handleAcceptInvitation"
    />

    <section class="task-board" :class="{ 'group-board': selectedGroup, 'personal-board': !selectedGroup && activeView !== 'collaboration', 'collaboration-board': !selectedGroup && activeView === 'collaboration' }">
      <GroupWorkspace
        v-if="selectedGroup"
        ref="groupInvitePanelRef"
        v-model:invitation-account="invitationAccount"
        :group="selectedGroup"
        :members="groupMembers"
        :role-label="selectedGroupRole"
        :pending-invitation-count="pendingInvitationCount"
        :detail-error="groupDetailError"
        :is-loading="isGroupDetailLoading"
        :can-create-task="canCreateGroupTask"
        :created-task="createdGroupTask"
        :tasks="groupTasks"
        :task-page="groupTaskPage"
        :task-list-loading="isGroupTaskListLoading"
        :task-list-error="groupTaskListError"
        :task-filters="groupTaskFilters"
        :selected-task-id="selectedGroupTask?.id"
        :can-invite="canInviteGroupMember"
        :can-view-management="canViewGroupManagement"
        :is-invite-open="isGroupInviteOpen"
        :is-invite-submitting="isGroupInviteSubmitting"
        :is-invitation-valid="isInvitationValid"
        :invitation-error="invitationError"
        :invitation-message="invitationMessage"
        :sent-invitation="sentGroupInvitation"
        :member-role-pending-user-id="memberRolePendingUserId"
        :member-role-error="memberRoleError"
        :member-role-message="memberRoleMessage"
        @open-sidebar="isSidebarOpen = true"
        @create-group="openGroupComposer"
        @create-task="openGroupTaskComposer"
        @dismiss-created-task="createdGroupTask = null"
        @open-task="openGroupTaskDetail"
        @close-task="closeGroupTaskDetail"
        @retry-tasks="refreshGroupTasks()"
        @change-task-page="changeGroupTaskPage"
        @change-task-page-size="changeGroupTaskPageSize"
        @leave="openGroupLeaveConfirm"
        @retry="selectGroup(selectedGroup)"
        @toggle-invite="toggleGroupInvite"
        @close-invite="closeGroupInvite"
        @submit-invite="handleCreateInvitation"
        @clear-invitation-feedback="invitationError = ''; invitationMessage = ''"
        @update-role="openMemberRoleConfirm"
        @cancel-invitation="handleCancelSentInvitation"
        @filter-tasks="filterGroupTasks"
      >
        <template #management>
          <GroupManagement v-if="canViewGroupManagement" :group="selectedGroup" :members="groupMembers" :user-id="user.id" @changed="refreshCurrentGroup" @archived="handleGroupArchived" @updated="applyGroupProfile" @open-task="openCollaborationTask" />
        </template>
      </GroupWorkspace>

      <MyCollaborations v-else-if="activeView === 'collaboration'" @open-sidebar="isSidebarOpen = true" @open-task="openCollaborationTask" />

      <TaskWorkspace
        v-else
        ref="filterMenuRef"
        v-model:query="query"
        v-model:filter-open="isFilterOpen"
        v-model:reminder-open="isReminderOpen"
        v-model:completed-group-open="isCompletedGroupOpen"
        :pending-invitation-count="pendingInvitationCount"
        :current-view="currentView"
        :today="workspaceToday"
        :planning="activeView === 'week'"
        :week-summary="workspaceWeek"
        :success-message="successMessage"
        :reminders="reminders"
        :has-list-filters="hasListFilters"
        :has-server-query="hasServerQuery"
        :filters="listFilters"
        :status-options="statusOptions"
        :priority-options="priorityOptions"
        :stats="currentViewStats"
        :error-message="errorMessage"
        :is-loading="isTaskListLoading"
        :tasks="visibleTasks"
        :task-groups="visibleTaskGroups"
        :selected-task="selectedTask"
        :dragging-task-id="draggingTaskId"
        :empty-state="emptyState"
        :page="taskPage"
        :get-step-stats="getTaskStepStats"
        :get-step-label="taskStepListLabel"
        :status-busy="completionChecking || personalStatusSaving || completionSubmitting"
        @open-sidebar="isSidebarOpen = true"
        @clear-search="clearSearch"
        @open-task="handleTaskItemClick"
        @clear-filters="clearListFilters"
        @set-status="setListStatus"
        @set-priority="setListPriority"
        @retry="refreshTasks"
        @drag-start="handleTaskDragStart"
        @drag-end="handleTaskDragEnd"
        @toggle-task="toggleTaskDone"
        @move-task="moveTaskWithKeyboard"
        @empty-action="handleEmptyAction"
        @change-page="changePage"
        @change-page-size="changePageSize"
      >
        <template #planning>
          <PlanningWeek v-if="activeView === 'week'" :query="query" :filters="listFilters" :busy="todayBusy || completionChecking || personalStatusSaving || completionSubmitting" @open="openTodayItem" @complete="completeTodayItem" @recurrence-changed="handleRecurrenceChanged" />
        </template>
        <template #today>
          <TodayList :query="query" :filters="listFilters" :busy="todayBusy || completionChecking || personalStatusSaving || completionSubmitting" @open="openTodayItem" @complete="completeTodayItem" />
        </template>
        <template #recurrences>
          <RecurrenceManager v-if="activeView !== 'week'" @changed="handleRecurrenceChanged" />
        </template>
        <template #assistant>
          <AiAdvisor
            ref="aiMessageInputRef"
            v-model:message="aiMessage"
            v-model:tab="aiView"
            :open="isAiAdvisorOpen"
            :prompt-options="aiPromptOptions"
            :unfinished-count="unfinishedTaskCount"
            :is-submitting="isAiSubmitting"
            :is-valid="isAiMessageValid"
            :error-message="aiError"
            :advice="aiAdvice"
            :advice-blocks="aiAdviceBlocks"
            :history="aiHistory"
            :active-entry-id="aiActiveEntryId"
            :copied="aiCopied"
            @open="openAiAdvisor"
            @open-history="openAiHistory"
            @close="closeAiAdvisor"
            @apply-prompt="applyAiPrompt"
            @submit="handleAiAdviceSubmit"
            @copy="copyAiAdvice"
            @select-history="selectAiHistory"
          />
        </template>
        <template #composer>
          <TaskComposer
            ref="taskComposerRef"
            v-model:title="taskForm.title"
            v-model:description="taskForm.description"
            v-model:status="taskForm.status"
            v-model:priority="taskForm.priority"
            v-model:step-draft="createStepDraft"
            :open="isComposerOpen"
            :view-label="currentView.label"
            :submitting="isTaskSubmitting"
            :valid="isTaskValid"
            :error-message="composerError"
            :status-options="statusOptions"
            :priority-options="priorityOptions"
            :due-label="createDueLabel"
            :has-due-value="hasCreateDueValue"
            :due-presets="duePresetOptions"
            :is-due-preset-active="isCreateDuePresetActive"
            :custom-due-open="isCreateCustomDueOpen"
            :date-parts="createDateParts"
            :time-parts="createTimeParts"
            :step-drafts="createStepDrafts"
            :recurring="recurrenceEnabled"
            @open="openComposer"
            @activate="prepareTaskDraft"
            @close="closeComposer"
            @submit="handleCreateTask"
            @clear-error="composerError = ''"
            @clear-due="clearCreateDue"
            @apply-due-preset="applyCreateDuePreset"
            @toggle-custom-due="toggleCreateCustomDue"
            @due-change="Object.assign(createDueParts, $event)"
            @add-step="addCreateStep"
            @remove-step="removeCreateStep"
            @update-step="updateCreateStep"
          >
            <template #repeat>
              <label class="recurrence-enable"><input v-model="recurrenceEnabled" type="checkbox" />重复任务</label>
              <RecurrenceSettings v-if="recurrenceEnabled" v-model="createRecurrenceSettings" :disabled="isTaskSubmitting" />
            </template>
            <template #today-plan>
              <label v-if="activeView === 'today'" class="composer-today-plan"><input v-model="addCreatedToToday" type="checkbox" :disabled="!recurrenceEnabled && taskForm.status === 'DONE'" />加入今日计划</label>
            </template>
          </TaskComposer>
        </template>
      </TaskWorkspace>

      <ConfirmationDialog
        ref="deleteCancelButtonRef"
        :open="isConfirmationDialogOpen"
        :content="confirmationDialogContent"
        :pending="isConfirmationPending"
        :error-message="deleteDialogError"
        @close="closeConfirmationDialog"
        @confirm="confirmDialogAction"
        @keydown="handleDeleteDialogKeydown"
      />
    </section>

    <GroupTaskComposer
      v-model:title="groupTaskForm.title"
      v-model:description="groupTaskForm.description"
      v-model:assignee-id="groupTaskForm.assigneeId"
      v-model:priority="groupTaskForm.priority"
      :open="isGroupTaskComposerOpen"
      :group-name="selectedGroup?.name"
      :members="groupMembers"
      :submitting="isGroupTaskSubmitting"
      :valid="isGroupTaskValid"
      :error-message="groupTaskFormError"
      :priority-options="priorityOptions"
      :due-label="groupTaskDueLabel"
      :has-due-value="hasGroupTaskDueValue"
      :due-presets="duePresetOptions"
      :is-due-preset-active="isGroupTaskDuePresetActive"
      :custom-due-open="isGroupTaskCustomDueOpen"
      :date-parts="groupTaskDateParts"
      :time-parts="groupTaskTimeParts"
      :panel-width="detailPanelWidth"
      :panel-bounds="detailPanelBounds"
      :resizing="isDetailResizing"
      @close="closeGroupTaskComposer"
      @submit="handleCreateGroupTask"
      @clear-error="groupTaskFormError = ''"
      @priority-change="groupTaskFormError = ''"
      @clear-due="clearGroupTaskDue"
      @apply-due-preset="applyGroupTaskDuePreset"
      @toggle-custom-due="toggleGroupTaskCustomDue"
      @update-date-part="updateGroupTaskDatePart"
      @update-time-part="updateGroupTaskTimePart"
      @due-change="Object.assign(groupTaskDueParts, $event)"
      @resize-start="startDetailResize"
      @resize-reset="resetDetailPanelWidth"
      @resize-keydown="handleDetailResizeKeydown"
    />

    <GroupTaskDetail
      v-if="selectedGroupTask"
      :task="selectedGroupTask"
      :group-id="selectedGroup.id"
      :user-id="user.id"
      :readonly="isSelectedGroupArchived"
      :focus-step-id="collaborationFocusStepId"
      :group-name="selectedGroup?.name"
      :members="groupMembers"
      :can-manage="canManageSelectedGroupTask"
      :can-update-status="canUpdateSelectedGroupTaskStatus"
      :loading="isGroupTaskDetailLoading"
      :saving="isGroupTaskSaving"
      :status-saving="isGroupTaskStatusSaving"
      :assignee-saving="isGroupTaskAssigneeSaving"
      :error-message="groupTaskDetailError"
      :status-options="statusOptions"
      :priority-options="priorityOptions"
      :due-presets="duePresetOptions"
      :panel-width="detailPanelWidth"
      :panel-bounds="detailPanelBounds"
      :resizing="isDetailResizing"
      @close="closeGroupTaskDetail"
      @retry="retryGroupTaskDetail"
      @save="handleUpdateGroupTask"
      @status-change="handleUpdateGroupTaskStatus"
      @assignee-change="handleUpdateGroupTaskAssignee"
      @assignment-changed="collaborationRef?.refresh()"
      @dependencies-changed="refreshGroupTasks()"
      @dependency-summary="applyDependencySummary"
      @open-related-task="openGroupTaskDetail"
      @delete="openGroupTaskDeleteConfirm"
      @clear-error="groupTaskDetailError = ''"
      @resize-start="startDetailResize"
      @resize-reset="resetDetailPanelWidth"
      @resize-keydown="handleDetailResizeKeydown"
    />

    <ConfirmationDialog :open="Boolean(completionCandidate)" :content="completionDialogContent"
      :pending="completionSubmitting" :error-message="completionError"
      @close="!completionSubmitting && cancelCompletionPreview()" @confirm="confirmTaskCompletion" />

    <GroupComposer
      v-model:name="groupForm.name"
      v-model:description="groupForm.description"
      :open="isGroupComposerOpen"
      :submitting="isGroupSubmitting"
      :valid="isGroupFormValid"
      :error-message="groupFormError"
      :panel-width="detailPanelWidth"
      :panel-bounds="detailPanelBounds"
      :resizing="isDetailResizing"
      @close="closeGroupComposer"
      @submit="handleCreateGroup"
      @clear-error="groupFormError = ''"
      @resize-start="startDetailResize"
      @resize-reset="resetDetailPanelWidth"
      @resize-keydown="handleDetailResizeKeydown"
    />

    <aside v-if="selectedTask" class="detail-panel">
      <div
        class="detail-resize-handle"
        role="separator"
        aria-label="调整任务详情宽度"
        aria-orientation="vertical"
        :aria-valuemin="detailPanelBounds.min"
        :aria-valuemax="detailPanelBounds.max"
        :aria-valuenow="detailPanelWidth"
        tabindex="0"
        title="拖动调整详情宽度，双击恢复默认"
        @pointerdown="startDetailResize"
        @dblclick="resetDetailPanelWidth"
        @keydown="handleDetailResizeKeydown"
      >
        <GripVertical :size="15" />
        <span v-if="isDetailResizing">{{ detailPanelWidth }} px</span>
      </div>

      <div class="detail-panel-scroll">
        <header class="detail-header">
          <div class="detail-heading-copy">
            <p>任务详情</p>
            <span>整理任务的关键信息</span>
          </div>
          <button type="button" class="icon-button" aria-label="关闭详情" @click="closeTaskDetail">
            <X :size="18" />
          </button>
        </header>

        <p v-if="detailError" class="notice error">{{ detailError }}</p>

        <div class="personal-planning-toolbar"><TodayButton v-if="selectedTask.status !== 'DONE'" kind="PERSONAL" :id="selectedTask.id" :disabled="isDetailLoading || isDetailSaving || personalStatusSaving" /><span v-if="selectedTask.recurrenceLabel" class="recurrence-badge">{{ selectedTask.recurrenceLabel }}</span></div>
        <RecurrencePanel :key="selectedTask.id" :task="selectedTask" :disabled="isDetailLoading || isDetailSaving || isStepListLoading" @changed="handleRecurrenceChanged" />

        <form class="detail-form" @submit.prevent="handleUpdateTask">
        <label class="detail-title-field">
          <span>标题</span>
          <input v-model="editForm.title" type="text" maxlength="100" />
        </label>

        <div ref="detailPropertiesRef" class="property-stack">
          <section class="property-item description-item" :class="{ expanded: expandedDetailSection === 'description' }">
            <button class="property-trigger" type="button" @click="toggleDetailSection('description')">
              <span class="property-icon description-icon"><AlignLeft :size="16" /></span>
              <span class="property-copy">
                <small>描述</small>
                <strong>{{ editDescriptionSummary }}</strong>
              </span>
              <ChevronDown class="property-chevron" :size="17" />
            </button>

            <Transition name="property-reveal">
              <div v-if="expandedDetailSection === 'description'" class="property-editor description-editor">
                <textarea v-model="editForm.description" maxlength="100" rows="4" placeholder="补充任务说明"></textarea>
                <span>{{ editForm.description.length }} / 100</span>
              </div>
            </Transition>
          </section>

          <section class="property-item steps-item expanded steps-always-open">
            <div class="property-trigger steps-heading">
              <span class="property-icon steps-icon"><ListChecks :size="17" /></span>
              <span class="property-copy">
                <small>执行步骤</small>
                <strong>{{ taskStepSummary }}</strong>
              </span>
              <div class="steps-heading-actions">
                <span v-if="taskSteps.length" class="step-count">{{ taskStepProgress }}%</span>
                <button
                  class="ai-step-trigger"
                  type="button"
                  title="AI 拆解任务"
                  :class="{ active: isAiStepDraftOpen }"
                  :aria-expanded="isAiStepDraftOpen"
                  @click="toggleAiStepDraftPanel"
                >
                  <Sparkles :size="14" />
                  <span>AI 拆解</span>
                </button>
              </div>
            </div>

            <Transition name="property-reveal">
              <section v-if="isAiStepDraftOpen" class="ai-step-draft-panel" aria-label="AI 步骤草稿">
                <header class="ai-step-draft-header">
                  <div>
                    <small>AI STEP DRAFTS</small>
                    <strong>生成执行步骤</strong>
                  </div>
                  <button type="button" aria-label="关闭 AI 步骤草稿" title="关闭" @click="isAiStepDraftOpen = false">
                    <X :size="15" />
                  </button>
                </header>

                <form class="ai-step-draft-form" @submit.prevent="handleGenerateAiStepDrafts">
                  <div class="ai-step-presets" aria-label="拆解要求快捷选项">
                    <button
                      v-for="preset in aiStepInstructionPresets"
                      :key="preset"
                      type="button"
                      :class="{ active: aiStepInstruction === preset }"
                      @click="applyAiStepInstructionPreset(preset)"
                    >
                      {{ preset }}
                    </button>
                  </div>

                  <label class="ai-step-instruction">
                    <textarea
                      v-model="aiStepInstruction"
                      maxlength="500"
                      rows="2"
                      placeholder="补充拆解要求（可选）"
                      @input="aiStepDraftError = ''; aiStepDraftMessage = ''"
                    ></textarea>
                    <span :class="{ over: aiStepInstruction.length > 500 }">{{ aiStepInstruction.length }} / 500</span>
                  </label>

                  <button
                    class="ai-step-generate"
                    type="submit"
                    :class="{ loading: isAiStepDraftLoading }"
                    :disabled="!canGenerateAiStepDraft"
                  >
                    <RefreshCw v-if="isAiStepDraftLoading" :size="14" />
                    <WandSparkles v-else :size="14" />
                    <span>{{ isAiStepDraftLoading ? '生成中...' : aiStepDrafts.length ? '重新生成' : '生成草稿' }}</span>
                  </button>
                </form>

                <div v-if="isAiStepDraftLoading" class="ai-step-draft-loading" role="status">
                  <span v-for="index in 3" :key="index"></span>
                </div>

                <div v-else-if="aiStepDrafts.length" class="ai-step-draft-list">
                  <div v-for="(draft, index) in aiStepDrafts" :key="draft.id" class="ai-step-draft-row">
                    <button
                      class="ai-step-draft-check"
                      type="button"
                      :class="{ selected: draft.selected }"
                      :aria-label="draft.selected ? `取消选择步骤 ${index + 1}` : `选择步骤 ${index + 1}`"
                      @click="toggleAiStepDraft(draft)"
                    >
                      <Check v-if="draft.selected" :size="12" />
                      <span v-else>{{ index + 1 }}</span>
                    </button>
                    <input
                      v-model="draft.title"
                      type="text"
                      maxlength="100"
                      :aria-label="`步骤草稿 ${index + 1}`"
                      @input="aiStepDraftError = ''; aiStepDraftMessage = ''"
                    />
                    <button type="button" aria-label="移除草稿" title="移除" @click="removeAiStepDraft(draft.id)">
                      <X :size="14" />
                    </button>
                  </div>
                </div>

                <p v-if="aiStepDraftError" class="ai-step-feedback error" role="alert">{{ aiStepDraftError }}</p>
                <p v-if="aiStepDraftMessage" class="ai-step-feedback success" role="status">{{ aiStepDraftMessage }}</p>

                <footer v-if="aiStepDrafts.length" class="ai-step-draft-footer">
                  <button type="button" class="ai-step-select-all" @click="toggleAllAiStepDrafts">
                    <Check :size="13" />
                    <span>{{ areAllAiStepDraftsSelected ? '取消全选' : '选择全部' }}</span>
                  </button>
                  <button
                    type="button"
                    class="ai-step-save"
                    :disabled="isAiStepDraftSaving || !selectedAiStepDrafts.length"
                    @click="handleSaveAiStepDrafts"
                  >
                    <Plus :size="14" />
                    <span>{{ isAiStepDraftSaving ? '添加中...' : `批量添加 ${selectedAiStepDrafts.length} 项` }}</span>
                  </button>
                </footer>
              </section>
            </Transition>

            <div class="property-editor steps-editor">
                <div v-if="taskSteps.length" class="steps-progress" aria-hidden="true">
                  <span :style="{ width: `${taskStepProgress}%` }"></span>
                </div>

                <div v-if="isStepListLoading" class="steps-loading" role="status">
                  <RefreshCw :size="15" />
                  <span>正在读取步骤</span>
                </div>

                <div v-else class="steps-list">
                  <div
                    v-for="step in taskSteps"
                    :key="step.id"
                    class="step-row"
                    :class="{ completed: step.completed, pending: stepPendingIds.has(step.id) }"
                  >
                    <button
                      class="step-check"
                      type="button"
                      :class="{ completed: step.completed }"
                      :aria-label="step.completed ? '恢复步骤' : '完成步骤'"
                      :disabled="stepPendingIds.has(step.id)"
                      @click="toggleTaskStep(step)"
                    >
                      <Check v-if="step.completed" :size="13" />
                    </button>

                    <template v-if="editingStepId === step.id">
                      <input
                        v-focus
                        v-model="editingStepTitle"
                        class="step-edit-input"
                        type="text"
                        maxlength="100"
                        aria-label="编辑步骤标题"
                        @keydown.enter.prevent="saveStepTitle(step)"
                        @keydown.esc.prevent="resetStepEditor"
                      />
                      <div class="step-actions editing-actions">
                        <button type="button" aria-label="保存步骤标题" title="保存" @click="saveStepTitle(step)">
                          <Check :size="14" />
                        </button>
                        <button type="button" aria-label="取消编辑" title="取消" @click="resetStepEditor">
                          <X :size="14" />
                        </button>
                      </div>
                    </template>

                    <template v-else>
                      <span class="step-title" @dblclick="startStepEditing(step)">{{ step.title }}</span>
                      <div class="step-actions">
                        <template v-if="stepDeleteCandidateId === step.id">
                          <button
                            class="confirm-step-delete"
                            type="button"
                            aria-label="确认删除步骤"
                            title="确认删除"
                            @click="handleDeleteStep(step)"
                          >
                            <Check :size="14" />
                          </button>
                          <button type="button" aria-label="取消删除" title="取消" @click="stepDeleteCandidateId = null">
                            <X :size="14" />
                          </button>
                        </template>
                        <template v-else>
                          <button type="button" aria-label="编辑步骤" title="编辑步骤" @click="startStepEditing(step)">
                            <Pencil :size="14" />
                          </button>
                          <button
                            type="button"
                            aria-label="删除步骤"
                            title="删除步骤"
                            @click="stepDeleteCandidateId = step.id"
                          >
                            <Trash2 :size="14" />
                          </button>
                        </template>
                      </div>
                    </template>
                  </div>

                  <p v-if="!taskSteps.length" class="steps-empty">还没有执行步骤</p>
                </div>

                <div class="step-composer">
                  <Plus :size="15" />
                  <input
                    v-model="stepDraft"
                    type="text"
                    maxlength="100"
                    placeholder="添加下一步"
                    aria-label="添加任务步骤"
                    @keydown.enter.prevent="handleCreateStep"
                  />
                  <button
                    type="button"
                    aria-label="添加步骤"
                    title="添加步骤"
                    :disabled="isStepSubmitting || !stepDraft.trim()"
                    @click="handleCreateStep"
                  >
                    <Plus :size="15" />
                  </button>
                </div>
            </div>
          </section>

          <section class="property-item status-item" :class="{ expanded: expandedDetailSection === 'status' }">
            <button class="property-trigger" type="button" @click="toggleDetailSection('status')">
              <span class="property-icon status-icon" :class="`status-${selectedTask.status}`">
                <Circle v-if="selectedTask.status === 'TODO'" :size="16" />
                <RefreshCw v-else-if="selectedTask.status === 'IN_PROGRESS'" :size="16" />
                <Check v-else :size="16" />
              </span>
              <span class="property-copy">
                <small>状态</small>
                <strong>{{ statusText(selectedTask.status) }}</strong>
              </span>
              <ChevronDown class="property-chevron" :size="17" />
            </button>

            <Transition name="property-reveal">
              <div v-if="expandedDetailSection === 'status'" class="property-editor status-option-grid">
                <button
                  v-for="option in statusOptions"
                  :key="option.value"
                  type="button"
                  :class="{ active: selectedTask.status === option.value }"
                  :disabled="completionChecking || personalStatusSaving || completionSubmitting"
                  @click="selectDetailStatus(option.value)"
                >
                  <Circle v-if="option.value === 'TODO'" :size="16" />
                  <RefreshCw v-else-if="option.value === 'IN_PROGRESS'" :size="16" />
                  <Check v-else :size="16" />
                  <span>{{ option.label }}</span>
                </button>
              </div>
            </Transition>
          </section>

          <section class="property-item priority-item" :class="{ expanded: expandedDetailSection === 'priority' }">
            <button class="property-trigger" type="button" @click="toggleDetailSection('priority')">
              <span class="property-icon priority-icon" :class="`priority-${editForm.priority}`">
                <Flag :size="16" />
              </span>
              <span class="property-copy">
                <small>优先级</small>
                <strong>{{ priorityText(editForm.priority) }}优先级</strong>
              </span>
              <ChevronDown class="property-chevron" :size="17" />
            </button>

            <Transition name="property-reveal">
              <div v-if="expandedDetailSection === 'priority'" class="property-editor priority-option-grid">
                <button
                  v-for="option in priorityOptions"
                  :key="option.value"
                  type="button"
                  :class="[{ active: editForm.priority === option.value }, option.tone]"
                  @click="selectDetailPriority(option.value)"
                >
                  <Flag :size="15" />
                  <span>{{ option.label }}优先级</span>
                </button>
              </div>
            </Transition>
          </section>

          <section class="property-item due-item" :class="{ expanded: expandedDetailSection === 'due' }">
            <button class="property-trigger" type="button" @click="toggleDetailSection('due')">
              <span class="property-icon due-icon"><CalendarDays :size="16" /></span>
              <span class="property-copy">
                <small>截止时间</small>
                <strong>{{ editDueLabel }}</strong>
              </span>
              <ChevronDown class="property-chevron" :size="17" />
            </button>

            <Transition name="property-reveal">
              <div v-if="expandedDetailSection === 'due'" class="property-editor compact-due-editor">
                <div class="due-editor-actions">
                  <button
                    v-for="preset in duePresetOptions"
                    :key="preset.value"
                    type="button"
                    :class="{ active: isEditDuePresetActive(preset.value) }"
                    @click="applyEditDuePreset(preset.value)"
                  >
                    <strong>{{ preset.label }}</strong>
                    <small>{{ preset.meta }}</small>
                  </button>
                </div>

                <button
                  class="due-custom-toggle"
                  type="button"
                  :class="{ open: isEditCustomDueOpen }"
                  :aria-expanded="isEditCustomDueOpen"
                  @click="toggleEditCustomDue"
                >
                  <span><Clock3 :size="15" /> 自定义日期与时间</span>
                  <ChevronDown :size="15" />
                </button>

                <Transition name="property-reveal">
                  <div v-if="isEditCustomDueOpen" class="due-custom-fields">
                    <DueWheelPicker :parts="editDueParts" @change="Object.assign(editDueParts, $event)" />
                  </div>
                </Transition>
                <button class="clear-task-due" type="button" :disabled="isDetailSaving" @click="setEditDueParts('', '')"><X :size="13" />清除截止时间</button>
              </div>
            </Transition>
          </section>

          <section class="property-item activity-item" :class="{ expanded: expandedDetailSection === 'activity' }">
            <button class="property-trigger" type="button" @click="toggleDetailSection('activity')">
              <span class="property-icon activity-icon"><History :size="16" /></span>
              <span class="property-copy">
                <small>活动信息</small>
                <strong>创建与最近更新</strong>
              </span>
              <ChevronDown class="property-chevron" :size="17" />
            </button>

            <Transition name="property-reveal">
              <div v-if="expandedDetailSection === 'activity'" class="property-editor activity-list activity-inline-list">
                <div>
                  <CalendarDays :size="15" />
                  <span>创建</span>
                  <strong>{{ formatFullDateTime(selectedTask.createdAt) }}</strong>
                </div>
                <div>
                  <RefreshCw :size="15" />
                  <span>更新</span>
                  <strong>{{ formatFullDateTime(selectedTask.updatedAt) }}</strong>
                </div>
              </div>
            </Transition>
          </section>
        </div>

        <div class="detail-actions">
          <button class="primary-button detail-save" type="submit" :disabled="isDetailSaving || isDetailLoading">
            <Save :size="17" />
            <span>{{ isDetailSaving ? '保存中...' : '保存修改' }}</span>
          </button>

          <button class="danger-icon-button" type="button" aria-label="删除任务" title="删除任务" @click="openDeleteConfirm">
            <Trash2 :size="17" />
          </button>
        </div>
        </form>
      </div>
    </aside>
  </main>
</template>
