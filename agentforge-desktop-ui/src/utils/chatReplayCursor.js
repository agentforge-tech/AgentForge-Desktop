// 快照是从 1 开始的完整前缀。旧版事件的分段与 SSE 不同，不能用数组长度猜测游标。
export function snapshotCursor(events) {
  let cursor = 0
  for (const event of events) {
    const seq = Number(event?.eventSeq)
    if (seq !== cursor + 1) return 0
    cursor = seq
  }
  return cursor
}

export function pendingApproval(messages) {
  const answer = [...messages].reverse().find(item => item.role === 'assistant')
  if (answer?.status !== 'waiting') return null
  return answer.parts.find(item => item.type === 'interrupt_card' && item.status === 'PENDING') || null
}

// 切回、重开和审批续传共用相同边界。只在首条回放事件到达时丢弃旧内容。
export function prepareReplay(answer, approval) {
  const cursor = approval ? Number(approval.eventSeq || 0) : answer.lastEventSeq
  if (cursor > 0 && answer.seenEventSeq.has(cursor)) {
    answer.lastEventSeq = cursor
    return false
  }
  answer.lastEventSeq = 0
  answer.seenEventSeq.clear()
  return true
}

export function resetReplayContent(answer) {
  answer.parts = []
  answer.content = ''
  answer.error = ''
  answer.previewArtifacts = []
  answer.contextUsage = null
  answer.status = 'running'
}
