import assert from 'node:assert/strict'
import { test } from 'node:test'
import { assignmentFromToday, groupTodayRecords, recurrenceBody, recurrenceDefaults, recurrenceError, shanghaiDate, todayItemKey } from '../src/utils/planning.js'

test('Today date follows Shanghai across UTC and local calendar boundaries', () => {
  assert.equal(shanghaiDate(new Date('2026-11-04T15:59:59Z')), '2026-11-04')
  assert.equal(shanghaiDate(new Date('2026-11-04T16:00:00Z')), '2026-11-05')
})

test('Today preserves personal, team-task and step entries with colliding numeric ids', () => {
  const records = [
    { kind: 'PERSONAL', id: 1, title: 'Personal', status: 'TODO', category: 'MANUAL' },
    { kind: 'GROUP_TASK', id: 1, taskId: 1, title: 'Team', groupName: 'Study', status: 'TODO', category: 'OVERDUE' },
    { kind: 'GROUP_STEP', id: 1, taskId: 2, title: 'Step', taskTitle: 'Parent', groupName: 'Study', status: 'IN_PROGRESS', category: 'TODAY' }
  ]
  const groups = groupTodayRecords(records)
  assert.deepEqual(groups.map(group => group.key), ['OVERDUE', 'TODAY', 'MANUAL'])
  assert.equal(groups.flatMap(group => group.records).length, 3)
  assert.equal(new Set(records.map(todayItemKey)).size, 3)
  assert.equal(groupTodayRecords(records, 'Parent')[0].records[0].kind, 'GROUP_STEP')
  assert.equal(groupTodayRecords(records, 'Study', { status: 'TODO' })[0].records[0].kind, 'GROUP_TASK')
  assert.deepEqual(assignmentFromToday(records[2]), { ...records[2], kind: 'STEP' })
  assert.deepEqual(assignmentFromToday(records[1]), { ...records[1], kind: 'TASK' })
})

test('recurrence snapshots trimmed template fields without instance status or deadline', () => {
  const settings = { ...recurrenceDefaults(), frequency: 'CUSTOM_WEEKDAYS', weekdays: [2, 4], dueTime: '09:30' }
  const body = recurrenceBody({ title: ' Read ', description: ' Notes ', priority: 'HIGH', status: 'DONE', dueAt: '2026-11-20T23:59' }, settings, [' First ', 'Second'])
  assert.equal(body.title, 'Read')
  assert.deepEqual(body.stepTitles, ['First', 'Second'])
  assert.equal(body.dueTime, '09:30')
  assert.equal(Object.hasOwn(body, 'status'), false)
  assert.equal(Object.hasOwn(body, 'dueAt'), false)
  assert.equal(recurrenceError(body), '')
  settings.weekdays.push(7)
  assert.deepEqual(body.weekdays, [2, 4])
})

test('Today gives automatic undated recurrences their own group without marking them as manual', () => {
  const recurrence = { kind: 'PERSONAL', id: 2, title: 'Read', category: 'RECURRENCE', manual: false, dueAt: null }
  const records = [
    { kind: 'PERSONAL', id: 1, title: 'Due', category: 'TODAY' },
    recurrence,
    { kind: 'PERSONAL', id: 3, title: 'Manual', category: 'MANUAL', manual: true }
  ]
  const groups = groupTodayRecords(records)
  assert.deepEqual(groups.map(group => group.key), ['TODAY', 'RECURRENCE', 'MANUAL'])
  assert.equal(groups[1].label, '今日周期任务')
  assert.equal(groups[1].records[0], recurrence)
  assert.equal(recurrence.manual, false)
  assert.equal(recurrence.dueAt, null)
})

test('recurrence validates weekly cardinality, month range, dates, time, and 100 steps', () => {
  const body = recurrenceBody({ title: 'Read', priority: 'MEDIUM' }, recurrenceDefaults(), [])
  assert.match(recurrenceError({ ...body, frequency: 'WEEKLY', weekdays: [1, 2] }), /一个星期/)
  assert.match(recurrenceError({ ...body, frequency: 'CUSTOM_WEEKDAYS', weekdays: [] }), /星期/)
  assert.match(recurrenceError({ ...body, frequency: 'MONTHLY', monthDay: 32 }), /1 到 31/)
  assert.match(recurrenceError({ ...body, startDate: '2026-02-30' }), /开始日期/)
  assert.match(recurrenceError({ ...body, startDate: '2026-11-04', endDate: '2026-11-03' }), /结束日期/)
  assert.match(recurrenceError({ ...body, dueTime: '24:00' }), /截止时间/)
  assert.match(recurrenceError({ ...body, stepTitles: Array(101).fill('Step') }), /100 个步骤/)
  assert.equal(recurrenceError({ ...body, stepTitles: Array(100).fill('Step') }), '')
})

test('future previews have stable distinct keys and join TODO filters without pretending to be tasks', () => {
  const first = { preview: true, id: null, kind: 'PERSONAL', recurrenceRuleId: 8, occurrenceDate: '2026-11-06', title: 'Read', priority: 'HIGH', category: 'RECURRENCE' }
  const second = { ...first, occurrenceDate: '2026-11-07' }
  const third = { ...first, recurrenceRuleId: 9 }
  assert.equal(new Set([first, second, third].map(todayItemKey)).size, 3)
  assert.equal(groupTodayRecords([first], 'Read', { status: 'TODO', priority: 'HIGH' })[0].records[0], first)
  assert.deepEqual(groupTodayRecords([first], '', { status: 'IN_PROGRESS' }), [])
  assert.equal(first.status, undefined)
  assert.equal(first.id, null)
})
