<template>
  <div class="preview-toolbar">
    <div class="preview-toolbar-title">
      <PreviewFileIcon v-if="artifact" :artifact="artifact" />
      <span class="preview-toolbar-name" :title="artifact ? artifact.path : ''">{{ artifact ? artifact.name : '预览' }}</span>
    </div>
    <div class="preview-toolbar-actions">
      <div class="preview-zoom-control">
        <button type="button" class="preview-zoom-btn" title="缩小" @click="$emit('zoom-out')">−</button>
        <button type="button" class="preview-zoom-value" title="重置缩放" @click="$emit('zoom-reset')">{{ scale }}%</button>
        <button type="button" class="preview-zoom-btn" title="放大" @click="$emit('zoom-in')">+</button>
      </div>
      <el-dropdown trigger="click" @command="$emit('command', $event)">
        <button type="button" class="preview-toolbar-icon-btn" title="更多操作" aria-label="更多操作">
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
</template>

<script>
import PreviewFileIcon from './PreviewFileIcon.vue'

export default {
  name: 'PreviewToolbar',
  components: { PreviewFileIcon },
  props: {
    artifact: { type: Object, default: null },
    scale: { type: Number, default: 100 }
  }
}
</script>

<style scoped>
.preview-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-width: 0;
  height: 46px;
  padding: 0 12px 0 14px;
  background: #fff;
}
.preview-toolbar-title {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  color: #344054;
  font-size: 12.5px;
}
.preview-toolbar-title i {
  flex: 0 0 auto;
  color: #6b8dbd;
  font-size: 15px;
}
.preview-toolbar-name {
  overflow: hidden;
  font-weight: 600;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.preview-toolbar-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 0 0 auto;
}
.preview-zoom-control {
  display: inline-flex;
  align-items: center;
  height: 28px;
  border: 1px solid #e1e7f0;
  border-radius: 7px;
  background: #f9fbfd;
  overflow: hidden;
}
.preview-zoom-btn,
.preview-zoom-value {
  height: 26px;
  border: 0;
  background: transparent;
  color: #667085;
  cursor: pointer;
}
.preview-zoom-btn {
  width: 24px;
  padding: 0;
  font-size: 15px;
  line-height: 1;
}
.preview-zoom-btn:hover,
.preview-zoom-value:hover {
  background: #eef2f8;
  color: #344054;
}
.preview-zoom-value {
  min-width: 42px;
  padding: 0 2px;
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}
.preview-toolbar-icon-btn {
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
.preview-toolbar-icon-btn:hover {
  background: #f0f3f8;
  color: #344054;
}
</style>
