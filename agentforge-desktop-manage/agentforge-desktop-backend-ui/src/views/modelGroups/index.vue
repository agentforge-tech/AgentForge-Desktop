<template>
  <div>
    <resource-table
      ref="table"
      title="路由分组"
      description="关联平台模型和上游渠道，决定网关在组内按优先级、轮询还是缓存亲和选渠道。"
      :api="api"
      :fields="fields"
      :columns="columns"
      :choices="choices"
      :action-width="240"
      @saved="saved"
    >
      <template #dialog-extra="{ form }">
        <el-alert
          v-if="form.strategy === 3"
          type="info"
          :closable="false"
          show-icon
          title="缓存亲和：同一用户 Key + 模型会尽量复用上次选中的渠道，命中即续期 30 分钟。"
          style="margin-bottom: 12px"
        />
      </template>
      <template #actions="{ row }">
        <el-button type="text" @click="openChannels(row)">查看渠道绑定</el-button>
      </template>
    </resource-table>

    <el-dialog
      :title="channelGroup ? channelGroup.name + ' · 绑定渠道' : '绑定渠道'"
      :visible.sync="channelsVisible"
      width="min(960px, calc(100% - 32px))"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-table :data="channels" v-loading="channelsLoading" stripe size="small">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="name" label="渠道名称" min-width="140" show-overflow-tooltip />
        <el-table-column prop="provider" label="厂商标识" width="120" />
        <el-table-column label="协议" width="120">
          <template slot-scope="{ row }">
            {{ protocolLabel(row.protocol) }}
          </template>
        </el-table-column>
        <el-table-column prop="baseUrl" label="上游地址" min-width="220" show-overflow-tooltip />
        <el-table-column prop="priority" label="优先级" width="90" />
        <el-table-column prop="weight" label="权重" width="80" />
        <el-table-column label="状态" width="90">
          <template slot-scope="{ row }">
            <el-tag
              size="small"
              :type="row.status === 'ACTIVE' ? 'success' : 'info'"
            >
              {{ row.status === "ACTIVE" ? "启用" : "禁用" }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!channelsLoading && !channels.length" class="empty-tip">
        该分组暂无绑定渠道
      </div>
      <p class="channels-hint">
        渠道在上游渠道页归属到本分组后即视为绑定；同分组下的启用渠道参与网关选路。
      </p>
      <div slot="footer">
        <el-button @click="channelsVisible = false">关闭</el-button>
      </div>
    </el-dialog>
  </div>
</template>
<script>
import ResourceTable from "../../components/ResourceTable.vue";
import * as api from "../../api/modelGroups";
import * as channelsApi from "../../api/channels";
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
        default: 3,
        options: [
          { value: 2, label: "轮询" },
          { value: 1, label: "优先级" },
          { value: 3, label: "缓存亲和" },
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
      { key: "modelCount", label: "模型数", width: 90 },
      { key: "channelCount", label: "渠道数", width: 90 },
      {
        key: "strategy",
        label: "策略",
        options: [
          { value: 2, label: "轮询" },
          { value: 1, label: "优先级" },
          { value: 3, label: "缓存亲和" },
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
    channelsVisible: false,
    channelsLoading: false,
    channelGroup: null,
    channels: [],
  }),
  methods: {
    saved(data) {},
    /** 协议编码转展示名：新增协议只需在此补一条映射，未知编码原样显示。 */
    protocolLabel(protocol) {
      const labels = {
        OPENAI: "OpenAI 兼容",
        ANTHROPIC: "Anthropic",
        XINFERENCE: "Xinference",
      };
      return labels[protocol] || protocol || "—";
    },
    async openChannels(row) {
      this.channelGroup = row;
      this.channelsVisible = true;
      this.channelsLoading = true;
      this.channels = [];
      try {
        const pageSize = 200;
        let page = 1;
        const all = [];
        while (true) {
          const res = await channelsApi.list({
            groupId: row.id,
            currentPage: page,
            pageSize,
          });
          all.push(...(res.data || []));
          if (page * pageSize >= (res.totalCount || 0)) break;
          page++;
        }
        this.channels = all;
      } catch (e) {
      } finally {
        this.channelsLoading = false;
      }
    },
  },
};
</script>
<style scoped>
.empty-tip {
  padding: 24px 0;
  text-align: center;
  color: #909399;
  font-size: 13px;
}
.channels-hint {
  margin: 12px 0 0;
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}
</style>
