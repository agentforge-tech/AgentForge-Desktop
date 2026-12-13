<template>
  <section v-loading="loading">
    <header class="page-heading">
      <div>
        <h1>积分换算中心</h1>
        <p>配置计费 token 与积分的兑换关系。修改保存后即时生效，无需重启服务。</p>
      </div>
    </header>

    <div class="config-layout">
      <el-card shadow="never" class="config-card">
        <div class="config-item">
          <div class="config-meta">
            <div class="config-title">
              {{ item.displayName || "积分兑换率" }}
              <el-tooltip
                placement="top"
                :content="item.description || '多少计费 token 折算 1 积分，必须为正数（单位：token/积分）'"
              >
                <i class="el-icon-question config-tip" />
              </el-tooltip>
            </div>
          </div>
          <div class="config-control">
            <el-input-number
              v-model="value"
              :min="1"
              :precision="0"
              :step="100"
              controls-position="right"
              :disabled="item.editable === 0"
              style="width: 220px"
            />
            <span class="config-unit">token / 1 积分</span>
          </div>
        </div>

        <div class="config-preview">
          当前：1 积分 ≈
          <strong>{{ preview }}</strong>
          token
        </div>

        <div class="config-actions">
          <el-button
            type="primary"
            :loading="saving"
            :disabled="item.editable === 0 || !changed"
            @click="save"
          >
            保存
          </el-button>
          <el-button :disabled="!changed" @click="reset">还原</el-button>
          <el-button icon="el-icon-document" @click="rulesVisible = true">
            网关积分计费规则
          </el-button>
          <el-button icon="el-icon-data-analysis" @click="openModels">
            平台模型消耗换算
          </el-button>
        </div>
      </el-card>

      <el-card shadow="never" class="calc-card">
        <div class="calc-head">
          <h3>token 消耗计算器</h3>
          <span>输入总计费 token，按积分兑换率快速估算消耗积分。</span>
        </div>
        <el-form label-position="top" class="calc-form">
          <el-form-item label="总计费 token">
            <el-input-number
              v-model="calc.billedTokens"
              :min="0"
              :precision="0"
              :step="1000"
              controls-position="right"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="1 积分 = token 数">
            <el-input-number
              v-model="calc.tokensPerCredit"
              :min="1"
              :precision="0"
              :step="100"
              controls-position="right"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="模型积分倍率">
            <el-input-number
              v-model="calc.multiplier"
              :min="0"
              :precision="4"
              :step="0.1"
              controls-position="right"
              style="width: 100%"
            />
          </el-form-item>
        </el-form>
        <div class="calc-actions">
          <el-button type="primary" class="calc-btn" @click="calculate">
            计算
          </el-button>
        </div>
        <div v-if="calcOutput !== null" class="calc-result">
          <div class="calc-result-label">估算消耗积分</div>
          <div class="calc-result-value">
            <strong>{{ calcOutput.credits }}</strong>
            <span>积分</span>
          </div>
          <div class="calc-result-formula">
            {{ calcOutput.tokens }} ÷ {{ calcOutput.rate }} × {{ calcOutput.multiplier }} = {{ calcOutput.credits }}
          </div>
        </div>
      </el-card>
    </div>

    <el-dialog
      title="网关积分计费规则"
      :visible.sync="rulesVisible"
      width="720px"
      append-to-body
    >
      <p class="formula-intro">
        每次请求成功返回后，网关按下列顺序计算本次调用消耗的积分，并在请求前按预估用量预扣、结算时多退少补。
      </p>

      <div class="formula-step">
        <span class="step-no">1</span>
        <div class="step-body">
          <div class="step-title">计算「计费 token」</div>
          <div class="step-desc">
            缓存命中的输入按缓存系数折算，其余输入与输出按原值计入。
          </div>
          <pre class="formula-code">计费 token = (输入 - 缓存命中) + 缓存命中 × 缓存系数 + 输出</pre>
          <div class="step-note">
            免费模型：计费 token 恒为 0；结果按四舍五入取整。
          </div>
        </div>
      </div>

      <div class="formula-step">
        <span class="step-no">2</span>
        <div class="step-body">
          <div class="step-title">计费 token 换算积分</div>
          <div class="step-desc">
            用当前兑换率折算成基础积分，再乘以该模型的积分倍率。
          </div>
          <pre class="formula-code">积分 = (计费 token ÷ 兑换率) × 模型积分倍率</pre>
          <div class="step-note">
            兑换率即「积分兑换率」配置项；除法保留 4 位四舍五入，最终积分再取 4 位小数。免费模型积分恒为 0。
          </div>
        </div>
      </div>

      <div class="formula-step">
        <span class="step-no">3</span>
        <div class="step-body">
          <div class="step-title">预扣与结算</div>
          <div class="step-desc">
            请求前按预估积分预扣余额；返回后按真实用量结算，差额自动退还或补扣。
          </div>
          <ul class="step-list">
            <li>余额不足时直接拒绝请求（积分不足）。</li>
            <li>免费模型或「不限积分」账户跳过扣费，仅记录用量。</li>
            <li>以请求号幂等，重复结算不会重复扣费。</li>
          </ul>
        </div>
      </div>

      <el-divider />

      <div class="example">
        <div class="example-head">
          <h4>按当前兑换率试算</h4>
          <span class="example-tip">示例参数：输入 {{ example.input }}（含缓存命中 {{ example.cached }}）、输出 {{ example.output }}，缓存系数 {{ example.cacheRatio }}、积分倍率 {{ example.multiplier }}</span>
        </div>
        <div class="example-steps">
          <div class="example-line">
            <span>缓存命中</span>
            <code>{{ example.cached }} × {{ example.cacheRatio }} = {{ example.cachedBilled }} 计费 token</code>
          </div>
          <div class="example-line">
            <span>非缓存输入</span>
            <code>{{ example.input - example.cached }} 计费 token</code>
          </div>
          <div class="example-line">
            <span>输出</span>
            <code>{{ example.output }} 计费 token</code>
          </div>
          <div class="example-line total">
            <span>合计计费 token</span>
            <code>{{ example.billed }} 计费 token</code>
          </div>
          <div class="example-line">
            <span>换算积分</span>
            <code>{{ example.billed }} ÷ {{ rateLabel }} × {{ example.multiplier }} = <strong>{{ example.credits }}</strong> 积分</code>
          </div>
        </div>
        <div class="example-result">
          本次调用约消耗 <strong>{{ example.credits }}</strong> 积分
        </div>
      </div>
    </el-dialog>

    <el-dialog
      title="平台模型消耗换算"
      :visible.sync="modelsVisible"
      width="820px"
      append-to-body
    >
      <p class="formula-intro">
        按当前积分兑换率，换算每个平台模型「1 积分可消耗的计费 token」。计费 token 已按缓存系数折算，不含模型积分倍率以外的额外系数。
      </p>
      <el-table :data="modelRows" v-loading="modelsLoading" stripe size="small">
        <el-table-column prop="code" label="模型编码" min-width="150" show-overflow-tooltip />
        <el-table-column prop="displayName" label="展示名称" min-width="140" show-overflow-tooltip />
        <el-table-column prop="groupName" label="分组" min-width="100" />
        <el-table-column label="积分倍率" width="100">
          <template slot-scope="{ row }">{{ row.creditMultiplier }}</template>
        </el-table-column>
        <el-table-column label="1 积分 ≈ token" min-width="150">
          <template slot-scope="{ row }">
            <span v-if="row.free" class="model-free">免费模型</span>
            <span v-else class="model-per-credit">{{ row.perCredit }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template slot-scope="{ row }">
            {{ row.status === "ACTIVE" ? "启用" : "禁用" }}
          </template>
        </el-table-column>
      </el-table>
      <div slot="footer">
        <el-button @click="modelsVisible = false">关闭</el-button>
      </div>
    </el-dialog>
  </section>
</template>
<script>
import * as api from "../../api/config";
import * as modelsApi from "../../api/models";
import { formatToken } from "../../utils/format";

const KEY = "platform.tokens-per-credit";

export default {
  data: () => ({
    loading: false,
    saving: false,
    rulesVisible: false,
    modelsVisible: false,
    modelsLoading: false,
    models: [],
    item: {},
    value: undefined,
    original: undefined,
    calc: {
      billedTokens: 1000000,
      tokensPerCredit: 5200,
      multiplier: 1,
    },
    calcOutput: null,
  }),
  computed: {
    changed() {
      return this.value !== undefined && this.value !== this.original;
    },
    preview() {
      return formatToken(this.value || 0);
    },
    rateLabel() {
      return this.value ? formatToken(this.value) : "—";
    },
    example() {
      const input = 10000;
      const cached = 2000;
      const output = 2000;
      const cacheRatio = 0.5;
      const multiplier = 1;
      const cachedBilled = Math.floor(cached * cacheRatio);
      const billed = input - cached + cachedBilled + output;
      const rate = Number(this.value) > 0 ? Number(this.value) : 1;
      const credits = this.round4(this.round4(billed / rate) * multiplier);
      return {
        input,
        cached,
        output,
        cacheRatio,
        multiplier,
        cachedBilled,
        billed,
        credits: this.fmtCredits(credits),
      };
    },
    modelRows() {
      const rate = Number(this.value) > 0 ? Number(this.value) : 0;
      return this.models.map((m) => {
        const multiplier = Number(m.creditMultiplier);
        const free = m.free === 1;
        let perCredit = "—";
        if (!free && rate && multiplier > 0) {
          perCredit = formatToken(rate / multiplier);
        }
        return {
          code: m.code,
          displayName: m.displayName,
          groupName: m.groupName || "—",
          creditMultiplier:
            m.creditMultiplier === null || m.creditMultiplier === undefined
              ? "—"
              : m.creditMultiplier,
          status: m.status,
          free,
          perCredit,
        };
      });
    },
  },
  created() {
    this.load();
  },
  methods: {
    round4(n) {
      return Math.round(n * 10000) / 10000;
    },
    fmtCredits(n) {
      return Number(n).toLocaleString("zh-CN", { maximumFractionDigits: 4 });
    },
    async load() {
      this.loading = true;
      try {
        const rows = await api.list();
        const found = (rows || []).find((r) => r.configKey === KEY);
        this.item = found || {};
        this.value = found ? Number(found.configValue) : undefined;
        this.original = this.value;
        if (this.value) this.calc.tokensPerCredit = this.value;
      } catch (e) {
      } finally {
        this.loading = false;
      }
    },
    async save() {
      this.saving = true;
      try {
        await api.update({ configKey: KEY, configValue: String(this.value) });
        this.original = this.value;
        this.$message.success("已保存，配置即时生效");
      } catch (e) {
      } finally {
        this.saving = false;
      }
    },
    reset() {
      this.value = this.original;
    },
    async openModels() {
      this.modelsVisible = true;
      if (this.models.length) return;
      this.modelsLoading = true;
      try {
        const pageSize = 200;
        let page = 1;
        const all = [];
        while (true) {
          const res = await modelsApi.list({
            currentPage: page,
            pageSize,
          });
          all.push(...(res.data || []));
          if (page * pageSize >= (res.totalCount || 0)) break;
          page++;
        }
        this.models = all;
      } catch (e) {
      } finally {
        this.modelsLoading = false;
      }
    },
    calculate() {
      const tokens = Number(this.calc.billedTokens) || 0;
      const rate = Number(this.calc.tokensPerCredit) || 0;
      const multiplier = Number(this.calc.multiplier);
      if (!rate) {
        this.calcOutput = null;
        return;
      }
      const base = this.round4(tokens / rate);
      this.calcOutput = {
        tokens,
        rate,
        multiplier: Number.isFinite(multiplier) ? multiplier : 1,
        credits: this.fmtCredits(
          this.round4(base * (Number.isFinite(multiplier) ? multiplier : 1)),
        ),
      };
    },
  },
};
</script>
<style scoped>
.config-layout {
  display: flex;
  align-items: flex-start;
  gap: 20px;
}
.config-card {
  flex: 0 0 620px;
  max-width: 620px;
}
.calc-card {
  flex: 0 0 340px;
}
@media (max-width: 1000px) {
  .config-layout {
    flex-direction: column;
  }
  .config-card,
  .calc-card {
    width: 100%;
    max-width: none;
    flex: 1 1 auto;
  }
}
.model-free {
  color: #67c23a;
}
.model-per-credit {
  color: #409eff;
  font-weight: 600;
}
.calc-head h3 {
  margin: 0 0 4px;
  font-size: 15px;
  color: #1f2d3d;
}
.calc-head span {
  display: block;
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
  margin-bottom: 16px;
}
.calc-form {
  margin-bottom: 4px;
}
.calc-result {
  margin-top: 8px;
  padding: 16px;
  border-radius: 8px;
  background: #f7f9fc;
  border: 1px solid #ebeff5;
  text-align: center;
}
.calc-result-label {
  font-size: 12px;
  color: #909399;
}
.calc-result-value {
  margin-top: 6px;
}
.calc-result-value strong {
  color: #409eff;
  font-size: 26px;
  font-weight: 600;
}
.calc-result-value span {
  margin-left: 6px;
  font-size: 13px;
  color: #909399;
}
.calc-result-formula {
  margin-top: 8px;
  font-size: 12px;
  color: #b0b4bd;
  font-family: "SFMono-Regular", Consolas, "Liberation Mono", Menlo, monospace;
}
.calc-sync {
  margin-top: 12px;
  padding: 0;
}
.config-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 8px 0 20px;
  border-bottom: 1px solid #f0f2f5;
}
.config-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2d3d;
  display: flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
}
.config-tip {
  color: #b0b4bd;
  font-size: 15px;
  cursor: help;
}
.config-tip:hover {
  color: #409eff;
}
.config-control {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}
.config-unit {
  color: #909399;
  font-size: 13px;
}
.config-preview {
  margin: 20px 0;
  font-size: 14px;
  color: #606266;
}
.config-preview strong {
  color: #409eff;
  font-size: 18px;
  margin: 0 4px;
}
.config-actions {
  display: flex;
  gap: 12px;
}
.formula-intro {
  color: #909399;
  font-size: 13px;
  line-height: 1.7;
  margin: 0 0 20px;
}
.formula-step {
  display: flex;
  gap: 14px;
  margin-bottom: 22px;
}
.step-no {
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: #ecf5ff;
  color: #409eff;
  font-size: 13px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-top: 2px;
}
.step-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f2d3d;
}
.step-desc {
  margin-top: 4px;
  font-size: 13px;
  color: #606266;
  line-height: 1.6;
}
.formula-code {
  margin: 10px 0 0;
  padding: 10px 14px;
  background: #f7f9fc;
  border: 1px solid #ebeff5;
  border-radius: 6px;
  font-family: "SFMono-Regular", Consolas, "Liberation Mono", Menlo, monospace;
  font-size: 13px;
  color: #2c3e50;
  white-space: pre-wrap;
  word-break: break-word;
}
.step-note {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}
.step-list {
  margin: 8px 0 0;
  padding-left: 18px;
  color: #606266;
  font-size: 13px;
  line-height: 1.9;
}
.example-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 14px;
}
.example-head h4 {
  margin: 0;
  font-size: 14px;
  color: #1f2d3d;
}
.example-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}
.example-steps {
  border: 1px solid #ebeff5;
  border-radius: 6px;
  overflow: hidden;
}
.example-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 9px 14px;
  font-size: 13px;
  color: #606266;
  border-bottom: 1px solid #f2f4f8;
}
.example-line:last-child {
  border-bottom: none;
}
.example-line code {
  font-family: "SFMono-Regular", Consolas, "Liberation Mono", Menlo, monospace;
  color: #2c3e50;
  background: transparent;
}
.example-line.total {
  background: #f7f9fc;
  font-weight: 600;
  color: #1f2d3d;
}
.example-result {
  margin-top: 14px;
  font-size: 14px;
  color: #606266;
}
.example-result strong {
  color: #409eff;
  font-size: 20px;
  margin: 0 4px;
}
</style>
