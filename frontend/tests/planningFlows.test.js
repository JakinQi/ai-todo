import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { setImmediate } from 'node:timers/promises'
import { createRenderer, h, nextTick, reactive, ref, ssrContextKey } from 'vue'
import { createServer } from 'vite'
import { shanghaiDate } from '../src/utils/planning.js'

let server
let appComponent
let panelComponent
let useToday
const intervals = new Map()
const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {}, nextSibling() {} })
const originalGlobals = {}
const task = { id: 11, title: 'Original task', status: 'TODO', priority: 'MEDIUM', dueAt: null }
const rule = { id: 8, title: 'Future template', description: 'Template description', priority: 'HIGH', stepTitles: ['Template step'], frequency: 'DAILY', weekdays: [], monthDay: null, startDate: '2026-11-01', dueTime: '09:00', endDate: null, status: 'ACTIVE', label: '每天' }

function reply(data, status = 200) { return new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } }) }
function today(records = []) { return { date: shanghaiDate(), total: records.length + 2, completed: 2, remaining: records.length, records } }
async function settle() { await nextTick(); await setImmediate(); await nextTick() }
function fallback(url) {
  if (url === '/api/today') return reply(today())
  if (url.startsWith('/api/tasks?')) return reply({ records: [task], pages: 1 })
  if (url.endsWith('/stats')) return reply({ total: 1, todo: 1 })
  if (url.includes('/reminders') || url.endsWith('/steps')) return reply([])
  return reply(task)
}

before(async () => {
  for (const key of ['window', 'document', 'localStorage']) originalGlobals[key] = globalThis[key]
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
  appComponent = (await server.ssrLoadModule('/src/App.vue')).default
  panelComponent = (await server.ssrLoadModule('/src/components/tasks/RecurrencePanel.vue')).default
  useToday = (await server.ssrLoadModule('/src/composables/useToday.js')).useToday
  const window = new EventTarget()
  Object.assign(window, { innerWidth: 1440, setTimeout, clearTimeout, setInterval: callback => { const id = Symbol(); intervals.set(id, callback); return id }, clearInterval: id => intervals.delete(id) })
  globalThis.window = window
  const document = new EventTarget()
  document.body = { classList: { add() {}, remove() {}, toggle() {} } }
  document.querySelector = () => null
  globalThis.document = document
  globalThis.localStorage = { getItem: () => null, setItem() {}, removeItem() {} }
})
after(async () => {
  await server?.close()
  for (const key of Object.keys(originalGlobals)) {
    if (originalGlobals[key] === undefined) delete globalThis[key]
    else globalThis[key] = originalGlobals[key]
  }
})

function mount(t, component = appComponent, props = {}) {
  const inputs = reactive(props)
  const app = renderer.createApp({ render: () => h({ ...component, render: () => null }, inputs) })
  app.provide(ssrContextKey, { modules: new Set() })
  app.mount({})
  t.after(() => app.unmount())
  return { state: app._instance.subTree.component.setupState, props: inputs }
}
async function mountApp(t) {
  const mounted = mount(t)
  mounted.state.user = { id: 1 }
  await settle()
  return mounted.state
}

test('startup preserves all personal tasks and Today creation does not change its deadline', async t => {
  t.mock.method(globalThis, 'fetch', async url => fallback(url))
  const state = await mountApp(t)
  assert.equal(state.activeView, 'all')
  state.activeView = 'today'
  state.prepareTaskDraft()
  assert.equal(state.taskForm.dueDate, '')
  assert.equal(state.taskForm.dueTime, '')
  state.taskForm.dueDate = '2026-12-01'
  state.prepareTaskDraft()
  assert.equal(state.taskForm.dueDate, '2026-12-01')
})

test('ordinary DONE creation still confirms the captured steps before creating once', async t => {
  const writes = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) writes.push({ url, body: JSON.parse(options.body || '{}') })
    if (url.endsWith('/steps/batch')) return reply([{ id: 1, title: 'Captured step', completed: false }])
    return fallback(url)
  })
  const state = await mountApp(t)
  state.taskForm.title = 'Captured task'
  state.taskForm.status = 'DONE'
  state.createStepDraft = 'Captured step'
  await state.handleCreateTask()
  assert.equal(writes.length, 0)
  assert.equal(state.completionCandidate.kind, 'PERSONAL_CREATE')
  state.taskForm.title = 'Changed after confirmation'
  state.createStepDraft = 'Changed step'
  await state.confirmTaskCompletion()
  assert.equal(writes.filter(item => item.url === '/api/tasks').length, 1)
  assert.equal(writes.find(item => item.url === '/api/tasks').body.title, 'Captured task')
  assert.deepEqual(writes.find(item => item.url.endsWith('/steps/batch')).body.titles, ['Captured step'])
  assert.equal(state.completionCandidate, null)
})

