<template>
  <div>
    <resource-table
      ref="table"
      title="渠道模型映射"
      description="将模型编码映射到同分组渠道的真实上游模型名。删除后可重新配置映射。"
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
import * as api from "../../api/channelMappings";
import { statuses, allOptions } from "../../utils/options";
import * as channels from "../../api/channels";
import * as models from "../../api/models";
export default {
  components: { ResourceTable },
  data: () => ({
    api,
    fields: [
      { key: "channelId", label: "渠道", required: true },
      { key: "modelCode", label: "模型编码", required: true },
      { key: "upstreamModelName", label: "上游模型名称", required: true },
      { key: "enabled", label: "启用", type: "switch", default: 1 },
    ],
    columns: [
      { key: "channelId", label: "渠道 ID" },
      { key: "modelCode", label: "模型编码" },
      { key: "upstreamModelName", label: "上游模型名称" },
      { key: "enabled", label: "启用" },
    ],
    choices: {},
  }),
  async created() {
    this.choices = {
      channelId: await allOptions(channels),
      modelCode: await allOptions(models, "displayName", "code"),
    };
  },
  methods: { saved(data) {} },
};
</script>
