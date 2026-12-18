<template>
  <section class="platform-resource-panel" aria-label="平台资源区">
    <header class="platform-resource-head">
      <span class="platform-resource-title">
        <svg class="platform-resource-title-icon" viewBox="0 0 20 20" aria-hidden="true">
          <path d="M10 2.5 11.9 7l4.6 1.9-4.6 1.9L10 15.3 8.1 10.8 3.5 8.9 8.1 7 10 2.5Z" fill="currentColor" opacity=".9" />
          <path d="M15.4 12.6 16.2 14.5l1.9.8-1.9.8-.8 1.9-.8-1.9-1.9-.8 1.9-.8.8-1.9Z" fill="currentColor" opacity=".55" />
        </svg>
        平台资源区
      </span>
    </header>

    <button
      v-for="item in rows"
      :key="item.key"
      type="button"
      class="platform-resource-row"
      :class="['is-' + item.key, { 'has-count': item.count > 0 }]"
      @click="$emit('select', item.key)"
    >
      <span class="platform-resource-row-icon">
        <!-- 知识库 -->
        <svg v-if="item.key === 'knowledge'" viewBox="0 0 20 20" aria-hidden="true">
          <path d="M10 5.3C8.7 4.3 7 3.8 4.9 3.8c-.5 0-.9.4-.9.9v9.4c0 .5.4.9.9.9 2.1 0 3.8.5 5.1 1.4 1.3-.9 3-1.4 5.1-1.4.5 0 .9-.4.9-.9V4.7c0-.5-.4-.9-.9-.9-2.1 0-3.8.5-5.1 1.5Z" fill="none" />
          <path d="M10 5.3v10.8" fill="none" />
          <path d="M6.1 7.2h2.1M6.1 9.4h2.1M11.8 7.2h2.1M11.8 9.4h2.1" fill="none" />
        </svg>
        <!-- 插件 -->
        <svg v-else-if="item.key === 'plugin'" viewBox="0 0 20 20" aria-hidden="true">
          <path d="M8.4 3.4a1.6 1.6 0 0 1 3.2 0v1.1h2.2c.6 0 1.1.5 1.1 1.1v2.1h1.1a1.6 1.6 0 0 1 0 3.2h-1.1v2.2c0 .6-.5 1.1-1.1 1.1h-2.2v1.1a1.6 1.6 0 0 1-3.2 0v-1.1H6.2c-.6 0-1.1-.5-1.1-1.1v-2.1h1.1a1.6 1.6 0 0 0 0-3.2H5.1V5.6c0-.6.5-1.1 1.1-1.1h2.2V3.4Z" fill="none" />
        </svg>
        <!-- MCP -->
        <svg v-else-if="item.key === 'mcp'" viewBox="0 0 20 20" aria-hidden="true">
          <path d="M10 2.7 15.3 5.7v6L10 14.7 4.7 11.7v-6L10 2.7Z" fill="none" />
          <circle cx="10" cy="8.7" r="2.1" fill="none" />
          <path d="M10 10.8v2.4M6.6 6.8l2 1.2M13.4 6.8l-2 1.2" fill="none" />
          <circle cx="10" cy="6.1" r="1" />
          <circle cx="5.7" cy="11.5" r="1" />
          <circle cx="14.3" cy="11.5" r="1" />
        </svg>
        <!-- 关联 Agent -->
        <svg v-else viewBox="0 0 20 20" aria-hidden="true">
          <circle cx="10" cy="6.4" r="3.1" fill="none" />
          <path d="M4.3 16.4c.5-2.8 2.8-4.6 5.7-4.6s5.2 1.8 5.7 4.6" fill="none" />
          <circle cx="15.6" cy="5.2" r="1.6" fill="none" />
          <path d="M14.1 9.5c1.8.3 3.1 1.4 3.6 3.1" fill="none" />
        </svg>
      </span>
      <span class="platform-resource-row-label">{{ item.label }}</span>
      <span class="platform-resource-row-count">{{ item.count }}</span>
    </button>

    <div v-if="loading" class="platform-resource-loading">
      <i class="el-icon-loading"></i>
      正在同步平台资源
    </div>
  </section>
</template>

<script>
export default {
  name: 'PlatformResourceQuickPanel',
  props: {
    binding: { type: Object, default: null },
    loading: { type: Boolean, default: false }
  },
  computed: {
    knowledgeCount() {
      return (this.binding && this.binding.knowledgeIds ? this.binding.knowledgeIds.length : 0)
    },
    pluginCount() {
      return (this.binding && this.binding.plugins ? this.binding.plugins.length : 0)
    },
    mcpCount() {
      return (this.binding && this.binding.mcpPlugins ? this.binding.mcpPlugins.length : 0)
    },
    relatedAgentCount() {
      return (this.binding && this.binding.relAgentAids ? this.binding.relAgentAids.length : 0)
    },
    rows() {
      return [
        { key: 'knowledge', label: '知识库', count: this.knowledgeCount },
        { key: 'plugin', label: '插件', count: this.pluginCount },
        { key: 'mcp', label: 'MCP', count: this.mcpCount },
        { key: 'related-agent', label: '关联 Agent', count: this.relatedAgentCount }
      ]
    }
  }
}
</script>

<style scoped>
.platform-resource-panel {
  margin: 4px 8px 10px;
  padding: 10px 6px 8px;
  border-radius: 10px;
  background: #f5f7fb;
}

.platform-resource-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 6px 7px;
  color: #6b7a99;
  font-size: 12px;
  font-weight: 650;
}

.platform-resource-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.platform-resource-title-icon {
  width: 14px;
  height: 14px;
  color: #7b8db3;
}

.platform-resource-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  height: 34px;
  padding: 0 7px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #4b5563;
  font: inherit;
  font-size: 12.5px;
  text-align: left;
  cursor: pointer;
  transition: background .16s ease, color .16s ease;
}

.platform-resource-row:hover {
  background: #e9eef8;
  color: #315efb;
}

.platform-resource-row-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  flex: 0 0 22px;
  border-radius: 6px;
  color: #7b8db3;
  background: #eaf0fb;
  transition: background .16s ease, color .16s ease;
}

.platform-resource-row-icon svg {
  width: 14px;
  height: 14px;
  fill: currentColor;
  stroke: currentColor;
  stroke-width: 1.35;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.platform-resource-row-icon svg path,
.platform-resource-row-icon svg circle {
  vector-effect: non-scaling-stroke;
}

.platform-resource-row.is-knowledge .platform-resource-row-icon {
  color: #3b82f6;
  background: #e8f1ff;
}

.platform-resource-row.is-plugin .platform-resource-row-icon {
  color: #8b5cf6;
  background: #f0ebff;
}

.platform-resource-row.is-mcp .platform-resource-row-icon {
  color: #0ea5a4;
  background: #e3f7f5;
}

.platform-resource-row.is-related-agent .platform-resource-row-icon {
  color: #f59e0b;
  background: #fef2df;
}

.platform-resource-row:hover .platform-resource-row-icon {
  filter: brightness(0.97);
}

.platform-resource-row-label {
  flex: 1;
  min-width: 0;
}

.platform-resource-row-count {
  min-width: 18px;
  padding: 0 5px;
  border-radius: 9px;
  color: #98a2b3;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  text-align: center;
}

.platform-resource-row.has-count .platform-resource-row-count {
  color: #315efb;
  background: #e6edff;
  font-weight: 600;
}

.platform-resource-loading {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 7px 0;
  color: #98a2b3;
  font-size: 11px;
}
</style>
