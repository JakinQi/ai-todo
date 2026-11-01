import test from 'node:test'
import assert from 'node:assert/strict'
import { dueUpdate, groupTaskFilters } from '../src/utils/taskEditing.js'

test('empty deadline editor clears an existing deadline explicitly', () => {
  assert.deepEqual(dueUpdate('2026-12-01T18:00:00', { date: '', time: '' }), { clearDueAt: true })
  assert.deepEqual(dueUpdate(null, { date: '', time: '' }), {})
})

test('setting a deadline never sends a conflicting clear flag', () => {
  assert.deepEqual(dueUpdate('2026-12-01T18:00:00', { date: '2026-12-02', time: '12:30' }), {
    dueAt: '2026-12-02T12:30'
  })
})

test('member and departed assignee filters have distinct request meanings', () => {
  const base = { keyword: ' review ', status: 'TODO', sort: 'DUE_AT:ASC' }
  assert.deepEqual(groupTaskFilters({ ...base, assignee: 'member:42' }), {
    keyword: 'review', status: 'TODO', assigneeFilter: 'MEMBER', assigneeId: '42', sortBy: 'DUE_AT', sortDirection: 'ASC'
  })
  const departed = groupTaskFilters({ ...base, assignee: 'LEFT' })
  assert.equal(departed.assigneeFilter, 'LEFT')
  assert.equal(Object.hasOwn(departed, 'assigneeId'), false)
})
