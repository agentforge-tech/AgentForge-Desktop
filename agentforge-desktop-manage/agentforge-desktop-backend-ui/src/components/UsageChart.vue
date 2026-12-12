<template><div ref="chart" style="height: 320px; width: 100%" /></template>
<script>
import * as echarts from "echarts/core";
import { LineChart } from "echarts/charts";
import {
  GridComponent,
  TooltipComponent,
  LegendComponent,
} from "echarts/components";
import { CanvasRenderer } from "echarts/renderers";
echarts.use([
  LineChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  CanvasRenderer,
]);
export default {
  props: { option: Object },
  mounted() {
    this.chart = echarts.init(this.$refs.chart);
    this.update();
    this.observer = new ResizeObserver(() => this.chart.resize());
    this.observer.observe(this.$refs.chart);
  },
  watch: {
    option: {
      deep: true,
      handler() {
        this.update();
      },
    },
  },
  beforeDestroy() {
    this.observer?.disconnect();
    this.chart?.dispose();
  },
  methods: {
    update() {
      if (this.chart && this.option) this.chart.setOption(this.option, true);
    },
  },
};
</script>
