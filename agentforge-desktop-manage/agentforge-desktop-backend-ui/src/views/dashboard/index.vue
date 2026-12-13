<template>
  <section v-loading="loading">
    <header class="page-heading">
      <div>
        <h1>使用数据看板</h1>
        <p>平台账号、模型与渠道的用量统计 · 北京时间</p>
      </div>
    </header>
    <usage-filters @change="load" />
    <div class="metric-grid">
      <el-card v-for="m in metrics" :key="m.label" shadow="never">
        <div class="metric-label">{{ m.label }}</div>
        <strong>{{ m.value }}</strong>
      </el-card>
    </div>
    <el-alert
      title="当前用量表仅记录成功请求，失败率和成功率暂无统计；免费和不限积分请求仍保留用量记录。"
      type="info"
      :closable="false"
    />
    <div class="charts">
      <el-card shadow="never">
        <h3>用量趋势</h3>
        <usage-chart :option="trendOption" />
      </el-card>
      <el-card shadow="never">
        <h3>缓存命中趋势</h3>
        <usage-chart :option="cacheOption" />
      </el-card>
      <el-card shadow="never">
        <h3>Top 用户 · 实扣积分</h3>
        <el-table :data="users" @row-click="userUsage">
          <el-table-column prop="name" label="账号" />
          <el-table-column prop="totalTokens" label="Token">
            <template slot-scope="{ row }">{{ fmtToken(row.totalTokens) }}</template>
          </el-table-column>
          <el-table-column prop="creditsCharged" label="积分" />
        </el-table>
      </el-card>
      <el-card shadow="never">
        <h3>Top 模型 · 调用数</h3>
        <el-table :data="models" @row-click="modelUsage">
          <el-table-column prop="label" label="模型" />
          <el-table-column prop="requests" label="调用数" />
          <el-table-column prop="creditsCharged" label="积分" />
        </el-table>
      </el-card>
    </div>
    <el-card shadow="never">
      <h3>渠道分布</h3>
      <el-table :data="channels">
        <el-table-column prop="name" label="渠道" />
        <el-table-column prop="requests" label="请求" />
        <el-table-column prop="totalTokens" label="Token">
          <template slot-scope="{ row }">{{ fmtToken(row.totalTokens) }}</template>
        </el-table-column>
        <el-table-column prop="creditsCharged" label="实扣积分" />
        <el-table-column prop="latencyMs" label="平均延迟 ms" />
      </el-table>
    </el-card>
  </section>
</template>
<script>
import UsageFilters from "../../components/UsageFilters.vue";
import UsageChart from "../../components/UsageChart.vue";
import { formatToken } from "../../utils/format";
import * as api from "../../api/dashboard";
export default {
  components: { UsageFilters, UsageChart },
  data: () => ({
    loading: false,
    overview: {},
    trend: [],
    users: [],
    models: [],
    channels: [],
  }),
  computed: {
    metrics() {      const o = this.overview;
      const n = (v) =>
        Number(v || 0).toLocaleString("zh-CN", { maximumFractionDigits: 4 });
      return [
        { label: "成功请求数", value: n(o.requests) },
        { label: "总 Token", value: this.fmtToken(o.totalTokens) },
        {
          label: "缓存命中率",
          value: (Number(o.cacheHitRate || 0) * 100).toFixed(1) + "%",
        },
        { label: "实扣积分", value: n(o.creditsCharged) },
        { label: "参考成本", value: n(o.cost) },
        { label: "活跃用户", value: n(o.activeUsers) },
        {
          label: "免费调用占比",
          value:
            (o.requests
              ? (Number(o.freeRequests || 0) / o.requests) * 100
              : 0
            ).toFixed(1) + "%",
        },
        {
          label: "估算 usage 占比",
          value: (Number(o.estimatedRate || 0) * 100).toFixed(1) + "%",
        },
      ];
    },
    trendOption() {
      return {
        tooltip: {
          trigger: "axis",
          formatter: (items) =>
            items
              .map((i) => {
                const v =
                  i.seriesName === "Token"
                    ? this.fmtToken(i.value)
                    : Number(i.value).toLocaleString("zh-CN");
                return `${i.marker}${i.seriesName}: ${v}`;
              })
              .join("<br/>"),
        },
        legend: { data: ["请求数", "Token", "积分"] },
        grid: { left: 65, right: 65, bottom: 40 },
        xAxis: { type: "category", data: this.trend.map((r) => r.label) },
        yAxis: [
          {
            type: "value",
            axisLabel: { formatter: (v) => Number(v).toLocaleString("zh-CN") },
          },
          {
            type: "value",
            axisLabel: { formatter: (v) => this.fmtToken(v) },
          },
        ],
        series: [
          {
            name: "请求数",
            type: "line",
            data: this.trend.map((r) => r.requests),
          },
          {
            name: "Token",
            type: "line",
            yAxisIndex: 1,
            data: this.trend.map((r) => r.totalTokens),
          },
          {
            name: "积分",
            type: "line",
            data: this.trend.map((r) => r.creditsCharged),
          },
        ],
      };
    },
    cacheOption() {
      return {
        tooltip: { trigger: "axis" },
        grid: { left: 60, right: 20, bottom: 40 },
        xAxis: { type: "category", data: this.trend.map((r) => r.label) },
        yAxis: {
          type: "value",
          max: 100,
          axisLabel: { formatter: "{value}%" },
        },
        series: [
          {
            type: "line",
            areaStyle: {},
            data: this.trend.map((r) =>
              (Number(r.cacheHitRate || 0) * 100).toFixed(1),
            ),
          },
        ],
      };
    },
  },
  methods: {
    fmtToken: formatToken,
    async load(p) {
      this.loading = true;
      try {
        const [overview, trend, users, models, channels] = await Promise.all([
          api.overview(p),
          api.trend(p),
          api.topUsers(p),
          api.topModels(p),
          api.channels(p),
        ]);
        Object.assign(this, { overview, trend, users, models, channels });
      } catch (e) {
      } finally {
        this.loading = false;
      }
    },
    userUsage(r) {
      this.$router.push({
        path: `/users/${r.label}/usage`,
        query: { userId: r.label },
      });
    },
    modelUsage(r) {
      this.$router.push({ path: "/usage", query: { modelCode: r.label } });
    },
  },
};
</script>
