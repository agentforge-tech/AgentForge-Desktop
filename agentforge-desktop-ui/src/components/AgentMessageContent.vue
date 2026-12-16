<template>
  <div class="agent-message-content">
    <component :is="modeComponent" :message="message" @render-complete="onRenderComplete" />
    <PreviewArtifactsBar
      v-if="previewArtifacts.length"
      class="message-preview-artifacts"
      :artifacts="previewArtifacts"
      :active-path="activePreviewPath"
      @open="$emit('preview-open', $event)"
      @fullscreen="$emit('preview-fullscreen', $event)"
      @system-open="$emit('preview-system', $event)"
      @reveal="$emit('preview-reveal', $event)"
      @copy="$emit('preview-copy', $event)"
    />
    <div v-if="showActions" class="msg-actions agent-debug-message-actions">
      <button class="mini-btn agent-debug-mini-btn" type="button" title="复制回答" :disabled="!message.content" @click="copy">
        <i class="el-icon-document-copy"></i>
      </button>
      <!-- 与用户消息一致：历史操作收进"…"浮层，分支入口与 ChatGPT 对齐 -->
      <el-popover
        v-if="forkable"
        placement="bottom-start"
        trigger="click"
        popper-class="msg-fork-popper"
        :width="136"
      >
        <button type="button" class="msg-fork-item" :disabled="forking" @click="$emit('fork')">
          <i :class="forking ? 'el-icon-loading' : 'el-icon-share'"></i>
          <span>分支到新聊天</span>
        </button>
        <button slot="reference" class="mini-btn agent-debug-mini-btn" type="button" title="更多操作">
          <i class="el-icon-more"></i>
        </button>
      </el-popover>
      <span v-if="message.status === 'error'" class="status-tag error agent-debug-status-error">失败</span>
    </div>
  </div>
</template>

<script>
import { getRenderMode } from '../modes'
import PreviewArtifactsBar from './preview/PreviewArtifactsBar.vue'

export default {
  name: 'AgentMessageContent',
  components: { PreviewArtifactsBar },
  props: {
    message: { type: Object, required: true },
    mode: { type: String, required: true },
    // 本轮 AI 消息涉及的资源产物；展示在消息操作按钮之前
    previewArtifacts: { type: Array, default: () => [] },
    activePreviewPath: { type: String, default: '' },
    // 是否允许从这条消息分支；由工作台按消息状态与 messageId 判定
    forkable: { type: Boolean, default: false },
    forking: { type: Boolean, default: false }
  },
  data() {
    return { renderedContent: null, settled: false, settleTimer: null }
  },
  computed: {
    modeComponent() { return getRenderMode(this.mode).component },
    showActions() {
      if (this.message.status !== 'success') return false
      if (!this.message.content) return true
      // 正常路径：打字机完成回调对齐最终内容；兜底路径：完成后延迟判定收尾，
      // 防止 render-complete 事件链偶发丢失导致复制按钮不出现（重挂载才恢复）。
      return this.renderedContent === this.message.content || this.settled
    }
  },
  watch: {
    'message.status'(value) {
      if (value === 'running') {
        this.renderedContent = null
        this.settled = false
        this.clearSettleTimer()
        return
      }
      if (value === 'success' && !this.settled) {
        this.clearSettleTimer()
        this.settleTimer = setTimeout(() => { this.settled = true }, 1500)
      }
    }
  },
  beforeDestroy() {
    this.clearSettleTimer()
  },
  methods: {
    clearSettleTimer() {
      if (this.settleTimer) { clearTimeout(this.settleTimer); this.settleTimer = null }
    },
    onRenderComplete(event) {
      if (event && event.content === this.message.content) {
        this.renderedContent = event.content
        this.clearSettleTimer()
      }
    },
    async copy() {
      if (!this.message.content) return
      try {
        await navigator.clipboard.writeText(this.message.content)
        this.$message.success('已复制')
      } catch (_error) {
        this.$message.warning('复制失败，请手动选择文本')
      }
    }
  }
}
</script>

<style scoped>
.agent-message-content { min-width: 0; }
</style>
