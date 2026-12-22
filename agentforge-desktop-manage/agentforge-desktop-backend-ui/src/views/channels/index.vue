<template>
  <div>
    <resource-table
      title="上游渠道"
      description="配置网关转发所用的上游地址、协议和密钥。新建渠道时需选择所属路由分组，编辑时留空密钥可保留原值。"
      :api="api"
      :fields="fields"
      :columns="columns"
      :choices="choices"
      :action-width="240"
    >
      <template #actions="{ row }">
        <el-button type="text" @click="openMappings(row)">上游模型</el-button>
        <el-button type="text" @click="openTest(row)">连接测试</el-button>
      </template>
    </resource-table>
    <el-dialog
      :title="mappingChannel ? mappingChannel.name : ''"
      :visible.sync="mappingDialogOpen"
      width="min(960px, calc(100% - 32px))"
      :close-on-click-modal="false"
      append-to-body
    >
      <channel-mappings
        v-if="mappingDialogOpen"
        :key="mappingChannel.id"
        :channel="mappingChannel"
      />
    </el-dialog>
    <el-dialog
      :title="testChannelRow ? testChannelRow.name + ' · 连接测试' : '连接测试'"
      :visible.sync="testDialogOpen"
      width="min(720px, calc(100% - 32px))"
      :close-on-click-modal="false"
      append-to-body
      @closed="resetTest"
    >
      <div class="test-panel">
        <div class="test-toolbar">
          <el-button
            size="small"
            icon="el-icon-refresh"
            :loading="fetchingModels"
            @click="pullModels"
          >
            拉取模型
          </el-button>
          <span v-if="models.length" class="test-hint">
            已拉取 {{ models.length }} 个模型
          </span>
        </div>
        <div class="test-row">
          <el-autocomplete
            v-model="testModel"
            :fetch-suggestions="suggestModels"
            placeholder="输入上游真实模型名称，例如 deepseek-chat"
            class="test-input"
            clearable
            :disabled="chatLoading"
          />
          <el-button
            type="primary"
            :loading="chatLoading"
            @click="runChatTest"
          >
            测试
          </el-button>
        </div>
        <div v-if="chatResult" class="test-result">
          <div class="test-result-meta">
            <el-tag
              size="small"
              :type="chatResult.success ? 'success' : 'danger'"
            >
              {{ chatResult.success ? "调用成功" : "调用失败" }}
            </el-tag>
            <span v-if="chatResult.httpStatus">HTTP {{ chatResult.httpStatus }}</span>
            <span v-if="chatResult.latencyMs !== null && chatResult.latencyMs !== undefined">
              耗时 {{ chatResult.latencyMs }} ms
            </span>
            <span v-if="chatResult.model">模型 {{ chatResult.model }}</span>
          </div>
          <div v-if="chatResult.message" class="test-result-error">
            {{ chatResult.message }}
          </div>
          <div v-if="chatResult.content" class="test-result-content">
            {{ chatResult.content }}
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>
<script>
import ResourceTable from "../../components/ResourceTable.vue";
import ChannelMappings from "../channelMappings/index.vue";
import * as api from "../../api/channels";
import { statuses, allOptions } from "../../utils/options";
import * as groups from "../../api/modelGroups";
export default {
  components: { ResourceTable, ChannelMappings },
  data: () => ({
    api,
    fields: [
      { key: "groupId", label: "所属分组", required: true },
      { key: "name", label: "渠道名称", required: true },
      { key: "provider", label: "厂商标识", required: true, default: "OpenAI" },
      {
        key: "protocol",
        label: "协议",
        default: "OPENAI",
        options: [
          { value: "OPENAI", label: "OpenAI 兼容" },
          { value: "ANTHROPIC", label: "Anthropic" },
          { value: "XINFERENCE", label: "Xinference" },
        ],
      },
      {
        key: "baseUrl",
        label: "Base URL",
        required: true,
        placeholder: "https://api.example.com/v1",
      },
      { key: "api_key", label: "渠道密钥", type: "password" },
      {
        key: "priority",
        label: "优先级（越小越优先）",
        type: "number",
        default: 50,
        precision: 0,
      },
      {
        key: "timeoutMs",
        label: "请求超时（毫秒）",
        type: "number",
        default: 300000,
        min: 1000,
        max: 600000,
        precision: 0,
      },
      {
        key: "status",
        label: "状态",
        options: [
          { value: "ACTIVE", label: "启用" },
          { value: "DISABLED", label: "禁用" },
        ],
        default: "ACTIVE",
      },
      { key: "remark", label: "备注" },
    ],
    columns: [
      { key: "name", label: "渠道名称" },
      { key: "groupName", label: "所属分组" },
      {
        key: "protocol",
        label: "协议",
        options: [
          { value: "OPENAI", label: "OpenAI 兼容" },
          { value: "ANTHROPIC", label: "Anthropic" },
          { value: "XINFERENCE", label: "Xinference" },
        ],
      },
      { key: "baseUrl", label: "上游地址", width: 240 },
      {
        key: "status",
        label: "状态",
        options: [
          { value: "ACTIVE", label: "启用" },
          { value: "DISABLED", label: "禁用" },
        ],
        default: "ACTIVE",
      },
    ],
    choices: {},
    mappingChannel: null,
    mappingDialogOpen: false,
    testChannelRow: null,
    testDialogOpen: false,
    testModel: "",
    models: [],
    fetchingModels: false,
    chatLoading: false,
    chatResult: null,
  }),
  async created() {
    this.choices = { groupId: await allOptions(groups) };
  },
  methods: {
    openMappings(row) {
      this.mappingChannel = row;
      this.mappingDialogOpen = true;
    },
    openTest(row) {
      this.testChannelRow = row;
      this.testModel = "";
      this.models = [];
      this.chatResult = null;
      this.testDialogOpen = true;
    },
    resetTest() {
      this.testChannelRow = null;
      this.testModel = "";
      this.models = [];
      this.chatResult = null;
      this.chatLoading = false;
      this.fetchingModels = false;
    },
    /** 输入框联想：使用已拉取的模型列表过滤。 */
    suggestModels(query, cb) {
      const keyword = (query || "").toLowerCase();
      cb(
        this.models
          .filter((m) => !keyword || m.toLowerCase().includes(keyword))
          .map((m) => ({ value: m })),
      );
    },
    /** 一键拉取上游 /models 全部模型。 */
    async pullModels() {
      if (!this.testChannelRow) return;
      this.fetchingModels = true;
      try {
        const r = await api.fetchModels(this.testChannelRow.id);
        this.models = r.models || [];
        if (!r.success) {
          this.$message.warning(r.message || `拉取失败 HTTP ${r.httpStatus}`);
        } else if (!this.models.length) {
          this.$message.warning("上游返回的模型列表为空");
        } else {
          this.$message.success(`已拉取 ${this.models.length} 个模型`);
        }
      } catch (e) {
      } finally {
        this.fetchingModels = false;
      }
    },
    /** 使用指定模型发起一次真实 chat 调用，默认问题「你好」。 */
    async runChatTest() {
      const model = (this.testModel || "").trim();
      if (!model) {
        this.$message.warning("请先填写或选择模型名称");
        return;
      }
      this.chatLoading = true;
      this.chatResult = null;
      try {
        const r = await api.chatTest(this.testChannelRow.id, {
          model,
          prompt: "你好",
        });
        this.chatResult = r;
        r.success
          ? this.$message.success("模型调用成功")
          : this.$message.warning(r.message || "模型调用失败");
      } catch (e) {
      } finally {
        this.chatLoading = false;
      }
    },
  },
};
</script>
<style scoped>
.test-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.test-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
}
.test-hint {
  color: #909399;
  font-size: 12px;
}
.test-row {
  display: flex;
  gap: 12px;
  align-items: center;
}
.test-input {
  flex: 1;
}
.test-result {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 12px;
  background: #fafafa;
}
.test-result-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  color: #606266;
  font-size: 12px;
}
.test-result-error {
  margin-top: 8px;
  color: #f56c6c;
  font-size: 13px;
  white-space: pre-wrap;
  word-break: break-all;
}
.test-result-content {
  margin-top: 8px;
  color: #303133;
  font-size: 13px;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 260px;
  overflow-y: auto;
}
</style>
