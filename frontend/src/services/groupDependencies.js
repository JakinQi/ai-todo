import { request } from './api'

const path = (groupId, taskId) => `/groups/${groupId}/tasks/${taskId}/dependencies`
export const getTaskDependencies = (groupId, taskId) => request(path(groupId, taskId))
export const putTaskDependency = (groupId, taskId, prerequisiteId, reason) => request(`${path(groupId, taskId)}/${prerequisiteId}`, { method: 'PUT', body: JSON.stringify({ reason }) })
export const removeTaskDependency = (groupId, taskId, prerequisiteId) => request(`${path(groupId, taskId)}/${prerequisiteId}`, { method: 'DELETE' })
