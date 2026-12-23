<template>
  <section>
    <header class="page-heading">
      <div>
        <h1>{{ title }}</h1>
        <p>{{ description }}</p>
      </div>
      <div class="heading-actions">
        <slot name="header-extra" :reload="load" />
        <el-button type="primary" icon="el-icon-plus" @click="onCreate">
          新建
        </el-button>
      </div>
    </header>
    <el-input
      v-model="search"
      placeholder="搜索当前页"
      clearable
      class="search"
    />
    <el-table :data="filtered" v-loading="loading" stripe>
      <el-table-column
        type="index"
        label="序号"
        :index="(page - 1) * pageSize + 1"
        width="70"
        align="center"
      />
      <el-table-column
        v-for="col in columns"
        :key="col.key"
        :prop="col.key"
        :label="col.label"
        :min-width="col.width || 130"
        show-overflow-tooltip
      >
        <template slot-scope="{ row }">
          {{ display(row[col.key], col) }}
        </template>      </el-table-column>
      <el-table-column label="操作" fixed="right" :width="actionWidth + (copyable ? 60 : 0)">
        <template slot-scope="{ row }">
          <slot name="actions" :row="row" :reload="load" />
          <el-button v-if="copyable" type="text" @click="copy(row)">
            复制
          </el-button>
          <el-button type="text" @click="edit(row)">编辑</el-button>
          <el-button type="text" class="danger" @click="remove(row)">
            删除
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      :current-page.sync="page"
      :page-size="pageSize"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />
    <el-dialog
      :title="(form.id ? '编辑' : '新建') + title"
      :visible.sync="visible"
      width="640px"
      :append-to-body="appendDialogToBody"
      :close-on-click-modal="false"
      @opened="focusEditor"
    >
      <slot
        name="dialog-extra"
        :form="form"
        :reload="load"
        :close="() => (visible = false)"
      />
      <el-form ref="form" :model="form" label-position="top">
        <div class="form-grid">
          <el-form-item
            v-for="f in visibleFields"
            :key="f.key"
            :label="f.label"
            :prop="f.key"
            :rules="
              f.required
                ? [
                    {
                      required: true,
                      message: '请填写' + f.label,
                      trigger: 'blur',
                    },
                  ]
                : []
            "
          >
            <el-select
              v-if="f.options || choices[f.key]"
              v-model="form[f.key]"
              :placeholder="f.placeholder"
              filterable
              style="width: 100%"
            >
              <el-option
                v-for="o in f.options || choices[f.key]"
                :key="o.value"
                :value="o.value"
                :label="o.label"
              />
            </el-select>
            <el-switch
              v-else-if="f.type === 'switch'"
              v-model="form[f.key]"
              :active-value="1"
              :inactive-value="0"
            />
            <el-input-number
              v-else-if="f.type === 'number'"
              v-model="form[f.key]"
              :min="f.min === undefined ? 0 : f.min"
              :precision="f.precision === undefined ? 4 : f.precision"
              :max="f.max"
              controls-position="right"
              style="width: 100%"
            />
            <div v-else-if="f.type === 'modelParams'" class="param-grid">
              <div v-for="param in f.params" :key="param.key" class="param-item">
                <span class="param-label">{{ param.label }}</span>
                <el-input-number
                  :value="paramValue(f, param)"
                  @input="(value) => setParamValue(f, param, value)"
                  :min="0"
                  :precision="0"
                  :controls="false"
                  placeholder="自动"
                  style="width: 100%"
                />
              </div>
              <p v-if="f.hint" class="param-hint">{{ f.hint }}</p>
            </div>
            <el-input
              v-else
              :ref="f.autofocus ? 'editorFocus' : undefined"
              v-model="form[f.key]"
              :type="f.type === 'password' ? 'password' : 'text'"
              :show-password="f.type === 'password'"
              :placeholder="f.placeholder || ''"
              :maxlength="f.maxlength || 500"
            />
          </el-form-item>
        </div>
      </el-form>
      <div slot="footer">
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">
          保存
        </el-button>
      </div>
    </el-dialog>
  </section>
