import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { setImmediate } from 'node:timers/promises'
import { createRenderer, h, nextTick, reactive, ssrContextKey } from 'vue'
import { createServer } from 'vite'

let server
let component
const originals = {}
const intervals = new Map()
const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {}, nextSibling() {} })
const result = { taskId: 11, blocked: true, prerequisites: [{ taskId: 10, title: 'API', status: 'TODO', blocking: true, reason: 'wait API' }], dependents: [{ taskId: 12, title: 'QA', status: 'TODO', distance: 1, blocked: true }] }
function reply(data, status = 200) { return new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } }) }
async function settle() { await nextTick(); await setImmediate(); await nextTick() }

before(async () => {
  for (const key of ['window', 'document', 'localStorage']) originals[key] = globalThis[key]
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
  component = (await server.ssrLoadModule('/src/components/groups/GroupTaskDependencies.vue')).default
  globalThis.window = new EventTarget()
  Object.assign(window, { setTimeout, clearTimeout, setInterval: callback => { const id = Symbol(); intervals.set(id, callback); return id }, clearInterval: id => intervals.delete(id) })
  globalThis.document = new EventTarget()
  document.hidden = false
  globalThis.localStorage = { getItem: () => null }
})
after(async () => {
  await server.close()
  for (const key of Object.keys(originals)) {
    if (originals[key] === undefined) delete globalThis[key]
    else globalThis[key] = originals[key]
  }
})
function mount(t, overrides = {}) {
  const props = reactive({ groupId: 1, taskId: 11, canManage: true, readonly: false, ...overrides })
  const summaries = [], changes = [], opened = []
  const view = { ...component, render: () => null }
  const app = renderer.createApp({ render: () => h(view, { ...props, onSummary: item => summaries.push(item), onChanged: () => changes.push(true), onOpenTask: item => opened.push(item) }) })
  app.provide(ssrContextKey, { modules: new Set() })
  app.mount({})
  t.after(() => app.unmount())
  return { props, state: app._instance.subTree.component.setupState, summaries, changes, opened }
}

test('dependency details load for members and archived groups but cannot be edited', async t => {
  const calls = []
  t.mock.method(globalThis, 'fetch', async (url, options) => { calls.push({ url, method: options.method }); return reply(result) })
  for (const override of [{ canManage: false }, { readonly: true }]) {
    const { state, summaries } = mount(t, override)
    await settle()
    assert.equal(state.data.blocked, true)
    assert.equal(state.editable, false)
    state.selected = { id: 20 }
    await state.save()
    await state.remove(result.prerequisites[0])
    assert.equal(summaries.length, 1)
  }
  assert.equal(calls.some(call => call.method), false)
})

test('candidate lookup is paginated and excludes self and existing predecessors', async t => {
  const calls = []
  t.mock.method(globalThis, 'fetch', async url => {
    calls.push(url)
    if (url.includes('?')) return reply({ records: [{ id: 11 }, { id: 10 }, { id: 20, title: 'Next' }], page: 1, total: 3, pages: 2 })
    return reply(result)
  })
  const { state } = mount(t)
  await settle()
  await state.openEditor()
  assert.deepEqual(state.candidates.map(item => item.id), [20])
  assert.equal(state.pages, 2)
  assert.match(calls.at(-1), /page=1&size=10/)
  state.keyword = ' API '
  await state.search(2)
  assert.match(calls.at(-1), /keyword=API/)
  assert.equal(state.page, 2)
})

test('failed candidate searches clear old pages while retaining the search text', async t => {
  const fetch = t.mock.method(globalThis, 'fetch', async url => url.includes('?')
    ? reply({ records: [{ id: 20, title: 'Candidate' }], total: 25, pages: 3 }) : reply(result))
  const { state } = mount(t)
  await settle()
  state.keyword = 'API'
  await state.search(3)
  assert.equal(state.pages, 3)
  fetch.mock.mockImplementation(async () => reply({ message: 'Search unavailable' }, 500))
  await state.search(3)
  assert.deepEqual(state.candidates, [])
  assert.equal(state.page, 1)
  assert.equal(state.pages, 1)
  assert.equal(state.keyword, 'API')
  assert.match(state.searchError, /Search unavailable/)
})

