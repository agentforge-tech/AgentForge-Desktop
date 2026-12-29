import test from 'node:test'
import assert from 'node:assert/strict'
import {
  sanitizeExportFileName,
  buildUniqueExportPath
} from '../electron/export-file.mjs'
import {
  resolveSessionExportFileName,
  normalizeExportJsonContent
} from '../src/utils/sessionExport.js'

test('sanitizeExportFileName keeps the same result on macOS and Windows constraints', () => {
  assert.equal(sanitizeExportFileName('新增会话导出JSON文件-abc.json'), '新增会话导出JSON文件-abc.json')
  assert.equal(sanitizeExportFileName('a/b\\c:d*e?f"g<h>i|j.json'), 'c_d_e_f_g_h_i_j.json')
  assert.equal(sanitizeExportFileName('CON'), '_CON.json')
  assert.equal(sanitizeExportFileName('trailing dots...'), 'trailing dots.json')
  assert.equal(sanitizeExportFileName(''), 'session.json')
})

test('resolveSessionExportFileName always includes session uuid and .json suffix', () => {
  const fileName = resolveSessionExportFileName('对话标题', '2d7ace46-02d8-4d49-b242-bc56dd5277fd')
  assert.equal(fileName, '对话标题-2d7ace46-02d8-4d49-b242-bc56dd5277fd.json')
  // 标题全被净化时仍能以 UUID 落盘
  assert.equal(resolveSessionExportFileName('???', 'uuid-1'), 'uuid-1.json')
})

test('buildUniqueExportPath appends numeric suffix on conflicts', () => {
  const taken = new Set(['/tmp/demo.json', '/tmp/demo-1.json'])
  const target = buildUniqueExportPath('/tmp', 'demo.json', (candidate) => taken.has(candidate))
  assert.equal(target, '/tmp/demo-2.json')
})

test('normalizeExportJsonContent keeps valid JSON snapshot and wraps invalid JSON', () => {
  const raw = '[{"type":"SYSTEM","text":"hi"}]'
  assert.equal(normalizeExportJsonContent(raw), `${raw}\n`)
  const broken = 'not json'
  assert.equal(normalizeExportJsonContent(broken), `${JSON.stringify(broken, null, 2)}\n`)
})
