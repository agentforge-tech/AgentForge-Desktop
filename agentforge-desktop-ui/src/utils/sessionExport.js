/**
 * 会话导出的文件名构造与 JSON 文本整理。
 *
 * 与 Electron 主进程 electron/export-file.mjs 保持同一套跨平台命名口径：
 *  - macOS 仅禁止 `/` 与 NUL；
 *  - Windows 额外禁止 <>:"/\|?* 与控制字符，结尾不能是点或空格，
 *    且 CON/PRN/AUX/NUL/COM1-9/LPT1-9 为保留设备名。
 * 浏览器模式没有 Electron 写文件能力时，由前端用同一文件名直接触发下载。
 */

const WINDOWS_RESERVED_NAME = /^(con|prn|aux|nul|com[1-9]|lpt[1-9])$/i
const MAX_STEM_BYTES = 180

function truncateByBytes(text, maxBytes) {
  let result = ''
  let bytes = 0
  for (const char of Array.from(String(text || ''))) {
    const size = new TextEncoder().encode(char).length
    if (bytes + size > maxBytes) break
    result += char
    bytes += size
  }
  return result
}

export function sanitizeExportFileName(rawName) {
  let name = String(rawName || '').trim() || 'session.json'
  // 仅保留最后一段，避免标题里带路径分隔符造成路径穿越
  name = name.split(/[\\/]/).filter(Boolean).pop() || 'session.json'
  name = name
    // eslint-disable-next-line no-control-regex
    .replace(/[\u0000-\u001f<>:"/\\|?*]/g, '_')
    .replace(/[. ]+$/g, '')
  if (!name) name = 'session.json'
  if (!/\.json$/i.test(name)) name = `${name}.json`
  const ext = name.slice(-5)
  let stem = name.slice(0, -5)
  if (WINDOWS_RESERVED_NAME.test(stem)) stem = `_${stem}`
  stem = truncateByBytes(stem, MAX_STEM_BYTES).replace(/[. ]+$/g, '')
  return `${stem || 'session'}${ext}`
}

/** 标题净化后若只剩占位下划线，视为无有效标题，改用 UUID。 */
function hasMeaningfulTitle(title) {
  const cleaned = String(title || '')
    // eslint-disable-next-line no-control-regex
    .replace(/[\u0000-\u001f<>:"/\\|?*]/g, '_')
    .replace(/[_\s.-]+/g, '')
  return cleaned.length > 0
}

/**
 * 会话导出文件名：`会话标题-会话UUID.json`。
 *
 * 用会话 UUID（ai_agent_memory.memory_id）兜底，保证即使标题为空或全部被净化也能稳定落盘，
 * 同时让导出的文件能直接对应回原始会话。
 */
export function resolveSessionExportFileName(title, sessionId) {
  const baseTitle = String(title || '').trim()
  const id = String(sessionId || '').trim()
  const parts = []
  if (baseTitle && hasMeaningfulTitle(baseTitle)) parts.push(baseTitle)
  if (id) parts.push(id)
  const joined = parts.join('-') || 'session'
  return sanitizeExportFileName(joined)
}

/**
 * 规范化待导出的 JSON 文本：
 *  - 内容本身是合法 JSON 时保持原始文本（保留 ai_agent_memory.content 的完整快照）；
 *  - 非法 JSON 时回退为 JSON 字符串，避免导出坏文件；
 *  - 统一补末尾换行，便于查看与 diff。
 */
export function normalizeExportJsonContent(content) {
  const raw = content == null ? '' : String(content)
  try {
    JSON.parse(raw)
    return raw.endsWith('\n') ? raw : `${raw}\n`
  } catch (_error) {
    return `${JSON.stringify(raw, null, 2)}\n`
  }
}
