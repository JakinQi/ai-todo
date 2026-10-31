import { request } from './api'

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
