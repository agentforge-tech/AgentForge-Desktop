<template>
  <aside class="plan-side-panel" :class="{ 'is-collapsed': !open }" aria-label="任务计划">
    <button
      type="button"
      class="plan-panel-head"
      :aria-expanded="String(open)"
      :aria-label="headTitle"
      :title="headTitle"
      @click="toggle"
    >
      <template v-if="open">
        <span class="plan-panel-title">计划</span>
        <span v-if="summary.total" class="plan-panel-progress">{{ summary.completed }}/{{ effectiveTotal }}</span>
        <i class="el-icon-arrow-down plan-panel-chevron open"></i>
      </template>
      <i v-else class="el-icon-tickets plan-panel-collapsed-icon" aria-hidden="true"></i>
    </button>
    <p v-if="open && !todos.length" class="plan-panel-empty">暂无任务计划</p>
    <ol v-show="open && todos.length" class="plan-panel-list">
      <li
        v-for="(item, index) in todos"
        :key="`${item.seq}-${index}`"
        class="plan-panel-item"
        :class="`plan-panel-item--${item.statusKey}`"
      >
        <span class="plan-panel-status" aria-hidden="true">
          <i v-if="item.statusKey === 'completed'" class="el-icon-check"></i>
          <i v-else-if="item.statusKey === 'in_progress'" class="el-icon-loading"></i>
          <i v-else-if="item.statusKey === 'cancelled'" class="el-icon-close"></i>
        </span>
        <span class="plan-panel-content" :title="item.content">{{ item.content }}</span>
      </li>
    </ol>
    <div v-if="showContext" v-show="open" class="plan-context">
      <button
        type="button"
        class="plan-context-head"
        :aria-expanded="String(contextOpen)"
        aria-label="上下文"
        @click="contextOpen = !contextOpen"
      >
        <span class="plan-context-title">上下文</span>
        <i class="el-icon-arrow-down plan-context-chevron" :class="{ open: contextOpen }"></i>
      </button>
      <div v-show="contextOpen" class="plan-context-body">
        <div class="plan-context-line">{{ formattedTokens }}</div>
        <div v-if="contextPercentLabel" class="plan-context-line">{{ contextPercentLabel }}</div>
        <div class="plan-context-line">{{ formattedCacheUsed }} cache used</div>
      </div>
    </div>
  </aside>
</template>

<script>
export default {
  name: 'PlanSidePanel',
  props: {
    state: { type: Object, default: null },
    showContext: { type: Boolean, default: false },
    contextUsage: { type: Object, default: null }
  },
  data() {
    const total = this.state && this.state.summary ? this.state.summary.total : 0
    return {
      open: total > 0,
      userToggled: false,
      contextOpen: true
    }
  },
  computed: {
    summary() {
      const summary = this.state && this.state.summary
      return summary || { total: 0, pending: 0, inProgress: 0, completed: 0, cancelled: 0 }
    },
    todos() {
      return (this.state && this.state.todos) || []
    },
    hasTodos() {
      return this.summary.total > 0
    },
    effectiveTotal() {
      return Math.max(0, this.summary.total - this.summary.cancelled)
    },
    headTitle() {
      if (this.open) return '收拢计划'
      return `展开计划 ${this.summary.completed}/${this.effectiveTotal}`
    },
    /** 上下文 token 数：默认 0，来自 context/usage 事件。 */
    formattedTokens() {
      const raw = this.contextUsage && Number(this.contextUsage.tokens)
      const value = Number.isFinite(raw) ? Math.max(0, Math.round(raw)) : 0
      const maxRaw = this.contextUsage && Number(this.contextUsage.maxContextTokens)
      const max = Number.isFinite(maxRaw) ? Math.max(0, Math.round(maxRaw)) : 0
      const used = value.toLocaleString('en-US')
      if (!max) return `${used} tokens`
      return `${used} / ${max.toLocaleString('en-US')} tokens`
    },
    /** 上下文占用比例：上限未知时为空，前端不展示该行。 */
    contextPercentLabel() {
      const raw = this.contextUsage && this.contextUsage.contextUsedPercent
      if (raw === null || raw === undefined) return ''
      const value = Number(raw)
      if (!Number.isFinite(value) || value < 0) return ''
      return `上下文占用 ${Math.round(value)}%`
    },
    /** 会话累计缓存命中率：默认 0%，来自 context/usage 事件。 */
    formattedCacheUsed() {
      const raw = this.contextUsage && Number(this.contextUsage.cacheUsedPercent)
      const value = Number.isFinite(raw) ? Math.max(0, Math.min(100, raw)) : 0
      return `${Math.round(value)}%`
    }
  },
  watch: {
    hasTodos(value) {
      if (this.userToggled) return
      this.open = value
    }
  },
  methods: {
    toggle() {
      this.userToggled = true
      this.open = !this.open
    }
  }
}
</script>

