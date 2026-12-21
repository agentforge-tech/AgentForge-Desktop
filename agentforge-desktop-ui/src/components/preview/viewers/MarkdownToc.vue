<template>
  <div class="md-toc" :class="{ 'is-open': open }" @mouseenter="cancelClose" @mouseleave="scheduleClose">
    <button
      type="button"
      class="md-toc-trigger"
      :title="open ? '收起目录' : '标题目录'"
      :aria-expanded="open ? 'true' : 'false'"
      @click="toggle"
    >
      <svg viewBox="0 0 16 16" width="14" height="14" aria-hidden="true">
        <path d="M2.5 4h11M2.5 8h11M2.5 12h7" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" />
      </svg>
      <span class="md-toc-trigger-label">目录</span>
    </button>
    <transition name="md-toc-pop">
      <div v-if="open" class="md-toc-panel">
        <div class="md-toc-panel-title">标题目录</div>
        <ul class="md-toc-list">
          <li
            v-for="(item, index) in items"
            :key="index"
            class="md-toc-item"
            :class="[`md-toc-item--lv${item.level}`, { 'is-active': index === activeIndex }]"
          >
            <button type="button" class="md-toc-link" :title="item.text" @click="$emit('select', index)">
              {{ item.text }}
            </button>
          </li>
        </ul>
      </div>
    </transition>
  </div>
</template>

<script>
/**
 * Markdown 预览右上角的标题目录浮层。
 * 仅负责展示与交互：条目由父组件按 DOM 顺序收集，点击时回传索引由父组件滚动定位。
 */
export default {
  name: 'MarkdownToc',
  props: {
    items: { type: Array, default: () => [] },
    activeIndex: { type: Number, default: -1 }
  },
  data() {
    return { open: false, closeTimer: null }
  },
  beforeDestroy() {
    this.clearCloseTimer()
  },
  methods: {
    toggle() {
      this.clearCloseTimer()
      this.open = !this.open
    },
    scheduleClose() {
      this.clearCloseTimer()
      this.closeTimer = window.setTimeout(() => {
        this.open = false
      }, 240)
    },
    cancelClose() {
      this.clearCloseTimer()
    },
    clearCloseTimer() {
      if (this.closeTimer) {
        window.clearTimeout(this.closeTimer)
        this.closeTimer = null
      }
    }
  }
}
</script>

<style scoped>
.md-toc {
  position: absolute;
  /*
   * 定位基准（host）的顶部就是预览工具栏的下缘，
   * 这里只需留个小间距即可紧贴工具栏正下方，右侧与工具栏按钮边缘对齐。
   */
  top: 6px;
  right: 12px;
  z-index: 20;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}
.md-toc-trigger {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 11px;
  border: 1px solid #d8e0ec;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.92);
  color: #51607a;
  font-size: 12px;
  cursor: pointer;
  box-shadow: 0 2px 8px rgba(15, 35, 70, 0.08);
  transition: color 0.15s ease, border-color 0.15s ease;
}
.md-toc-trigger:hover,
.md-toc.is-open .md-toc-trigger {
  color: #2b6cb8;
  border-color: #9ec2e8;
}
.md-toc-trigger-label {
  line-height: 1;
  user-select: none;
}
.md-toc-panel {
  width: 264px;
  max-height: min(420px, 62vh);
  margin-top: 8px;
  overflow: auto;
  background: #fff;
  border: 1px solid #e2e8f2;
  border-radius: 10px;
  box-shadow: 0 10px 30px rgba(15, 35, 70, 0.14);
}
.md-toc-panel-title {
  position: sticky;
  top: 0;
  z-index: 1;
  padding: 8px 14px 6px;
  font-size: 12px;
  font-weight: 600;
  color: #6a7891;
  background: #fff;
  border-bottom: 1px solid #eef2f8;
}
.md-toc-list {
  margin: 4px 0;
  padding: 0;
  list-style: none;
}
.md-toc-item--lv1 { padding-left: 0; }
.md-toc-item--lv2 { padding-left: 12px; }
.md-toc-item--lv3 { padding-left: 24px; }
.md-toc-item--lv4,
.md-toc-item--lv5,
.md-toc-item--lv6 { padding-left: 34px; }
.md-toc-link {
  display: block;
  width: 100%;
  padding: 5px 12px;
  border: 0;
  background: none;
  text-align: left;
  color: #3d4c63;
  font-size: 12px;
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  cursor: pointer;
}
.md-toc-item--lv1 > .md-toc-link {
  color: #22314a;
  font-weight: 600;
}
.md-toc-item--lv4 > .md-toc-link,
.md-toc-item--lv5 > .md-toc-link,
.md-toc-item--lv6 > .md-toc-link {
  font-size: 11px;
  color: #5b6a82;
}
.md-toc-link:hover {
  background: #f2f7fd;
  color: #2b6cb8;
}
.md-toc-item.is-active > .md-toc-link {
  color: #2b6cb8;
  font-weight: 600;
  background: #eaf3fd;
}
.md-toc-pop-enter-active,
.md-toc-pop-leave-active {
  transition: opacity 0.15s ease, transform 0.15s ease;
}
.md-toc-pop-enter,
.md-toc-pop-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}
</style>
