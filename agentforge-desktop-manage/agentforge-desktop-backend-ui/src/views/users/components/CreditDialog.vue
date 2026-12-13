<template>
  <el-dialog
    :title="user ? user.username + ' · 积分账户' : ''"
    :visible="!!user"
    @close="$emit('close')"
    width="900px"
  >
    <template v-if="user">
      <div class="credit-summary">
        <strong>余额 {{ user.creditsBalance }}</strong>
        <el-switch
          :value="!!user.unlimited"
          active-text="不限积分"
          @change="unlimited"
        />
      </div>
      <el-form inline>
        <el-form-item label="追加积分">
          <el-input-number v-model="amount" :min="0.0001" :precision="4" />
        </el-form-item>
        <el-form-item>
          <el-select v-model="source">
            <el-option
              v-for="s in sources"
              :key="s.value"
              :value="s.value"
              :label="s.label"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-input v-model="remark" placeholder="追加原因" />
        </el-form-item>
        <el-button type="primary" :loading="busy" @click="add">追加</el-button>
      </el-form>
      <div class="filters" style="margin-bottom: 16px">
        <el-date-picker
          v-model="range"
          type="datetimerange"
          value-format="yyyy-MM-dd HH:mm:ss"
          start-placeholder="流水开始时间"
          end-placeholder="结束时间（不含）"
        />
        <el-select v-model="recordSource" clearable placeholder="流水来源">
          <el-option
            v-for="s in recordSources"
            :key="s.value"
            :value="s.value"
            :label="s.label"
          />
        </el-select>
        <el-button @click="filterRecords">筛选流水</el-button>
      </div>
      <el-table :data="records">
        <el-table-column prop="createTime" label="时间" min-width="170" />
        <el-table-column prop="changeCredits" label="增减积分" />
        <el-table-column label="类型">
          <template slot-scope="{ row }">{{ typeLabel(row.type) }}</template>
        </el-table-column>
        <el-table-column label="来源">
          <template slot-scope="{ row }">{{ sourceLabel(row.source) }}</template>
        </el-table-column>
        <el-table-column
          prop="requestId"
          label="请求号"
          min-width="200"
          show-overflow-tooltip
        />
        <el-table-column prop="remark" label="备注" />
      </el-table>
      <el-pagination
        :current-page.sync="page"
        :total="total"
        :page-size="20"
        layout="total, prev, pager, next"
        @current-change="load"
      />
    </template>
  </el-dialog>
</template>
<script>
import * as api from "../../../api/credits";

/** 积分流水来源编码 → 中文展示。 */
const SOURCE_LABELS = {
  ADMIN: "管理员调整",
  BASE: "基础额度",
  DAILY_FREE: "每日免费",
  ACTIVITY: "活动奖励",
  PROMO: "营销赠送",
  COMPENSATE: "补偿",
  RECHARGE: "充值",
  USAGE: "用量消费",
};
const TYPE_LABELS = {
  ADD: "增加",
  CONSUME: "消费",
  ADJUST: "调整",
};
const sourceOptions = (codes) =>
  codes.map((value) => ({ value, label: SOURCE_LABELS[value] || value }));

export default {
  props: { user: Object },
  data: () => ({
    range: null,
    recordSource: "",
    recordSources: sourceOptions([
      "ADMIN",
      "BASE",
      "DAILY_FREE",
      "ACTIVITY",
      "PROMO",
      "COMPENSATE",
      "RECHARGE",
      "USAGE",
    ]),
    amount: 100,
    source: "ADMIN",
    sources: sourceOptions([
      "ADMIN",
      "BASE",
      "DAILY_FREE",
      "ACTIVITY",
      "PROMO",
      "COMPENSATE",
      "RECHARGE",
    ]),
    remark: "",
    records: [],
    page: 1,
    total: 0,
    busy: false,
  }),
  watch: {
    user: {
      immediate: true,
      handler(v) {
        if (v) {
          this.page = 1;
          this.load();
        }
      },
    },
  },
  methods: {
    sourceLabel(code) {
      return SOURCE_LABELS[code] || code || "—";
    },
    typeLabel(code) {
      return TYPE_LABELS[code] || code || "—";
    },
    filterRecords() {
      this.page = 1;
      this.load();
    },
    async load() {
      try {
        const r = await api.records(this.user.id, {
          currentPage: this.page,
          pageSize: 20,
          start: this.range?.[0],
          end: this.range?.[1],
          source: this.recordSource || undefined,
        });
        this.records = r.data;
        this.total = r.totalCount;
      } catch (e) {}
    },
    async add() {
      this.busy = true;
      try {
        await api.add(this.user.id, {
          credits: this.amount,
          source: this.source,
          remark: this.remark,
        });
        this.user.creditsBalance =
          Number(this.user.creditsBalance) + this.amount;
        this.$emit("changed");
        await this.load();
      } catch (e) {
      } finally {
        this.busy = false;
      }
    },
    async unlimited(value) {
      try {
        await api.setUnlimited(this.user.id, value);
        this.user.unlimited = value;
        this.$emit("changed");
      } catch (e) {}
    },
  },
};
</script>
