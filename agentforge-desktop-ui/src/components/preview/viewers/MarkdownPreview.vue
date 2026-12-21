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
    <div v-else class="markdown-preview-host">
      <div ref="scroller" class="markdown-preview" @scroll="onScroll">
        <MarkdownView :content="content" mode="instant" @render-complete="onRenderComplete" />
      </div>
      <!-- 目录浮层放在滚动容器外：锚定在「± 缩放/更多」工具栏行正下方，滚动时保持固定不动 -->
      <MarkdownToc :items="tocItems" :active-index="tocActiveIndex" @select="scrollToHeading" />
    </div>
  </div>
</template>

<script>
import MarkdownView from '../../MarkdownView.vue'
import MarkdownToc from './MarkdownToc.vue'
import { buildPreviewUrl } from '../../../utils/previewKind'

const MAX_TOC_ITEMS = 200

export default {
  name: 'MarkdownPreview',
  components: { MarkdownView, MarkdownToc },
  props: {
    artifact: { type: Object, required: true }
  },
  data() {
    return { content: '', loading: true, error: '', tocItems: [], tocActiveIndex: -1 }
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
      this.tocItems = []
      this.tocActiveIndex = -1
      try {
        const response = await fetch(buildPreviewUrl(this.artifact.path))
        if (!response.ok) throw new Error(`HTTP ${response.status}`)
        this.content = await response.text()
      } catch (error) {
        this.error = 'Markdown 加载失败，文件可能已被移动或删除。'
      } finally {
        this.loading = false
      }
    },
    /** 渲染完成后从 DOM 中按出现顺序收集 h1-h6 标题，生成目录。 */
    onRenderComplete() {
      this.$nextTick(() => {
        const root = this.$refs.scroller
        if (!root) return
        const headings = root.querySelectorAll('.markdown-body h1, .markdown-body h2, .markdown-body h3, .markdown-body h4, .markdown-body h5, .markdown-body h6')
        const items = []
        headings.forEach((node) => {
          if (items.length >= MAX_TOC_ITEMS) return
          const text = (node.textContent || '').trim()
          if (!text) return
          items.push({
            level: Number(node.tagName.substring(1)) || 1,
            text
          })
        })
        this.tocItems = items
        if (this.tocActiveIndex >= items.length) this.tocActiveIndex = items.length ? 0 : -1
      })
    },
    onScroll() {
      if (!this.tocItems.length) return
      const container = this.$refs.scroller
      if (!container) return
      const headings = container.querySelectorAll('.markdown-body h1, .markdown-body h2, .markdown-body h3, .markdown-body h4, .markdown-body h5, .markdown-body h6')
      if (!headings.length) return
      const threshold = container.scrollTop + 72
      let active = 0
      for (let index = 0; index < headings.length && index < this.tocItems.length; index++) {
        if (headings[index].offsetTop <= threshold) active = index
        else break
      }
      if (active !== this.tocActiveIndex) this.tocActiveIndex = active
    },
    /** 目录点击：将对应标题滚动到预览顶部附近，并同步高亮。 */
    scrollToHeading(index) {
      const container = this.$refs.scroller
      if (!container) return
      const headings = container.querySelectorAll('.markdown-body h1, .markdown-body h2, .markdown-body h3, .markdown-body h4, .markdown-body h5, .markdown-body h6')
      const target = headings[index]
      if (!target) return
      container.scrollTop = Math.max(0, target.offsetTop - 16)
      this.tocActiveIndex = index
    }
  }
}
</script>

<style scoped>
.text-preview-wrap,
.markdown-preview-host,
.markdown-preview {
  width: 100%;
  height: 100%;
}
/*
 * host 是目录浮层的定位基准：它的顶部恰好是「± 缩放/更多」工具栏行的下缘。
 * 目录按钮在 host 内 top:6px，即紧贴工具栏行正下方；正文滚动层单独隔离在内部。
 */
.markdown-preview-host {
  position: relative;
  overflow: hidden;
}
.markdown-preview {
  overflow: auto;
  /*
   * 顶部预留目录按钮的悬浮带（按钮占位 6px~34px，高 28px）：
   * 正文首行从 64px 开始，按钮悬在专属留白区，既在缩放行下方又不压正文。
   */
  padding: 64px 28px 36px;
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
