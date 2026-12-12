<template>
  <el-select
    :value="value"
    class="model-select"
    size="mini"
    placeholder="选择模型"
    :disabled="disabled"
    @input="$emit('input', $event)"
  >
    <el-option-group v-for="group in groups" :key="group.label" :label="group.label"><el-option v-for="model in group.models" :key="model.id" :label="model.name + ' · ' + model.modelName + (model.priceLabel ? ' · ' + model.priceLabel : '')" :value="model.id"><span>{{model.name}} · {{model.modelName}}</span><el-tag v-if="model.source==='PLATFORM'" size="mini" style="margin-left:8px">{{model.priceLabel}}</el-tag></el-option></el-option-group>
  </el-select>
</template>

<script>
export default {
  name: 'ModelSelect',
  computed: { groups(){return [{label:'内置模型',models:this.models.filter(m=>m.source==='PLATFORM')},{label:'自定义模型',models:this.models.filter(m=>m.source!=='PLATFORM')}].filter(g=>g.models.length)} },
  props: {
    value: { type: [Number, String], default: null },
    models: { type: Array, default: () => [] },
    disabled: { type: Boolean, default: false }
  }
}
</script>
