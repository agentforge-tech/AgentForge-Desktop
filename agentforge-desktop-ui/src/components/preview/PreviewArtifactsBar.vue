<template>
  <div class="preview-artifacts-bar">
    <div class="preview-artifacts-head">
      <span class="preview-artifacts-title">产物</span>
      <span class="preview-artifacts-count">{{ artifacts.length }}</span>
    </div>
    <div class="preview-artifacts-list">
      <div
        v-for="item in artifacts"
        :key="item.path"
        class="preview-artifact-card"
        :class="{ 'is-active': item.path === activePath }"
        :data-artifact-path="item.path"
        role="button"
        tabindex="0"
        :title="`${item.name}\n点击在右侧预览`"
        @click="$emit('open', item)"
        @keydown.enter="$emit('open', item)"
      >
        <PreviewFileIcon :artifact="item" />
        <span class="preview-artifact-meta">
          <span class="preview-artifact-name" :title="item.path">{{ item.name }}</span>
          <span class="preview-artifact-sub">{{ subtitle(item) }}</span>
        </span>
        <div class="preview-artifact-actions" @click.stop>
          <el-dropdown trigger="click" @command="handleCommand($event, item)">
            <button type="button" class="preview-artifact-more" title="更多操作" aria-label="更多操作">
              <i class="el-icon-more"></i>
            </button>
            <el-dropdown-menu slot="dropdown">
              <el-dropdown-item command="system">使用系统应用打开</el-dropdown-item>
              <el-dropdown-item command="reveal">打开所在文件夹</el-dropdown-item>
              <el-dropdown-item command="copy" divided>复制路径</el-dropdown-item>
            </el-dropdown-menu>
          </el-dropdown>
        </div>
      </div>
    </div>
  </div>
</template>

<script>
import { formatPreviewSize } from '../../utils/previewKind'
import PreviewFileIcon from './PreviewFileIcon.vue'

export default {
  name: 'PreviewArtifactsBar',
  components: { PreviewFileIcon },
  props: {
    artifacts: { type: Array, default: () => [] },
    activePath: { type: String, default: '' }
  },
  methods: {
    subtitle(item) {
      const type = item.fileType || item.type || '文件'
      const size = formatPreviewSize(item.size)
      return size ? `${type} · ${size}` : type
    },
    handleCommand(command, item) {
      if (command === 'system') this.$emit('system-open', item)
      else if (command === 'reveal') this.$emit('reveal', item)
      else if (command === 'copy') this.$emit('copy', item)
    }
  }
}
</script>

<style scoped>
.preview-artifacts-bar {
  width: 100%;
  padding: 10px 0 2px;
  box-sizing: border-box;
}
.preview-artifacts-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  color: #667085;
  font-size: 12px;
  font-weight: 600;
}
.preview-artifacts-count {
  padding: 0 6px;
  border-radius: 8px;
  background: #eef2f7;
  color: #7c889b;
  font-size: 10.5px;
  line-height: 16px;
}
.preview-artifacts-list {
  display: flex;
  flex-flow: row wrap;
  gap: 8px;
}
.preview-artifact-card {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 0 1 280px;
  min-width: 220px;
  max-width: 320px;
  padding: 9px 10px;
  border: 1px solid #e5e9f1;
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 1px 2px rgba(23, 43, 77, 0.04);
  cursor: pointer;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.preview-artifact-card:focus-visible {
  outline: 2px solid #b8cce6;
  outline-offset: 1px;
}
.preview-artifact-card:hover,
.preview-artifact-card.is-active {
  border-color: #c9d7ea;
  box-shadow: 0 3px 10px rgba(23, 43, 77, 0.08);
}
.preview-artifact-meta {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}
.preview-artifact-name {
  overflow: hidden;
  color: #1f2937;
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.preview-artifact-sub {
  color: #98a2b3;
  font-size: 11px;
  line-height: 15px;
}
.preview-artifact-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: 0 0 auto;
}
.preview-artifact-more {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: #8995a5;
  cursor: pointer;
}
.preview-artifact-more:hover {
  background: #f2f5f9;
  color: #4b5b72;
}
</style>
