<template>
  <section v-loading="loading">
    <header class="page-heading">
      <div>
        <h1>账号 {{ userId }} · 消费看板</h1>
        <p>当前余额、消费趋势与模型用量。时间筛选只影响用量统计。</p>
      </div>
      <el-button @click="$router.push({ path: '/usage', query: { userId } })">
        查看请求明细
      </el-button>
    </header>
    <usage-filters @change="load" />
    <div class="metric-grid">
      <el-card shadow="never">
        <div class="metric-label">当前积分余额</div>
        <strong>{{ credit.creditsBalance || 0 }}</strong>
      </el-card>
      <el-card shadow="never">
        <div class="metric-label">积分模式</div>
        <strong>{{ credit.unlimited ? "不限积分" : "按量扣减" }}</strong>
      </el-card>
      <el-card shadow="never">
        <div class="metric-label">历史总 Token</div>
        <strong>{{ fmtToken(credit.tokensUsed) }}</strong>
      </el-card>
      <el-card shadow="never">
        <div class="metric-label">区间实扣积分</div>
        <strong>{{ charged }}</strong>
      </el-card>
    </div>
    <el-card shadow="never">
      <h3>消费趋势</h3>
      <usage-chart :option="option" />
    </el-card>
    <el-card shadow="never" style="margin-top: 20px">
      <h3>按模型汇总</h3>
      <el-table :data="byModel" @row-click="detail">
        <el-table-column prop="label" label="模型" />
        <el-table-column prop="requests" label="调用数" />
        <el-table-column prop="inputTokens" label="输入 Token">
          <template slot-scope="{ row }">{{ fmtToken(row.inputTokens) }}</template>
        </el-table-column>
        <el-table-column prop="outputTokens" label="输出 Token">
          <template slot-scope="{ row }">{{ fmtToken(row.outputTokens) }}</template>
        </el-table-column>
        <el-table-column prop="cachedTokens" label="缓存命中 Token">
          <template slot-scope="{ row }">{{ fmtToken(row.cachedTokens) }}</template>
        </el-table-column>
        <el-table-column prop="totalTokens" label="合计 Token">
          <template slot-scope="{ row }">{{ fmtToken(row.totalTokens) }}</template>
        </el-table-column>
        <el-table-column prop="creditsCharged" label="实扣积分" />
      </el-table>
    </el-card>
  </section>
</template>
<script>
import UsageFilters from "../../components/UsageFilters.vue";
import UsageChart from "../../components/UsageChart.vue";
import { formatToken } from "../../utils/format";
import { userDashboard } from "../../api/dashboard";
export default {
  components: { UsageFilters, UsageChart },
  data() {
    return {
      userId: this.$route.params.id,
      loading: false,
      credit: {},
      trend: [],
      byModel: [],
    };
  },
  computed: {
    charged() {
      return this.byModel
        .reduce((sum, row) => sum + Number(row.creditsCharged), 0)
        .toFixed(4);
    },
    option() {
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
        legend: { data: ["Token", "积分"] },
        grid: { left: 70, right: 70, bottom: 40 },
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
            name: "Token",
            type: "line",
            data: this.trend.map((r) => r.totalTokens),
          },
          {
            name: "积分",
            type: "line",
            yAxisIndex: 1,
            data: this.trend.map((r) => r.creditsCharged),
          },
        ],
      };
    },
  },
  methods: {
    fmtToken: formatToken,
    async load(params) {
      this.loading = true;
      try {
        const r = await userDashboard(this.userId, params);
        Object.assign(this, r);
      } catch (e) {
      } finally {
        this.loading = false;
      }
    },
    detail(row) {
      this.$router.push({
        path: "/usage",
        query: { userId: this.userId, modelCode: row.label },
      });
    },
  },
};
</script>
