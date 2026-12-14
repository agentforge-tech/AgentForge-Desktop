import { post, request } from './client'

// 定时任务接口复用 agentforge-service-schedule 的公共 Controller（响应码为 200，已在 client.js 兼容）。

export function pageAgentScheduleTasks(data) {
  return post('/api/schedule/agent-task/page', data)
}

export function upsertAgentScheduleTask(data) {
  return post('/api/schedule/agent-task/upsert', data)
}

export function deleteAgentScheduleTask(id) {
  return post(`/api/schedule/agent-task/delete/${id}`)
}

export function pageScheduleTasks(data) {
  return post('/api/schedule/task/page', data)
}

export function submitScheduleTask(taskId) {
  return post(`/api/schedule/task/submit/${taskId}`)
}

export function updateSubmittedScheduleType(taskId, scheduleType) {
  return request(`/api/schedule/task/schedule-type/${taskId}?scheduleType=${scheduleType}`, {
    method: 'POST'
  })
}

export function pageScheduleJobs(data) {
  return post('/api/schedule/job/page', data)
}

export function rerunScheduleJob(id) {
  return post('/api/schedule/job/rerun', { id })
}

export function getJobLogInfo(jobId) {
  return request(`/api/schedule/job/log/${jobId}`, { method: 'GET' })
}
