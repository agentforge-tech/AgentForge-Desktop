<template>
  <section>
    <header class="page-heading">
      <div>
        <h1>{{ title }}</h1>
        <p>{{ description }}</p>
      </div>
      <el-button type="primary" icon="el-icon-plus" @click="edit()">
        新建
      </el-button>
    </header>
    <el-input
      v-model="search"
      placeholder="搜索当前页"
      clearable
      class="search"
    />
    <el-table :data="filtered" v-loading="loading" stripe>
      <el-table-column prop="id" label="ID" width="70" />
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
      <el-table-column label="操作" fixed="right" :width="actionWidth">
        <template slot-scope="{ row }">
          <slot name="actions" :row="row" :reload="load" />
          <el-button type="text" @click="edit(row)">编辑</el-button>
          <el-button type="text" class="danger" @click="remove(row)">
            删除
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      :current-page.sync="page"
      :page-size="20"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />
    <el-dialog
      :title="(form.id ? '编辑' : '新建') + title"
      :visible.sync="visible"
      width="640px"
      :close-on-click-modal="false"
    >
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
  },
  data: () => ({
    rows: [],
    total: 0,
    page: 1,
    loading: false,
    saving: false,
    visible: false,
    form: {},
    search: "",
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
        const data = await this.api.list({ currentPage: this.page, pageSize: 20 });
        this.rows = data.data;
        this.total = data.totalCount;
      } catch (e) {
      } finally {
        this.loading = false;
      }
    },
    edit(row) {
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
      if (row) f.id = row.id;
      this.form = f;
      this.visible = true;
      this.$nextTick(() => this.$refs.form?.clearValidate());
    },
    async save() {
      try {
        await this.$refs.form.validate();
      } catch (e) {
        return;
      }
      this.saving = true;
      try {
        const data = await this.api.save(this.form);
        this.visible = false;
        this.$message.success("已保存");
        this.$emit("saved", data);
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
