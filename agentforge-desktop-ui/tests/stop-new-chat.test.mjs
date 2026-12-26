import test, { after, afterEach } from 'node:test'
import assert from 'node:assert/strict'
import { createServer } from 'vite'

// 加载真实工作台组件方法，仅替换 HTTP 响应与页面副作用。
const vite = await createServer({
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true }
})
after(() => vite.close())
const { default: page } = await vite.ssrLoadModule('/src/pages/workbench/ChatWorkbench.vue')
const originalFetch = globalThis.fetch
globalThis.window = {}
afterEach(() => { globalThis.fetch = originalFetch })
after(() => { delete globalThis.window })

function ok(data) {
  return Response.json({ code: 0, data })
}

function deferred() {
  let resolve
  const promise = new Promise((r) => { resolve = r })
  return { promise, resolve }
}

function workbench() {
  const vm = {
    ...page.methods,
    sessionLoadVersion: 1,
    running: true,
    stopping: false,
    controller: null,
    messages: [{
      role: 'assistant',
      messageId: 1618,
      status: 'running',
      parts: [],
      startedAt: Date.now()
    }],
    draft: '',
    composerResources: [],
    pendingAppends: [],
    deferredAppends: [],
    topSessions: [],
    normalSessions: [],
    $refs: {},
    $nextTick: (fn) => (fn ? fn() : Promise.resolve()),
    $message: { warning() {}, error() {}, info() {}, success() {} }
  }
  for (const method of ['flushSessionContextUpdate', 'flushPreviewStateSave', 'closeSkillShortcut',
    'teardownCatchUp', 'resetAnchorNav', 'refreshModelSelection', 'commitAnchors',
    'requestBoardRefresh', 'revealSessionInSidebar', 'applySessionContext', 'resetScrollFollow',
    'measureNavigatorSize', 'settleBottom']) {
    vm[method] = () => {}
  }
  return vm
}

test('停止在途时新建会话，新会话不继承停止中旋转态且旧响应不回写', async () => {
  const vm = workbench()
  const gate = deferred()
  globalThis.fetch = async () => {
    await gate.promise
    return ok({ messageId: 1618, statusName: 'CANCELLED' })
  }
  const stopping = vm.stop()
  assert.equal(vm.stopping, true)

  vm.newChat()
  assert.equal(vm.running, false)
  assert.equal(vm.stopping, false)
  assert.deepEqual(vm.messages, [])

  gate.resolve()
  await stopping
  assert.equal(vm.stopping, false)
  assert.equal(vm.running, false)
  assert.deepEqual(vm.messages, [])
})

test('停止在途时切到另一会话，旧响应不关闭新会话的运行态', async () => {
  globalThis.fetch = async (url) => {
    const target = String(url)
    if (target.includes('/api/chat/tasks/stop')) {
      await gate.promise
      return ok({ messageId: 1618, statusName: 'CANCELLED' })
    }
    if (target.includes('/api/agent/session-messages/detail')) return ok([])
    if (target.includes('/api/agent/sessions/detail')) return ok(null)
    if (target.includes('/api/agent/sessions/preview/query')) return ok(null)
    return ok(null)
  }
  const gate = deferred()
  const vm = workbench()
  const stopping = vm.stop()
  assert.equal(vm.stopping, true)

  await vm.openSession({ id: 2, sessionId: 's-2', title: '新会话', modelId: null, workspaceId: null })
  assert.equal(vm.stopping, false)
  // 模拟新会话已处于运行中/待审批的重连态
  vm.running = true

  gate.resolve()
  await stopping
  assert.equal(vm.running, true)
  assert.equal(vm.stopping, false)
  assert.equal(vm.messages.length, 0)
})