test('background dependency refresh preserves a deliberately collapsed section', async t => {
  const fetch = t.mock.method(globalThis, 'fetch', async () => reply(result))
  const { state } = mount(t)
  await settle()
  assert.equal(state.expanded, true)
  assert.equal(state.blockingCount, 1)
  state.expanded = false
  fetch.mock.mockImplementation(async () => reply({ ...result, blocked: false, prerequisites: [] }))
  await state.load()
  assert.equal(state.expanded, false)
  assert.equal(state.blockingCount, 0)
  await state.openEditor()
  assert.equal(state.expanded, true)
})

test('saving sends one dependency with its reason and does not update task status', async t => {
  const writes = []
  let finish
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) { writes.push({ url, method: options.method, body: JSON.parse(options.body) }); return new Promise(resolve => { finish = resolve }) }
    return reply(result)
  })
  const { state, changes } = mount(t)
  await settle()
  state.choose({ id: 20, title: 'Next' })
  state.reason = ' Wait for contract '
  const pending = state.save()
  await state.save()
  assert.equal(writes.length, 1)
  finish(new Response(null, { status: 204 }))
  await pending
  assert.deepEqual(writes, [{ url: '/api/groups/1/tasks/11/dependencies/20', method: 'PUT', body: { reason: 'Wait for contract' } }])
  assert.equal(state.saving, false)
  assert.equal(state.selected, null)
  assert.equal(changes.length, 1)
})

test('cycle errors retain the selected prerequisite and reason for correction', async t => {
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) return reply({ message: '该依赖会形成循环' }, 409)
    return reply(result)
  })
  const { state, changes } = mount(t)
  await settle()
  state.choose({ id: 12, title: 'QA' })
  state.reason = 'wait'
  await state.save()
  assert.match(state.error, /形成循环/)
  assert.equal(state.selected.id, 12)
  assert.equal(state.reason, 'wait')
  assert.equal(state.saving, false)
  assert.equal(changes.length, 0)
})

test('removal targets just the edge and direct or indirect navigation opens the original task', async t => {
  const writes = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method) { writes.push({ url, method: options.method }); return new Response(null, { status: 204 }) }
    return reply(result)
  })
  const { state, opened } = mount(t)
  await settle()
  state.openTask(result.prerequisites[0])
  state.openTask(result.dependents[0])
  assert.deepEqual(opened, [{ id: 10 }, { id: 12 }])
  await state.remove(result.prerequisites[0])
  assert.deepEqual(writes, [{ url: '/api/groups/1/tasks/11/dependencies/10', method: 'DELETE' }])
})

test('polling clears a resolved blocking hint without any mutation request', async t => {
  const calls = []
  const fetch = t.mock.method(globalThis, 'fetch', async (url, options) => { calls.push(options.method); return reply(result) })
  const previous = new Set(intervals.keys())
  const { state, summaries } = mount(t)
  await settle()
  const check = intervals.get([...intervals.keys()].find(id => !previous.has(id)))
  fetch.mock.mockImplementation(async () => reply({ ...result, blocked: false, prerequisites: [{ ...result.prerequisites[0], status: 'DONE', blocking: false }] }))
  check()
  await settle()
  assert.equal(state.data.blocked, false)
  assert.equal(summaries.at(-1).blocked, false)
  assert.deepEqual(calls, [undefined])
})

test('late dependency responses and writes cannot overwrite a newly selected task', async t => {
  let finish
  const fetch = t.mock.method(globalThis, 'fetch', async () => new Promise(resolve => { finish = resolve }))
  const { state, props, changes } = mount(t)
  const firstRead = finish
  fetch.mock.mockImplementation(async () => reply({ ...result, taskId: 22, blocked: false }))
  props.taskId = 22
  await settle()
  firstRead(reply(result))
  await settle()
  assert.equal(state.data.taskId, 22)
  state.choose({ id: 20 })
  fetch.mock.mockImplementation(async () => new Promise(resolve => { finish = resolve }))
  const write = state.save()
  const finishWrite = finish
  props.taskId = 33
  fetch.mock.mockImplementation(async () => reply({ ...result, taskId: 33 }))
  await settle()
  finishWrite(new Response(null, { status: 204 }))
  await write
  assert.equal(state.data.taskId, 33)
  assert.equal(changes.length, 0)
  assert.equal(state.saving, false)
})
