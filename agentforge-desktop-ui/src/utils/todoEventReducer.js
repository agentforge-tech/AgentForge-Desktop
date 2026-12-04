export const TODO_PLAN_TOOL_NAME = 'todoplan'

const STATUS_KEYS = { 1: 'pending', 2: 'in_progress', 3: 'completed', 4: 'cancelled' }
const PRIORITY_KEYS = { 1: 'high', 2: 'medium', 3: 'low' }

function parseInputParams(value) {
  if (value && typeof value === 'object' && !Array.isArray(value)) return value
  if (typeof value !== 'string' || !value.trim()) return null
  try {
    const parsed = JSON.parse(value)
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : null
  } catch (_error) {
    return null
  }
}

/** 将已完成的 todoplan 工具卡片投影为只读的计划快照。 */
export function buildTodoCardPart(toolPart) {
  if (!toolPart || toolPart.toolName !== TODO_PLAN_TOOL_NAME) return null
  if (toolPart.description === '工具执行失败') return null
  const params = parseInputParams(toolPart.inputParams)
  if (!params || !Array.isArray(params.todos)) return null

  const todos = params.todos
    .filter((item) => item && typeof item.content === 'string' && item.content.trim())
    .map((item, index) => ({
      ...item,
      content: item.content.trim(),
      statusKey: STATUS_KEYS[Number(item.status)] || 'pending',
      priorityKey: PRIORITY_KEYS[Number(item.priority)] || 'low',
      originalIndex: index
    }))
    .sort((left, right) => Number(left.seq || 0) - Number(right.seq || 0) || left.originalIndex - right.originalIndex)
    .map(({ originalIndex, ...item }) => item)

  const summary = {
    total: todos.length,
    pending: todos.filter((item) => item.statusKey === 'pending').length,
    inProgress: todos.filter((item) => item.statusKey === 'in_progress').length,
    completed: todos.filter((item) => item.statusKey === 'completed').length,
    cancelled: todos.filter((item) => item.statusKey === 'cancelled').length
  }
  const thought = params.__thought || params._thought

  return {
    type: 'todo_card',
    visible: todos.length > 0,
    toolCallId: toolPart.toolCallId,
    thought: typeof thought === 'string' ? thought.trim() : '',
    todos,
    summary
  }
}
