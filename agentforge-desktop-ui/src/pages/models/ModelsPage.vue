<template>
  <div class="page models-page">
    <header class="page-header">
      <div>
        <h1>模型配置</h1>
        <p>管理保存在本机的自定义模型和服务连接。</p>
      </div>
      <el-button type="primary" icon="el-icon-plus" @click="openCreate">新增模型</el-button>
    </header>

    <el-table v-loading="loading" :data="models" class="data-table" empty-text="暂无模型">
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column label="厂商" width="110">
        <template slot-scope="{ row }">{{ providerName(row.provider) }}</template>
      </el-table-column>
      <el-table-column prop="modelName" label="模型标识" min-width="160" />
      <el-table-column label="图片输入" width="100">
        <template slot-scope="{ row }">{{ imageCapabilityName(row.supportsImage) }}</template>
      </el-table-column>
      <el-table-column label="最大上下文" width="120">
        <template slot-scope="{ row }">{{ contextCapabilityName(row.modelParam) }}</template>
      </el-table-column>
      <el-table-column prop="url" label="Base URL" min-width="220" show-overflow-tooltip />
      <el-table-column label="操作" width="260" align="right">
        <template slot-scope="{ row }">
          <test-action-button :loading="isTesting(row.id)" @click="test(row)" />
          <el-button type="text" @click="openCopy(row)">复制</el-button>
          <el-button type="text" @click="openEdit(row)">编辑</el-button>
          <el-button type="text" class="danger-text" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog :title="dialogTitle" :visible.sync="dialogVisible" width="520px">
      <el-form label-position="top" size="small">
        <div v-if="copyFromName" class="model-copy-tip">
          已复制「{{ copyFromName }}」的配置，保存后将创建为新模型。
        </div>
        <el-form-item label="名称">
          <el-input v-model="form.name" placeholder="例如 DeepSeek Flash" />
        </el-form-item>
        <el-form-item label="厂商">
          <el-select v-model="form.provider" style="width: 100%">
            <el-option label="OpenAI（含 OpenAI-compatible）" :value="1" />
            <el-option label="Anthropic" :value="2" />
            <el-option label="Xinference" :value="5" />
          </el-select>
        </el-form-item>
        <el-form-item label="模型标识">
          <el-input v-model="form.modelName" placeholder="deepseek-flash / claude-sonnet-4" />
        </el-form-item>
        <el-form-item label="Base URL">
          <el-input v-model="form.url" placeholder="https://tokenrhythm.studio/v1" />
        </el-form-item>
        <el-form-item label="API Key">
          <el-input v-model="form.apiKey" show-password placeholder="请输入 API Key" />
        </el-form-item>
        <el-form-item label="图片输入能力">
          <el-radio-group v-model="form.supportsImageMode">
            <el-radio-button label="auto">自动</el-radio-button>
            <el-radio-button label="yes">支持图片</el-radio-button>
            <el-radio-button label="no">仅文本</el-radio-button>
          </el-radio-group>
          <div class="model-copy-tip">自动模式按模型注册表判断；自定义模型可在这里显式声明。</div>
        </el-form-item>
        <el-form-item label="最大上下文（K tokens）">
          <el-input
            v-model="form.modelParam.maxInputKTokens"
            type="number"
            min="1"
            placeholder="留空按模型注册表默认值，例如 128"
          />
          <div class="model-copy-tip">留空则自动使用该模型的内置规格；填写后用于上下文压缩阈值与用量占比。</div>
        </el-form-item>
        <el-form-item label="最大输出（K tokens）">
          <el-input
            v-model="form.modelParam.maxOutputKTokens"
            type="number"
            min="1"
            placeholder="留空按模型注册表默认值，例如 64"
          />
          <div class="model-copy-tip">留空则自动使用该模型的内置规格；填写后作为单次响应的输出上限。</div>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { fetchModels, upsertModel, deleteModel, testConnectivity } from '../../api/model'
import { keepFeedbackVisible } from '../../utils/feedbackTiming'
import { emptyModelParam, formatKTokens, normalizeModelParam, resolveModelParam } from '../../utils/modelParam'
import TestActionButton from '../../components/TestActionButton.vue'

const emptyForm = () => ({
  id: null,
  name: '',
  provider: 1,
  modelType: 0,
  modelName: '',
  url: '',
  apiKey: '',
  supportsImage: null,
  supportsImageMode: 'auto',
  modelParam: emptyModelParam()
})

