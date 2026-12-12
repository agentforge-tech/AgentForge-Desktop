<template>
  <resource-table
    :title="channel ? '上游模型' : '渠道模型映射'"
    description="填写模型编码和上游真实模型名称，快速建立渠道映射。"
    :api="mappingApi"
    :fields="fields"
    :columns="columns"
    :choices="choices"
    :action-width="120"
    :append-dialog-to-body="Boolean(channel)"
  />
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
  },
  async created() {
    if (this.channel) return;
    try {
      this.choices.channelId = await allOptions(channels);
    } catch (e) {}
  },
};
</script>
