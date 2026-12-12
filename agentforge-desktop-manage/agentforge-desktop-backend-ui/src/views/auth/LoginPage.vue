<template>
  <div class="login">
    <el-card>
      <div class="brand">AGENTFORGE</div>
      <h1>平台管理后台</h1>
      <p>登录以管理账号、模型与用量</p>
      <el-form @submit.native.prevent="submit">
        <el-form-item>
          <el-input
            v-model="username"
            placeholder="管理员账号"
            autocomplete="username"
          />
        </el-form-item>
        <el-form-item>
          <el-input
            v-model="password"
            type="password"
            show-password
            placeholder="密码"
            autocomplete="current-password"
          />
        </el-form-item>
        <el-button
          native-type="submit"
          type="primary"
          :loading="busy"
          style="width: 100%"
        >
          登录
        </el-button>
      </el-form>
    </el-card>
  </div>
</template>
<script>
import { login } from "../../api/auth";
export default {
  data: () => ({ username: "", password: "", busy: false }),
  methods: {
    async submit() {
      if (!this.username || !this.password)
        return this.$message.warning("请填写账号和密码");
      this.busy = true;
      try {
        const r = await login({
          username: this.username,
          password: this.password,
        });
        sessionStorage.setItem("admin.token", r.token);
        this.$router.replace("/dashboard");
      } catch (e) {
      } finally {
        this.busy = false;
      }
    },
  },
};
</script>
