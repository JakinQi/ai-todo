import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { setImmediate } from 'node:timers/promises'
import { createRenderer, nextTick, reactive, ssrContextKey } from 'vue'
import { createServer } from 'vite'

let server
let component
let api
const task = { id: 11, kind: 'TASK', taskId: 11, title: 'Task', assigneeId: null, assignmentStatus: 'UNASSIGNED' }
const step = { id: 22, kind: 'STEP', taskId: 11, title: 'Step', assigneeId: 4, assignmentStatus: 'LEFT' }
const page = { records: [task, step], page: 1, size: 20, total: 2, pages: 1 }
const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {}, nextSibling() {} })

before(async () => {
  globalThis.localStorage = { getItem: () => null }
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
  component = (await server.ssrLoadModule('/src/components/groups/GroupAssignmentManagement.vue')).default
  api = await server.ssrLoadModule('/src/services/groupLifecycle.js')
})
after(async () => { await server?.close(); delete globalThis.localStorage })

function reply(data, status = 200) { return new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } }) }
async function settle() { await nextTick(); await setImmediate(); await nextTick() }
function mount(t, overrides = {}) {
  const group = reactive({ id: 1, status: 'ACTIVE', currentUserRole: 'OWNER', ...overrides })
  const changes = []
  const app = renderer.createApp({ ...component, render: () => null }, {
    group, members: [{ userId: 7, username: 'Active' }, { userId: 8, username: 'Left', status: 'LEFT' }], onChanged: () => changes.push(true)
  })
  app.provide(ssrContextKey, { modules: new Set() })
  const instance = app.mount({})
  t.after(() => app.unmount())
  return { state: instance.$.setupState, group, changes }
}

test('lists assignment items with explicit default filters and only offers active members', async t => {
  const requests = []
  t.mock.method(globalThis, 'fetch', async url => { requests.push(url); return reply(page) })
  const { state } = mount(t)
  await settle()
  assert.equal(requests[0], '/api/groups/1/assignment-items?kind=ALL&assignment=ALL&page=1&size=20')
  assert.deepEqual(state.targetOptions.map(option => option.value), ['', 7])
  state.selectAll()
  assert.deepEqual(state.selected, ['TASK-11', 'STEP-22'])
})

test('empty refresh resets page and selection without a correction request', async t => {
  t.mock.method(globalThis, 'fetch', async () => reply(page))
  const { state } = mount(t)
  await settle()
  state.selectAll()
  const requests = []
  globalThis.fetch.mock.mockImplementation(async url => { requests.push(url); return reply({ ...page, records: [], page: 3, total: 0, pages: 0 }) })
  await state.load(3)
  assert.equal(requests.length, 1)
  assert.equal(state.page, 1)
  assert.deepEqual(state.selected, [])
})

test('nonempty shrinking pagination requests the last page and clears refreshed selections', async t => {
  t.mock.method(globalThis, 'fetch', async () => reply(page))
  const { state } = mount(t)
  await settle()
  state.selectAll()
  const requests = []
  globalThis.fetch.mock.mockImplementation(async url => {
    requests.push(url)
    if (url.includes('page=3')) return reply({ ...page, records: [], page: 3 })
    return reply(page)
  })
  await state.load(3)
  assert.equal(requests.length, 2)
  assert.match(requests[1], /page=1/)
  assert.equal(state.page, 1)
  assert.deepEqual(state.selected, [])
})