</template>
<script>
export default {
  props: {
    title: String,
    description: String,
    api: Object,
    fields: Array,
    columns: Array,
    choices: { type: Object, default: () => ({}) },
    actionWidth: { type: Number, default: () => 180 },
    appendDialogToBody: { type: Boolean, default: false },
    /** 是否显示「复制」操作：复制一行数据到新建表单（不带 id）。 */
    copyable: { type: Boolean, default: false },
    /** 复制时的字段调整钩子：(form, row) => void，例如给唯一编码加后缀。 */
    copyAdjust: { type: Function, default: null },
    /** 复制保存接口：(form, sourceRow) => Promise；提供时复制保存走该接口（由后端原子完成关联数据复制）。 */
    copyApi: { type: Function, default: null },
    /** 自定义「新建」：为 true 时点击新建只触发 create 事件，由父组件接管弹窗。 */
    customCreate: { type: Boolean, default: false },
  },
  data: () => ({
    rows: [],
    total: 0,
    page: 1,
    pageSize: 20,
    loading: false,
    saving: false,
    visible: false,
    form: {},
    search: "",
    /** 记录复制来源行：保存成功后触发 copied 事件，供业务复制关联数据（如渠道映射）。 */
    copySource: null,
  }),
  computed: {
    filtered() {
      return this.rows.filter((r) =>
        JSON.stringify(r).toLowerCase().includes(this.search.toLowerCase()),
      );
    },
    visibleFields() {
      return this.fields.filter((f) => !(f.createOnly && this.form.id));
    },
  },
  created() {
    this.load();
  },
  methods: {
    onCreate() {
      if (this.customCreate) {
        this.$emit("create");
        return;
      }
      this.edit();
    },
    focusEditor() {
      this.$refs.editorFocus?.[0]?.focus();
    },
    display(v, col) {
      if (col.format === "modelParam") return this.paramLabel(v);
      if (col.options) {
        const o = col.options.find((o) => o.value === v);
        return o ? o.label : v;
      }
      if (v === null || v === undefined) return "—";
      return v;
    },
    /** 模型参数列展示：未配置显示「自动」，已配置显示 128K 上下文 / 16K 输出。 */
    paramLabel(value) {
      if (!value) return "自动";
      try {
        const parsed = typeof value === "string" ? JSON.parse(value) : value;
        const input = Number(parsed.maxInputKTokens);
        const output = Number(parsed.maxOutputKTokens);
        const parts = [];
        if (Number.isFinite(input) && input > 0) parts.push(`${Math.round(input)}K 上下文`);
        if (Number.isFinite(output) && output > 0) parts.push(`${Math.round(output)}K 输出`);
        return parts.length ? parts.join(" / ") : "自动";
      } catch (e) {
        return "自动";
      }
    },
    async load() {
      this.loading = true;
      try {
        const data = await this.api.list({
          currentPage: this.page,
          pageSize: this.pageSize,
        });
        this.rows = data.data;
        this.total = data.totalCount;
      } catch (e) {
      } finally {
        this.loading = false;
      }
    },
    edit(row) {
      this.copySource = null;
      this.form = this.buildForm(row);
      if (row) this.form.id = row.id;
      this.visible = true;
      this.$nextTick(() => this.$refs.form?.clearValidate());
    },
    /** 复制：以该行数据预填新建表单（无 id），可选经 copyAdjust 调整唯一字段。 */
    copy(row) {
      this.copySource = row || null;
      this.form = this.buildForm(row);
      if (this.copyAdjust) this.copyAdjust(this.form, row || {});
      this.visible = true;
      this.$nextTick(() => this.$refs.form?.clearValidate());
    },
    buildForm(row) {
      const f = {};
      for (const item of this.fields) {
        let value = row ? row[item.key] : undefined;
        if (value === undefined || value === null)
          value =
            item.default === undefined
              ? item.type === "number"
                ? 0
                : item.type === "switch"
                  ? 0
                  : ""
              : item.default;
        if (item.type === "switch") value = Number(value) || 0;
        if (item.type === "number") value = Number(value) || 0;
        if (item.type === "password" && row) value = "";
        // 模型参数以 JSON 字符串存储，编辑时转成对象便于逐项配置。
        if (item.type === "modelParams") value = this.parseParams(value, item.params);
        f[item.key] = value;
      }
      return f;
    },
    /** 把 JSON 字符串解析成参数对象；缺失或非法时返回全 null（表示自动）。 */
    parseParams(raw, paramDefs) {
      const result = {};
      for (const param of paramDefs || []) result[param.key] = null;
      if (!raw) return result;
      try {
        const parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
        for (const param of paramDefs || []) {
          const value = Number(parsed[param.key]);
          result[param.key] = Number.isFinite(value) && value > 0 ? Math.round(value) : null;
        }
      } catch (e) {
        // 历史脏数据不阻塞编辑，按未配置处理
      }
      return result;
    },
    /** 提交前把参数对象序列化回 JSON 字符串；全空时置 null，交给客户端按注册表推断。 */
    serializeParams(form) {
      const payload = { ...form };
      for (const field of this.fields) {
        if (field.type !== "modelParams") continue;
        const source = form[field.key] || {};
        const clean = {};
        for (const param of field.params || []) {
          const value = Number(source[param.key]);
          if (Number.isFinite(value) && value > 0) clean[param.key] = Math.round(value);
        }
        payload[field.key] = Object.keys(clean).length ? JSON.stringify(clean) : null;
      }
      return payload;
    },
    /**
     * 读取参数输入框绑定的值。
     *
     * <p>用方法而非直接 `form[key][param]` 取值：即使 form 结构异常也不会让整个列表页白屏。
     */
    paramValue(field, param) {
      const group = this.form && this.form[field.key];
      return group ? group[param.key] : null;
    },
    /** 写入参数值：确保 form[key] 一定是对象，再按参数键赋值。 */
    setParamValue(field, param, value) {
      if (!this.form[field.key]) this.$set(this.form, field.key, {});
      this.$set(this.form[field.key], param.key, value);
    },
    async save() {
      try {
        await this.$refs.form.validate();
      } catch (e) {
        return;
      }
      this.saving = true;
      try {
        const source = this.copySource;
        const payload = this.serializeParams(this.form);
        const data =
          source && this.copyApi
            ? await this.copyApi(payload, source)
            : await this.api.save(payload);
        this.visible = false;
        this.$message.success("已保存");
        this.$emit("saved", data);
        this.copySource = null;
        await this.load();
      } catch (e) {
      } finally {
        this.saving = false;
      }
    },
    async remove(row) {
      try {
        await this.$confirm("确定删除这条记录？", "删除确认", {
          type: "warning",
        });
      } catch (e) {
        return;
      }
      try {
        await this.api.remove(row.id);
        await this.load();
      } catch (e) {}
    },
  },
};
</script>

<style scoped>
/* 模型参数（JSON 字段）：按参数逐项输入，避免让管理员手写 JSON */
.param-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 12px;
  width: 100%;
}
.param-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.param-label {
  color: #5f6b7c;
  font-size: 12px;
  line-height: 18px;
}
.param-hint {
  grid-column: 1 / -1;
  margin: 0;
  color: #9099a8;
  font-size: 11px;
  line-height: 1.5;
}
</style>
