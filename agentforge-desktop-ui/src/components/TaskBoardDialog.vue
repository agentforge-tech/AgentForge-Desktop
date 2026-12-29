<template>
  <el-dialog
    title="任务看板"
    :visible="visible"
    width="1240px"
    top="7vh"
    :append-to-body="true"
    :destroy-on-close="true"
    custom-class="task-board-dialog"
    @close="$emit('update:visible', false)"
  >
    <div class="task-board-subhead">
      <span>{{ agentName || '当前 Agent' }}</span>
      <span v-if="totalCount" class="task-board-subhead-total">共 {{ totalCount }} 个任务</span>
      <button
        type="button"
        class="board-refresh-btn"
        :class="{ 'is-loading': loading }"
        :disabled="loading"
        title="刷新任务看板"
        aria-label="刷新任务看板"
        @click="$emit('refresh')"
      >
        <svg viewBox="0 0 16 16" aria-hidden="true">
          <path d="M13.2 8a5.2 5.2 0 1 1-1.62-3.71" />
          <path d="M13.4 2.7v3.1h-3.1" />
        </svg>
      </button>
    </div>

    <div v-loading="loading" class="task-board-body">
      <!-- 三栏全空：整体空态，替换三栏 -->
      <div v-if="allEmpty && !loading" class="task-board-overall-empty">
        <i class="el-icon-folder-opened"></i>
        <p>还没有任务，回到工作台开始第一个吧</p>
      </div>

      <template v-else>
        <section class="board-column board-column--running">
          <header class="board-column-head">
            <span class="board-column-title">运行中</span>
            <span class="board-column-count">{{ running.length }}</span>
          </header>
          <div class="board-list">
            <article
              v-for="item in running"
              :key="'run-' + item.id"
              class="board-item"
              role="button"
              tabindex="0"
              :aria-label="`进入会话：${item.title}`"
              @click="$emit('enter', item)"
              @keydown.enter.prevent="$emit('enter', item)"
              @keydown.space.prevent="$emit('enter', item)"
            >
              <div class="board-item-head">
                <div class="board-item-title" :title="item.title">{{ item.title }}</div>
                <el-dropdown
                  class="board-more"
                  trigger="click"
                  placement="bottom-end"
                  @command="$emit('session-command', $event, item)"
                  @click.native.stop
                >
                  <span class="board-more-trigger" title="更多操作"><i class="el-icon-more"></i></span>
                  <el-dropdown-menu slot="dropdown" class="session-action-menu">
                    <el-dropdown-item command="open" icon="el-icon-folder-opened">打开文件夹</el-dropdown-item>
                    <el-dropdown-item command="rename" icon="el-icon-edit">重命名</el-dropdown-item>
                    <el-dropdown-item command="export" icon="el-icon-download">导出会话记忆文件</el-dropdown-item>
                    <el-dropdown-item command="delete" icon="el-icon-delete" divided>删除会话</el-dropdown-item>
                  </el-dropdown-menu>
                </el-dropdown>
              </div>
              <div class="board-item-workspace">
                <span v-if="item.workspaceId != null" class="board-workspace-chip" :title="item.workspacePath">
                  <svg viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M2.4 12.2V3.75A1.35 1.35 0 0 1 3.75 2.4h1.1c.42 0 .82.17 1.1.47l.55.6c.28.3.68.47 1.1.47h3.9a1.35 1.35 0 0 1 1.35 1.35v6.91a1.35 1.35 0 0 1-1.35 1.35H3.75A1.35 1.35 0 0 1 2.4 12.2z" />
                    <path d="M2.4 6.9h10.45" />
                  </svg>
                  <span class="board-workspace-name">{{ workspaceName(item) }}</span>
                </span>
                <span v-else class="board-workspace-plain">默认空间</span>
              </div>
              <div class="board-item-foot">
                <span class="board-meta">
                  <i class="el-icon-loading board-running-icon" aria-label="任务运行中"></i>
                  {{ relativeTime(item) }}<template v-if="item.messageCount"> · {{ item.messageCount }} 轮</template>
                </span>
                <span class="board-enter-btn" aria-hidden="true">进入会话</span>
              </div>
            </article>
            <p v-if="!running.length" class="board-empty">当前没有运行中的任务</p>
          </div>
          <p v-if="running.length" class="board-column-note">
            切换会话只断开实时显示，任务会在后台继续执行；重新进入会自动补全过程。
          </p>
        </section>

        <section class="board-column board-column--waiting">
          <header class="board-column-head">
            <span class="board-column-title">等待审批</span>
            <span class="board-column-count board-column-count--urgent">{{ waiting.length }}</span>
          </header>
          <div class="board-list">
            <article
              v-for="item in waiting"
              :key="'wait-' + item.id"
              class="board-item is-waiting"
              role="button"
              tabindex="0"
              :aria-label="`进入会话：${item.title}`"
              @click="$emit('enter', item)"
              @keydown.enter.prevent="$emit('enter', item)"
              @keydown.space.prevent="$emit('enter', item)"
            >
              <div class="board-item-head">
                <div class="board-item-title" :title="item.title">{{ item.title }}</div>
                <el-dropdown
                  class="board-more"
                  trigger="click"
                  placement="bottom-end"
                  @command="$emit('session-command', $event, item)"
                  @click.native.stop
                >
                  <span class="board-more-trigger" title="更多操作"><i class="el-icon-more"></i></span>
                  <el-dropdown-menu slot="dropdown" class="session-action-menu">
                    <el-dropdown-item command="open" icon="el-icon-folder-opened">打开文件夹</el-dropdown-item>
                    <el-dropdown-item command="rename" icon="el-icon-edit">重命名</el-dropdown-item>
                    <el-dropdown-item command="export" icon="el-icon-download">导出会话记忆文件</el-dropdown-item>
                    <el-dropdown-item command="delete" icon="el-icon-delete" divided>删除会话</el-dropdown-item>
                  </el-dropdown-menu>
                </el-dropdown>
              </div>
              <div class="board-item-workspace">
                <span v-if="item.workspaceId != null" class="board-workspace-chip" :title="item.workspacePath">
                  <svg viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M2.4 12.2V3.75A1.35 1.35 0 0 1 3.75 2.4h1.1c.42 0 .82.17 1.1.47l.55.6c.28.3.68.47 1.1.47h3.9a1.35 1.35 0 0 1 1.35 1.35v6.91a1.35 1.35 0 0 1-1.35 1.35H3.75A1.35 1.35 0 0 1 2.4 12.2z" />
                    <path d="M2.4 6.9h10.45" />
                  </svg>
                  <span class="board-workspace-name">{{ workspaceName(item) }}</span>
                </span>
                <span v-else class="board-workspace-plain">默认空间</span>
              </div>
              <div class="board-item-foot">
                <span class="board-meta board-meta--waiting">{{ waitingMeta(item) }}</span>
                <span class="board-enter-btn is-urgent" aria-hidden="true">进入会话</span>
              </div>
            </article>
            <p v-if="!waiting.length" class="board-empty">没有等待你审批的任务</p>
          </div>
        </section>

        <section class="board-column board-column--done">
          <header class="board-column-head">
            <span class="board-column-title">已完成</span>
            <div class="board-column-head-actions">
              <el-select
                v-if="showDoneScopeFilter"
                v-model="doneScope"
                size="mini"
                class="board-scope-select"
                title="按项目空间筛选已完成任务"
              >
                <el-option label="全部空间" value="" />
                <el-option
                  v-for="opt in doneScopeOptions"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
              <el-input
                v-model="doneKeyword"
                size="mini"
                class="board-search-input"
                placeholder="搜索会话"
                clearable
                prefix-icon="el-icon-search"
              />
              <span class="board-column-count">{{ doneTotal != null ? doneTotal : (filteredDone || []).length }}</span>
            </div>
          </header>
          <div class="board-list" @scroll.passive="onDoneScroll">
            <article
              v-for="item in (filteredDone || done)"
              :key="'done-' + item.id"
              class="board-item"
              role="button"
              tabindex="0"
              :aria-label="`进入会话：${item.title}`"
              @click="$emit('enter', item)"
              @keydown.enter.prevent="$emit('enter', item)"
              @keydown.space.prevent="$emit('enter', item)"
            >
              <div class="board-item-head">
                <div class="board-item-title" :title="item.title">{{ item.title }}</div>
                <span
                  v-if="statusLabel(item)"
                  class="board-status"
                  :class="statusClass(item)"
                >{{ statusLabel(item) }}</span>
                <el-dropdown
                  class="board-more"
                  trigger="click"
                  placement="bottom-end"
                  @command="$emit('session-command', $event, item)"
                  @click.native.stop
                >
                  <span class="board-more-trigger" title="更多操作"><i class="el-icon-more"></i></span>
                  <el-dropdown-menu slot="dropdown" class="session-action-menu">
                    <el-dropdown-item command="open" icon="el-icon-folder-opened">打开文件夹</el-dropdown-item>
                    <el-dropdown-item command="rename" icon="el-icon-edit">重命名</el-dropdown-item>
                    <el-dropdown-item command="export" icon="el-icon-download">导出会话记忆文件</el-dropdown-item>
                    <el-dropdown-item command="delete" icon="el-icon-delete" divided>删除会话</el-dropdown-item>
                  </el-dropdown-menu>
                </el-dropdown>
              </div>
              <div class="board-item-workspace">
                <span v-if="item.workspaceId != null" class="board-workspace-chip" :title="item.workspacePath">
                  <svg viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M2.4 12.2V3.75A1.35 1.35 0 0 1 3.75 2.4h1.1c.42 0 .82.17 1.1.47l.55.6c.28.3.68.47 1.1.47h3.9a1.35 1.35 0 0 1 1.35 1.35v6.91a1.35 1.35 0 0 1-1.35 1.35H3.75A1.35 1.35 0 0 1 2.4 12.2z" />
                    <path d="M2.4 6.9h10.45" />
                  </svg>
                  <span class="board-workspace-name">{{ workspaceName(item) }}</span>
                </span>
                <span v-else class="board-workspace-plain">默认空间</span>
              </div>
              <div class="board-item-foot">
                <span class="board-meta">
                  {{ relativeTime(item) }}<template v-if="item.messageCount"> · {{ item.messageCount }} 轮</template>
                </span>
                <span class="board-enter-btn" aria-hidden="true">进入会话</span>
              </div>
            </article>
            <p v-if="!(filteredDone || []).length" class="board-empty">{{ doneEmptyText }}</p>
          </div>
          <div v-if="doneLoading" class="board-column-foot">
            <span class="board-loading"><i class="el-icon-loading"></i> 加载中…</span>
          </div>
        </section>
      </template>
    </div>
  </el-dialog>