test('list failure clears stale pagination and retry starts from the first page', async t => {
  const fetch = t.mock.method(globalThis, 'fetch', async () => reply(page))
  const { state } = mount(t)
  await settle()
  fetch.mock.mockImplementation(async () => reply({ ...page, page: 2, total: 41, pages: 3 }))
  await state.load(2)
  state.kind = 'STEP'; state.assignment = 'LEFT'; state.targetId = 7
  state.selectAll()
  fetch.mock.mockImplementation(async () => reply({ message: '分配清单暂时无法读取' }, 500))

  await state.load()

  assert.deepEqual(state.items, [])
  assert.deepEqual(state.selected, [])
  assert.equal(state.total, 0)
  assert.equal(state.pages, 1)
  assert.equal(state.page, 1)
  assert.equal(state.loading, false)
  assert.match(state.error, /分配清单暂时无法读取/)
  assert.equal(state.kind, 'STEP')
  assert.equal(state.assignment, 'LEFT')
  assert.equal(state.targetId, 7)

  const requests = []
  fetch.mock.mockImplementation(async url => { requests.push(url); return reply(page) })
  await state.load()
  assert.match(requests[0], /kind=STEP&assignment=LEFT&page=1/)
  assert.equal(state.error, '')
  assert.equal(state.total, 2)
  assert.deepEqual(state.items, page.records)
})

test('an older failed request cannot clear a newer successful list and pagination', async t => {
  const fetch = t.mock.method(globalThis, 'fetch', async () => reply(page))
  const { state } = mount(t)
  await settle()
  let finish
  fetch.mock.mockImplementation(async () => new Promise(resolve => { finish = resolve }))
  const olderRequest = state.load()
  fetch.mock.mockImplementation(async () => reply({ ...page, page: 2, total: 41, pages: 3 }))
  await state.load(2)
  state.selectAll()

  finish(reply({ message: '旧请求失败' }, 500))
  await olderRequest

  assert.deepEqual(state.items, page.records)
  assert.deepEqual(state.selected, ['TASK-11', 'STEP-22'])
  assert.equal(state.total, 41)
  assert.equal(state.pages, 3)
  assert.equal(state.page, 2)
  assert.equal(state.loading, false)
  assert.equal(state.error, '')
})

test('assignment requires an explicit active target and sends original assignees', async t => {
  const patches = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method === 'PATCH') { patches.push(JSON.parse(options.body)); return reply({ updatedCount: 2 }) }
    return reply(page)
  })
  const { state, changes } = mount(t)
  await settle()
  state.selectAll()
  await state.assign(state.selectedItems)
  assert.equal(patches.length, 0)
  state.targetId = 8
  await state.assign(state.selectedItems)
  assert.equal(patches.length, 0)
  state.targetId = 7
  await state.assign(state.selectedItems)
  assert.deepEqual(patches, [{ assigneeId: 7, items: [{ kind: 'TASK', id: 11, expectedAssigneeId: null }, { kind: 'STEP', id: 22, expectedAssigneeId: 4 }] }])
  assert.equal(changes.length, 1)
  assert.deepEqual(state.selected, [])
})

test('ordinary assignment failure retains selected rows and the target', async t => {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method === 'PATCH') return reply({ message: 'Try again' }, 500)
    return reply(page)
  })
  const { state, changes } = mount(t)
  await settle()
  state.selectAll(); state.targetId = 7
  await state.assign(state.selectedItems)
  assert.deepEqual(state.selected, ['TASK-11', 'STEP-22'])
  assert.equal(state.targetId, 7)
  assert.equal(changes.length, 0)
  assert.match(state.error, /Try again/)
})

test('conflict clears stale selections and reloads the current page', async t => {
  let reads = 0
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method === 'PATCH') return reply({ message: 'Stale' }, 409)
    reads++
    return reply(page)
  })
  const { state } = mount(t)
  await settle()
  state.selectAll(); state.targetId = 7
  await state.assign(state.selectedItems)
  assert.equal(reads, 2)
  assert.deepEqual(state.selected, [])
  assert.equal(state.targetId, 7)
  assert.match(state.error, /本次未更新/)
})

test('late list results cannot overwrite another group', async t => {
  let finish
  t.mock.method(globalThis, 'fetch', async url => {
    if (url.includes('/groups/1/')) return new Promise(resolve => { finish = resolve })
    return reply({ ...page, records: [{ ...task, id: 99 }] })
  })
  const { state, group } = mount(t)
  group.id = 2
  await settle()
  finish(reply(page))
  await settle()
  assert.equal(state.items[0].id, 99)
  assert.equal(state.loading, false)
})

