<template>
  <div class="code-preview-wrap">
    <div v-if="loading" class="code-preview-state">
      <i class="el-icon-loading"></i>
      <span>正在加载…</span>
    </div>
    <div v-else-if="error" class="code-preview-state">
      <i class="el-icon-warning-outline"></i>
      <span>{{ error }}</span>
    </div>
    <pre v-else class="code-preview"><code v-html="highlighted"></code></pre>
  </div>
</template>

<script>
import hljs from 'highlight.js'
import { buildPreviewUrl, extensionOf } from '../../../utils/previewKind'

const MAX_PREVIEW_BYTES = 2 * 1024 * 1024

const LANGUAGE_ALIASES = {
  js: 'javascript',
  ts: 'typescript',
  tsx: 'typescript',
  jsx: 'javascript',
  vue: 'xml',
  yml: 'yaml',
  sh: 'bash',
  md: 'markdown'
}

function escapeHtml(value) {
  return String(value || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
}

export default {
  name: 'CodePreview',
  props: {
    artifact: { type: Object, required: true }
  },
  data() {
    return { content: '', highlighted: '', loading: true, error: '' }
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
      this.highlighted = ''
      if (Number(this.artifact.size || 0) > MAX_PREVIEW_BYTES) {
        this.error = '文件过大，请使用系统应用打开。'
        this.loading = false
        return
      }
      try {
        const response = await fetch(buildPreviewUrl(this.artifact.path))
        if (!response.ok) throw new Error(`HTTP ${response.status}`)
        this.content = await response.text()
        if (this.content.length > MAX_PREVIEW_BYTES) {
          this.error = '文件过大，请使用系统应用打开。'
          return
        }
        this.highlighted = this.highlight(this.content)
      } catch (error) {
        this.error = '文件加载失败，可能已被移动或删除。'
      } finally {
        this.loading = false
      }
    },
    highlight(text) {
      const rawType = extensionOf(this.artifact)
      const language = LANGUAGE_ALIASES[rawType] || rawType
      if (language && hljs.getLanguage(language)) {
        try {
          return hljs.highlight(text, { language }).value
        } catch (_error) {
          // fall through to escaped text
        }
      }
      return escapeHtml(text)
    }
  }
}
</script>

<style scoped>
.code-preview-wrap {
  width: 100%;
  height: 100%;
  overflow: auto;
  background: #fff;
}
.code-preview {
  margin: 0;
  padding: 18px 20px 28px;
  color: #344054;
  font-family: Consolas, Monaco, 'SFMono-Regular', monospace;
  font-size: 12.5px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}
.code-preview-state {
  display: flex;
  height: 100%;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #98a2b3;
  font-size: 13px;
}
</style>
