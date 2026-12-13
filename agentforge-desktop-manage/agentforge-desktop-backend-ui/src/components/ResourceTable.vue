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
        </template>
      </el-table-column>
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
      if (col.options) {
        const o = col.options.find((o) => o.value === v);
        return o ? o.label : v;
      }
      if (v === null || v === undefined) return "—";
      return v;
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
        f[item.key] = value;
      }
      return f;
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
        const data =
          source && this.copyApi
            ? await this.copyApi(this.form, source)
            : await this.api.save(this.form);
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
