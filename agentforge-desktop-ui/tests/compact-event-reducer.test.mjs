import test from 'node:test'
import assert from 'node:assert/strict'
import { isCompactEvent, reduceCompactEvent } from '../src/utils/compactEventReducer.js'

function createAnswer() {
  return { parts: [] }
}

function compactEvent(type, content) {
  return { event: 'compact', type, content }
}

test('isCompactEvent only matches compact event', () => {
  assert.equal(isCompactEvent({ event: 'compact', type: 'compacting' }), true)
  assert.equal(isCompactEvent({ event: 'context', type: 'usage' }), false)
  assert.equal(isCompactEvent(null), false)
})

test('reduceCompactEvent merges compacting and compacted in publish mode', () => {
  const answer = createAnswer()
  reduceCompactEvent(
    answer,
    compactEvent('compacting', { trigger: 'model_call', beforeTokens: 1000 }),
    false
  )
  reduceCompactEvent(
    answer,
    compactEvent('compacted', {
      trigger: 'model_call',
      beforeTokens: 1000,
      afterTokens: 400,
      duration: 120
    }),
    false
  )
  assert.equal(answer.parts.length, 1)
  assert.equal(answer.parts[0].type, 'compact_notice')
  assert.equal(answer.parts[0].status, 'compacted')
  assert.equal(answer.parts[0].afterTokens, 400)
})

test('reduceCompactEvent keeps both records in debug mode', () => {
  const answer = createAnswer()
  reduceCompactEvent(
    answer,
    compactEvent('compacting', { trigger: 'model_call', beforeTokens: 1000 }),
    true
  )
  reduceCompactEvent(
    answer,
    compactEvent('compacted', { trigger: 'model_call', afterTokens: 400 }),
    true
  )
  assert.equal(answer.parts.length, 2)
  assert.equal(answer.parts[0].status, 'compacting')
  // 压缩前那条记录要标记为已结束，否则会一直转圈
  assert.equal(answer.parts[0].finished, true)
  assert.equal(answer.parts[1].status, 'compacted')
})

test('reduceCompactEvent keeps separate records per trigger', () => {
  const answer = createAnswer()
  reduceCompactEvent(answer, compactEvent('compacting', { trigger: 'model_call' }), false)
  reduceCompactEvent(answer, compactEvent('compacting', { trigger: 'tool_result' }), false)
  assert.equal(answer.parts.length, 2)
})

test('reduceCompactEvent records failure detail', () => {
  const answer = createAnswer()
  reduceCompactEvent(answer, compactEvent('compacting', { trigger: 'tool_result' }), false)
  reduceCompactEvent(
    answer,
    compactEvent('compact_failed', { trigger: 'tool_result', errorMessage: 'summary failed' }),
    false
  )
  assert.equal(answer.parts.length, 1)
  assert.equal(answer.parts[0].status, 'compact_failed')
  assert.equal(answer.parts[0].errorMessage, 'summary failed')
})