test('archived managers can query and filter assignments but cannot submit changes', async t => {
  const requests = []
  t.mock.method(globalThis, 'fetch', async (url, options) => { requests.push({ url, method: options.method }); return reply(page) })
  const { state } = mount(t, { status: 'ARCHIVED' })
  await settle()
  assert.equal(state.canRead, true)
  assert.equal(state.canManage, false)
  assert.equal(state.controlsDisabled, false)
  state.kind = 'STEP'
  state.filter()
  await settle()
  assert.match(requests.at(-1).url, /kind=STEP/)
  state.targetId = 7
  await state.assign([task])
  assert.equal(requests.some(request => request.method === 'PATCH'), false)
})

test('inactive and non-manager contexts do not request assignment items', async t => {
  const fetch = t.mock.method(globalThis, 'fetch', async () => reply(page))
  const member = mount(t, { currentUserRole: 'MEMBER' })
  const former = mount(t, { membershipStatus: 'LEFT' })
  await settle()
  assert.equal(fetch.mock.callCount(), 0)
  assert.equal(member.state.canRead, false)
  assert.equal(former.state.canRead, false)
})

test('task and step ids never collide and filter changes drop previous selections', async t => {
  t.mock.method(globalThis, 'fetch', async () => reply({ ...page, records: [task, { ...step, id: task.id }] }))
  const { state } = mount(t)
  await settle()
  state.selectAll()
  assert.deepEqual(state.selected, ['TASK-11', 'STEP-11'])
  state.assignment = 'LEFT'
  state.filter()
  await settle()
  assert.deepEqual(state.selected, [])
})

test('permission loss clears items and ignores an older pending list response', async t => {
  let finish
  t.mock.method(globalThis, 'fetch', async () => new Promise(resolve => { finish = resolve }))
  const { state, group } = mount(t)
  group.currentUserRole = 'MEMBER'
  await settle()
  finish(reply(page))
  await settle()
  assert.equal(state.canRead, false)
  assert.deepEqual(state.items, [])
  assert.equal(state.loading, false)
})

test('navigation checks the exact step and does not substitute its parent task', async t => {
  const requests = []
  let steps = []
  t.mock.method(globalThis, 'fetch', async url => {
    requests.push(url)
    if (url.endsWith('/steps')) return reply(steps)
    if (url.endsWith('/tasks/11')) return reply({ id: 11, title: 'Task' })
    return reply({ id: 1, name: 'Group' })
  })
  await assert.rejects(api.getGroupAssignmentTarget(1, step), /步骤已删除或无法访问/)
  steps = [{ id: '22' }]
  const target = await api.getGroupAssignmentTarget(1, step)
  assert.equal(target.task.id, 11)
  assert.equal(target.stepId, 22)
  assert.ok(requests.includes('/api/groups/1/tasks/11/steps'))
  const taskTarget = await api.getGroupAssignmentTarget(1, task)
  assert.equal(taskTarget.stepId, null)
})

test('inaccessible or incomplete notification targets fail clearly without fallback', async t => {
  const fetch = t.mock.method(globalThis, 'fetch', async () => reply({ message: 'Gone' }, 404))
  await assert.rejects(api.getGroupAssignmentTarget(1, task), error => error.status === 404 && /Gone/.test(error.message) && /已不可访问/.test(error.message))
  assert.equal(fetch.mock.callCount(), 1)
  await assert.rejects(api.getGroupAssignmentTarget(1, { kind: 'STEP', id: 22 }), /信息不完整/)
  assert.equal(fetch.mock.callCount(), 1)
})

test('an invalid step response cannot turn a notification into a parent-only navigation', async t => {
  t.mock.method(globalThis, 'fetch', async url => reply(url.endsWith('/steps') ? {} : { id: 1 }))
  await assert.rejects(api.getGroupAssignmentTarget(1, step), /步骤信息读取不完整/)
})
