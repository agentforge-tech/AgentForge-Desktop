import path from 'node:path'

/**
 * 会话导出文件的跨平台文件名处理。
 *
 * 独立成纯函数模块，便于单元测试覆盖 macOS / Windows 的命名差异：
 *  - macOS 仅禁止 `/` 与 NUL；
 *  - Windows 额外禁止 <>:"/\|?* 与控制字符，结尾不能是点或空格，
 *    且 CON/PRN/AUX/NUL/COM1-9/LPT1-9 为保留设备名。
 * 统一按两者交集净化，保证同一份导出在双平台都能落盘。
 */

export const DEFAULT_EXPORT_FILE_NAME = 'session.json'
const WINDOWS_RESERVED_NAME = /^(con|prn|aux|nul|com[1-9]|lpt[1-9])$/i
const MAX_STEM_BYTES = 180

function truncateByBytes(text, maxBytes) {
  let result = ''
  let bytes = 0
  for (const char of Array.from(String(text || ''))) {
    const size = Buffer.byteLength(char, 'utf8')
    if (bytes + size > maxBytes) break
    result += char
    bytes += size
  }
  return result
}

export function sanitizeExportFileName(rawName) {
  // 不用 path.basename：它在 POSIX 下不把 `\` 当分隔符，会导致同一标题在双平台结果不同。
  let name = String(rawName || '').trim() || DEFAULT_EXPORT_FILE_NAME
  name = name.split(/[\\/]/).filter(Boolean).pop() || DEFAULT_EXPORT_FILE_NAME
  name = name
    // 控制字符与 Windows 非法路径字符统一替换为下划线
    // eslint-disable-next-line no-control-regex
    .replace(/[\u0000-\u001f<>:"/\\|?*]/g, '_')
    .replace(/[. ]+$/g, '')
  if (!name) name = DEFAULT_EXPORT_FILE_NAME
  if (!/\.json$/i.test(name)) name = `${name}.json`
  const ext = name.slice(-5)
  let stem = name.slice(0, -5)
  if (WINDOWS_RESERVED_NAME.test(stem)) stem = `_${stem}`
  stem = truncateByBytes(stem, MAX_STEM_BYTES).replace(/[. ]+$/g, '')
  return `${stem || 'session'}${ext}`
}

/** 同名文件已存在时追加 -1、-2 后缀，避免覆盖用户之前导出的快照。 */
export function buildUniqueExportPath(directory, fileName, exists) {
  const hasFile = typeof exists === 'function' ? exists : () => false
  const first = path.join(directory, fileName)
  if (!hasFile(first)) return first
  const ext = fileName.slice(-5)
  const stem = fileName.slice(0, -5)
  for (let i = 1; i < 1000; i += 1) {
    const candidate = path.join(directory, `${stem}-${i}${ext}`)
    if (!hasFile(candidate)) return candidate
  }
  return path.join(directory, `${stem}-${Date.now()}${ext}`)
}