</template>

<script>
import {
  doneStatusLabel,
  filterByWorkspaceScope,
  formatRelativeActivity,
  turnElapsedMinutes,
  workspaceNameOf,
  workspaceScopeOptions
} from '../utils/taskBoardGroup'

/**
 * 任务看板弹窗：纯展示组件（props in / event out）。
 *
 * 不直接请求接口、不直接调 openSession —— 所有副作用留在 ChatWorkbench，
 * 便于后续移植成独立路由页。分类与排序已在父组件用 groupSessions 完成。
 *
 * 卡片右侧的「…」菜单与左栏会话列表完全一致（打开文件夹 / 重命名 / 导出会话记忆文件 / 删除会话），
 * 这里只把 command 原样抛给父组件，复用 handleSessionCommand 的同一套实现。
 *
 * 三栏卡片整体就是会话入口：点击卡片任意位置（含空白区域）都会 emit('enter')，
 * 右下角「进入会话」只是纯视觉提示，不再是按钮（否则会重复触发）。
 * 卡片内的「…」菜单自带 @click.native.stop，不会连带触发进入会话。
 */
export default {
  name: 'TaskBoardDialog',
  props: {
    visible: { type: Boolean, default: false },
    running: { type: Array, default: () => [] },
    waiting: { type: Array, default: () => [] },
    done: { type: Array, default: () => [] },
    workspaces: { type: Array, default: () => [] },
    loading: { type: Boolean, default: false },
    /** 「已完成」栏真实总数（不受筛选/搜索影响）；为空时退回已加载条数。 */
    doneTotal: { type: Number, default: null },
    /** 「已完成」栏是否还有更多可翻页数据。 */
    doneHasMore: { type: Boolean, default: false },
    /** 「已完成」栏是否正在加载下一页。 */
    doneLoading: { type: Boolean, default: false },
    agentName: { type: String, default: '' }
  },
  data() {
    return {
      /** 已完成栏的项目空间筛选键：'' = 全部，'default' = 默认空间，其它为 workspaceId 字符串。 */
      doneScope: '',
      /** 已完成栏的会话名模糊搜索关键字。 */
      doneKeyword: ''
    }
  },
  computed: {
    totalCount() {
      return this.running.length + this.waiting.length + this.done.length
    },
    allEmpty() {
      return this.totalCount === 0
    },
    /** 只列出已完成栏里实际出现过的空间。 */
    doneScopeOptions() {
      return workspaceScopeOptions(this.done, this.workspaces)
    },
    // 只要已完成栏有任务就展示筛选入口，避免"全部在同一个空间时看不到筛选"。
    showDoneScopeFilter() {
      return this.done.length > 0
    },
    filteredDone() {
      const list = filterByWorkspaceScope(this.done, this.doneScope)
      const keyword = this.doneKeyword.trim().toLowerCase()
      if (!keyword) return list
      return list.filter((item) =>
        String(item && item.title ? item.title : '')
          .toLowerCase()
          .includes(keyword)
      )
    },
    doneEmptyText() {
      if (this.doneKeyword.trim()) return '没有匹配的已完成任务'
      return this.doneScope ? '该项目空间下还没有已完成的任务' : '还没有已完成的任务'
    }
  },
  watch: {
    // 每次打开看板都清空筛选与搜索，避免上次条件让用户误以为任务不见了。
    visible(open) {
      if (open) {
        this.doneScope = ''
        this.doneKeyword = ''
      }
    },
    // 数据刷新后若筛选项已不存在（空间被删/任务出池），自动回退到全部。
    doneScopeOptions(options) {
      if (this.doneScope && !options.some((item) => item.value === this.doneScope)) {
        this.doneScope = ''
      }
    }
  },
  methods: {
    workspaceName(item) {
      return workspaceNameOf(item, this.workspaces)
    },
    /** 「已完成」列表滚动到底部附近时触发加载下一页。 */
    onDoneScroll(event) {
      if (!this.doneHasMore || this.doneLoading) return
      const el = event && event.target
      if (!el) return
      if (el.scrollTop + el.clientHeight >= el.scrollHeight - 40) {
        this.$emit('load-more')
      }
    },
    relativeTime(item) {
      return formatRelativeActivity(item)
    },
    /**
     * 等待审批栏的时间提示。
     *
     * 语义：`lastMessageAt` 在审批态取到的是**本轮开始时间**（该轮 AI 消息还没有
     * finished_at），不是"进入审批的时间"，所以不能说成"已等待"。
     * 短时段说「本轮已进行 N 分钟」；超过 1 小时则说明这轮早已停在那儿，
     * 直接给「已搁置 N 小时/天」更贴近用户判断，也避免出现 2368 分钟这种无效数字。
     */
    waitingMeta(item) {
      const minutes = turnElapsedMinutes(item)
      if (minutes == null) return '等待你处理'
      if (minutes < 1) return '本轮刚进入等待'
      if (minutes < 60) return `本轮已进行 ${minutes} 分钟`
      const hours = Math.floor(minutes / 60)
      if (hours < 24) return `已搁置 ${hours} 小时`
      return `已搁置 ${Math.floor(hours / 24)} 天`
    },
    statusLabel(item) {
      return doneStatusLabel(item)
    },
    statusClass(item) {
      const status = Number(item && item.status)
      if (status === 2) return 'is-finished'
      if (status === 4) return 'is-cancelling'
      if (status === 3) return 'is-failed'
      return 'is-idle'
    }
  }
}
</script>
