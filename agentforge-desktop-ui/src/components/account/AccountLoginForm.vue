<template>
  <el-form ref="form" :model="form" :rules="rules" label-position="top" @submit.native.prevent="submit">
    <el-form-item label="账号" prop="username"><el-input v-model.trim="form.username" autocomplete="username" :disabled="busy" /></el-form-item>
    <el-form-item label="密码" prop="password"><el-input v-model="form.password" type="password" show-password autocomplete="current-password" :disabled="busy" /></el-form-item>
    <el-button native-type="submit" type="primary" :loading="busy" style="width: 100%; margin-top: 18px">登录</el-button>
  </el-form>
</template>
<script>
export default {
  props: { busy: Boolean },
  data: () => ({
    form: { username: '', password: '' },
    rules: { username: [{ required: true, message: '请填写账号', trigger: 'blur' }], password: [{ required: true, message: '请填写密码', trigger: 'blur' }] }
  }),
  methods: {
    async submit() {
      if (this.busy) return
      try { await this.$refs.form.validate() } catch (_) { return }
      this.$emit('login', { ...this.form })
      this.form.password = ''
    }
  }
}
</script>
