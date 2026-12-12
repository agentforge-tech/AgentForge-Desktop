<template>
  <div>
    <resource-table
      ref="table"
      title="模型渠道"
      description="配置上游地址和密钥；留空密钥保留原值，密钥不会返回页面。"
      :api="api"
      :fields="fields"
      :columns="columns"
      :choices="choices"
      @saved="saved"
    >
      <template #actions="{ row }">
        <el-button type="text" @click="testChannel(row)">连接测试</el-button>
      </template>
    </resource-table>
  </div>
</template>
<script>
import ResourceTable from "../../components/ResourceTable.vue";
import * as api from "../../api/channels";
import { statuses, allOptions } from "../../utils/options";
import * as groups from "../../api/modelGroups";
export default {
  components: { ResourceTable },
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
        default: 120000,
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
      { key: "groupId", label: "分组 ID" },
      { key: "protocol", label: "协议" },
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
  }),
  async created() {
    this.choices = { groupId: await allOptions(groups) };
  },
  methods: {
    async testChannel(row) {
      try {
        const r = await api.test(row.id);
        r.success
          ? this.$message.success("连接成功")
          : this.$message.warning(r.message || `上游 HTTP ${r.httpStatus}`);
      } catch (e) {}
    },
    saved(data) {},
  },
};
</script>