<style scoped>
.plan-side-panel {
  position: absolute;
  top: 32px;
  right: 16px;
  z-index: 5;
  width: 320px;
  min-width: 260px;
  max-width: calc(100% - 32px);
  max-height: calc(100% - 48px);
  padding: 16px 18px 18px;
  border: 1px solid #e3e8f0;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 8px 24px rgba(23, 43, 77, 0.12);
  overflow-y: auto;
  box-sizing: border-box;
  backdrop-filter: blur(8px);
  transition: width 0.18s ease, padding 0.18s ease, border-radius 0.18s ease, right 0.18s ease;
}
.plan-side-panel.is-collapsed {
  right: 24px;
  width: 40px;
  min-width: 40px;
  height: 40px;
  padding: 0;
  border-radius: 10px;
  overflow: hidden;
}
.plan-side-panel.is-collapsed .plan-panel-head {
  width: 40px;
  height: 40px;
  justify-content: center;
  margin-bottom: 0;
}
.plan-side-panel.is-collapsed:hover {
  border-color: #c9d7ea;
  box-shadow: 0 6px 18px rgba(23, 43, 77, 0.16);
}
.plan-panel-collapsed-icon {
  color: #5a82b8;
  font-size: 17px;
}
.plan-side-panel.is-collapsed:hover .plan-panel-collapsed-icon {
  color: #426b9e;
}
.plan-panel-head {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  color: inherit;
  text-align: left;
  cursor: pointer;
}
.plan-side-panel:not(.is-collapsed) .plan-panel-head {
  margin-bottom: 14px;
}
.plan-side-panel:not(.is-collapsed) .plan-panel-head:hover .plan-panel-title {
  color: #426b9e;
}
.plan-panel-title {
  color: #1f2937;
  font-size: 14px;
  font-weight: 600;
}
.plan-panel-progress {
  margin-left: auto;
  color: #98a2b3;
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.plan-panel-chevron {
  flex: 0 0 auto;
  color: #9aa6b8;
  font-size: 11px;
  transition: transform 0.2s;
}
.plan-panel-chevron.open {
  transform: rotate(180deg);
}
.plan-panel-empty {
  margin: 0;
  color: #98a2b3;
  font-size: 12.5px;
}
.plan-context {
  margin-top: 16px;
  padding: 0;
  background: transparent;
  color: #6b7280;
  font-size: 13.5px;
  line-height: 1.5;
}
.plan-context-head {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}
.plan-context-title {
  color: #1f2937;
  font-size: 14px;
  font-weight: 600;
}
.plan-context-chevron {
  margin-left: auto;
  color: #9aa6b8;
  font-size: 11px;
  transition: transform 0.2s;
}
.plan-context-chevron.open {
  transform: rotate(180deg);
}
.plan-context-body {
  margin-top: 14px;
  padding-left: 0;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12.5px;
}
.plan-context-line {
  white-space: nowrap;
}
.plan-panel-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.plan-panel-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  color: #344054;
  font-size: 13.5px;
  line-height: 1.5;
}
.plan-panel-status {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 18px;
  width: 18px;
  height: 18px;
  margin-top: 0;
  border: 1.5px solid #d0d8e4;
  border-radius: 50%;
  color: #fff;
  font-size: 11px;
  box-sizing: border-box;
}
.plan-panel-item--completed .plan-panel-status {
  border-color: #22a06b;
  background: #22a06b;
}
.plan-panel-item--in_progress .plan-panel-status {
  border-color: #5a82b8;
  color: #5a82b8;
}
.plan-panel-item--in_progress .plan-panel-content {
  color: #1f2937;
  font-weight: 500;
}
.plan-panel-item--pending .plan-panel-content {
  color: #667085;
}
.plan-panel-item--cancelled .plan-panel-status {
  border-color: #c3cbd6;
  color: #98a2b3;
}
.plan-panel-item--cancelled .plan-panel-content {
  color: #98a2b3;
  text-decoration: line-through;
}
.plan-panel-content {
  flex: 1;
  min-width: 0;
  word-break: normal;
  overflow-wrap: break-word;
}
</style>
