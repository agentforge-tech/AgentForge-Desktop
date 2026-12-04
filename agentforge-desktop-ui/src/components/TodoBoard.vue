<template>
  <section class="todo-board" aria-label="任务计划">
    <button class="todo-head" type="button" :aria-expanded="String(open)" @click="open = !open">
      <span class="todo-head-main">
        <i class="el-icon-tickets todo-head-icon"></i>
        <span>{{ thinking ? '任务执行中' : '任务计划' }}</span>
      </span>
      <span class="todo-head-count">{{ state.summary.completed }}/{{ effectiveTotal }} 已完成</span>
      <i class="el-icon-arrow-down todo-chevron" :class="{ open }"></i>
    </button>

    <div class="todo-progress" role="progressbar" :aria-valuenow="percent" aria-valuemin="0" aria-valuemax="100" :aria-label="`任务完成 ${percent}%`">
      <span :style="{ width: `${percent}%` }"></span>
    </div>

    <el-collapse-transition>
      <div v-show="open" class="todo-body">
        <div v-if="currentItem" class="todo-current" :title="currentItem.content">
          <span class="todo-current-dot"></span>
          <span>正在执行：{{ currentItem.content }}</span>
        </div>
        <div v-if="state.thought" class="todo-thought" :title="state.thought">{{ state.thought }}</div>
        <ol class="todo-list">
          <li v-for="(item, index) in state.todos" :key="`${item.seq}-${index}`" class="todo-item" :class="`todo-item--${item.statusKey}`">
            <span class="todo-status" aria-hidden="true">
              <i v-if="item.statusKey === 'completed'" class="el-icon-check"></i>
              <i v-else-if="item.statusKey === 'in_progress'" class="el-icon-loading"></i>
              <i v-else-if="item.statusKey === 'cancelled'" class="el-icon-close"></i>
              <i v-else class="el-icon-time"></i>
            </span>
            <span class="todo-seq">{{ item.seq || index + 1 }}</span>
            <span class="todo-content" :title="item.content">{{ item.content }}</span>
            <span v-if="showPriority" class="todo-priority" :class="`todo-priority--${item.priorityKey}`">{{ priorityLabel(item.priorityKey) }}</span>
          </li>
        </ol>
      </div>
    </el-collapse-transition>
  </section>
</template>

<script>
export default {
  name: 'TodoBoard',
  props: {
    state: { type: Object, required: true },
    thinking: { type: Boolean, default: false },
    showPriority: { type: Boolean, default: true }
  },
  data() {
    return { open: true }
  },
  computed: {
    effectiveTotal() {
      return Math.max(0, this.state.summary.total - this.state.summary.cancelled)
    },
    percent() {
      if (!this.effectiveTotal) return this.state.summary.total ? 100 : 0
      return Math.min(100, Math.round(this.state.summary.completed / this.effectiveTotal * 100))
    },
    currentItem() {
      return this.state.todos.find((item) => item.statusKey === 'in_progress') || null
    }
  },
  methods: {
    priorityLabel(key) {
      return { high: '高', medium: '中', low: '低' }[key] || '低'
    }
  }
}
</script>

<style scoped>
.todo-board { margin: 7px 0 10px; border: 1px solid #e1e8f3; border-radius: 10px; background: #fbfcff; overflow: hidden; color: #344054; }
.todo-head { display: flex; align-items: center; gap: 10px; width: 100%; padding: 11px 13px 9px; border: 0; background: transparent; color: inherit; text-align: left; cursor: pointer; }
.todo-head-main { display: flex; align-items: center; gap: 7px; min-width: 0; font-size: 13px; font-weight: 600; }
.todo-head-icon { color: #5a82b8; font-size: 15px; }
.todo-head-count { margin-left: auto; white-space: nowrap; color: #66778f; font-size: 11px; }
.todo-chevron { color: #8997aa; font-size: 11px; transition: transform .2s; }
.todo-chevron.open { transform: rotate(180deg); }
.todo-progress { height: 4px; margin: 0 13px 2px; border-radius: 3px; background: #e7edf6; overflow: hidden; }
.todo-progress span { display: block; height: 100%; border-radius: inherit; background: #5a82b8; transition: width .25s; }
.todo-body { padding: 8px 13px 10px; }
.todo-current { display: flex; align-items: center; gap: 7px; margin: 1px 0 8px; overflow: hidden; color: #426b9e; font-size: 12px; white-space: nowrap; text-overflow: ellipsis; }
.todo-current span:last-child { overflow: hidden; text-overflow: ellipsis; }
.todo-current-dot { width: 6px; height: 6px; flex: 0 0 6px; border-radius: 50%; background: #5a82b8; }
.todo-thought { margin: 0 0 8px; overflow: hidden; color: #8995a5; font-size: 11px; white-space: nowrap; text-overflow: ellipsis; }
.todo-list { display: flex; flex-direction: column; gap: 7px; margin: 0; padding: 0; list-style: none; }
.todo-item { display: flex; align-items: center; gap: 7px; min-width: 0; font-size: 12px; }
.todo-status { display: inline-flex; align-items: center; justify-content: center; width: 15px; flex: 0 0 15px; color: #99a5b5; }
.todo-seq { min-width: 13px; color: #8995a5; font-variant-numeric: tabular-nums; }
.todo-content { flex: 1; min-width: 0; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.todo-item--in_progress .todo-status, .todo-item--in_progress .todo-content { color: #426b9e; }
.todo-item--completed .todo-status { color: #3b9a72; }
.todo-item--completed .todo-content, .todo-item--cancelled .todo-content { color: #98a2b3; text-decoration: line-through; }
.todo-priority { flex: 0 0 auto; padding: 1px 5px; border-radius: 4px; background: #eef2f7; color: #778396; font-size: 10px; }
.todo-priority--high { background: #fff0ed; color: #cb705c; }
.todo-priority--medium { background: #fff6e8; color: #b78741; }
</style>
