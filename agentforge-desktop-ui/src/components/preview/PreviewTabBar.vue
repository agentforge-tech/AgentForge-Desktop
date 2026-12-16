<template>
  <div class="preview-tab-bar">
    <div class="preview-tab-list">
      <button
        v-for="tab in tabs"
        :key="tab.path"
        type="button"
        class="preview-tab"
        :class="{ 'is-active': tab.isActive }"
        :title="tab.path"
        @click="$emit('select', tab)"
      >
        <i class="el-icon-document preview-tab-icon"></i>
        <span class="preview-tab-name">{{ tab.name || tab.path }}</span>
        <span
          class="preview-tab-close"
          role="button"
          aria-label="关闭标签"
          title="关闭"
          @click.stop="$emit('close', tab)"
        >
          <i class="el-icon-close"></i>
        </span>
      </button>
    </div>
    <div class="preview-tab-actions">
      <button
        type="button"
        class="preview-tab-action-btn"
        :class="{ 'is-active': fullscreen }"
        data-preview-action="toggle-fullscreen"
        :title="fullscreen ? '退出全屏' : '全屏预览'"
        :aria-label="fullscreen ? '退出全屏' : '全屏预览'"
      >
        <svg v-if="!fullscreen" class="preview-tab-action-icon" viewBox="0 0 20 20" aria-hidden="true">
          <path d="M8 4H4v4M12 4h4v4M4 12v4h4M16 12v4h-4" />
        </svg>
        <svg v-else class="preview-tab-action-icon" viewBox="0 0 20 20" aria-hidden="true">
          <path d="M8 4v4H4M12 4v4h4M4 16v-4h4M16 16v-4h-4" />
        </svg>
      </button>
      <button
        type="button"
        class="preview-tab-action-btn"
        data-preview-action="collapse"
        title="收拢预览"
        aria-label="收拢预览"
      >
        <svg v-if="!fullscreen" class="preview-tab-action-icon" viewBox="0 0 20 20" aria-hidden="true">
          <rect x="3" y="5" width="14" height="10" rx="2.2" />
          <path d="M7.2 5.4v9.2" />
        </svg>
        <svg v-else class="preview-tab-action-icon" viewBox="0 0 20 20" aria-hidden="true">
          <rect x="3" y="5" width="14" height="10" rx="2.2" />
          <path d="M7.2 5.4v9.2M10.8 7.8 12.8 10l-2 2.2" />
        </svg>
      </button>
    </div>
  </div>
</template>

<script>
export default {
  name: 'PreviewTabBar',
  props: {
    tabs: { type: Array, default: () => [] },
    fullscreen: { type: Boolean, default: false }
  }
}
</script>

<style scoped>
.preview-tab-bar {
  display: flex;
  align-items: center;
  min-width: 0;
  height: 56px;
  padding: 0 10px 0 12px;
  border-bottom: 1px solid #e5e7eb;
  background: #fff;
  box-sizing: border-box;
}
.preview-tab-list {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
  flex: 1;
  overflow-x: auto;
  scrollbar-width: none;
}
.preview-tab-list::-webkit-scrollbar {
  display: none;
}
.preview-tab {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex: 0 0 auto;
  max-width: 200px;
  height: 28px;
  padding: 0 6px 0 9px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: #667085;
  font-size: 12px;
  cursor: pointer;
}
.preview-tab:hover {
  background: #eef2f8;
  color: #344054;
}
.preview-tab.is-active {
  border-color: #d9e3f2;
  background: #fff;
  color: #1f2937;
  box-shadow: 0 1px 2px rgba(23, 43, 77, 0.05);
}
.preview-tab-icon {
  flex: 0 0 auto;
  color: #6b8dbd;
  font-size: 13px;
}
.preview-tab-name {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.preview-tab-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 16px;
  width: 16px;
  height: 16px;
  border-radius: 4px;
  color: #9aa6b8;
  font-size: 10px;
}
.preview-tab-close:hover {
  background: #e7ecf4;
  color: #4b5b72;
}
.preview-tab-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: 0 0 auto;
  margin-left: 8px;
}
.preview-tab-action-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #7c889b;
  font-size: 14px;
  cursor: pointer;
}
.preview-tab-action-btn:hover {
  background: #f0f3f8;
  color: #344054;
}
.preview-tab-action-btn.is-active {
  background: #eef2ff;
  color: #4f46e5;
}
.preview-tab-action-icon {
  width: 16px;
  height: 16px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.5;
  stroke-linecap: round;
  stroke-linejoin: round;
}
</style>