test('ordinary bulk failures retain accurate unsaved counts and never recreate the task', async t => {
  let batches = 0
  let creates = 0
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/tasks' && options.method === 'POST') { creates++; return reply(task) }
    if (url.endsWith('/steps/batch')) {
      batches++
      if (batches === 2) return reply({ message: 'Batch failed' }, 500)
      return reply(Array.from({ length: 10 }, (_, id) => ({ id, completed: false })))
    }
    return fallback(url)
  })
  const state = await mountApp(t)
  state.taskForm.title = 'Bulk task'
  state.addCreatedToToday = false
  state.createStepDrafts = Array.from({ length: 12 }, (_, id) => ({ id, title: `Step ${id}` }))
  await state.handleCreateTask()
  assert.equal(creates, 1)
  assert.match(state.errorMessage, /2 个执行步骤未保存/)
  assert.equal(state.taskForm.title, '')
})

test('recurring creation is atomic, includes the unadded step, and never sends DONE or batch writes', async t => {
  const writes = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) writes.push({ url, method: options.method, body: JSON.parse(options.body || '{}') })
    if (url === '/api/task-recurrences') return reply({ rule, task })
    if (url.startsWith('/api/today/items/')) return new Response(null, { status: 204 })
    return fallback(url)
  })
  const state = await mountApp(t)
  state.activeView = 'today'
  state.taskForm.title = 'Repeat'
  state.taskForm.status = 'DONE'
  state.recurrenceEnabled = true
  state.createStepDrafts = [{ id: 1, title: ' Added ' }]
  state.createStepDraft = ' Unadded '
  await state.handleCreateTask()
  assert.equal(writes[0].url, '/api/task-recurrences')
  assert.deepEqual(writes[0].body.stepTitles, ['Added', 'Unadded'])
  assert.equal(Object.hasOwn(writes[0].body, 'status'), false)
  assert.deepEqual(writes.map(item => item.url), ['/api/task-recurrences', '/api/today/items/PERSONAL/11'])
  assert.equal(state.completionCandidate, null)
})

test('future and stopped rules with no task show distinct acknowledgements without manual writes', async t => {
  const writes = []
  let status = 'ACTIVE'
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) writes.push(url)
    if (url === '/api/task-recurrences') return reply({ rule: { ...rule, status }, task: null })
    return fallback(url)
  })
  const state = await mountApp(t)
  for (const value of ['ACTIVE', 'STOPPED']) {
    status = value
    state.taskForm.title = 'Future'
    state.recurrenceEnabled = true
    await state.handleCreateTask()
    if (value === 'ACTIVE') assert.match(state.successMessage, /下一次有效日期/)
    else assert.match(state.successMessage, /已停止/)
  }
  assert.deepEqual(writes, ['/api/task-recurrences', '/api/task-recurrences'])
})

test('Today team completion uses the shared group preview and stays on Today after confirmation', async t => {
  const calls = []
  const item = { ...task, kind: 'GROUP_TASK', groupId: 7, category: 'MANUAL' }
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    calls.push({ url, method: options.method })
    if (url.endsWith('/completion-preview')) return reply({ taskId: 11, unfinishedStepCount: 2 })
    return fallback(url)
  })
  const state = await mountApp(t)
  state.activeView = 'today'
  await state.completeTodayItem(item)
  assert.equal(state.completionCandidate.kind, 'TODAY_GROUP')
  assert.ok(calls.some(item => item.url === '/api/groups/7/tasks/11/completion-preview'))
  assert.equal(calls.some(item => item.method === 'PATCH'), false)
  await state.confirmTaskCompletion()
  assert.ok(calls.some(item => item.url === '/api/groups/7/tasks/11/status' && item.method === 'PATCH'))
  assert.equal(state.activeView, 'today')
  assert.equal(state.completionCandidate, null)
})

test('recurrence editing fetches the actual rule, not an edited occurrence', async t => {
  const writes = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) writes.push({ url, body: JSON.parse(options.body) })
    return reply(rule)
  })
  const { state } = mount(t, panelComponent, { task: { ...task, recurrenceRuleId: rule.id, title: 'Edited occurrence' } })
  await state.open()
  assert.equal(state.draft.title, 'Future template')
  assert.deepEqual(state.draft.steps, ['Template step'])
  state.pendingStep = 'Unadded template step'
  await state.save()
  assert.equal(writes[0].url, '/api/task-recurrences/8')
  assert.deepEqual(writes[0].body.stepTitles, ['Template step', 'Unadded template step'])
})

