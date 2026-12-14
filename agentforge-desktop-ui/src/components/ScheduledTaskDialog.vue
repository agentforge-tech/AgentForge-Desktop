<template>
  <el-dialog
    title="定时任务"
    :visible.sync="innerVisible"
    width="min(980px, calc(100vw - 48px))"
    top="7vh"
    custom-class="sched-dialog"
    append-to-body
    @open="loadTasks"
  >
    <div class="sched-toolbar">
      <div>
        <strong>当前 Agent 的定时任务</strong>
        <span>新建后即生效，任务会按照设定时间自动执行</span>
      </div>
      <el-button class="sched-create-button" type="primary" size="small" icon="el-icon-plus" @click="openCreate">
        新建任务
      </el-button>
    </div>

    <div v-loading="loading" class="sched-list">
      <div v-if="!loading && !tasks.length" class="sched-empty">
        <i class="el-icon-date" />
        <strong>暂无定时任务</strong>
        <span>点击右上角为当前 Agent 新建任务</span>
      </div>

      <div v-for="task in tasks" :key="task.id" class="sched-card">
        <div class="sched-card-main">
          <div class="sched-icon"><i class="el-icon-alarm-clock" /></div>
          <div class="sched-info">
            <div>
              <strong>{{ task.taskName || '未命名任务' }}</strong>
              <span v-if="isTaskFrozen(task)" class="sched-status-badge">已冻结</span>
            </div>
            <p>{{ task.pointDesc || '暂无任务描述' }}</p>
            <span><i class="el-icon-time" /> {{ cronText(task) }} · {{ executionTimeText(task) }}</span>
          </div>
        </div>
        <div class="sched-actions">
          <el-button type="text" size="mini" @click="openEdit(task)">编辑</el-button>
          <el-button type="text" size="mini" class="is-danger" @click="removeTask(task)">删除</el-button>
          <el-button
            type="text"
            size="mini"
            class="is-freeze"
            :loading="freezingId === task.id"
            @click="toggleFreeze(task)"
          >{{ isTaskFrozen(task) ? '恢复' : '冻结' }}</el-button>
          <el-button type="text" size="mini" class="is-link" @click="openInstances(task)">运行记录</el-button>
        </div>
      </div>
    </div>

    <div v-if="taskTotal > 0" class="sched-pagination">
      <el-pagination
        small
        background
        :current-page="taskPage.currentPage"
        :page-size="taskPage.pageSize"
        layout="total, prev, pager, next"
        :total="taskTotal"
        @current-change="handleTaskPageChange"
      />
    </div>

    <!-- 运行记录 -->
    <el-dialog
      :title="`历史运行记录${instanceTask ? ` · ${instanceTask.taskName || '未命名任务'}` : ''}`"
      :visible.sync="instancesVisible"
      width="min(960px, calc(100vw - 64px))"
      top="9vh"
      custom-class="sched-dialog"
      append-to-body
    >
      <div class="sched-instance-filter">
        <el-date-picker
          v-model="instanceTimeRange"
          type="datetimerange"
          value-format="yyyyMMddHHmmss"
          range-separator="至"
          start-placeholder="开始运行时间"
          end-placeholder="结束运行时间"
          clearable
          @change="handleInstanceTimeChange"
        />
      </div>
      <el-table
        v-loading="instancesLoading"
        :data="instances"
        height="430px"
        class="sched-instances-table"
        empty-text="暂无历史实例"
      >
        <el-table-column prop="jobName" label="实例名称" min-width="130" show-overflow-tooltip />
        <el-table-column prop="cycTime" label="运行时间" width="145" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template slot-scope="{ row }">
            <el-tag size="mini" :type="jobStatusType(row.status)">{{ row.statusDesc || '--' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="execStartTime" label="开始时间" width="135" show-overflow-tooltip />
        <el-table-column prop="execEndTime" label="结束时间" width="135" show-overflow-tooltip />
        <el-table-column label="操作" width="170" fixed="right">
          <template slot-scope="{ row }">
            <el-button v-if="canViewLog(row)" type="text" size="mini" @click="viewLogInfo(row)">查看运行结果</el-button>
            <el-button
              v-if="canRerun(row.status)"
              type="text"
              size="mini"
              class="is-link"
              :loading="rerunningId === row.id"
              @click="rerunInstance(row)"
            >重跑</el-button>
            <span v-if="!canViewLog(row) && !canRerun(row.status)" class="sched-op-placeholder">--</span>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="instanceTotal > 0" class="sched-pagination">
        <el-pagination
          background
          :current-page="instancePage.currentPage"
          :page-size="instancePage.pageSize"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          :total="instanceTotal"
          @size-change="handleInstanceSizeChange"
          @current-change="handleInstancePageChange"
        />
      </div>
    </el-dialog>

    <!-- 运行结果 -->
    <el-dialog
      title="运行结果"
      :visible.sync="logDialogVisible"
      width="min(760px, calc(100vw - 80px))"
      top="10vh"
      custom-class="sched-dialog"
      append-to-body
    >
      <div v-loading="logLoading" class="sched-log-content">
        <template v-if="parsedLogInfo">
          <div v-if="parsedLogInfo.sessionId" class="sched-log-meta">会话 ID：{{ parsedLogInfo.sessionId }}</div>
          <MarkdownView v-if="parsedLogInfo.res" :content="parsedLogInfo.res" mode="instant" />
          <pre v-else-if="rawLogInfo">{{ rawLogInfo }}</pre>
        </template>
        <pre v-else-if="rawLogInfo">{{ rawLogInfo }}</pre>
        <div v-else class="sched-log-empty">暂无运行结果</div>
      </div>
      <span slot="footer">
        <el-button @click="logDialogVisible = false">关闭</el-button>
      </span>
    </el-dialog>

    <!-- 新建 / 编辑 -->
    <el-dialog
      :title="form.id ? '编辑定时任务' : '新建定时任务'"
      :visible.sync="editorVisible"
      width="680px"
      top="5vh"
      custom-class="sched-dialog"
      append-to-body
      :close-on-click-modal="false"
    >
      <el-form label-position="top" :model="form" class="sched-form">
        <el-form-item label="任务名称" required>
          <el-input v-model="form.taskName" maxlength="100" show-word-limit placeholder="请输入任务名称" />
        </el-form-item>
        <el-form-item label="目标描述 / Prompt" required>
          <el-input
            v-model="form.pointDesc"
            type="textarea"
            :rows="7"
            maxlength="10000"
            show-word-limit
            placeholder="请输入需要 Agent 定时执行的完整任务描述"
          />
        </el-form-item>
        <el-form-item label="执行模型（可选）">
          <el-select
            v-model="form.modelId"
            class="full-width"
            clearable
            placeholder="默认模型（跟随 Agent 配置）"
          >
            <el-option
              v-for="m in models"
              :key="m.id"
              :label="m.name || m.modelName || String(m.id)"
              :value="m.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="工作空间（可选）">
          <WorkspacePicker
            :workspaces="workspaces"
            :selected-id="form.workspaceId"
            :locked="false"
            @select="onWorkspaceSelect"
            @clear="form.workspaceId = null"
            @created="onWorkspaceCreated"
          />
        </el-form-item>
        <el-form-item label="生效配置" required>
          <QuartzCronBuilder
            :key="cronKey"
            v-model="scheduleForm.conf"
            :show-preview="false"
            :show-generate-type="true"
            :user-friendly="true"
            :default-period="scheduleForm.displayType"
            :default-generate-type="scheduleForm.scheduleType === 1 ? 'now' : 'tPlusOne'"
            @change="handleCronChange"
          />
        </el-form-item>
      </el-form>
      <span slot="footer">
        <el-button @click="editorVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveTask(true)">确认</el-button>
      </span>
    </el-dialog>
  </el-dialog>
</template>

<script>
import QuartzCronBuilder from './QuartzCronBuilder.vue'
import WorkspacePicker from './WorkspacePicker.vue'
import MarkdownView from './MarkdownView.vue'
import {
  deleteAgentScheduleTask,
  getJobLogInfo,
  pageAgentScheduleTasks,
  pageScheduleJobs,
  pageScheduleTasks,
  rerunScheduleJob,
  submitScheduleTask,
  updateSubmittedScheduleType,
  upsertAgentScheduleTask
} from '../api/schedule'

const emptySchedule = () => ({ scheduleType: 1, cronType: 1, displayType: 'day', conf: '' })
const emptyForm = () => ({ id: null, taskName: '', pointDesc: '', modelId: null, workspaceId: null, frozen: false })

export default {
  name: 'ScheduledTaskDialog',
  components: { QuartzCronBuilder, MarkdownView, WorkspacePicker },
  props: {
    visible: { type: Boolean, default: false },
    aid: { type: String, default: '' },
    models: { type: Array, default: () => [] },
    workspaces: { type: Array, default: () => [] }
  },
  data() {
    return {
      tasks: [],
      taskTotal: 0,
      taskPage: { currentPage: 1, pageSize: 5 },
      loading: false,
      instancesVisible: false,
      instancesLoading: false,
      instances: [],
      instanceTotal: 0,
      instanceTask: null,
      instancePage: { currentPage: 1, pageSize: 10 },
      instanceTimeRange: [],
      rerunningId: null,
      logDialogVisible: false,
      logLoading: false,
      parsedLogInfo: null,
      rawLogInfo: '',
      editorVisible: false,
      saving: false,
      freezingId: null,
      form: emptyForm(),
      scheduleForm: emptySchedule(),
      cronKey: 0
    }
  },
  computed: {
    innerVisible: {
      get() { return this.visible },
      set(value) { this.$emit('update:visible', value) }
    }
  },
  methods: {
    isTaskFrozen(task) { return Number(task && task.scheduleType) === 1 },
    async loadTasks() {
      if (!this.aid) {
        this.tasks = []
        this.taskTotal = 0
        this.$emit('count-change', 0)
        return
      }
      this.loading = true
      try {
        const page = (await pageAgentScheduleTasks({ ...this.taskPage, aid: this.aid })) || {}
        this.tasks = page.data || []
        this.taskTotal = page.totalCount || 0
        this.taskPage.currentPage = page.currentPage || this.taskPage.currentPage
        this.$emit('count-change', this.taskTotal)
      } finally {
        this.loading = false
      }
    },
    handleTaskPageChange(page) {
      this.taskPage.currentPage = page
      this.loadTasks()
    },
    async openInstances(task) {
      this.instanceTask = task
      this.instancePage.currentPage = 1
      this.instanceTimeRange = []
      this.instancesVisible = true
      this.instances = []
      this.instanceTotal = 0
      this.instancesLoading = true
      try {
        const page = (await pageScheduleTasks({ currentPage: 1, pageSize: 1000, aid: this.aid })) || {}
        const submittedTask = (page.data || []).find((item) => Number(item.taskId) === Number(task.id))
        this.instanceTask = { ...task, submittedTaskId: submittedTask && submittedTask.id }
        if (submittedTask) await this.loadInstances()
      } finally {
        this.instancesLoading = false
      }
    },
    async loadInstances() {
      if (!this.instanceTask) return
      this.instancesLoading = true
      try {
        if (!this.instanceTask.submittedTaskId) {
          this.instances = []
          this.instanceTotal = 0
          return
        }
        const page = (await pageScheduleJobs({
          ...this.instancePage,
          aid: this.aid,
          taskId: this.instanceTask.submittedTaskId,
          startCycTime: this.instanceTimeRange && this.instanceTimeRange[0] ? this.instanceTimeRange[0] : undefined,
          endCycTime: this.instanceTimeRange && this.instanceTimeRange[1] ? this.instanceTimeRange[1] : undefined
        })) || {}
        this.instances = page.data || []
        this.instanceTotal = page.totalCount || 0
        this.instancePage.currentPage = page.currentPage || this.instancePage.currentPage
      } finally {
        this.instancesLoading = false
      }
    },
    handleInstanceSizeChange(size) {
      this.instancePage.pageSize = size
      this.instancePage.currentPage = 1
      this.loadInstances()
    },
    handleInstancePageChange(page) {
      this.instancePage.currentPage = page
      this.loadInstances()
    },
    handleInstanceTimeChange() {
      this.instancePage.currentPage = 1
      this.loadInstances()
    },
    canRerun(status) { return [5, 7, 8, 9].includes(Number(status)) },
    canViewLog(row) { return !!(row && ((row.execStartTime && row.execEndTime) || row.jobId)) },
    async viewLogInfo(row) {
      this.logDialogVisible = true
      this.logLoading = true
      this.parsedLogInfo = null
      this.rawLogInfo = ''
      try {
        this.rawLogInfo = (await getJobLogInfo(row.jobId)) || ''
        if (this.rawLogInfo) {
          try {
            const parsed = JSON.parse(this.rawLogInfo)
            if (parsed && typeof parsed === 'object') this.parsedLogInfo = parsed
          } catch (_) {
            // 非 JSON 日志按原文展示
          }
        }
      } finally {
        this.logLoading = false
      }
    },
    async rerunInstance(row) {
      try {
        await this.$confirm(`确认重跑实例「${row.jobName || row.jobId || '未命名实例'}」？`, '重跑确认', { type: 'warning' })
      } catch (_) {
        return
      }
      this.rerunningId = row.id
      try {
        await rerunScheduleJob(row.id)
        this.$message.success('已提交重跑')
        await this.loadInstances()
      } finally {
        this.rerunningId = null
      }
    },
    jobStatusType(status) {
      const value = Number(status)
      if (value === 5) return 'success'
      if ([6, 7, 9].includes(value)) return 'danger'
      if (value === 8) return 'warning'
      return 'info'
    },
    cronText(task) {
      const labels = {
        minute: '按分钟执行',
        hour: '按小时执行',
        day: '每天执行',
        week: '每周执行',
        month: '每月执行',
        custom: '已设置执行时间'
      }
      return labels[(task.scheduleConfObj || {}).displayType] || '已设置执行时间'
    },
    executionTimeText(task) {
      if (this.isTaskFrozen(task)) return '已冻结，恢复后继续执行'
      return task.nextExecutionTime ? `下次执行 ${task.nextExecutionTime}` : '暂无后续执行时间'
    },
    openCreate() {
      this.form = emptyForm()
      this.scheduleForm = emptySchedule()
      this.cronKey += 1
      this.editorVisible = true
    },
    openEdit(task) {
      let taskConf = {}
      if (task.taskConf) {
        try { taskConf = JSON.parse(task.taskConf) || {} } catch (_) { taskConf = {} }
      }
      const confModelId = task.modelId != null ? task.modelId : taskConf.modelId
      const confWorkspaceId = task.workspaceId != null ? task.workspaceId : taskConf.workspaceId
      this.form = {
        id: task.id,
        taskName: task.taskName || '',
        pointDesc: task.pointDesc || '',
        modelId: confModelId != null ? Number(confModelId) : null,
        workspaceId: confWorkspaceId != null ? Number(confWorkspaceId) : null,
        frozen: this.isTaskFrozen(task)
      }
      const conf = task.scheduleConfObj || {}
      this.scheduleForm = {
        scheduleType: conf.scheduleType != null ? conf.scheduleType : 1,
        cronType: conf.cronType != null ? conf.cronType : 1,
        displayType: conf.displayType || 'day',
        conf: conf.conf || ''
      }
      this.cronKey += 1
      this.editorVisible = true
    },
    onWorkspaceSelect(item) {
      this.form.workspaceId = item && item.id != null ? Number(item.id) : null
    },
    onWorkspaceCreated(item) {
      if (!item || item.id == null) return
      this.form.workspaceId = Number(item.id)
      this.$emit('workspace-created', item)
    },
    handleCronChange(value) {
      this.scheduleForm.conf = value.cron || ''
      this.scheduleForm.scheduleType = value.generateType === 'now' ? 1 : 0
      this.scheduleForm.displayType = value.period || 'day'
    },
    validate() {
      if (!this.form.taskName.trim()) {
        this.$message.warning('请输入任务名称')
        return false
      }
      if (!this.form.pointDesc.trim()) {
        this.$message.warning('请输入目标描述 / Prompt')
        return false
      }
      if (!this.scheduleForm.conf.trim()) {
        this.$message.warning('请配置生效周期')
        return false
      }
      return true
    },
    async saveTask(andSubmit) {
      if (!this.validate() || !this.aid) return
      this.saving = true
      try {
        const taskConf = { aid: this.aid, pointDesc: this.form.pointDesc.trim() }
        if (this.form.modelId != null && this.form.modelId !== '') {
          taskConf.modelId = Number(this.form.modelId)
        }
        if (this.form.workspaceId != null && this.form.workspaceId !== '') {
          taskConf.workspaceId = Number(this.form.workspaceId)
        }
        const id = await upsertAgentScheduleTask({
          id: this.form.id,
          aid: this.aid,
          taskName: this.form.taskName.trim(),
          taskConf: JSON.stringify(taskConf),
          scheduleType: this.form.frozen ? 1 : 0,
          scheduleConf: JSON.stringify(this.scheduleForm)
        })
        await updateSubmittedScheduleType(id, this.form.frozen ? 1 : 0)
        if (andSubmit) await submitScheduleTask(id)
        this.$message.success(andSubmit ? '定时任务已生效' : '任务保存成功')
        this.editorVisible = false
        await this.loadTasks()
      } finally {
        this.saving = false
      }
    },
    async toggleFreeze(task) {
      const frozen = this.isTaskFrozen(task)
      const action = frozen ? '恢复' : '冻结'
      try {
        await this.$confirm(`确认${action}任务「${task.taskName || '未命名任务'}」？`, `${action}确认`, {
          type: 'warning'
        })
      } catch (_) {
        return
      }
      this.freezingId = task.id
      try {
        await updateSubmittedScheduleType(task.id, frozen ? 0 : 1)
        this.$message.success(frozen ? '任务已恢复' : '任务已冻结')
        await this.loadTasks()
      } finally {
        this.freezingId = null
      }
    },
    async removeTask(task) {
      try {
        await this.$confirm(
          `确认删除任务「${task.taskName || '未命名任务'}」？今天尚未执行的安排会同步取消，历史执行记录会保留。`,
          '删除确认',
          { type: 'warning' }
        )
      } catch (_) {
        return
      }
      await deleteAgentScheduleTask(task.id)
      this.$message.success('删除成功')
      if (this.tasks.length === 1 && this.taskPage.currentPage > 1) this.taskPage.currentPage -= 1
      await this.loadTasks()
    }
  }
}
</script>

<style>
.sched-dialog {
  max-width: calc(100vw - 96px);
  border-radius: 14px;
  overflow: hidden;
}
.sched-dialog .el-dialog__header {
  padding: 16px 22px 10px;
  border-bottom: 1px solid #eef1f5;
}
.sched-dialog .el-dialog__title {
  font-weight: 700;
  color: #1f2937;
}
.sched-dialog .el-dialog__body {
  padding: 16px 22px 20px;
}

.sched-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}
.sched-toolbar > div {
  display: flex;
  flex-direction: column;
}
.sched-toolbar strong {
  color: #1f2937;
  font-size: 14px;
}
.sched-toolbar > div > span {
  margin-top: 4px;
  color: #6b7280;
  font-size: 11px;
}
.sched-create-button {
  height: 34px;
  padding: 0 16px !important;
  border-radius: 8px !important;
  font-size: 13px !important;
  font-weight: 600 !important;
  letter-spacing: 0.3px;
  color: #4f46e5 !important;
  background: #fff !important;
  border: 1px solid #dbe2f0 !important;
  box-shadow: none;
  transition: background-color 0.16s ease, border-color 0.16s ease, color 0.16s ease;
}
.sched-create-button:hover,
.sched-create-button:focus {
  color: #4338ca !important;
  background: #eef2ff !important;
  border-color: #c7d2fe !important;
  box-shadow: none;
  transform: none;
}
.sched-create-button:active {
  background: #e4e9ff !important;
  border-color: #bfcaf8 !important;
  color: #3730a3 !important;
  transform: none;
}
.sched-create-button i {
  margin-right: 4px;
  font-size: 13px;
  color: currentColor;
}

.sched-list {
  height: clamp(280px, 50vh, 420px);
  overflow: auto;
}
.sched-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 9px;
  padding: 13px 15px;
  background: #fff;
  border: 1px solid #eef1f5;
  border-radius: 10px;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.sched-card:hover {
  border-color: #dbe2ea;
  box-shadow: 0 4px 14px rgba(31, 41, 55, 0.05);
}
.sched-card-main {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}
.sched-icon {
  display: grid;
  width: 36px;
  height: 36px;
  flex: 0 0 36px;
  place-items: center;
  color: #3b82f6;
  background: #eff4ff;
  border-radius: 8px;
}
.sched-info {
  min-width: 0;
}
.sched-info > div {
  display: flex;
  align-items: center;
  gap: 7px;
}
.sched-info strong {
  overflow: hidden;
  color: #1f2937;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sched-info p {
  overflow: hidden;
  margin: 5px 0;
  color: #6b7280;
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sched-info > span {
  color: #9ca3af;
  font-size: 10px;
}
.sched-status-badge {
  display: inline-flex;
  height: 18px;
  flex: 0 0 auto;
  align-items: center;
  padding: 0 6px;
  color: #a56815;
  background: #fff7e7;
  border: 1px solid #ecd39e;
  border-radius: 9px;
  font-size: 9px;
  font-weight: 500;
  line-height: 16px;
}
.sched-actions {
  display: flex;
  flex: 0 0 auto;
}
.sched-actions .is-danger {
  color: #e07178;
}
.sched-actions .is-freeze {
  color: #d8a758;
}
.sched-actions .is-link {
  color: #3b82f6;
}
.sched-op-placeholder {
  color: #c0c4cc;
}
.sched-empty {
  display: flex;
  height: 100%;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  color: #9ca3af;
  border: 1px dashed #e5e7eb;
  border-radius: 10px;
}
.sched-empty i {
  font-size: 28px;
}
.sched-empty strong {
  margin-top: 10px;
  color: #6b7280;
}
.sched-empty span {
  margin-top: 5px;
  font-size: 11px;
}
.sched-pagination {
  display: flex;
  justify-content: flex-end;
  padding-top: 8px;
}
.sched-form .full-width,
.sched-form .el-select {
  width: 100%;
}
.sched-form .workspace-picker-shell {
  display: flex !important;
  width: 100% !important;
  max-width: none !important;
}
.sched-form .workspace-picker-shell .workspace-picker {
  width: 100% !important;
}
.sched-form {
  max-height: 67vh;
  overflow: auto;
  padding-right: 4px;
}
.sched-instance-filter {
  display: flex;
  margin-bottom: 14px;
}
.sched-instance-filter .el-date-editor {
  width: 390px;
}
.sched-log-content {
  min-height: 180px;
  max-height: 60vh;
  overflow: auto;
  font-size: 12px;
  line-height: 1.55;
}
.sched-log-content pre {
  margin: 0;
  padding: 11px;
  overflow: auto;
  font-size: 11.5px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
  background: #f7f8fa;
  border: 1px solid #eef1f5;
  border-radius: 7px;
}
.sched-log-meta {
  margin-bottom: 10px;
  padding: 7px 10px;
  color: #6b7280;
  background: #f7f8fa;
  border: 1px solid #eef1f5;
  border-radius: 7px;
  font-size: 11px;
}
.sched-log-empty {
  padding: 70px 0;
  text-align: center;
  color: #9ca3af;
}
</style>
