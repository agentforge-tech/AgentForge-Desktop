<template>
  <div>
    <resource-table
      ref="table"
      :title="channel ? '上游模型' : '渠道模型映射'"
      description="填写模型编码和上游真实模型名称，快速建立渠道映射。"
      :api="mappingApi"
      :fields="fields"
      :columns="columns"
      :choices="choices"
      :action-width="120"
      :append-dialog-to-body="Boolean(channel)"
      :custom-create="Boolean(channel)"
      @create="openBatch"
    />
    <el-dialog
      :title="'新建上游模型' + (channel ? ' · ' + channel.name : '')"
      :visible.sync="batchOpen"
      width="min(820px, calc(100% - 32px))"
      :close-on-click-modal="false"
      append-to-body
      @closed="resetBatch"
    >
      <div class="pull-tip">
        <span>
          模型编码与上游真实名一致；可直接拉取上游全部模型（已配置的自动过滤），也可手动新增一行。
        </span>
        <div class="pull-actions">
          <el-button
            size="small"
            icon="el-icon-plus"
            @click="addRow"
          >
            手动新增
          </el-button>
          <el-button
            type="primary"
            plain
            size="small"
            icon="el-icon-refresh"
            :loading="pulling"
            @click="pullCandidates"
          >
            快速拉取模型
          </el-button>
        </div>
      </div>
      <el-table :data="rows" max-height="380" size="small" stripe>
        <el-table-column type="index" label="#" width="50" align="center" />
        <el-table-column label="模型编码" min-width="230">
          <template slot-scope="{ row }">
            <el-input v-model="row.modelCode" size="small" placeholder="模型编码" />
          </template>
        </el-table-column>
        <el-table-column label="上游真实模型名称" min-width="230">
          <template slot-scope="{ row }">
            <el-input
              v-model="row.upstreamModelName"
              size="small"
              placeholder="默认与模型编码一致"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center">
          <template slot-scope="{ $index }">
            <el-button type="text" class="danger" @click="removeRow($index)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!rows.length" class="batch-empty">
        点击「快速拉取模型」从上游获取，或「手动新增」一行。
      </div>
      <div slot="footer">
        <el-button @click="batchOpen = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          :disabled="!validRows.length"
          @click="saveBatch"
        >
          批量保存（{{ validRows.length }}）
        </el-button>
      </div>
    </el-dialog>
  </div>
</template>
<script>
import ResourceTable from "../../components/ResourceTable.vue";
import * as api from "../../api/channelMappings";
import * as channels from "../../api/channels";
import { allOptions } from "../../utils/options";

const channelField = { key: "channelId", label: "渠道", required: true };
const channelColumn = { key: "channelName", label: "渠道" };
const mappingFields = [
  {
    key: "modelCode",
    label: "模型编码",
    required: true,
    placeholder: "例如 chat-pro",
    maxlength: 100,
    autofocus: true,
  },
  {
    key: "upstreamModelName",
    label: "上游真实模型名称",
    required: true,
    placeholder: "填写上游 API 实际接收的模型名称，例如 provider-chat-v2",
    maxlength: 100,
  },
  { key: "enabled", label: "启用", type: "switch", default: 1 },
];
const mappingColumns = [
  { key: "modelCode", label: "模型编码" },
  { key: "upstreamModelName", label: "上游真实模型名称" },
  {
    key: "enabled",
    label: "状态",
    options: [
      { value: 1, label: "启用" },
      { value: 0, label: "禁用" },
    ],
  },
];

export default {
  components: { ResourceTable },
  props: {
    channel: { type: Object, default: null },
  },
  data: () => ({
    choices: { channelId: [] },
    batchOpen: false,
    rows: [],
    pulling: false,
    saving: false,
  }),
  computed: {
    mappingApi() {
      if (!this.channel) return api;
      const channelId = this.channel.id;
      return {
        list: (params) => api.list({ ...params, channelId }),
        save: (data) => api.save({ ...data, channelId }),
        remove: api.remove,
      };
    },
    fields() {
      return this.channel ? mappingFields : [channelField, ...mappingFields];
    },
    columns() {
      return this.channel ? mappingColumns : [channelColumn, ...mappingColumns];
    },
    /** 仅保留模型编码非空的行，上游名称留空时按编码填充。 */
    validRows() {
      return this.rows.filter((r) => (r.modelCode || "").trim());
    },
  },
  async created() {
    if (this.channel) return;
    try {
      this.choices.channelId = await allOptions(channels);
    } catch (e) {}
  },
  methods: {
    openBatch() {
      this.rows = [];
      this.batchOpen = true;
    },
    resetBatch() {
      this.rows = [];
      this.pulling = false;
      this.saving = false;
    },
    addRow() {
      this.rows.push({ modelCode: "", upstreamModelName: "" });
    },
    removeRow(index) {
      this.rows.splice(index, 1);
    },
    /** 拉取上游模型并追加到列表（已过滤该渠道已配置的映射）。 */
    async pullCandidates() {
      if (!this.channel) {
        this.$message.warning("请先保存渠道后再拉取模型");
        return;
      }
      this.pulling = true;
      try {
        const r = await api.candidates(this.channel.id);
        if (!r.success) {
          this.$message.warning(r.message || `拉取失败 HTTP ${r.httpStatus}`);
          return;
        }
        const existing = new Set(this.rows.map((x) => (x.modelCode || "").trim()));
        const added = (r.models || [])
          .filter((m) => !existing.has(m.modelCode))
          .map((m) => ({
            modelCode: m.modelCode,
            upstreamModelName: m.upstreamModelName || m.modelCode,
          }));
        this.rows = this.rows.concat(added);
        if (!added.length) {
          this.$message.info("上游模型均已配置或无可拉取模型");
        } else {
          this.$message.success(`已拉取 ${added.length} 个模型`);
        }
      } catch (e) {
      } finally {
        this.pulling = false;
      }
    },
    /** 批量保存：模型编码与上游名称一致，留空时按编码填充。 */
    async saveBatch() {
      if (!this.channel || !this.validRows.length) return;
      this.saving = true;
      try {
        const payload = {
          channelId: this.channel.id,
          models: this.validRows.map((item) => {
            const code = item.modelCode.trim();
            const upstream = (item.upstreamModelName || "").trim() || code;
            return { modelCode: code, upstreamModelName: upstream };
          }),
        };
        await api.batchSave(payload);
        this.$message.success(`已保存 ${payload.models.length} 个上游模型`);
        this.batchOpen = false;
        await this.$refs.table.load();
      } catch (e) {
      } finally {
        this.saving = false;
      }
    },
  },
};
</script>
<style scoped>
.pull-tip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  color: #909399;
  font-size: 12px;
}
.pull-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}
.batch-empty {
  padding: 24px 0;
  text-align: center;
  color: #909399;
  font-size: 13px;
}
</style>
