import { request } from './api'

export const getToday = () => request('/today')
export const addTodayItem = (kind, id) => request(`/today/items/${kind}/${id}`, { method: 'PUT' })
export const removeTodayItem = (kind, id) => request(`/today/items/${kind}/${id}`, { method: 'DELETE' })
export const getPlanningWeek = () => request('/planning/week')
export const addPlannedItem = (date, kind, id) => request(`/planning/days/${date}/items/${kind}/${id}`, { method: 'PUT' })
export const removePlannedItem = (date, kind, id) => request(`/planning/days/${date}/items/${kind}/${id}`, { method: 'DELETE' })
export const listRecurrences = () => request('/task-recurrences')
export const getRecurrence = id => request(`/task-recurrences/${id}`)
export const createRecurrence = body => request('/task-recurrences', { method: 'POST', body: JSON.stringify(body) })
export const attachRecurrence = (taskId, body) => request(`/tasks/${taskId}/recurrence`, { method: 'POST', body: JSON.stringify(body) })
export const updateRecurrence = (id, body) => request(`/task-recurrences/${id}`, { method: 'PATCH', body: JSON.stringify(body) })
export const updateRecurrenceStatus = (id, status) => request(`/task-recurrences/${id}/status`, { method: 'PATCH', body: JSON.stringify({ status }) })
