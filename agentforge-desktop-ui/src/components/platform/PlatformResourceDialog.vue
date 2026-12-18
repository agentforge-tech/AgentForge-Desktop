<template>
  <el-dialog
    :title="dialogTitle"
    :visible="visible"
    width="min(1180px, calc(100vw - 56px))"
    top="6vh"
    append-to-body
    custom-class="platform-resource-select-dialog"
    @close="$emit('close')"
  >
    <div class="prs-workspace" v-loading="loading">
      <div class="prs-toolbar">
        <p class="prs-toolbar-desc">{{ toolbarDesc }}</p>
        <div class="prs-toolbar-actions">
          <el-input
            v-model.trim="keyword"
            size="small"
            clearable
            prefix-icon="el-icon-search"
            :placeholder="searchPlaceholder"
            class="prs-search"
            @input="handleSearch"
            @keyup.enter.native="handleSearch"
          />
          <el-select
            v-if="type === 'knowledge' || type === 'plugin' || type === 'mcp'"
            v-model="filter"
            size="small"
            class="prs-filter"
            @change="handleFilterChange"
          >
            <el-option label="全部" value="all" />
            <el-option label="已选中" value="selected" />
          </el-select>
          <span v-if="selectedSummaryCount > 0" class="prs-selected-summary">
            {{ selectedSummaryLabel }} <em>{{ selectedSummaryCount }}</em> 个
          </span>
        </div>
      </div>

      <div class="prs-body">
        <!-- 知识库 -->
        <template v-if="type === 'knowledge'">
          <div v-if="items.length" class="prs-grid prs-grid-knowledge">
            <div
              v-for="kb in items"
              :key="kb.id"
              class="prs-card prs-kb-card"
              :class="{ 'is-selected': isKnowledgeSelected(kb), 'is-saving': savingKey === 'kb-' + kb.id }"
              @click="toggleKnowledge(kb)"
            >
              <div class="prs-card-head">
                <span class="prs-icon" :class="kb.type === 'YUQUE' ? 'is-yuque' : 'is-custom'">
                  <img :src="knowledgeAvatar(kb.type)" alt="" />
                </span>
                <div class="prs-title">
                  <div class="prs-title-name" :title="kb.name">{{ kb.name || kb.id }}</div>
                  <div class="prs-title-meta">
                    <i class="el-icon-document"></i> {{ kb.documentCount || 0 }} 篇文档
                  </div>
                </div>
                <div class="prs-card-extra">
                  <el-tag size="mini" :type="kb.type === 'YUQUE' ? 'success' : 'info'" class="prs-type-tag">
                    {{ kb.type === 'YUQUE' ? '语雀' : '自定义' }}
                  </el-tag>
                  <el-checkbox
                    :value="isKnowledgeSelected(kb)"
                    :disabled="savingKey === 'kb-' + kb.id"
                    @click.native.stop
                    @change="toggleKnowledge(kb)"
                  />
                </div>
              </div>
              <p class="prs-card-desc" :title="kb.description">{{ kb.description || '暂无描述' }}</p>
              <div class="prs-card-foot">
                <el-tag
                  v-if="kb.isPublic != null"
                  size="mini"
                  :type="Number(kb.isPublic) === 1 ? 'success' : 'info'"
                  class="prs-status-tag"
                >
                  {{ Number(kb.isPublic) === 1 ? '已开放' : '未开放' }}
                </el-tag>
                <span v-if="savingKey === 'kb-' + kb.id" class="prs-linked-saving">
                  <i class="el-icon-loading"></i> 保存中
                </span>
                <span v-else-if="isKnowledgeSelected(kb)" class="prs-linked">
                  <i class="el-icon-success"></i> 已关联
                </span>
              </div>
            </div>
          </div>
          <div v-else-if="!loading" class="prs-empty">
            <i class="el-icon-collection"></i>
            <strong>暂无可用知识库</strong>
            <span>请先到知识库管理中创建知识库</span>
          </div>
        </template>

        <!-- 插件 -->
        <template v-else-if="type === 'plugin'">
          <div v-if="items.length" class="prs-plugin-list">
            <div v-for="plugin in items" :key="plugin.id" class="prs-plugin-item">
              <div class="prs-plugin-head" @click="togglePluginExpand(plugin)">
                <i class="el-icon-arrow-down prs-expand" :class="{ 'is-open': plugin._expanded }"></i>
                <el-checkbox
                  :value="isPluginSelected(plugin)"
                  :indeterminate="isPluginIndeterminate(plugin)"
                  :disabled="savingKey === 'plugin-' + plugin.id"
                  @click.native.stop
                  @change="togglePlugin(plugin, $event)"
                >{{ plugin.name || plugin.id }}</el-checkbox>
                <span class="prs-plugin-desc">{{ plugin.description || '暂无描述' }}</span>
                <el-tag size="mini" type="info">{{ plugin._methods ? plugin._methods.length : (plugin.methodCount || 0) }} 个工具</el-tag>
              </div>
              <div v-show="plugin._expanded" class="prs-plugin-methods">
                <div v-if="plugin._methodsLoading" class="prs-methods-loading">
                  <i class="el-icon-loading"></i> 加载中...
                </div>
                <div v-else-if="!plugin._methods || !plugin._methods.length" class="prs-methods-empty">
                  暂无可用工具
                </div>
                <template v-else>
                  <div v-for="method in plugin._methods" :key="method.id" class="prs-method-item">
                    <el-checkbox
                      :value="isMethodSelected(plugin.id, method.id)"
                      :disabled="savingKey === 'plugin-' + plugin.id"
                      @change="toggleMethod(plugin, method, $event)"
                    >{{ method.methodName }}</el-checkbox>
                    <span class="prs-method-desc">{{ method.methodDescription || '暂无描述' }}</span>
                  </div>
                </template>
              </div>
            </div>
          </div>
          <div v-else-if="!loading" class="prs-empty">
            <i class="el-icon-s-cooperation"></i>
            <strong>暂无可用插件</strong>
            <span>请先到插件管理中创建或开放插件</span>
          </div>
        </template>

        <!-- MCP -->
        <template v-else-if="type === 'mcp'">
          <div v-if="items.length" class="prs-plugin-list">
            <div v-for="plugin in items" :key="plugin.id" class="prs-plugin-item">
              <div class="prs-plugin-head" @click="toggleMcpExpand(plugin)">
                <i class="el-icon-arrow-down prs-expand" :class="{ 'is-open': plugin._expanded }"></i>
                <el-checkbox
                  :value="isMcpSelected(plugin)"
                  :indeterminate="isMcpIndeterminate(plugin)"
                  :disabled="savingKey === 'mcp-' + plugin.id"
                  @click.native.stop
                  @change="toggleMcpPlugin(plugin, $event)"
                >{{ plugin.name || plugin.id }}</el-checkbox>
                <span class="prs-plugin-desc">{{ plugin.description || '暂无描述' }}</span>
                <el-tag size="mini" type="info">{{ enabledMcpServers(plugin).length }} 个 Server</el-tag>
              </div>
              <div v-show="plugin._expanded" class="prs-plugin-methods">
                <div v-if="!enabledMcpServers(plugin).length" class="prs-methods-empty">暂无可用 Server</div>
                <div v-for="server in enabledMcpServers(plugin)" :key="server.id" class="prs-method-item">
                  <el-checkbox
                    :value="isMcpServerSelected(plugin.id, server.id)"
                    :disabled="savingKey === 'mcp-' + plugin.id"
                    @change="toggleMcpServer(plugin, server, $event)"
                  >{{ server.serverName }}</el-checkbox>
                  <el-tag size="mini">{{ server.transportType === 'sse' ? 'SSE' : 'Streamable HTTP' }}</el-tag>
                </div>
              </div>
            </div>
          </div>
          <div v-else-if="!loading" class="prs-empty">
            <i class="el-icon-connection"></i>
            <strong>暂无可用 MCP 插件</strong>
            <span>请先到 MCP 管理中创建或开放插件</span>
          </div>
        </template>

        <!-- 关联 Agent -->
        <template v-else>
          <div v-if="items.length" class="prs-grid prs-grid-agents">
            <button
              v-for="agent in items"
              :key="agent.aid"
              type="button"
              class="prs-agent-card"
              :class="{ 'is-selected': isAgentSelected(agent.aid), 'is-saving': savingKey === 'agent-' + agent.aid }"
              :disabled="Boolean(savingKey)"
              @click="toggleAgent(agent)"
            >
              <span class="prs-agent-avatar">
                <img v-if="agent.avatar" :src="assetUrl(agent.avatar)" alt="" />
                <i v-else class="el-icon-user"></i>
              </span>
              <span class="prs-agent-body">
                <span class="prs-agent-title" :title="agent.name || agent.aid">{{ agent.name || agent.aid }}</span>
                <span class="prs-agent-desc">{{ agent.description || '暂无描述' }}</span>
                <span class="prs-agent-meta">{{ agent.mine ? '我的 Agent' : `${agent.creatorNickname || '未知创建人'} · 开放 Agent` }}</span>
              </span>
              <span class="prs-agent-state">
                <i v-if="savingKey === 'agent-' + agent.aid" class="el-icon-loading"></i>
                <i v-else-if="isAgentSelected(agent.aid)" class="el-icon-success"></i>
                <i v-else class="el-icon-circle-plus-outline"></i>
                {{ savingKey === 'agent-' + agent.aid ? '保存中' : (isAgentSelected(agent.aid) ? '已关联' : '关联') }}
              </span>
            </button>
          </div>
          <div v-else-if="!loading" class="prs-empty">
            <i class="el-icon-user"></i>
            <strong>{{ keyword ? '没有匹配的 Agent' : '暂无可关联 Agent' }}</strong>
            <span>{{ keyword ? '请尝试其他关键词' : '可关联我的 Agent 或已开放的 Agent' }}</span>
          </div>
        </template>
      </div>

      <div v-if="showPagination" class="prs-pagination">
        <span>已关联 {{ selectedSummaryCount }} 项</span>
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :current-page="currentPage"
          :page-size="pageSize"
          :page-sizes="[12, 24, 36]"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </div>
  </el-dialog>
