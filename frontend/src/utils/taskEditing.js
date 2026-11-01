export function dueUpdate(originalDueAt, resolved) {
  if (resolved.date) {
    return { dueAt: `${resolved.date}T${resolved.time}` }
  }
  if (originalDueAt) {
    return { clearDueAt: true }
  }
  return {}
}

export function groupTaskFilters(query) {
  const result = {
    keyword: query.keyword.trim(),
    status: query.status,
    assigneeFilter: query.assignee,
    sortBy: query.sort.split(':')[0],
    sortDirection: query.sort.split(':')[1]
  }
  if (query.assignee.startsWith('member:')) {
    result.assigneeFilter = 'MEMBER'
    result.assigneeId = query.assignee.slice(7)
  }
  return result
}
