/**
 * 模型参数（modelParam）前端处理工具。
 *
 * <p>模型容量等可调参数统一收在 `modelParam` 对象内，未填写表示「按后端模型注册表推断」。
 * 这里集中处理空值归一与展示，避免多个配置入口各写一份导致行为不一致。
 */

/** 单个 K 值归一：空值 / 非数字 / 非正数一律视为未配置（null）。 */
export function kTokensValue(value) {
  const k = Number(value)
  return Number.isFinite(k) && k > 0 ? Math.round(k) : null
}

/**
 * 把任意来源（接口返回 / 表单）的 modelParam 归一成干净对象。
 *
 * @returns 两个字段都为空时返回 null，避免把空对象提交给后端
 */
export function normalizeModelParam(param) {
  const source = param || {}
  const normalized = {
    maxInputKTokens: kTokensValue(source.maxInputKTokens),
    maxOutputKTokens: kTokensValue(source.maxOutputKTokens)
  }
  return normalized.maxInputKTokens || normalized.maxOutputKTokens ? normalized : null
}

/** 表单用的空白 modelParam：保证 v-model 始终有可写对象。 */
export function emptyModelParam() {
  return { maxInputKTokens: null, maxOutputKTokens: null }
}

/** 编辑/回填用：有值用归一后的对象，无值回退空白对象。 */
export function resolveModelParam(param) {
  return normalizeModelParam(param) || emptyModelParam()
}

/** 列表展示：未配置显示「自动」，已配置显示 `128K`。 */
export function formatKTokens(value) {
  const k = Number(value)
  if (!Number.isFinite(k) || k <= 0) return '自动'
  return `${Math.round(k)}K`
}
