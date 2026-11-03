import { getGroup, getGroupTask, request } from './api'

function send(path, method, payload) {
  return request(path, { method, ...(payload === undefined ? {} : { body: JSON.stringify(payload) }) })
}

export const listArchivedGroups = () => request('/groups/archived')
export const listFormerGroups = () => request('/groups/former')
export const listGroupNotifications = (beforeId = 0) => request(`/group-notifications?beforeId=${beforeId}`)
export const markGroupNotificationRead = id => send(`/group-notifications/${id}/read`, 'PATCH')
export const listMyTransfers = () => request('/group-ownership-transfers/me')
export const proposeOwnershipTransfer = (groupId, recipientId) => send(`/groups/${groupId}/ownership-transfers`, 'POST', { recipientId })
export const acceptOwnershipTransfer = id => send(`/group-ownership-transfers/${id}/accept`, 'POST')
export const rejectOwnershipTransfer = id => send(`/group-ownership-transfers/${id}/reject`, 'POST')
export const archiveGroup = groupId => send(`/groups/${groupId}/archive`, 'POST')
export const getDeparturePreview = (groupId, userId) => request(`/groups/${groupId}/members/${userId}/departure-preview`)
export const removeGroupMember = (groupId, userId) => send(`/groups/${groupId}/members/${userId}`, 'DELETE')
export const applyToRejoin = groupId => send(`/groups/${groupId}/rejoin-requests`, 'POST')
export const listMyRejoinRequests = () => request('/group-rejoin-requests/me')
export const listPendingRejoinRequests = groupId => request(`/groups/${groupId}/rejoin-requests`)
export const listFormerMembers = groupId => request(`/groups/${groupId}/former-members`)
export const getRecoveryCandidates = (groupId, userId) => request(`/groups/${groupId}/members/${userId}/recovery-candidates`)
export const approveRejoinRequest = (groupId, id, selection) => send(`/groups/${groupId}/rejoin-requests/${id}/approve`, 'POST', selection)
export const rejectRejoinRequest = (groupId, id) => send(`/groups/${groupId}/rejoin-requests/${id}/reject`, 'POST')
export const cancelGroupInvitation = (groupId, id) => send(`/groups/${groupId}/invitations/${id}`, 'DELETE')

const stepPath = (groupId, taskId, stepId = '') => `/groups/${groupId}/tasks/${taskId}/steps${stepId === '' ? '' : `/${stepId}`}`
export const listGroupTaskSteps = (groupId, taskId) => request(stepPath(groupId, taskId))
export const createGroupTaskStep = (groupId, taskId, payload) => send(stepPath(groupId, taskId), 'POST', payload)
export const updateGroupTaskStep = (groupId, taskId, stepId, payload) => send(stepPath(groupId, taskId, stepId), 'PATCH', payload)
export const assignGroupTaskStep = (groupId, taskId, stepId, assigneeId) => send(`${stepPath(groupId, taskId, stepId)}/assignee`, 'PATCH', { assigneeId })
export const completeGroupTaskStep = (groupId, taskId, stepId, completed) => send(`${stepPath(groupId, taskId, stepId)}/completed`, 'PATCH', { completed })
export const deleteGroupTaskStep = (groupId, taskId, stepId) => send(stepPath(groupId, taskId, stepId), 'DELETE')

export function listGroupAssignmentItems(groupId, { kind = 'ALL', assignment = 'ALL', page = 1, size = 20 } = {}) {
  const query = new URLSearchParams({ kind, assignment, page, size })
  return request(`/groups/${groupId}/assignment-items?${query}`)
}

export const assignGroupItems = (groupId, payload) => send(`/groups/${groupId}/assignment-items`, 'PATCH', payload)

export async function getGroupAssignmentTarget(groupId, item) {
  if (!['TASK', 'STEP'].includes(item?.kind) || item.id == null) throw new Error('事项信息不完整，无法打开。')
  let taskId = item.taskId
  if (item.kind === 'TASK') taskId = item.id
  if (groupId == null || taskId == null) throw new Error('工作组或任务信息不完整，无法打开。')
  try {
    const group = await getGroup(groupId)
    const task = await getGroupTask(groupId, taskId)
    let stepId = null
    if (item.kind === 'STEP') {
      const steps = await listGroupTaskSteps(groupId, taskId)
      if (!Array.isArray(steps)) throw new Error('步骤信息读取不完整，请刷新后重试。')
      if (!steps.some(step => String(step.id) === String(item.id))) {
        throw Object.assign(new Error('该步骤已删除或无法访问，无法打开。'), { status: 404 })
      }
      stepId = item.id
    }
    return { group, task, stepId }
  } catch (e) {
    if ([403, 404, 409].includes(e.status)) {
      const message = e.message || '事项可能已删除或你的成员权限已变化'
      throw Object.assign(new Error(`该工作组、任务或步骤已不可访问：${message}。请刷新清单。`), { status: e.status })
    }
    throw e
  }
}
