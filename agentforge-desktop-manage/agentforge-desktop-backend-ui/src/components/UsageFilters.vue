<template>
  <div class="filters">
    <el-date-picker
      v-model="range"
      type="datetimerange"
      value-format="yyyy-MM-dd HH:mm:ss"
      start-placeholder="开始时间"
      end-placeholder="结束时间（不含）"
      :picker-options="shortcuts"
    />
    <el-input
      v-model="userId"
      placeholder="账号 ID"
      clearable
      style="width: 130px"
    />
    <el-select
      v-model="modelCode"
      multiple
      filterable
      clearable
      placeholder="模型"
    >
      <el-option v-for="o in models" :key="o.value" v-bind="o" />
    </el-select>
    <el-select v-model="channelId" clearable filterable placeholder="渠道">
      <el-option v-for="o in channels" :key="o.value" v-bind="o" />
    </el-select>
    <el-button type="primary" @click="apply">查询</el-button>
    <slot />
  </div>
</template>
<script>
import * as modelApi from "../api/models";
import * as channelApi from "../api/channels";
import { allOptions } from "../utils/options";
const fmt = (d) => {
  const p = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
};
export default {
  data() {
    return {
      range: [fmt(new Date(Date.now() - 7 * 86400000)), fmt(new Date())],
      userId: this.$route.query.userId || "",
      modelCode: this.$route.query.modelCode
        ? [this.$route.query.modelCode]
        : [],
      channelId: "",
      models: [],
      channels: [],
      shortcuts: {
        shortcuts: [1, 7, 30].map((days) => ({
          text: days === 1 ? "今日" : `近 ${days} 天`,
          onClick: (p) => {
            const end = new Date();
            const start = new Date(end);
            if (days === 1) start.setHours(0, 0, 0, 0);
            else start.setDate(start.getDate() - days);
            p.$emit("pick", [start, end]);
          },
        })),
      },
    };
  },
  async created() {
    this.apply();
    try {
      const [models, channels] = await Promise.all([
        allOptions(modelApi, "displayName", "code"),
        allOptions(channelApi),
      ]);
      this.models = models;
      this.channels = channels;
    } catch (e) {}
  },
  methods: {
    apply() {
      this.$emit("change", {
        start: this.range?.[0],
        end: this.range?.[1],
        userId: this.userId || undefined,
        modelCode: this.modelCode.join(",") || undefined,
        channelId: this.channelId || undefined,
      });
    },
  },
};
</script>
