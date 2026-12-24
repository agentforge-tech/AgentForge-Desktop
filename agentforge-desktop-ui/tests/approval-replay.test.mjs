import test, { after, afterEach } from 'node:test'
import assert from 'node:assert/strict'
import { createServer } from 'vite'
import { snapshotCursor } from '../src/utils/chatReplayCursor.js'

// 加载实际工作台和历史回放模块，保留 SSE 解码，仅替换 HTTP 响应和页面副作用。
const vite = await createServer({
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true }
})
after(() => vite.close())
const { replaySessionMessages } = await vite.ssrLoadModule('/src/utils/sessionReplay.js')
const { default: page } = await vite.ssrLoadModule('/src/pages/workbench/ChatWorkbench.vue')
const originalFetch = globalThis.fetch
globalThis.window = {}
afterEach(() => { globalThis.fetch = originalFetch })
after(() => { delete globalThis.window })

function interrupt(type, eventSeq, batchId = 'A') {
  return { event: 'interrupt', type: 'interrupt_' + type, eventSeq, content: { batchId } }
}

function workbench(status, events) {
  const messages = replaySessionMessages([{ roleType: 2, id: 1618, status, events: JSON.stringify(events) }])
  const vm = { ...page.methods, messages, controller: new AbortController() }
  for (const method of ['requestBoardRefresh', 'beginCatchUp', 'noteCatchUpEvent', 'scroll',
    'scheduleAnchorSync', 'restoreDeferredAppends', 'settleAnswer', 'loadSessions', 'notifyTaskDone']) {
    vm[method] = () => {}
  }
  vm.isCatchUp = () => false
  Object.defineProperty(vm, 'activeInterrupt', { get: page.computed.activeInterrupt })
  return vm
}

function stream(events) {
  return new Response(events.map(({eventSeq, ...event}) =>
    'id: ' + eventSeq + '\ndata: ' + JSON.stringify(event) + '\n\n').join(''),
  { headers: { 'content-type': 'text/event-stream' } })
}

test('切回无序号快照，从零重建且同一事件只渲染一次', async () => {
  const text = { event: 'think', type: 'text', content: 'before' }
  const vm = workbench(2, [text, interrupt('requested')])
  const urls = []
  globalThis.fetch = async url => {
    urls.push(url)
    return stream([{ ...text, eventSeq: 1 }, { ...text, eventSeq: 1 }, interrupt('requested', 2)])
  }
  await vm.consumeTask(vm.messages[0], undefined, vm.controller, true)
  assert.deepEqual(urls, ['/api/chat/tasks/stream?messageId=1618&afterSeq=0'])
  assert.deepEqual(vm.messages[0].parts.map(p => p.type), ['think', 'interrupt_card'])
  assert.equal(vm.messages[0].parts[0].content, 'before')
  assert.equal(vm.activeInterrupt.eventSeq, 2)
})

test('重新打开待审批任务，按请求序号续传，保留下一次真实审批', async () => {
  const vm = workbench(8, [interrupt('requested', 1)])
  const old = vm.controller
  const urls = []
  globalThis.fetch = async url => {
    urls.push(url)
    return url.endsWith('/resume') ? Response.json({ messageId: 1618 }) :
      stream([interrupt('resuming', 2), interrupt('resumed', 3), interrupt('requested', 4, 'B')])
  }
  await vm.submitInterrupt({ batchId: 'A', responses: [] })
  assert.ok(old.signal.aborted)
  assert.equal(urls.length, 2)
  assert.match(urls[1], /afterSeq=1$/)
  assert.equal(vm.messages[0].parts[0].status, 'COMPLETED')
  assert.equal(vm.activeInterrupt.batchId, 'B')
  assert.equal(vm.activeInterrupt.eventSeq, 4)
})

test('重开运行中的会话，从已恢复快照继续接收新增事件', async () => {
  const vm = workbench(2, [interrupt('requested', 1), interrupt('resuming', 2)])
  const answer = vm.messages[0]
  const previous = answer.parts[0]
  const urls = []
  globalThis.fetch = async url => {
    urls.push(url)
    return stream([interrupt('resumed', 3), {event: 'resp_end', eventSeq: 4}])
  }
  await vm.consumeTask(answer, undefined, vm.controller, true)
  assert.match(urls[0], /afterSeq=2$/)
  assert.equal(answer.parts[0], previous)
  assert.equal(previous.status, 'COMPLETED')
  assert.equal(answer.status, 'success')
  assert.equal(vm.activeInterrupt, null)
})

test('切换期间旧流迟到，不清空旧记录也不接管新会话', async () => {
  const vm = workbench(2, [interrupt('requested')])
  const original = vm.messages[0].parts
  globalThis.fetch = async () => {
    vm.controller = new AbortController()
    return stream([interrupt('requested', 1, 'stale')])
  }
  await vm.consumeTask(vm.messages[0], undefined, vm.controller, true)
  assert.equal(vm.messages[0].parts, original)
  assert.equal(vm.messages[0].lastEventSeq, 0)
})

test('终态的历史请求不能阻塞输入', () => {
  for (const status of [3, 4, 5, 6]) {
    assert.equal(workbench(status, [interrupt('requested')]).activeInterrupt, null)
  }
})

test('缺序号、重复和不连续快照均不能从最大序号续传', () => {
  for (const list of [[1, undefined], [1, 1], [1, 3], [2]]) {
    assert.equal(snapshotCursor(list.map(eventSeq => ({ eventSeq }))), 0)
  }
})

test('审批提交失败保留待办，已受理后的订阅失败不重新弹卡', async () => {
  for (const accepted of [false, true]) {
    const vm = workbench(8, [interrupt('requested', 1)])
    globalThis.fetch = async () => accepted ? Response.json({ messageId: 1618 }) :
      new Response('rejected', { status: 400 })
    vm.consumeTask = async () => { throw new Error('stream failure') }
    await vm.submitInterrupt({ batchId: 'A', responses: [] })
    assert.equal(vm.messages[0].status, accepted ? 'error' : 'waiting')
    assert.equal(Boolean(vm.activeInterrupt), !accepted)
  }
})

test('审批提交期间切换会话，旧请求返回后不再续流', async () => {
  const vm = workbench(8, [interrupt('requested', 1)])
  let calls = 0
  globalThis.fetch = async () => {
    calls++
    vm.controller.abort()
    vm.controller = new AbortController()
    return Response.json({ messageId: 1618 })
  }
  await vm.submitInterrupt({ batchId: 'A', responses: [] })
  assert.equal(calls, 1)
})
