import test from 'node:test'
import assert from 'node:assert/strict'
import {
  buildPreviewUrl,
  normalizePreviewArtifacts,
  resolvePreviewKind
} from '../src/utils/previewKind.js'
import {
  extractPreviewArtifacts,
  isPreviewEvent,
  mergePreviewArtifacts
} from '../src/utils/previewEventReducer.js'

test('buildPreviewUrl keeps directory hierarchy for relative html assets', () => {
  assert.equal(
    buildPreviewUrl('/Users/me/my dir/demo.html'),
    'agentforge-preview://local/Users/me/my%20dir/demo.html'
  )
  assert.equal(
    buildPreviewUrl('C:\\Users\\me\\demo.html'),
    'agentforge-preview://local/C%3A/Users/me/demo.html'
  )
})

test('resolvePreviewKind maps mainstream preview resources', () => {
  assert.equal(resolvePreviewKind({ path: '/tmp/a.html' }), 'html')
  assert.equal(resolvePreviewKind({ path: '/tmp/a.md' }), 'markdown')
  assert.equal(resolvePreviewKind({ path: '/tmp/a.png' }), 'image')
  assert.equal(resolvePreviewKind({ path: '/tmp/a.pdf' }), 'pdf')
  assert.equal(resolvePreviewKind({ path: '/tmp/a.js' }), 'code')
  assert.equal(resolvePreviewKind({ path: '/tmp/a.txt' }), 'text')
  assert.equal(resolvePreviewKind({ path: '/tmp/a.docx' }), 'office')
  assert.equal(resolvePreviewKind({ path: '/tmp/a.bin' }), 'unknown')
})

test('preview artifacts are normalized and deduplicated by path', () => {
  const list = normalizePreviewArtifacts([
    { path: '/tmp/demo.html', name: 'demo.html', type: 'html', size: 10 },
    { path: '/tmp/demo.html', name: 'duplicate.html', size: 20 },
    { path: '/tmp/image.png' }
  ])
  assert.equal(list.length, 2)
  assert.equal(list[0].previewKind, 'html')
  assert.equal(list[0].size, 10)
  assert.equal(list[1].previewKind, 'image')
})

test('preview event extraction and merge are idempotent', () => {
  const event = {
    event: 'preview',
    type: 'resource',
    content: [{ path: '/tmp/a.html', name: 'a.html', type: 'html' }]
  }
  assert.equal(isPreviewEvent(event), true)
  const artifacts = extractPreviewArtifacts(event)
  const merged = mergePreviewArtifacts(artifacts, extractPreviewArtifacts(event))
  assert.equal(merged.length, 1)
  assert.equal(merged[0].path, '/tmp/a.html')
  assert.equal(isPreviewEvent({ event: 'preview', type: 'other' }), false)
})
