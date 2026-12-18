<template>
  <el-dialog
    title="平台资源绑定"
    :visible="visible"
    width="min(920px, calc(100vw - 64px))"
    top="7vh"
    append-to-body
    custom-class="platform-resource-dialog"
    @close="$emit('close')"
  >
    <div class="platform-resource-dialog-toolbar">
      <span class="platform-resource-dialog-muted">
        配置版本 {{ binding && binding.configVersion != null ? binding.configVersion : '-' }}
      </span>
      <el-input
        v-model="keyword"
        size="mini"
        clearable
        placeholder="搜索资源"
        class="platform-resource-dialog-search"
        @clear="reload"
        @keyup.enter.native="reload"
      >
        <el-button slot="append" size="mini" icon="el-icon-search" @click="reload" />
      </el-input>
    </div>

    <div class="platform-resource-dialog-tabs">
      <button
        v-for="tab in tabs"
        :key="tab.key"
        type="button"
        class="platform-resource-dialog-tab"
        :class="{ active: activeType === tab.key }"
        @click="switchType(tab.key)"
      >
        <i :class="tab.icon"></i>
        <span>{{ tab.label }}</span>
      </button>
    </div>

    <div v-loading="loading" class="platform-resource-dialog-list">
      <div v-if="items.length" class="platform-resource-card-grid" :class="'type-' + activeType">
        <label
          v-for="item in items"
          :key="item.key"
          class="platform-resource-card"
          :class="{ 'is-selected': isSelected(item) }"
        >
          <div class="platform-resource-card-head">
            <span class="platform-resource-card-icon">
              <img v-if="item.avatar" :src="assetUrl(item.avatar)" alt="" />
              <i v-else :class="item.icon"></i>
            </span>
            <span class="platform-resource-card-title">
              <b :title="item.name || item.key">{{ item.name || item.key }}</b>
              <small>{{ item.meta }}</small>
            </span>
            <el-checkbox :value="isSelected(item)" @change="toggle(item, $event)" />
          </div>
          <p class="platform-resource-card-desc" :title="item.description">
            {{ item.description || '暂无描述' }}
          </p>
          <div class="platform-resource-card-foot">
            <span v-if="isSelected(item)" class="is-linked"><i class="el-icon-success"></i> 已关联</span>
            <span v-else class="is-unlinked"><i class="el-icon-circle-plus-outline"></i> 点击关联</span>
          </div>
        </label>
      </div>
      <div v-if="!loading && !items.length" class="platform-resource-dialog-empty">
        当前暂无可选资源
      </div>
    </div>

    <div class="platform-resource-dialog-pager">
      <span>已选 {{ selectedCount }} 项 · 共 {{ total }} 项</span>
      <div>
        <el-button size="mini" :disabled="page.currentPage <= 1" @click="prevPage">上一页</el-button>
        <el-button size="mini" :disabled="page.currentPage * page.pageSize >= total" @click="nextPage">下一页</el-button>
      </div>
    </div>

    <span slot="footer">
      <el-button size="small" @click="$emit('close')">取消</el-button>
      <el-button size="small" type="primary" :loading="saving" @click="save">保存绑定</el-button>
    </span>
  </el-dialog>
</template>

<script>
import { bindDesktopResources, fetchDesktopResourcePage } from '../../api/desktopAgent'

const PAGE_SIZE = 12

