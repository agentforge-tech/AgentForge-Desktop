<template>
  <section>
    <header class="page-heading">
      <div>
        <h1>用量明细</h1>
        <p>成功与失败请求均会记录；失败请求的详情可通过「查看日志」追溯。时间范围为北京时间，结束时间不包含在内。</p>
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
          <span
            v-if="c[0] === 'status'"
            :class="row.status === 'FAILED' ? 'usage-status-failed' : ''"
          >
            {{ formatCell(row, c[0]) }}
          </span>
          <span v-else>{{ formatCell(row, c[0]) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="失败详情" width="110" fixed="right">
        <template slot-scope="{ row }">
          <el-button
            v-if="row.status === 'FAILED'"
            type="text"
            size="small"
            @click="showFailureLog(row)"
          >
            查看日志
          </el-button>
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

    <el-dialog
      title="异常日志详情"
      :visible.sync="failureLogVisible"
      width="720px"
      top="8vh"
    >
      <div v-if="failureLogRow" class="failure-log">
        <div class="failure-log-meta">
          <span>请求号：{{ failureLogRow.requestId }}</span>
          <span>时间：{{ failureLogRow.createTime }}</span>
          <span>状态：{{ failureLogRow.status }}</span>
          <span v-if="failureLogRow.modelCode">模型：{{ failureLogRow.modelCode }}</span>
          <span v-if="failureLogRow.channelName">渠道：{{ failureLogRow.channelName }}</span>
          <span v-if="failureLogRow.errorMsg">原因：{{ failureLogRow.errorMsg }}</span>
        </div>
        <pre class="failure-log-content">{{ parseFailureLogInfo(failureLogRow.logInfo) }}</pre>
      </div>
    </el-dialog>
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
    failureLogVisible: false,
    failureLogRow: null,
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
    showFailureLog(row) {
      this.failureLogRow = row;
      this.failureLogVisible = true;
    },
    /** log_info 为分号分隔的 key=value 串，转成可读多行文本。 */
    parseFailureLogInfo(logInfo) {
      if (!logInfo) return "暂无失败详情（该记录无 log_info，可能为旧记录）";
      return String(logInfo)
        .split("; ")
        .filter(Boolean)
        .map((kv) => (kv.includes("=") ? kv.replace("=", "：") : kv))
        .join("\n");
    },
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

<style scoped>
.usage-status-failed {
  color: #f56c6c;
  font-weight: 600;
}

.failure-log-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 20px;
  margin-bottom: 12px;
  color: #606266;
  font-size: 13px;
}

.failure-log-meta span {
  white-space: nowrap;
}

.failure-log-content {
  margin: 0;
  padding: 12px;
  background: #f5f7fa;
  border-radius: 4px;
  color: #303133;
  font-size: 13px;
  line-height: 1.8;
  max-height: 50vh;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
