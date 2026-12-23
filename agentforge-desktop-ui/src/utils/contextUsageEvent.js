export function isContextUsageEvent(event) {
  return Boolean(event && event.event === 'context' && event.type === 'usage')
}

export function extractContextUsage(event) {
  const content = event && event.content
  if (!content || typeof content !== 'object') return null
  const tokens = Number(content.tokens)
  if (!Number.isFinite(tokens)) return null
  const percent = Number(content.cacheUsedPercent)
  const maxContextTokens = Number(content.maxContextTokens)
  const contextUsedPercent = Number(content.contextUsedPercent)
  return {
    tokens: Math.max(0, Math.round(tokens)),
    maxContextTokens:
      Number.isFinite(maxContextTokens) && maxContextTokens > 0 ? Math.round(maxContextTokens) : 0,
    contextUsedPercent:
      Number.isFinite(contextUsedPercent) && contextUsedPercent >= 0
        ? Math.max(0, Math.min(100, Math.round(contextUsedPercent)))
        : null,
    cacheUsedPercent: Number.isFinite(percent)
      ? Math.max(0, Math.min(100, Math.round(percent)))
      : 0,
    step: Number(content.step) || 0
  }
}