export default {
  name: 'ModelsPage',
  components: { TestActionButton },
  data: () => ({
    models: [],
    loading: false,
    saving: false,
    testingModelIds: [],
    dialogVisible: false,
    copyFromName: '',
    form: emptyForm()
  }),
  computed: {
    dialogTitle() {
      if (this.copyFromName) return `复制模型 · ${this.form.name}`
      return this.form.id ? '编辑模型' : '新增模型'
    }
  },
  created() {
    this.load()
    window.addEventListener('platform-account-changed', this.load)
  },
  beforeDestroy(){window.removeEventListener('platform-account-changed',this.load)},
  methods: {
    providerName(provider) {
      if (provider === 2) return 'Anthropic'
      if (provider === 5) return 'Xinference'
      return 'OpenAI'
    },
    imageCapabilityName(value) {
      if (value === true) return '支持'
      if (value === false) return '仅文本'
      return '自动'
    },
    contextCapabilityName(param) {
      const normalized = normalizeModelParam(param)
      if (!normalized) return '自动'
      if (!normalized.maxInputKTokens) return '自动'
      return formatKTokens(normalized.maxInputKTokens)
    },
    imageMode(value) {
      if (value === true) return 'yes'
      if (value === false) return 'no'
      return 'auto'
    },
    async load() {
      this.loading = true
      try {
        this.models = (await fetchModels()) || []
      } catch (error) {
        this.$message.error(error.message || '模型加载失败')
      } finally {
        this.loading = false
      }
    },
    openCreate() {
      this.copyFromName = ''
      this.form = emptyForm()
      this.dialogVisible = true
    },
    openEdit(row) {
      this.copyFromName = ''
      this.form = {
        ...row,
        supportsImageMode: this.imageMode(row.supportsImage),
        modelParam: resolveModelParam(row.modelParam)
      }
      this.dialogVisible = true
    },
    openCopy(row) {
      this.copyFromName = row.name || '未命名模型'
      this.form = {
        ...row,
        id: null,
        name: this.nextCopyName(row.name),
        supportsImageMode: this.imageMode(row.supportsImage),
        modelParam: resolveModelParam(row.modelParam)
      }
      this.dialogVisible = true
    },
    nextCopyName(name) {
      const sourceName = String(name || '未命名模型')
        .replace(/\s*[（(]复制(?:\s*\d+)?[）)]$/, '')
        .trim() || '未命名模型'
      const usedNames = new Set(this.models.map((model) => model.name))
      let candidate = `${sourceName}（复制）`
      let index = 2
      while (usedNames.has(candidate)) {
        candidate = `${sourceName}（复制 ${index}）`
        index += 1
      }
      return candidate
    },
    async save() {
      this.saving = true
      try {
        const payload = {
          ...this.form,
          supportsImage:
            this.form.supportsImageMode === 'yes'
              ? true
              : this.form.supportsImageMode === 'no'
                ? false
                : null,
          modelParam: normalizeModelParam(this.form.modelParam)
        }
        delete payload.supportsImageMode
        await upsertModel(payload)
        this.$message.success(this.copyFromName ? '模型副本已创建' : '模型已保存')
        this.dialogVisible = false
        this.copyFromName = ''
        await this.load()
      } catch (error) {
        this.$message.error(error.message || '保存失败')
      } finally {
        this.saving = false
      }
    },
    async remove(row) {
      try {
        await this.$confirm(`确定删除模型「${row.name}」吗？`, '删除模型', { type: 'warning' })
      } catch (_error) {
        return
      }
      try {
        await deleteModel(row.id)
        this.$message.success('已删除')
        await this.load()
      } catch (error) {
        this.$message.error(error.message || '删除失败')
      }
    },
    isTesting(modelId) {
      return this.testingModelIds.includes(modelId)
    },
    async test(row) {
      if (this.isTesting(row.id)) return
      const startedAt = Date.now()
      this.testingModelIds = [...this.testingModelIds, row.id]
      try {
        const result = await testConnectivity({ modelId: row.id })
        await keepFeedbackVisible(startedAt)
        if (result.success) this.$message.success(result.message)
        else this.$message.warning(result.message)
      } catch (error) {
        await keepFeedbackVisible(startedAt)
        this.$message.error(error.message || '测试失败')
      } finally {
        this.testingModelIds = this.testingModelIds.filter((id) => id !== row.id)
      }
    }
  }
}
</script>