</template>

<script>
import yuqueLogoImg from '../../assets/knowledge/yuque.png'
import customKnowledgeLogoImg from '../../assets/knowledge/custom-knowledge-logo.png'
import {
  bindDesktopResources,
  queryDesktopKnowledge,
  queryDesktopPlugins,
  fetchDesktopPluginMethods,
  queryDesktopMcp,
  queryDesktopAgents
} from '../../api/desktopAgent'

const TYPE_META = {
  knowledge: {
    title: '知识库',
    desc: '勾选知识库即可关联到当前工作台 Agent，点击后立即生效',
    search: '搜索知识库名称'
  },
  plugin: {
    title: '插件工具',
    desc: '勾选插件工具即可关联到当前工作台 Agent，点击后立即生效',
    search: '搜索插件名称'
  },
  mcp: {
    title: 'MCP',
    desc: '勾选 MCP Server 即可关联到当前工作台 Agent，点击后立即生效',
    search: '搜索 MCP 插件名称'
  },
  'related-agent': {
    title: '关联 Agent',
    desc: '点击卡片即可关联或取消关联，配置保存后在下一次对话中生效',
    search: '搜索 Agent'
  }
}

export default {
  name: 'PlatformResourceDialog',
  props: {
    visible: { type: Boolean, default: false },
    type: { type: String, default: 'knowledge' },
    binding: { type: Object, default: null },
    assetBaseUrl: { type: String, default: '' }
  },
  data: () => ({
    loading: false,
    savingKey: '',
    keyword: '',
    filter: 'all',
    currentPage: 1,
    pageSize: 12,
    total: 0,
    items: [],
    selectedKnowledge: [],
    selectedPlugins: {},
    selectedMcp: {},
    selectedAids: []
  }),
  computed: {
    meta() {
      return TYPE_META[this.type] || TYPE_META.knowledge
    },
    dialogTitle() {
      return this.meta.title
    },
    toolbarDesc() {
      return this.meta.desc
    },
    searchPlaceholder() {
      return this.meta.search
    },
    selectedSummaryCount() {
      if (this.type === 'knowledge') return this.selectedKnowledge.length
      if (this.type === 'plugin') {
        return Object.values(this.selectedPlugins).filter((ids) => ids && ids.length).length
      }
      if (this.type === 'mcp') {
        return Object.values(this.selectedMcp).filter((ids) => ids && ids.length).length
      }
      return this.selectedAids.length
    },
    selectedSummaryLabel() {
      if (this.type === 'knowledge') return '已关联'
      if (this.type === 'plugin') return '已关联插件'
      if (this.type === 'mcp') return '已关联 MCP'
      return '已关联'
    },
    showPagination() {
      return this.total > 0
    }
  },
  watch: {
    visible(value) {
      if (value) {
        this.keyword = ''
        this.filter = 'all'
        this.currentPage = 1
        this.resetFromBinding()
        this.loadPage()
      }
    },
    type() {
      if (this.visible) {
        this.keyword = ''
        this.filter = 'all'
        this.currentPage = 1
        this.resetFromBinding()
        this.loadPage()
      }
    }
  },
  methods: {
    resetFromBinding() {
      const binding = this.binding || {}
      this.selectedKnowledge = (binding.knowledgeIds || []).map(Number)
      const plugins = {}
      ;(binding.plugins || []).forEach((item) => {
        plugins[String(item.pluginId)] = (item.pluginMethodIds || []).map(Number)
      })
      this.selectedPlugins = plugins
      const mcp = {}
      ;(binding.mcpPlugins || []).forEach((item) => {
        mcp[String(item.pluginId)] = (item.serverIds || []).map(Number)
      })
      this.selectedMcp = mcp
      this.selectedAids = (binding.relAgentAids || []).map(String)
    },
    async loadPage() {
      if (this.type === 'related-agent') {
        await this.loadAgents()
        return
      }
      this.loading = true
      try {
        const params = {
          currentPage: this.currentPage,
          pageSize: this.pageSize,
          name: this.keyword || undefined,
          filter: this.filter
        }
        let result = null
        if (this.type === 'knowledge') {
          params.selectedIds = this.selectedKnowledge.slice()
          result = await queryDesktopKnowledge(params)
        } else if (this.type === 'plugin') {
          params.selectedIds = Object.keys(this.selectedPlugins).map(Number)
          result = await queryDesktopPlugins(params)
        } else {
          params.selectedIds = Object.keys(this.selectedMcp).map(Number)
          result = await queryDesktopMcp(params)
        }
        const page = result || {}
        this.items = (page.data || []).map((item) => ({
          ...item,
          _expanded: false,
          _methods: null,
          _methodsLoading: false
        }))
        this.total = page.totalCount || 0
        if (this.type === 'knowledge' && Array.isArray(page.selectedIds)) {
          this.selectedKnowledge = page.selectedIds.map(Number)
        }
      } catch (_error) {
        this.items = []
        this.total = 0
      } finally {
        this.loading = false
      }
    },
    async loadAgents() {
      this.loading = true
      try {
        const result = await queryDesktopAgents({
          currentPage: this.currentPage,
          pageSize: this.pageSize,
          name: this.keyword || undefined
        })
        const page = result || {}
        this.items = page.data || []
        this.total = page.totalCount || 0
      } catch (_error) {
        this.items = []
        this.total = 0
      } finally {
        this.loading = false
      }
    },
    handleSearch() {
      this.currentPage = 1
      this.loadPage()
    },
    handleFilterChange() {
      this.currentPage = 1
      this.loadPage()
    },
    handlePageChange(page) {
      this.currentPage = page
      this.loadPage()
    },
    handleSizeChange(size) {
      this.pageSize = size
      this.currentPage = 1
      this.loadPage()
    },
    assetUrl(url) {
      if (!url) return ''
      if (/^https?:\/\//i.test(url) || url.startsWith('data:')) return url
      const base = String(this.assetBaseUrl || '').replace(/\/+$/, '')
      return base ? `${base}${url.startsWith('/') ? '' : '/'}${url}` : url
    },
    knowledgeAvatar(type) {
      if (type === 'YUQUE') return yuqueLogoImg
      return customKnowledgeLogoImg
    },
    // ---- 知识库 ----
    isKnowledgeSelected(kb) {
      return this.selectedKnowledge.includes(Number(kb.id))
    },
    toggleKnowledge(kb) {
      const id = Number(kb.id)
      const selected = this.isKnowledgeSelected(kb)
      const nextIds = selected
        ? this.selectedKnowledge.filter((item) => item !== id)
        : [...this.selectedKnowledge, id]
      const message = selected
        ? `已取消集成知识库：${kb.name || id}`
        : `已集成知识库：${kb.name || id}`
      return this.saveBinding('kb-' + id, { knowledgeIds: nextIds }, message).then((saved) => {
        if (!saved) return
        this.selectedKnowledge = nextIds
        // 「已选中」视图下取消关联后，从列表与总数中即时移除该项
        if (this.filter === 'selected' && selected) {
          this.items = this.items.filter((item) => Number(item.id) !== id)
          this.total = Math.max(0, this.total - 1)
        }
      })
    },
    // ---- 插件 ----
    isPluginSelected(plugin) {
      const ids = this.selectedPlugins[String(plugin.id)] || []
      return ids.length > 0
    },
    isPluginIndeterminate(plugin) {
      const ids = this.selectedPlugins[String(plugin.id)] || []
      const methods = plugin._methods || []
      if (!ids.length || !methods.length) return false
      return methods.some((m) => ids.includes(Number(m.id))) && !methods.every((m) => ids.includes(Number(m.id)))
    },
    isMethodSelected(pluginId, methodId) {
      const ids = this.selectedPlugins[String(pluginId)] || []
      return ids.includes(Number(methodId))
    },
    async togglePluginExpand(plugin) {
      plugin._expanded = !plugin._expanded
      if (plugin._expanded && !plugin._methods && !plugin._methodsLoading) {
        plugin._methodsLoading = true
        try {
          plugin._methods = (await fetchDesktopPluginMethods(plugin.id)) || []
        } catch (_error) {
          plugin._methods = []
        } finally {
          plugin._methodsLoading = false
        }
      }
    },
    async togglePlugin(plugin, checked) {
      const key = String(plugin.id)
      if (checked) {
        if (!plugin._methods) {
          plugin._methodsLoading = true
          try {
            plugin._methods = (await fetchDesktopPluginMethods(plugin.id)) || []
          } catch (_error) {
            plugin._methods = []
          } finally {
            plugin._methodsLoading = false
          }
        }
        const next = { ...this.selectedPlugins, [key]: plugin._methods.map((m) => Number(m.id)) }
        const saved = await this.saveBinding(
          'plugin-' + plugin.id,
          { plugins: next },
          `已集成插件：${plugin.name || plugin.id}`)
        if (saved) this.selectedPlugins = next
      } else {
        const next = { ...this.selectedPlugins }
        delete next[key]
        const saved = await this.saveBinding(
          'plugin-' + plugin.id,
          { plugins: next },
          `已取消集成插件：${plugin.name || plugin.id}`)
        if (saved) {
          this.selectedPlugins = next
          if (this.filter === 'selected') this.loadPage()
        }
      }
    },
    async toggleMethod(plugin, method, checked) {
      const key = String(plugin.id)
      const current = this.selectedPlugins[key] || []
      const methodId = Number(method.id)
      const nextIds = checked
        ? Array.from(new Set([...current, methodId]))
        : current.filter((id) => id !== methodId)
      const next = { ...this.selectedPlugins }
      if (nextIds.length) next[key] = nextIds
      else delete next[key]
      const message = checked
        ? `已集成插件工具：${method.methodName || method.id}`
        : `已取消集成插件工具：${method.methodName || method.id}`
      const saved = await this.saveBinding('plugin-' + plugin.id, { plugins: next }, message)
      if (saved) {
        this.selectedPlugins = next
        if (this.filter === 'selected') this.loadPage()
      }
    },
    // ---- MCP ----
    enabledMcpServers(plugin) {
      return (plugin.servers || []).filter((server) => Number(server.status) === 1)
    },
    isMcpSelected(plugin) {
      const ids = this.selectedMcp[String(plugin.id)] || []
      const servers = this.enabledMcpServers(plugin)
      return servers.length > 0 && servers.every((server) => ids.includes(Number(server.id)))
    },
    isMcpIndeterminate(plugin) {
      const ids = this.selectedMcp[String(plugin.id)] || []
      const servers = this.enabledMcpServers(plugin)
      const count = servers.filter((server) => ids.includes(Number(server.id))).length
      return count > 0 && count < servers.length
    },
    isMcpServerSelected(pluginId, serverId) {
      const ids = this.selectedMcp[String(pluginId)] || []
      return ids.includes(Number(serverId))
    },
    toggleMcpExpand(plugin) {
      plugin._expanded = !plugin._expanded
    },
    async toggleMcpPlugin(plugin, checked) {
      const key = String(plugin.id)
      const next = { ...this.selectedMcp }
      if (checked) next[key] = this.enabledMcpServers(plugin).map((s) => Number(s.id))
      else delete next[key]
      const message = checked
        ? `已集成 MCP 插件：${plugin.name || plugin.id}`
        : `已取消集成 MCP 插件：${plugin.name || plugin.id}`
      const saved = await this.saveBinding('mcp-' + plugin.id, { mcpPlugins: next }, message)
      if (saved) {
        this.selectedMcp = next
        if (this.filter === 'selected') this.loadPage()
      }
    },
    async toggleMcpServer(plugin, server, checked) {
      const key = String(plugin.id)
      const current = this.selectedMcp[key] || []
      const serverId = Number(server.id)
      const nextIds = checked
        ? Array.from(new Set([...current, serverId]))
        : current.filter((id) => id !== serverId)
      const next = { ...this.selectedMcp }
      if (nextIds.length) next[key] = nextIds
      else delete next[key]
      const message = checked
        ? `已集成 MCP Server：${server.serverName || server.id}`
        : `已取消集成 MCP Server：${server.serverName || server.id}`
      const saved = await this.saveBinding('mcp-' + plugin.id, { mcpPlugins: next }, message)
      if (saved) {
        this.selectedMcp = next
        if (this.filter === 'selected') this.loadPage()
      }
    },
    // ---- 关联 Agent ----
    isAgentSelected(aid) {
      return this.selectedAids.includes(String(aid))
    },
    async toggleAgent(agent) {
      const aid = String(agent.aid)
      const selected = this.isAgentSelected(aid)
      const nextAids = selected
        ? this.selectedAids.filter((item) => item !== aid)
        : [...this.selectedAids, aid]
      const message = selected
        ? `已取消集成关联 Agent：${agent.name || aid}`
        : `已集成关联 Agent：${agent.name || aid}`
      const saved = await this.saveBinding('agent-' + aid, { relAgentAids: nextAids }, message)
      if (saved) this.selectedAids = nextAids
    },
    buildPayload(overrides = {}) {
      const binding = this.binding || {}
      const knowledgeIds = overrides.knowledgeIds != null
        ? overrides.knowledgeIds.map(Number)
        : this.selectedKnowledge.map(Number)
      const pluginMap = overrides.plugins || this.selectedPlugins
      const plugins = Object.entries(pluginMap)
        .filter(([, ids]) => ids && ids.length)
        .map(([pluginId, ids]) => ({
          pluginId: Number(pluginId),
          pluginMethodIds: ids.map(Number)
        }))
      const mcpMap = overrides.mcpPlugins || this.selectedMcp
      const mcpPlugins = Object.entries(mcpMap)
        .filter(([, ids]) => ids && ids.length)
        .map(([pluginId, ids]) => ({
          pluginId: Number(pluginId),
          serverIds: ids.map(Number)
        }))
      const relAgentAids = overrides.relAgentAids != null
        ? overrides.relAgentAids.map(String)
        : this.selectedAids.map(String)
      return {
        agentConfig: {
          schemaVersion: 1,
          knowledgeIds,
          skillConfig: { plugins, mcpPlugins },
          relAgentConfig: { relAgentAids }
        }
      }
    },
    async saveBinding(savingKey, overrides, successMessage) {
      if (this.savingKey) return false
      this.savingKey = savingKey
      try {
        const binding = await bindDesktopResources(this.buildPayload(overrides))
        this.$message.success(successMessage || '平台资源已更新')
        this.$emit('bound', binding)
        // 版本号更新后同步本地 binding 引用，避免后续保存误用旧版本
        if (this.binding && binding) {
          this.binding.configVersion = binding.configVersion
        }
        return true
      } catch (error) {
        this.$message.error(error.message || '资源绑定更新失败')
        return false
      } finally {
        this.savingKey = ''
      }
    }
  }
}
</script>

<style scoped>
.prs-workspace { min-height: 420px; }
.prs-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 14px; }
.prs-toolbar-desc { margin: 0; color: #6b7a99; font-size: 12.5px; }
.prs-toolbar-actions { display: flex; align-items: center; gap: 10px; flex-shrink: 0; }
.prs-search { width: 240px; }
.prs-filter { width: 108px; }
.prs-selected-summary { color: #6b7a99; font-size: 12px; white-space: nowrap; }
.prs-selected-summary em { color: #315efb; font-style: normal; font-weight: 600; }
.prs-body { min-height: 360px; max-height: 60vh; overflow-y: auto; padding: 2px; }
.prs-grid { display: grid; gap: 12px; align-content: start; }
.prs-grid-knowledge { grid-template-columns: repeat(4, minmax(0, 1fr)); }
.prs-grid-agents { grid-template-columns: repeat(2, minmax(0, 1fr)); }
@media (max-width: 1100px) { .prs-grid-knowledge { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 800px) { .prs-grid-knowledge, .prs-grid-agents { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
.prs-card { display: flex; min-height: 156px; padding: 13px; flex-direction: column; border: 1px solid #e3e8f0; border-radius: 11px; background: #fff; cursor: pointer; transition: border-color .18s ease, box-shadow .18s ease, background .18s ease; }
.prs-card:hover { border-color: #b9c8ff; box-shadow: 0 8px 20px rgba(49, 94, 251, .08); }
.prs-card.is-selected { border-color: #315efb; background: #f5f8ff; }
.prs-kb-card.is-saving { opacity: .75; cursor: wait; }
.prs-card-head { display: flex; align-items: flex-start; gap: 10px; }
.prs-icon { display: inline-flex; align-items: center; justify-content: center; width: 34px; height: 34px; flex: 0 0 34px; overflow: hidden; border-radius: 9px; background: #eef3ff; color: #5a7bd8; font-size: 17px; }
.prs-icon img { width: 100%; height: 100%; object-fit: cover; }
.prs-icon.is-yuque { background: #e9f7ef; color: #22a06b; }
.prs-title { display: flex; min-width: 0; flex: 1; flex-direction: column; gap: 3px; }
.prs-title-name { overflow: hidden; color: #1f2937; font-size: 13px; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.prs-title-meta { color: #98a2b3; font-size: 10.5px; }
.prs-title-meta i { margin-right: 3px; }
.prs-card-extra { display: flex; align-items: center; gap: 8px; flex-shrink: 0; }
.prs-card-desc { display: -webkit-box; min-height: 34px; margin: 10px 0 8px; overflow: hidden; color: #8a94a3; font-size: 11.5px; line-height: 17px; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.prs-card-foot { display: flex; align-items: center; justify-content: space-between; margin-top: auto; padding-top: 8px; border-top: 1px solid #f0f3f8; font-size: 11px; }
.prs-linked { color: #22a06b; }
.prs-linked-saving { color: #315efb; }
.prs-linked i, .prs-linked-saving i { margin-right: 3px; }
.prs-plugin-list { display: flex; flex-direction: column; gap: 10px; }
.prs-plugin-item { overflow: hidden; border: 1px solid #e3e8f0; border-radius: 10px; background: #fff; }
.prs-plugin-head { display: flex; min-height: 54px; align-items: center; gap: 11px; padding: 8px 14px; cursor: pointer; background: #fafbfd; }
.prs-expand { color: #909399; transition: transform .2s; }
.prs-expand.is-open { transform: rotate(180deg); }
.prs-plugin-desc { min-width: 0; flex: 1; overflow: hidden; color: #8a94a3; font-size: 12px; white-space: nowrap; text-overflow: ellipsis; }
.prs-plugin-methods { padding: 10px 14px 12px 46px; }
.prs-method-item { display: flex; align-items: center; gap: 12px; min-height: 34px; border-bottom: 1px solid #f0f3f8; }
.prs-method-item:last-child { border-bottom: 0; }
.prs-method-desc { min-width: 0; flex: 1; overflow: hidden; color: #8a94a3; font-size: 12px; white-space: nowrap; text-overflow: ellipsis; }
.prs-methods-loading, .prs-methods-empty { color: #98a2b3; font-size: 12px; padding: 6px 0; }
.prs-agent-card { display: flex; min-width: 0; min-height: 112px; align-items: flex-start; gap: 12px; padding: 14px; border: 1px solid #e3e8f0; border-radius: 11px; background: #fff; color: inherit; text-align: left; cursor: pointer; transition: border-color .18s ease, box-shadow .18s ease, background .18s ease; }
.prs-agent-card:hover { border-color: #b9c8ff; box-shadow: 0 8px 20px rgba(49, 94, 251, .08); }
.prs-agent-card.is-selected { border-color: #315efb; background: #f5f8ff; }
.prs-agent-card.is-saving { cursor: wait; opacity: .75; }
.prs-agent-avatar { display: inline-flex; align-items: center; justify-content: center; width: 38px; height: 38px; flex: 0 0 38px; overflow: hidden; border-radius: 9px; background: #eef3ff; color: #5a7bd8; font-size: 18px; }
.prs-agent-avatar img { width: 100%; height: 100%; object-fit: cover; }
.prs-agent-body { display: flex; min-width: 0; flex: 1; flex-direction: column; gap: 4px; }
.prs-agent-title { overflow: hidden; color: #1f2937; font-size: 13px; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.prs-agent-desc { display: -webkit-box; min-height: 32px; overflow: hidden; color: #8a94a3; font-size: 11px; line-height: 16px; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.prs-agent-meta { margin-top: auto; color: #98a2b3; font-size: 10.5px; }
.prs-agent-state { flex-shrink: 0; color: #98a2b3; font-size: 10.5px; white-space: nowrap; }
.prs-agent-card.is-selected .prs-agent-state { color: #315efb; }
.prs-agent-state i { margin-right: 3px; }
.prs-empty { display: flex; min-height: 260px; align-items: center; justify-content: center; flex-direction: column; gap: 8px; color: #98a2b3; border: 1px dashed #d6dce5; border-radius: 10px; }
.prs-empty i { font-size: 28px; color: #7e8fbd; }
.prs-empty strong { color: #6b7a99; font-size: 13px; }
.prs-empty span { font-size: 11px; }
.prs-pagination { display: flex; align-items: center; justify-content: space-between; margin-top: 12px; padding-top: 12px; border-top: 1px solid #eef1f5; color: #98a2b3; font-size: 11.5px; }
</style>
