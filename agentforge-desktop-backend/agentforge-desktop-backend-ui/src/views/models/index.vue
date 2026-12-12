<template>
  <div>
    <resource-table
      ref="table"
      title="内置模型"
      description="先创建模型，再配置渠道映射。只有启用分组、模型和渠道映射都可用时才对外展示。"
      :api="api"
      :fields="fields"
      :columns="columns"
      :choices="choices"
      @saved="saved"
    ></resource-table>
  </div>
</template>
<script>
import ResourceTable from "../../components/ResourceTable.vue";
import * as api from "../../api/models";
import { statuses, allOptions } from "../../utils/options";
import * as groups from "../../api/modelGroups";
export default {
  components: { ResourceTable },
  data: () => ({
    api,
    fields: [
      { key: "groupId", label: "所属分组", required: true },
      { key: "code", label: "对外模型编码", required: true },
      { key: "displayName", label: "展示名称", required: true },
      { key: "free", label: "免费", type: "switch" },
      {
        key: "creditMultiplier",
        label: "积分倍率",
        type: "number",
        default: 1,
      },
      {
        key: "cacheRatio",
        label: "缓存命中计费系数",
        type: "number",
        default: 1,
        max: 1,
      },
      {
        key: "inputPrice",
        label: "输入价格 / 1K",
        type: "number",
        precision: 10,
      },
      {
        key: "cachedInputPrice",
        label: "缓存读取价格 / 1K",
        type: "number",
        precision: 10,
      },
      {
        key: "cacheCreationPrice",
        label: "缓存写入价格 / 1K",
        type: "number",
        precision: 10,
      },
      {
        key: "outputPrice",
        label: "输出价格 / 1K",
        type: "number",
        precision: 10,
      },
      { key: "supportsImage", label: "支持图片", type: "switch" },
      { key: "supportsTool", label: "支持工具", type: "switch" },
      { key: "tags", label: "标签（逗号分隔）" },
      { key: "sort", label: "排序", type: "number", precision: 0 },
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
      { key: "code", label: "模型编码" },
      { key: "displayName", label: "展示名称" },
      { key: "groupId", label: "分组 ID" },
      { key: "free", label: "免费" },
      { key: "creditMultiplier", label: "倍率" },
      { key: "cacheRatio", label: "缓存系数" },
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
  methods: { saved(data) {} },
};
</script>
