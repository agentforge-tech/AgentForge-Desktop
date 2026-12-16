export const PREVIEW_TOOL_NAME = 'preview'

const IMAGE_EXTENSIONS = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg']
const OFFICE_EXTENSIONS = ['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx']
const CODE_EXTENSIONS = [
  'java', 'js', 'ts', 'tsx', 'jsx', 'vue', 'py', 'go', 'rs', 'sh', 'sql',
  'css', 'scss', 'json', 'yaml', 'yml', 'xml', 'html', 'htm'
]
const TEXT_EXTENSIONS = ['txt', 'log', 'csv']

export function baseName(target) {
  const value = String(target || '')
  return value.split(/[\\/]/).filter(Boolean).pop() || value
}

export function extensionOf(artifact) {
  const source = artifact || {}
  const declared = String(source.fileType || '').trim().toLowerCase().replace(/^\./, '')
  if (declared) return declared
  const name = String(source.path || source.name || '')
  const base = baseName(name)
  const dot = base.lastIndexOf('.')
  return dot > 0 && dot < base.length - 1 ? base.slice(dot + 1).toLowerCase() : ''
}

export function resolvePreviewKind(artifact) {
  const source = artifact || {}
  const declaredKind = String(source.previewKind || '').trim().toLowerCase()
  if (declaredKind) return declaredKind
  const type = String(source.type || '').trim().toLowerCase()
  if (type === 'folder') return 'folder'
  const fileType = extensionOf(source)
  if (fileType === 'html' || fileType === 'htm') return 'html'
  if (fileType === 'md' || fileType === 'markdown') return 'markdown'
  if (IMAGE_EXTENSIONS.includes(fileType)) return 'image'
  if (fileType === 'pdf') return 'pdf'
  if (OFFICE_EXTENSIONS.includes(fileType)) return 'office'
  if (TEXT_EXTENSIONS.includes(fileType)) return 'text'
  if (CODE_EXTENSIONS.includes(fileType)) return 'code'
  return 'unknown'
}

export function normalizePreviewArtifact(raw, fallbackIndex = 0) {
  if (!raw || !raw.path) return null
  const path = String(raw.path)
  const fileType = extensionOf(raw)
  const type = String(raw.type || '').trim().toLowerCase()
  const name = String(raw.name || '').trim() || baseName(path)
  const indexValue = Number(raw.index)
  const sizeValue = Number(raw.size)
  return {
    ...raw,
    index: Number.isFinite(indexValue) ? indexValue : fallbackIndex,
    name,
    path,
    fileType,
    type,
    previewKind: resolvePreviewKind({ ...raw, path, name, fileType, type }),
    size: Number.isFinite(sizeValue) && sizeValue > 0 ? sizeValue : 0
  }
}

export function normalizePreviewArtifacts(list) {
  const result = []
  const seen = new Set()
  ;(Array.isArray(list) ? list : []).forEach((item, index) => {
    const artifact = normalizePreviewArtifact(item, index)
    if (!artifact || seen.has(artifact.path)) return
    seen.add(artifact.path)
    result.push(artifact)
  })
  return result
}

/** 把本机绝对路径编码为 agentforge-preview://local/...，保留目录层级以支持 HTML 相对资源。 */
export function buildPreviewUrl(target) {
  const normalized = String(target || '').replace(/\\/g, '/')
  if (!normalized) return ''
  const encoded = normalized
    .split('/')
    .map((segment) => encodeURIComponent(segment))
    .join('/')
  return `agentforge-preview://local${normalized.startsWith('/') ? encoded : '/' + encoded}`
}

export function previewIconClass(artifact) {
  const kind = resolvePreviewKind(artifact)
  if (kind === 'image') return 'el-icon-picture-outline'
  if (kind === 'html') return 'el-icon-monitor'
  if (kind === 'folder') return 'el-icon-folder'
  if (kind === 'markdown' || kind === 'code' || kind === 'text') return 'el-icon-document'
  if (kind === 'pdf' || kind === 'office') return 'el-icon-document'
  return 'el-icon-document'
}

export function formatPreviewSize(size) {
  const value = Number(size || 0)
  if (!Number.isFinite(value) || value <= 0) return ''
  if (value < 1024) return `${value} B`
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`
  return `${(value / 1024 / 1024).toFixed(1)} MB`
}
