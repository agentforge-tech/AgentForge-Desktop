import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import vm from 'node:vm'
import { fileURLToPath } from 'node:url'
import { createRequire } from 'node:module'
import { selectableModels } from '../src/utils/modelSelection.js'
const require = createRequire(import.meta.url)
const Vue = require('vue')
const { parse, compileTemplate } = require('vue/compiler-sfc')
const { transformSync } = require('esbuild')

function component(relative, mocks = {}) {
  const filename = fileURLToPath(new URL(relative, import.meta.url))
  const descriptor = parse({ source: fs.readFileSync(filename, 'utf8'), filename })
  const module = { exports: {} }
  const context = vm.createContext({
    module, exports: module.exports,
    require: name => mocks[name] || { default: {} },
    window: { dispatchEvent() {}, addEventListener() {}, removeEventListener() {} }, Event, CustomEvent,
    setInterval: () => 1, clearInterval() {}, console
  })
  vm.runInContext(transformSync(descriptor.script.content, { format: 'cjs' }).code, context)
  const options = module.exports.default
  const compiled = compileTemplate({ source: descriptor.template.content, filename })
  assert.deepEqual(compiled.errors, [])
  vm.runInContext(compiled.code + '\nmodule.exports = { render, staticRenderFns };', context)
  return { ...options, ...module.exports }
}
function renderedTags(instance) {
  const tags = []
  function visit(node) { if (!node) return; tags.push(node.tag); (node.children || []).forEach(visit) }
  visit(instance._render())
  return tags
}
function app(enabled, loader) {
  const conf = { loaded: true, enabled }
  const options = component('../src/App.vue', {
    './config/platform': {
      platformConf: conf,
      loadPlatformConf: loader || (async () => conf)
    },
    './components/account/AccountPanel.vue': { default: { render: h => h('div') } }
  })
  return new Vue({ ...options, mocks: {}, computed: { ...options.computed, isMac: () => false, isWorkbench: () => true } })
}
async function boot(instance) {
  await Promise.resolve()
  await Promise.resolve()
  await Vue.nextTick()
  await Vue.nextTick()
}
Vue.config.silent = true
Vue.prototype.$message = { error() {}, success() {} }

test('enabled package blocks all routed pages until login and after logout', async () => {
  const instance = app(true)
  await boot(instance)
  assert.equal(renderedTags(instance).includes('router-view'), false)
  instance.authenticated = true
  await Vue.nextTick()
  assert.equal(renderedTags(instance).includes('router-view'), true)
  instance.authenticated = false
  await Vue.nextTick()
  assert.equal(renderedTags(instance).includes('router-view'), false)
  instance.$destroy()
})
test('disabled package renders local workbench without the account component', async () => {
  const instance = app(false)
  await boot(instance)
  const tags = renderedTags(instance)
  assert.equal(tags.includes('router-view'), true)
  assert.equal(tags.some(tag => typeof tag === 'string' && tag.includes('AccountPanel')), false)
  instance.$destroy()
})
test('account config load failure falls back to the local workbench', async () => {
  const instance = app(true, async () => { throw new Error('offline') })
  await boot(instance)
  assert.equal(renderedTags(instance).includes('router-view'), true)
  instance.$destroy()
})
test('login completion unlocks the workbench and invalid status locks it again', async () => {
  let status = { loggedIn: false }
  const api = { status: async () => status, login: async () => ({ loggedIn: true, user: { username: 'alice' }, needsKey: false }), logout: async () => {} }
  const options = component('../src/components/account/AccountPanel.vue', {
    '../../api/account': api,
    '../../api/client': { setAccountToken() {}, clearAccountToken() {} }
  })
  const instance = new Vue(options)
  const states = []
  instance.$on('authentication-change', state => states.push(state))
  await Promise.resolve(); await Vue.nextTick()
  assert.equal(instance.checking, false)
  assert.equal(instance.account.loggedIn, false)
  await instance.login({ username: 'alice', password: 'password123' })
  assert.equal(instance.account.loggedIn, true)
  assert.equal(states.at(-1), true)
  api.status = async () => { throw new Error('账号已禁用') }
  await instance.refresh(false)
  assert.equal(instance.account.loggedIn, false)
  assert.equal(states.at(-1), false)
  instance.$destroy()
})
test('stale session validation cannot re-open workbench after logout', async () => {
  let resolveStatus
  const api = { status: () => new Promise(resolve => { resolveStatus = resolve }), logout: async () => {} }
  const instance = new Vue(component('../src/components/account/AccountPanel.vue', {
    '../../api/account': api,
    '../../api/client': { setAccountToken() {}, clearAccountToken() {} }
  }))
  await instance.logout()
  resolveStatus({ loggedIn: true, user: { username: 'alice' } })
  await Promise.resolve(); await Vue.nextTick()
  assert.equal(instance.account.loggedIn, false)
  instance.$destroy()
})
test('built-in models remain selectable for an Agent with legacy local-only bindings', () => {
  const models = [{ id: 1, source: 'LOCAL' }, { id: 2, source: 'LOCAL' }, { id: -7, source: 'PLATFORM' }]
  assert.deepEqual(selectableModels(models, [1]).map(m => m.id), [1, -7])
  assert.deepEqual(selectableModels(models, []).map(m => m.id), [1, 2, -7])
})