export default {
  name: 'PlatformResourceBindingDrawer',
  props: {
    visible: { type: Boolean, default: false },
    binding: { type: Object, default: null },
    initialType: { type: String, default: 'knowledge' },
    assetBaseUrl: { type: String, default: '' }
  },
  data: () => ({
    activeType: 'knowledge',
    keyword: '',
    loading: false,
    saving: false,
    total: 0,
    page: { currentPage: 1, pageSize: PAGE_SIZE },
    items: [],
    selected: {
      knowledge: [],
      plugin: [],
      mcp: [],
      'related-agent': []
    }
  }),
  computed: {
    tabs() {
      return [
        { key: 'knowledge', label: '知识库', icon: 'el-icon-notebook-2' },
        { key: 'plugin', label: '插件', icon: 'el-icon-briefcase' },
        { key: 'mcp', label: 'MCP', icon: 'el-icon-connection' },
        { key: 'related-agent', label: '关联 Agent', icon: 'el-icon-user' }
      ]
    },
    selectedCount() {
      return (this.selected[this.activeType] || []).length
    }
  },
  watch: {
    visible(value) {
      if (value) {
        this.activeType = this.initialType || 'knowledge'
        this.resetFromBinding()
        this.reload()
      }
    },
    initialType(value) {
      if (this.visible) this.switchType(value || 'knowledge')
    }
  },
  methods: {
    switchType(type) {
      this.activeType = type
      this.keyword = ''
      this.page.currentPage = 1
      this.reload()
    },
    reload() {
      this.page.currentPage = 1
      this.loadPage()
    },
    prevPage() {
      if (this.page.currentPage <= 1) return
      this.page.currentPage -= 1
      this.loadPage()
    },
    nextPage() {
      if (this.page.currentPage * this.page.pageSize >= this.total) return
      this.page.currentPage += 1
      this.loadPage()
    },
    async loadPage() {
      this.loading = true
      try {
        const result = await fetchDesktopResourcePage(this.activeType, {
          currentPage: this.page.currentPage,
          pageSize: this.page.pageSize,
          name: this.keyword
        })
        this.items = this.normalizeItems(result && result.data)
        this.total = (result && result.totalCount) || 0
      } catch (_error) {
        this.items = []
        this.total = 0
      } finally {
        this.loading = false
      }
    },
    normalizeItems(list) {
      return (list || []).map((item) => {
        if (this.activeType === 'related-agent') {
          return {
            key: item.aid,
            name: item.name,
            description: item.description,
            avatar: item.avatar,
            icon: 'el-icon-user',
            meta: item.creatorNickname ? `${item.creatorNickname} · 开放 Agent` : '开放 Agent',
            raw: item
          }
        }
        const key = item.id == null ? item.code : item.id
        if (this.activeType === 'knowledge') {
          return {
            key: String(key),
            name: item.name || item.displayName || key,
            description: item.description,
            icon: 'el-icon-notebook-2',
            meta: `${item.documentCount || 0} 篇文档 · ${item.type === 'YUQUE' ? '语雀' : '自定义'}`,
            raw: item
          }
        }
        if (this.activeType === 'plugin') {
          return {
            key: String(key),
            name: item.name || key,
            description: item.description,
            avatar: item.logoUrl,
            icon: 'el-icon-briefcase',
            meta: `${item.methodCount || 0} 个工具`,
            raw: item
          }
        }
        return {
          key: String(key),
          name: item.name || key,
          description: item.description,
          avatar: item.icon,
          icon: 'el-icon-connection',
          meta: `${item.serverCount || (item.servers || []).length || 0} 个 Server`,
          raw: item
        }
      })
    },
    resetFromBinding() {
      const binding = this.binding || {}
      this.selected.knowledge = (binding.knowledgeIds || []).map(String)
      this.selected.plugin = (binding.plugins || []).map((item) => String(item.pluginId))
      this.selected.mcp = (binding.mcpPlugins || []).map((item) => String(item.pluginId))
      this.selected['related-agent'] = (binding.relAgentAids || []).map(String)
    },
    assetUrl(url) {
      if (!url) return ''
      if (/^https?:\/\//.test(url) || url.startsWith('data:')) return url
      const base = String(this.assetBaseUrl || '').replace(/\/+$/, '')
      return base ? `${base}${url.startsWith('/') ? '' : '/'}${url}` : url
    },
    isSelected(item) {
      return (this.selected[this.activeType] || []).includes(item.key)
    },
    toggle(item, checked) {
      const list = this.selected[this.activeType] || []
      if (checked) {
        if (!list.includes(item.key)) list.push(item.key)
      } else {
        this.selected[this.activeType] = list.filter((key) => key !== item.key)
      }
      this.$forceUpdate()
    },
    buildPayload() {
      const binding = this.binding || {}
      const oldPlugins = new Map((binding.plugins || []).map((item) => [String(item.pluginId), item]))
      const oldMcp = new Map((binding.mcpPlugins || []).map((item) => [String(item.pluginId), item]))
      const mcpItems = new Map(this.items.map((item) => [item.key, item.raw]))
      return {
        agentConfig: {
          schemaVersion: 1,
          knowledgeIds: this.selected.knowledge.map(Number),
          skillConfig: {
            plugins: this.selected.plugin.map((id) => ({
              pluginId: Number(id),
              pluginMethodIds: (oldPlugins.get(id) || {}).pluginMethodIds || []
            })),
            mcpPlugins: this.selected.mcp.map((id) => ({
              pluginId: Number(id),
              serverIds: (oldMcp.get(id) || {}).serverIds
                || ((mcpItems.get(id) || {}).servers || []).map((server) => server.id)
                || []
            }))
          },
          relAgentConfig: {
            relAgentAids: this.selected['related-agent'].slice()
          }
        }
      }
    },
    async save() {
      if (this.saving) return
      this.saving = true
      try {
        const binding = await bindDesktopResources(this.buildPayload())
        this.$message.success('平台资源绑定已保存')
        this.$emit('bound', binding)
        this.$emit('close')
      } catch (error) {
        this.$message.error(error.message || '资源绑定保存失败')
      } finally {
        this.saving = false
      }
    }
  }
}
</script>

<style scoped>
.platform-resource-dialog-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.platform-resource-dialog-muted {
  color: #98a2b3;
  font-size: 11.5px;
}

.platform-resource-dialog-search {
  width: 220px;
}

.platform-resource-dialog-tabs {
  display: flex;
  gap: 6px;
  margin-bottom: 10px;
  overflow-x: auto;
}

.platform-resource-dialog-tab {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 10px;
  border: 1px solid #e5eaf2;
  border-radius: 8px;
  background: #fff;
  color: #6b7a99;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
}

.platform-resource-dialog-tab.active {
  border-color: #cfd9ff;
  background: #eef3ff;
  color: #315efb;
}

.platform-resource-dialog-list {
  min-height: 380px;
  max-height: 58vh;
  overflow-y: auto;
  padding: 2px;
}

.platform-resource-card-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  align-content: start;
}