test('attaching recurrence to a DONE task never rewrites its status, due date or steps', async t => {
  const calls = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    calls.push({ url, method: options.method })
    if (options.method === 'POST') return reply({ rule, task: { ...task, status: 'DONE', recurrenceRuleId: rule.id } })
    return reply([{ title: 'Original step', completed: true }])
  })
  const { state } = mount(t, panelComponent, { task: { ...task, status: 'DONE' } })
  await state.open()
  await state.save()
  assert.deepEqual(calls.map(item => item.url), ['/api/tasks/11/steps', '/api/tasks/11/recurrence'])
  assert.equal(state.rule.id, rule.id)
})

test('late rule responses cannot overwrite a newly selected occurrence', async t => {
  let finish
  t.mock.method(globalThis, 'fetch', async () => new Promise(resolve => { finish = resolve }))
  const { state, props } = mount(t, panelComponent, { task: { ...task, recurrenceRuleId: rule.id } })
  const request = state.open()
  props.task = { ...task, id: 44, recurrenceRuleId: 99 }
  await nextTick()
  finish(reply(rule))
  await request
  assert.equal(state.rule, null)
  assert.equal(state.ready, false)
})

test('rule pause/resume/stop uses rule status endpoints and never rewrites an instance', async t => {
  const writes = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) {
      const body = JSON.parse(options.body)
      writes.push({ url, body })
      return reply({ ...rule, status: body.status })
    }
    return reply(rule)
  })
  const { state } = mount(t, panelComponent, { ruleId: rule.id })
  await state.open()
  await state.changeStatus('PAUSED')
  assert.equal(state.rule.status, 'PAUSED')
  await state.changeStatus('ACTIVE')
  assert.equal(state.rule.status, 'ACTIVE')
  await state.changeStatus('STOPPED')
  await state.changeStatus('ACTIVE')
  assert.equal(state.rule.status, 'STOPPED')
  assert.deepEqual(writes.map(item => item.body.status), ['PAUSED', 'ACTIVE', 'STOPPED'])
  assert.ok(writes.every(item => item.url === '/api/task-recurrences/8/status'))
})

test('a failed rule read cannot save a stale or empty template', async t => {
  const calls = []
  t.mock.method(globalThis, 'fetch', async (url, options) => { calls.push(options.method); return reply({ message: 'Unavailable' }, 500) })
  const { state } = mount(t, panelComponent, { ruleId: rule.id })
  await state.open()
  await state.save()
  assert.equal(state.ready, false)
  assert.match(state.error, /Unavailable/)
  assert.deepEqual(calls, [undefined])
})

test('Today clears yesterday immediately on rollover and rejects delayed previous-day responses', async t => {
  const user = ref(null)
  let plan
  const component = { setup() { plan = useToday(user); return {} } }
  const record = { ...task, kind: 'PERSONAL', category: 'MANUAL', manual: true }
  const fetch = t.mock.method(globalThis, 'fetch', async () => reply(today([record])))
  mount(t, component)
  user.value = { id: 1 }
  await settle()
  assert.equal(plan.data.value.records.length, 1)
  let finish
  fetch.mock.mockImplementation(async () => new Promise(resolve => { finish = resolve }))
  const request = plan.refresh()
  plan.clockDate.value = '2099-01-01'
  assert.deepEqual(plan.data.value.records, [])
  assert.equal(plan.data.value.remaining, 0)
  assert.equal(plan.current.value, false)
  finish(reply({ ...today([record]), date: '2000-01-01' }))
  await request
  assert.deepEqual(plan.data.value.records, [])
  assert.match(plan.error.value, /日期已变化/)
  assert.equal(plan.loading.value, false)
})

test('Today ignores stale requests after a newer load or account change and cleans timers', async t => {
  const user = ref(null)
  let plan
  const component = { setup() { plan = useToday(user); return {} } }
  let finish
  const fetch = t.mock.method(globalThis, 'fetch', async () => new Promise(resolve => { finish = resolve }))
  const previousIntervals = intervals.size
  mount(t, component)
  assert.equal(intervals.size, previousIntervals + 1)
  user.value = { id: 1 }
  fetch.mock.mockImplementation(async () => reply(today([{ ...task, kind: 'GROUP_STEP' }])))
  await plan.refresh()
  finish(reply(today([{ ...task, kind: 'PERSONAL' }])))
  await settle()
  assert.equal(plan.data.value.records[0].kind, 'GROUP_STEP')
  user.value = null
  assert.deepEqual(plan.data.value.records, [])
  assert.equal(plan.data.value.remaining, 0)
})
