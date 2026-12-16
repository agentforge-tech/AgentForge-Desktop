<template>
  <div class="unsupported-preview">
    <div class="unsupported-icon">
      <i :class="iconClass"></i>
    </div>
    <p class="unsupported-title">{{ artifact.name }}</p>
    <p class="unsupported-meta">{{ meta }}</p>
    <p class="unsupported-hint">该类型暂不支持内嵌预览，可使用系统应用打开。</p>
    <button type="button" class="unsupported-open" @click="$emit('system-open', artifact)">
      <i class="el-icon-top-right"></i>
      使用系统应用打开
    </button>
  </div>
</template>

<script>
import { formatPreviewSize, previewIconClass } from '../../../utils/previewKind'

export default {
  name: 'UnsupportedPreview',
  props: {
    artifact: { type: Object, required: true }
  },
  computed: {
    iconClass() {
      return previewIconClass(this.artifact)
    },
    meta() {
      const parts = []
      if (this.artifact.fileType) parts.push(this.artifact.fileType)
      else if (this.artifact.type) parts.push(this.artifact.type)
      const size = formatPreviewSize(this.artifact.size)
      if (size) parts.push(size)
      return parts.join(' · ')
    }
  }
}
</script>

<style scoped>
.unsupported-preview {
  display: flex;
  width: 100%;
  height: 100%;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 24px;
  box-sizing: border-box;
  color: #667085;
  text-align: center;
}
.unsupported-icon {
  display: inline-flex;
  width: 54px;
  height: 54px;
  align-items: center;
  justify-content: center;
  border-radius: 14px;
  background: #eef4ff;
  color: #6b8dbd;
  font-size: 26px;
}
.unsupported-title {
  margin: 4px 0 0;
  color: #1f2937;
  font-size: 14px;
  font-weight: 600;
}
.unsupported-meta {
  margin: 0;
  color: #98a2b3;
  font-size: 12px;
}
.unsupported-hint {
  margin: 2px 0 8px;
  color: #98a2b3;
  font-size: 12px;
}
.unsupported-open {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 12px;
  border: 1px solid #d8e1ee;
  border-radius: 7px;
  background: #f8fbff;
  color: #426b9e;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.unsupported-open:hover {
  border-color: #b8cce6;
  background: #eef5ff;
}
</style>
