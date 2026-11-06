export function shanghaiDate(now = new Date()) {
  const parts = new Intl.DateTimeFormat('en', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(now)
  const values = Object.fromEntries(parts.map(part => [part.type, part.value]))
  return `${values.year}-${values.month}-${values.day}`
}

export function todayItemKey(item) {
  if (item.preview) return `PREVIEW:${item.recurrenceRuleId}:${item.occurrenceDate}`
  return `${item.kind}:${item.id}`
}

export function assignmentFromToday(item) {
  let kind = 'TASK'
  if (item.kind === 'GROUP_STEP') kind = 'STEP'
  return { ...item, kind }
}

export function groupTodayRecords(records, keyword = '', filters = {}) {
  const labels = { OVERDUE: '已逾期', TODAY: '今天截止', RECURRENCE: '今日周期任务', MANUAL: '今日计划' }
  const search = keyword.trim().toLocaleLowerCase()
  const visible = records.filter(item => {
    let status = item.status
    if (item.preview) status = 'TODO'
    if (filters.status && status !== filters.status) return false
    if (filters.priority && item.priority !== filters.priority) return false
    return [item.title, item.taskTitle, item.groupName].filter(Boolean).join(' ').toLocaleLowerCase().includes(search)
  })
  return Object.entries(labels).map(([key, label]) => ({ key, label, records: visible.filter(item => item.category === key) })).filter(group => group.records.length)
}

export function recurrenceDefaults() {
  return { frequency: 'DAILY', weekdays: [1], monthDay: 1, startDate: shanghaiDate(), dueTime: '', endDate: '' }
}

export function recurrenceBody(template, settings, stepTitles) {
  return {
    title: template.title.trim(), description: template.description?.trim() || null,
    priority: template.priority, stepTitles: stepTitles.map(title => title.trim()),
    frequency: settings.frequency, weekdays: [...settings.weekdays], monthDay: Number(settings.monthDay),
    startDate: settings.startDate, dueTime: settings.dueTime || null, endDate: settings.endDate || null
  }
}

function validDate(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value || '')) return false
  const date = new Date(`${value}T00:00:00Z`)
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value
}

export function recurrenceError(body) {
  if (!body.title || body.title.length > 100) return '标题应为 1 到 100 个字符。'
  if ((body.description || '').length > 100) return '描述不能超过 100 个字符。'
  if (body.stepTitles.length > 100) return '重复模板最多包含 100 个步骤。'
  if (body.stepTitles.some(title => !title || title.length > 100)) return '每个步骤应为 1 到 100 个字符。'
  if (!['DAILY', 'WEEKLY', 'MONTHLY', 'CUSTOM_WEEKDAYS'].includes(body.frequency)) return '请选择重复频率。'
  if (!validDate(body.startDate)) return '请选择有效的开始日期。'
  if (body.endDate && (!validDate(body.endDate) || body.endDate < body.startDate)) return '结束日期不能早于开始日期。'
  if (body.dueTime && !/^([01]\d|2[0-3]):[0-5]\d$/.test(body.dueTime)) return '请选择有效的截止时间。'
  if (body.frequency === 'MONTHLY' && (!Number.isInteger(body.monthDay) || body.monthDay < 1 || body.monthDay > 31)) return '每月日期应为 1 到 31。'
  if (['WEEKLY', 'CUSTOM_WEEKDAYS'].includes(body.frequency)) {
    if (!body.weekdays.length || body.weekdays.some(day => !Number.isInteger(day) || day < 1 || day > 7)) return '请选择有效的星期。'
    if (new Set(body.weekdays).size !== body.weekdays.length) return '星期不能重复。'
    if (body.frequency === 'WEEKLY' && body.weekdays.length !== 1) return '每周重复请选择一个星期。'
  }
  return ''
}
