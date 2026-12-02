<template>
  <div class="interrupt-step" :class="{ 'is-compact-step': compact }">
    <div class="interrupt-question__lead">
      <label class="approval-command-title">是否运行 Agent 执行以下命令</label>
      <span class="interrupt-question__type is-approval">审批</span>
    </div>

    <div class="bash-command-panel">
      <pre>{{ command }}</pre>
    </div>

    <el-radio-group :value="action" @input="selectAction">
      <el-radio class="approval-option approval-option--approve" label="APPROVE_ONCE">允许</el-radio>
      <el-radio class="approval-option approval-option--reject" label="REJECT">拒绝</el-radio>
    </el-radio-group>
  </div>
</template>

<script>
export default {
  name: 'BashPermissionApprovalStep',
  props: {
    item: { type: Object, required: true },
    action: { type: String, default: '' },
    compact: { type: Boolean, default: false }
  },
  computed: {
    rawArguments() {
      const tool = this.item?.toolRequest || {}
      const payload = this.item?.payload || {}
      const value =
        tool.arguments ?? tool.inputParams ?? payload.arguments ?? payload.inputParams
      if (value === null || value === undefined || value === '') return ''
      return typeof value === 'string' ? value : JSON.stringify(value)
    },
    command() {
      if (!this.rawArguments) return '无参数'
      try {
        const parsed = JSON.parse(this.rawArguments)
        if (parsed && typeof parsed.command === 'string') return parsed.command
      } catch (_error) {
        // Some tool adapters may already provide the command as plain text.
      }
      return this.rawArguments
    }
  },
  methods: {
    selectAction(action) { this.$emit('update', action) }
  }
}
</script>

<style scoped>
.interrupt-step { display: flex; flex-direction: column; gap: 6px; }
.interrupt-question__lead { display: flex; align-items: flex-start; gap: 8px; }
.interrupt-question__lead > label { flex: 1; min-width: 0; color: var(--interrupt-title, #303746); font-size: 13px; font-weight: 600; line-height: 1.45; }
.interrupt-question__type { flex: 0 0 auto; margin-top: 2px; padding: 0 6px; border: 1px solid #dedfff; border-radius: 999px; background: #f3f4ff; color: #5b5bd6; font-size: 10px; font-weight: 600; line-height: 15px; letter-spacing: .3px; }
.interrupt-question__type.is-approval { border-color: #dedfff; background: #f3f4ff; color: #5b5bd6; }

.bash-command-panel { box-sizing: border-box; min-height: 30px; max-height: 96px; padding: 6px 8px; border: 1px solid #e4e8ef; border-radius: 7px; background: #fafbfc; overflow-y: auto; overflow-x: hidden; }
.bash-command-panel pre { margin: 0; color: #667085; font-size: 11px; font-family: Consolas, Monaco, monospace; line-height: 1.5; white-space: pre-wrap; word-break: break-word; overflow-wrap: anywhere; }

.interrupt-step .el-radio-group { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px 10px; width: 100%; }
.interrupt-step .el-radio { display: flex; align-items: center; box-sizing: border-box; min-width: 0; min-height: 32px; margin: 0; padding: 5px 9px; border: 1px solid #e4e8ef; border-radius: 7px; background: #fff; white-space: normal; font-size: 12.5px; line-height: 17px; transition: border-color .16s ease, background .16s ease, box-shadow .16s ease; }
.interrupt-step .el-radio:hover { border-color: var(--interrupt-border-hover, #c9c8f3); background: #f8f8ff; }
.interrupt-step .el-radio.is-checked { border-color: #8f91df; background: var(--interrupt-selected, #eef2ff); box-shadow: inset 0 0 0 1px rgba(79, 70, 229, .12); }
.interrupt-step .approval-option--reject:hover { border-color: #e4aaa2; background: #fff7f5; }
.interrupt-step .approval-option--reject.is-checked { border-color: #e4aaa2; background: #fff7f5; box-shadow: inset 0 0 0 1px rgba(198, 107, 96, .12); }
.interrupt-step ::v-deep .el-radio__label { padding-left: 7px; font-size: 12.5px; line-height: 17px; }
.interrupt-step ::v-deep .el-radio.is-checked .el-radio__label { color: var(--interrupt-primary, #4f46e5); font-weight: 500; }
.interrupt-step ::v-deep .approval-option--reject.is-checked .el-radio__label { color: var(--interrupt-danger, #c66b60); }
.interrupt-step ::v-deep .el-radio__inner { border-color: #cfd6e3; }
.interrupt-step ::v-deep .el-radio__input.is-checked .el-radio__inner { border-color: var(--interrupt-primary, #4f46e5); background: var(--interrupt-primary, #4f46e5); }
.interrupt-step ::v-deep .approval-option--reject .el-radio__input.is-checked .el-radio__inner { border-color: var(--interrupt-danger, #c66b60); background: var(--interrupt-danger, #c66b60); }

.is-compact-step { gap: 7px; }
.is-compact-step .bash-command-panel { min-height: 28px; max-height: 76px; padding: 5px 7px; }
.is-compact-step .bash-command-panel pre { font-size: 10px; }
.is-compact-step .interrupt-question__type { margin-top: 3px; }
.is-compact-step .el-radio { padding: 5px 8px; font-size: 12px; }
.is-compact-step ::v-deep .el-radio__label { font-size: 12px; }

@media (max-width: 520px) {
  .interrupt-step .el-radio-group { grid-template-columns: 1fr; }
}
</style>
