<template>
  <div>
    <resource-table
      ref="table"
      title="平台模型"
      description="配置对外模型编码、所属分组、能力和计费。同组渠道使用相同编码配置上游模型后，该模型才会出现在可用列表。"
      :api="api"
      :fields="fields"
      :columns="columns"
      :choices="choices"
      :copyable="true"
      :copy-adjust="adjustCopy"
      :copy-api="copyModel"
    />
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
      {
        key: "modelParam",
        label: "模型参数",
        type: "modelParams",
        params: [
          { key: "maxInputKTokens", label: "最大上下文（K）" },
          { key: "maxOutputKTokens", label: "最大输出（K）" },
        ],
        hint: "留空表示由工作台按模型注册表自动推断",
      },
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
      { key: "groupName", label: "所属分组" },
      { key: "free", label: "免费" },
      { key: "creditMultiplier", label: "倍率" },
      { key: "cacheRatio", label: "缓存系数" },
      { key: "modelParam", label: "模型参数", format: "modelParam" },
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
    // 复制新增：code 全局唯一，自动加 -copy 后缀，其余参数原样携带，改完即可保存
    adjustCopy(form, row) {
      if (row.code) form.code = String(row.code) + "-copy";
    },
    // 复制保存走后端原子接口：同事务创建模型 + 复制全部渠道映射
    copyModel(form, source) {
      return api.copy(source.id, { code: form.code, displayName: form.displayName });
    },
  },
};
</script>
