<template>
  <section class="preview-panel" :class="{ 'is-fullscreen': fullscreen, 'is-resizing': resizing }" aria-label="资源产物预览">
    <div
      v-if="!fullscreen"
      class="preview-panel-splitter"
      title="拖动调整预览宽度"
      aria-hidden="true"
      @pointerdown.prevent.stop="startResize"
    ></div>
    <PreviewTabBar
      :tabs="tabs"
      :fullscreen="fullscreen"
      @select="$emit('select-tab', $event)"
      @close="$emit('close-tab', $event)"
    />
    <PreviewToolbar
      :artifact="activeArtifact"
      :scale="scale"
      @zoom-in="zoomIn"
      @zoom-out="zoomOut"
      @zoom-reset="resetZoom"
      @command="handleCommand"
    />
    <div class="preview-panel-body">
      <PreviewViewer
        v-if="activeArtifact"
        :key="activeArtifact.path"
        :artifact="activeArtifact"
        :scale="scale"
        @system-open="$emit('system-open', $event)"
      />
      <div v-else class="preview-panel-empty">
        <i class="el-icon-document"></i>
        <p>选择产物开始预览</p>
      </div>
    </div>
  </section>
</template>

<script>
import PreviewTabBar from './PreviewTabBar.vue'
import PreviewToolbar from './PreviewToolbar.vue'
import PreviewViewer from './PreviewViewer.vue'
import { normalizePreviewArtifact } from '../../utils/previewKind'

export default {
  name: 'PreviewPanel',
  components: { PreviewTabBar, PreviewToolbar, PreviewViewer },
  props: {
    artifacts: { type: Array, default: () => [] },
    tabs: { type: Array, default: () => [] },
    fullscreen: { type: Boolean, default: false }
  },
  data() {
    return {
      scale: 100,
      resizing: false,
      resizeStartX: 0,
      resizeStartWidth: 0
    }
  },
  computed: {
    activeTab() {
      return this.tabs.find((tab) => tab.isActive) || this.tabs[0] || null
    },
    activeArtifact() {
      if (!this.activeTab) return null
      return (
        this.artifacts.find((item) => item.path === this.activeTab.path) ||
        normalizePreviewArtifact({
          path: this.activeTab.path,
          name: this.activeTab.name,
          previewKind: 'unknown'
        })
      )
    }
  },
  watch: {
    'activeTab.path'() {
      this.resetZoom()
    }
  },
  beforeDestroy() {
    this.stopResize()
  },
  methods: {
    startResize(event) {
      if (this.fullscreen) return
      this.resizing = true
      this.resizeStartX = event.clientX
      this.resizeStartWidth = this.$el.getBoundingClientRect().width
      window.addEventListener('pointermove', this.onResizeMove, true)
      window.addEventListener('pointerup', this.stopResize, true)
      window.addEventListener('pointercancel', this.stopResize, true)
      document.body.style.cursor = 'col-resize'
      document.body.style.userSelect = 'none'
    },
    onResizeMove(event) {
      if (!this.resizing) return
      const delta = this.resizeStartX - event.clientX
      this.$emit('resize', this.resizeStartWidth + delta)
    },
    stopResize() {
      if (!this.resizing) return
      this.resizing = false
      window.removeEventListener('pointermove', this.onResizeMove, true)
      window.removeEventListener('pointerup', this.stopResize, true)
      window.removeEventListener('pointercancel', this.stopResize, true)
      document.body.style.cursor = ''
      document.body.style.userSelect = ''
    },
    zoomIn() {
      this.scale = Math.min(200, this.scale + 10)
    },
    zoomOut() {
      this.scale = Math.max(50, this.scale - 10)
    },
    resetZoom() {
      this.scale = 100
    },
    handleCommand(command) {
      if (!this.activeArtifact) return
      if (command === 'system') this.$emit('system-open', this.activeArtifact)
      else if (command === 'reveal') this.$emit('reveal', this.activeArtifact)
      else if (command === 'copy') this.$emit('copy', this.activeArtifact)
    }
  }
}
</script>

<style scoped>
.preview-panel {
  position: relative;
  display: flex;
  min-width: 0;
  flex-direction: column;
  border-left: 1px solid #e3e8f0;
  background: #fff;
}
.preview-panel-splitter {
  position: absolute;
  top: 0;
  bottom: 0;
  left: -4px;
  z-index: 3;
  width: 8px;
  cursor: col-resize;
}
.preview-panel-splitter::after {
  content: '';
  position: absolute;
  top: 0;
  bottom: 0;
  left: 3px;
  width: 2px;
  border-radius: 2px;
  background: transparent;
  transition: background-color 0.15s ease;
}
.preview-panel-splitter:hover::after,
.preview-panel.is-resizing .preview-panel-splitter::after {
  background: #b8cce6;
}
.preview-panel.is-resizing .preview-panel-body {
  /* 拖动时避免 iframe 抢走指针事件，导致拖拽在中途丢失 */
  pointer-events: none;
}
.preview-panel.is-fullscreen {
  position: absolute;
  inset: 0;
  z-index: 30;
  width: 100%;
  min-width: 0;
  max-width: none;
  height: 100%;
  border-left: 0;
  background: #fff;
}
.preview-panel.is-fullscreen .preview-panel-splitter {
  display: none;
}
.preview-panel-body {
  display: flex;
  min-height: 0;
  flex: 1;
  overflow: hidden;
  background: #fff;
}
.preview-panel-empty {
  display: flex;
  width: 100%;
  height: 100%;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #98a2b3;
  font-size: 13px;
}
.preview-panel-empty i {
  font-size: 28px;
  color: #b4c1d2;
}
</style>
