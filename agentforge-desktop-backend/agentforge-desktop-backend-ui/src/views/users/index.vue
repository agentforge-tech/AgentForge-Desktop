<template>
  <div>
    <resource-table
      ref="table"
      title="用户账号"
      description="账号创建时自动初始化积分账户与 API Key；明文 Key 只展示一次。"
      :api="api"
      :fields="fields"
      :columns="columns"
      :choices="choices"
      :action-width="450"
      @saved="saved"
    >
      <template #actions="{ row }">
        <el-button type="text" @click="creditUser = row">积分 / 流水</el-button>
        <el-button type="text" @click="resetPassword(row)">重置密码</el-button>
        <el-button type="text" @click="resetKey(row)">重置 Key</el-button>
        <el-button
          type="text"
          @click="
            $router.push({
              path: '/users/' + row.id + '/usage',
              query: { userId: row.id },
            })
          "
        >
          用量
        </el-button>
      </template>
    </resource-table>
    <credit-dialog
      :user="creditUser"
      @close="creditUser = null"
      @changed="$refs.table.load()"
    />
    <el-dialog
      title="请立即保存 API Key（仅展示一次）"
      :visible.sync="keyVisible"
      @closed="key = ''"
      :close-on-click-modal="false"
    >
      <el-input :value="key" readonly />
      <p>重置后旧 Key 立即失效，请同步更新使用此账号的客户端。</p>
    </el-dialog>
  </div>
</template>
<script>
import ResourceTable from "../../components/ResourceTable.vue";
import * as api from "../../api/users";
import { statuses, allOptions } from "../../utils/options";
import CreditDialog from "./components/CreditDialog.vue";
export default {
  components: { ResourceTable, CreditDialog },
  data: () => ({
    api,
    fields: [
      { key: "username", label: "账号", required: true },
      { key: "displayName", label: "显示名称" },
      {
        key: "password",
        label: "初始密码（至少 8 字符）",
        type: "password",
        createOnly: true,
        required: true,
      },
      {
        key: "initial_credits",
        label: "初始积分",
        type: "number",
        createOnly: true,
      },
      { key: "unlimited", label: "不限积分", type: "switch", createOnly: true },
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
      { key: "username", label: "账号" },
      { key: "displayName", label: "显示名称" },
      { key: "creditsBalance", label: "剩余积分" },
      { key: "unlimited", label: "不限积分" },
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
    creditUser: null,
    key: "",
    keyVisible: false,
  }),
  methods: {
    async resetPassword(row) {
      try {
        const { value } = await this.$prompt(
          "请输入至少 8 字符的新密码",
          `重置 ${row.username} 的密码`,
          {
            inputType: "password",
            inputValidator: (v) => (!!v && v.length >= 8) || "密码至少 8 字符",
          },
        );
        await api.resetPassword(row.id, value);
        this.$message.success("密码已重置，旧登录态已失效");
      } catch (e) {}
    },
    async resetKey(row) {
      try {
        await this.$confirm(
          `重置 ${row.username} 的 API Key？旧 Key 将立即失效。`,
          "重置 API Key",
          { type: "warning" },
        );
        const r = await api.resetKey(row.id);
        this.reveal(r.apiKey);
      } catch (e) {}
    },
    saved(data) {
      if (data.apiKey) this.reveal(data.apiKey);
    },
    reveal(key) {
      this.key = key;
      this.keyVisible = true;
    },
  },
};
</script>