.platform-resource-card-grid.type-plugin,
.platform-resource-card-grid.type-mcp {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.platform-resource-card-grid.type-related-agent {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

@media (max-width: 900px) {
  .platform-resource-card-grid,
  .platform-resource-card-grid.type-plugin,
  .platform-resource-card-grid.type-mcp {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.platform-resource-card {
  display: flex;
  min-height: 160px;
  padding: 12px;
  flex-direction: column;
  border: 1px solid #e3e8f0;
  border-radius: 11px;
  background: #fff;
  cursor: pointer;
  transition: border-color 0.18s ease, box-shadow 0.18s ease, background 0.18s ease;
}

.platform-resource-card:hover {
  border-color: #b9c8ff;
  box-shadow: 0 8px 20px rgba(49, 94, 251, 0.08);
}

.platform-resource-card.is-selected {
  border-color: #315efb;
  background: #f5f8ff;
}

.platform-resource-card-grid.type-plugin .platform-resource-card,
.platform-resource-card-grid.type-mcp .platform-resource-card {
  min-height: 142px;
}

.platform-resource-card-grid.type-related-agent .platform-resource-card {
  min-height: 112px;
}

.platform-resource-card-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.platform-resource-card-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  flex: 0 0 34px;
  overflow: hidden;
  border-radius: 9px;
  background: #eef3ff;
  color: #5a7bd8;
  font-size: 17px;
}

.platform-resource-card-icon img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.platform-resource-card-title {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 3px;
}

.platform-resource-card-title b {
  overflow: hidden;
  color: #1f2937;
  font-size: 13px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.platform-resource-card-title small {
  overflow: hidden;
  color: #98a2b3;
  font-size: 10.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.platform-resource-card-desc {
  display: -webkit-box;
  min-height: 34px;
  margin: 10px 0 8px;
  overflow: hidden;
  color: #8a94a3;
  font-size: 11.5px;
  line-height: 17px;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.platform-resource-card-foot {
  margin-top: auto;
  padding-top: 8px;
  border-top: 1px solid #f0f3f8;
  font-size: 10.5px;
}

.platform-resource-card-foot .is-linked {
  color: #22a06b;
}

.platform-resource-card-foot .is-unlinked {
  color: #98a2b3;
}

.platform-resource-card-foot i {
  margin-right: 3px;
}

.platform-resource-dialog-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 180px;
  color: #98a2b3;
  font-size: 12px;
}

.platform-resource-dialog-pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  color: #98a2b3;
  font-size: 11.5px;
}
</style>
