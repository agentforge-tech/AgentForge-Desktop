<template>
  <div>
    <resource-table
      ref="table"
      title="模型分组"
      description="分组决定模型的渠道范围与路由策略。"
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
import * as api from "../../api/modelGroups";
import { statuses, allOptions } from "../../utils/options";

export default {
  components: { ResourceTable },
  data: () => ({
    api,
    fields: [
      { key: "name", label: "分组名", required: true },
      {
        key: "strategy",
        label: "路由策略",
        default: 2,
        options: [
          { value: 2, label: "轮询" },
          { value: 1, label: "优先级" },
        ],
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
      { key: "name", label: "分组名" },
      {
        key: "strategy",
        label: "策略",
        options: [
          { value: 2, label: "轮询" },
          { value: 1, label: "优先级" },
        ],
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
    choices: {},
  }),
  methods: { saved(data) {} },
};
</script>
