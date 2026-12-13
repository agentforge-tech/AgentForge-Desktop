<template>
  <section>
    <header class="page-heading">
      <div>
        <h1>用量明细</h1>
        <p>仅记录成功完成的请求。时间范围为北京时间，结束时间不包含在内。</p>
      </div>
    </header>
    <usage-filters @change="filter">
      <el-button :loading="exporting" @click="download">导出 CSV</el-button>
    </usage-filters>
    <el-table :data="rows" v-loading="loading" stripe>
      <el-table-column
        v-for="c in columns"
        :key="c[0]"
        :prop="c[0]"
        :label="c[1]"
        :min-width="c[2] || 125"
        show-overflow-tooltip
      >
        <template slot-scope="{ row }">
          {{ formatCell(row, c[0]) }}
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      :current-page.sync="page"
      :total="total"
      :page-size="20"
      layout="total, prev, pager, next"
      @current-change="load"
    />
  </section>
</template>
<script>
import UsageFilters from "../../components/UsageFilters.vue";
import { formatToken } from "../../utils/format";
import * as api from "../../api/usage";
export default {
  components: { UsageFilters },
  data: () => ({
    rows: [],
    page: 1,
    total: 0,
    loading: false,
    exporting: false,
    params: {},
    columns: [
      ["createTime", "时间", 185],
      ["username", "账号"],
      ["modelCode", "模型", 180],
      ["channelName", "渠道"],
      ["totalTokens", "合计 token"],
      ["inputTokens", "输入 token"],
      ["cachedTokens", "缓存命中"],
      ["outputTokens", "输出 token"],
      ["reasoningTokens", "推理 token"],
      ["billedTokens", "计费 token"],
      ["creditsCharged", "实扣积分"],
      ["credits", "参考积分"],
      ["cost", "成本"],
      ["estimated", "估算 usage"],
      ["status", "状态"],
      ["requestId", "请求号", 250],
    ],
  }),
  methods: {
    /** 缓存命中列补充百分比：命中 token / 输入 token，无输入时显示 —。 */
    formatCell(row, key) {
      const value = row[key];
      if (key === "cachedTokens") {
        const cached = Number(value) || 0;
        const input = Number(row.inputTokens) || 0;
        if (!input)
          return cached ? formatToken(cached) : "—";
        const percent = ((cached / input) * 100).toFixed(1).replace(/\.0$/, "");
        return `${formatToken(cached)} (${percent}%)`;
      }
      if (
        key === "totalTokens" ||
        key === "inputTokens" ||
        key === "outputTokens" ||
        key === "reasoningTokens" ||
        key === "billedTokens"
      ) {
        return formatToken(value);
      }
      if (value === null || value === undefined || value === "") return "—";
      return value;
    },
    filter(p) {
      this.params = p;
      this.page = 1;
      this.load();
    },
    async load() {
      this.loading = true;
      try {
        const r = await api.list({ ...this.params, currentPage: this.page, pageSize: 20 });
        this.rows = r.data;
        this.total = r.totalCount;
      } catch (e) {
      } finally {
        this.loading = false;
      }
    },
    async download() {
      this.exporting = true;
      try {
        const blob = await api.exportCsv(this.params);
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = "usage.csv";
        a.click();
        URL.revokeObjectURL(url);
      } catch (e) {
      } finally {
        this.exporting = false;
      }
    },
  },
};
</script>
