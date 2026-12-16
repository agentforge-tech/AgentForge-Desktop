<template>
  <div class="text-preview-wrap">
    <div v-if="loading" class="text-preview-state">
      <i class="el-icon-loading"></i>
      <span>正在加载…</span>
    </div>
    <div v-else-if="error" class="text-preview-state">
      <i class="el-icon-warning-outline"></i>
      <span>{{ error }}</span>
    </div>
    <div v-else class="markdown-preview">
      <MarkdownView :content="content" mode="instant" />
    </div>
  </div>
</template>

<script>
import MarkdownView from '../../MarkdownView.vue'
import { buildPreviewUrl } from '../../../utils/previewKind'

export default {
  name: 'MarkdownPreview',
  components: { MarkdownView },
  props: {
    artifact: { type: Object, required: true }
  },
  data() {
    return { content: '', loading: true, error: '' }
  },
  watch: {
    'artifact.path': {
      immediate: true,
      handler() {
        this.load()
      }
    }
  },
  methods: {
    async load() {
      this.loading = true
      this.error = ''
      this.content = ''
      try {
        const response = await fetch(buildPreviewUrl(this.artifact.path))
        if (!response.ok) throw new Error(`HTTP ${response.status}`)
        this.content = await response.text()
      } catch (error) {
        this.error = 'Markdown 加载失败，文件可能已被移动或删除。'
      } finally {
        this.loading = false
      }
    }
  }
}
</script>

<style scoped>
.text-preview-wrap,
.markdown-preview {
  width: 100%;
  height: 100%;
  overflow: auto;
}
.markdown-preview {
  padding: 24px 28px 36px;
  box-sizing: border-box;
  background: #fff;
}
.text-preview-state {
  display: flex;
  height: 100%;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #98a2b3;
  font-size: 13px;
}
</style>
