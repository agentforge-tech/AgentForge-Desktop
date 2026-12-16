<template>
  <div class="preview-frame-wrap">
    <iframe
      v-if="supported"
      :key="url"
      :src="url"
      class="preview-frame"
      sandbox="allow-scripts allow-forms allow-modals allow-downloads"
      title="HTML 资源预览"
    ></iframe>
    <div v-else class="preview-frame-fallback">
      <i class="el-icon-monitor"></i>
      <p>当前环境不支持内嵌预览，请在桌面端查看。</p>
    </div>
  </div>
</template>

<script>
import { buildPreviewUrl } from '../../../utils/previewKind'

export default {
  name: 'HtmlPreview',
  props: {
    artifact: { type: Object, required: true }
  },
  computed: {
    supported() {
      return Boolean(typeof window !== 'undefined' && window.electronAPI)
    },
    url() {
      return buildPreviewUrl(this.artifact.path)
    }
  }
}
</script>

<style scoped>
.preview-frame-wrap,
.preview-frame {
  width: 100%;
  height: 100%;
  border: 0;
  background: #fff;
}
.preview-frame-fallback {
  display: flex;
  height: 100%;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #98a2b3;
  font-size: 13px;
}
.preview-frame-fallback i {
  font-size: 28px;
  color: #b4c1d2;
}
</style>
