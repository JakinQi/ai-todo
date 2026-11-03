import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createRenderer, h, nextTick, reactive, ssrContextKey } from 'vue'
import { createServer } from 'vite'

let server
let component
const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {}, nextSibling() {} })

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
  const source = (await server.ssrLoadModule('/src/components/ai/AiAdvisor.vue')).default
  component = { ...source, render: () => null }
})
after(async () => { await server?.close() })

function mount(t, overrides = {}) {
  const props = reactive({ open: false, unfinishedCount: 4, ...overrides })
  const app = renderer.createApp({ render: () => h(component, props) })
  app.provide(ssrContextKey, { modules: new Set() })
  app.mount({})
  t.after(() => app.unmount())
  return { props, state: app._instance.subTree.component.setupState }
}

test('compact AI rail always previews the newest recommendation rather than an older selected conversation', t => {
  const { state } = mount(t, {
    advice: '1. An older plan', activeEntryId: 'older',
    history: [
      { id: 'latest', advice: 'Recommended next steps:\n1. Check the API regression tests\n2. Review mobile styles' },
      { id: 'older', advice: '1. An older plan' }
    ]
  })
  assert.equal(state.previewText, 'Check the API regression tests')
})

test('collapsed background planning reports progress and updates without reopening', async t => {
  const { props, state } = mount(t, { isSubmitting: true })
  assert.match(state.previewText, /正在整理/)
  props.isSubmitting = false
  props.advice = '1. Finish the smallest test first'
  await nextTick()
  assert.equal(state.previewText, 'Finish the smallest test first')
  assert.equal(props.open, false)
})

test('planning errors remain discoverable in the compact rail and survive reopening', async t => {
  const { props, state } = mount(t, { advice: '1. A previous recommendation', errorMessage: 'Service unavailable' })
  assert.match(state.previewText, /规划暂未完成/)
  props.open = true
  await nextTick()
  assert.equal(props.errorMessage, 'Service unavailable')
  props.errorMessage = ''
  await nextTick()
  assert.equal(state.previewText, 'A previous recommendation')
})
