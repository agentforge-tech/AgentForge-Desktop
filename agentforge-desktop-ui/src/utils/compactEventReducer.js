/**
 * 上下文压缩事件归一化。
 *
 * 后端 `compact` 事件按压缩阶段分三种类型：`compacting`（开始）、`compacted`（完成）、
 * `compact_failed`（失败），content 为 `CompactResult`。
 *
 * 展示策略：
 * - 调试模式（detailed=true）：压缩开始与结束保留为两条独立记录，便于对比压缩前后指标；
 * - 发布模式（detailed=false）：合并成一条记录原地更新状态，用户只看到"正在压缩 → 已完成"。
 */
export function isCompactEvent(event) {
  return Boolean(event && event.event === 'compact')
}

export function reduceCompactEvent(answer, event, detailed = false) {
  if (!answer || !Array.isArray(answer.parts)) return null
  const content = event && event.content && typeof event.content === 'object' ? event.content : {}
  // 触发来源用于区分"模型调用前压缩"与"工具结果截断"，同名记录不会互相覆盖。
  const trigger = content.trigger || 'model_call'
  const status = (event && event.type) || content.status || 'compacting'

  // 调试模式下压缩结束会另起一条记录，先把上一次"进行中"的标记为已结束。
  if (detailed && (status === 'compacted' || status === 'compact_failed')) {
    answer.parts.forEach((candidate) => {
      if (
        candidate.type === 'compact_notice' &&
        candidate.trigger === trigger &&
        candidate.status === 'compacting'
      ) {
        candidate.finished = true
      }
    })
  }

  let part = null
  for (let index = answer.parts.length - 1; index >= 0; index -= 1) {
    const candidate = answer.parts[index]
    if (!candidate || candidate.type !== 'compact_notice' || candidate.trigger !== trigger) continue
    if (detailed ? candidate.status === status : candidate.status === 'compacting') {
      part = candidate
      break
    }
  }
  if (!part) {
    part = { type: 'compact_notice', trigger, status: 'compacting' }
    answer.parts.push(part)
  }
  Object.assign(part, content, {
    type: 'compact_notice',
    trigger,
    status
  })
  return part
}
