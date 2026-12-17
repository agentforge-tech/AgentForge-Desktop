<template>
  <div class="account-auth">
    <div v-if="tab !== 'forgot'" class="account-auth-tabs">
      <button
        type="button"
        class="account-auth-tab"
        :class="{ active: tab === 'login' }"
        @click="switchTab('login')"
      >
        登录
      </button>
      <button
        type="button"
        class="account-auth-tab"
        :class="{ active: tab === 'register' }"
        @click="switchTab('register')"
      >
        注册
      </button>
    </div>

    <el-form
      v-if="tab === 'login'"
      ref="loginForm"
      :model="form"
      :rules="rules"
      label-position="top"
      @submit.native.prevent="submitLogin"
    >
      <el-form-item prop="username">
        <el-input v-model.trim="form.username" placeholder="请输入用户名或邮箱" autocomplete="username" :disabled="busy" />
      </el-form-item>
      <el-form-item prop="password">
        <el-input
          v-model="form.password"
          type="password"
          show-password
          placeholder="请输入密码"
          autocomplete="current-password"
          :disabled="busy"
        />
        <div class="account-login-options">
          <el-checkbox v-model="form.rememberPassword" :disabled="busy">记住密码</el-checkbox>
          <button type="button" class="account-text-button" @click="openForgot">忘记密码？</button>
        </div>
      </el-form-item>
      <el-button native-type="submit" type="primary" :loading="busy" style="width: 100%; margin-top: 18px">
        登录
      </el-button>
    </el-form>

    <el-form
      v-else-if="tab === 'register'"
      ref="registerForm"
      :model="registerForm"
      :rules="registerRules"
      label-position="top"
      @submit.native.prevent="submitRegister"
    >
      <el-form-item prop="nickname">
        <el-input v-model.trim="registerForm.nickname" placeholder="请输入花名（昵称）" :disabled="registerBusy" />
      </el-form-item>
      <el-form-item prop="email">
        <el-input v-model.trim="registerForm.email" placeholder="请输入邮箱地址" :disabled="registerBusy" />
      </el-form-item>
      <el-form-item prop="emailCode">
        <div class="account-code-row">
          <el-input v-model.trim="registerForm.emailCode" placeholder="请输入邮箱验证码" :disabled="registerBusy" />
          <el-button :loading="codeSending" :disabled="codeCountdown > 0 || codeSending" @click="sendCode">
            {{ codeSending ? '发送中...' : codeCountdown > 0 ? `${codeCountdown}s` : '发送验证码' }}
          </el-button>
        </div>
      </el-form-item>
      <el-form-item prop="password">
        <el-input
          v-model="registerForm.password"
          type="password"
          show-password
          placeholder="至少 6 位密码"
          :disabled="registerBusy"
        />
      </el-form-item>
      <el-form-item prop="confirmPassword">
        <el-input
          v-model="registerForm.confirmPassword"
          type="password"
          show-password
          placeholder="请再次输入密码"
          :disabled="registerBusy"
        />
      </el-form-item>
      <el-button native-type="submit" type="primary" :loading="registerBusy" style="width: 100%; margin-top: 18px">
        注册
      </el-button>
      <p class="account-auth-tip">注册成功后返回登录</p>
    </el-form>

    <el-form
      v-else
      ref="forgotForm"
      :model="forgotForm"
      :rules="forgotRules"
      label-position="top"
      @submit.native.prevent="submitForgot"
    >
      <div class="account-forgot-head">
        <div>
          <div class="account-forgot-title">重置密码</div>
          <div class="account-forgot-desc">通过注册邮箱验证后设置新密码</div>
        </div>
        <button type="button" class="account-text-button" @click="switchTab('login')">返回登录</button>
      </div>
      <el-form-item prop="email">
        <el-input v-model.trim="forgotForm.email" placeholder="请输入注册邮箱" :disabled="forgotBusy" />
      </el-form-item>
      <el-form-item prop="emailCode">
        <div class="account-code-row">
          <el-input v-model.trim="forgotForm.emailCode" placeholder="请输入邮箱验证码" :disabled="forgotBusy" />
          <el-button
            :loading="resetCodeSending"
            :disabled="resetCodeCountdown > 0 || resetCodeSending"
            @click="sendResetCode"
          >
            {{ resetCodeSending ? '发送中...' : resetCodeCountdown > 0 ? `${resetCodeCountdown}s` : '发送验证码' }}
          </el-button>
        </div>
      </el-form-item>
      <el-form-item prop="password">
        <el-input
          v-model="forgotForm.password"
          type="password"
          show-password
          placeholder="至少 6 位新密码"
          :disabled="forgotBusy"
        />
      </el-form-item>
      <el-form-item prop="confirmPassword">
        <el-input
          v-model="forgotForm.confirmPassword"
          type="password"
          show-password
          placeholder="请再次输入新密码"
          :disabled="forgotBusy"
        />
      </el-form-item>
      <el-button native-type="submit" type="primary" :loading="forgotBusy" style="width: 100%; margin-top: 18px">
        重置密码
      </el-button>
    </el-form>
  </div>
</template>

<script>
import { register, resetPassword, sendEmailCode } from '../../api/account'
import {
  clearSavedCredential,
  getRememberPasswordPreference,
  loadSavedCredential,
  saveCredential,
  setRememberPasswordPreference
} from '../../utils/loginCredential'

export default {
  props: { busy: Boolean },
  data() {
    const validateEmail = (rule, value, callback) => {
      if (!value) return callback(new Error('请输入邮箱地址'))
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) return callback(new Error('请输入有效的邮箱地址'))
      callback()
    }
    const validateRegisterConfirm = (rule, value, callback) => {
      if (value !== this.registerForm.password) return callback(new Error('两次输入的密码不一致'))
      callback()
    }
    const validateForgotConfirm = (rule, value, callback) => {
      if (value !== this.forgotForm.password) return callback(new Error('两次输入的密码不一致'))
      callback()
    }
    return {
      tab: 'login',
      form: { username: '', password: '', rememberPassword: false },
      rules: {
        username: [{ required: true, message: '请填写账号', trigger: 'blur' }],
        password: [{ required: true, message: '请填写密码', trigger: 'blur' }]
      },
      registerForm: {
        nickname: '',
        email: '',
        emailCode: '',
        password: '',
        confirmPassword: ''
      },
      registerRules: {
        nickname: [
          { required: true, message: '请输入花名', trigger: 'blur' },
          { min: 2, message: '花名长度不能少于2个字符', trigger: 'blur' }
        ],
        email: [{ required: true, validator: validateEmail, trigger: 'blur' }],
        emailCode: [{ required: true, message: '请输入邮箱验证码', trigger: 'blur' }],
        password: [
          { required: true, message: '请输入密码', trigger: 'blur' },
          { min: 6, message: '密码长度不能少于6个字符', trigger: 'blur' }
        ],
        confirmPassword: [
          { required: true, message: '请再次输入密码', trigger: 'blur' },
          { validator: validateRegisterConfirm, trigger: 'blur' }
        ]
      },
      forgotForm: {
        email: '',
        emailCode: '',
        password: '',
        confirmPassword: ''
      },
      forgotRules: {
        email: [{ required: true, validator: validateEmail, trigger: 'blur' }],
        emailCode: [{ required: true, message: '请输入邮箱验证码', trigger: 'blur' }],
        password: [
          { required: true, message: '请输入新密码', trigger: 'blur' },
          { min: 6, message: '密码长度不能少于6个字符', trigger: 'blur' }
        ],
        confirmPassword: [
          { required: true, message: '请再次输入新密码', trigger: 'blur' },
          { validator: validateForgotConfirm, trigger: 'blur' }
        ]
      },
      registerBusy: false,
      forgotBusy: false,
      codeSending: false,
      codeCountdown: 0,
      codeTimer: null,
      resetCodeSending: false,
      resetCodeCountdown: 0,
      resetCodeTimer: null
    }
  },
  async mounted() {
    this.form.rememberPassword = getRememberPasswordPreference()
    if (!this.form.rememberPassword) return
    const saved = await loadSavedCredential()
    if (!saved) return
    this.form.username = saved.username || ''
    this.form.password = saved.password || ''
  },
  beforeDestroy() {
    this.clearCodeTimer()
    this.clearResetCodeTimer()
  },
  methods: {
    switchTab(tab) {
      if (this.tab === tab) return
      this.tab = tab
    },
    openForgot() {
      this.forgotForm.email = this.form.username || ''
      this.tab = 'forgot'
    },
    clearCodeTimer() {
      if (this.codeTimer) {
        clearInterval(this.codeTimer)
        this.codeTimer = null
      }
    },
    clearResetCodeTimer() {
      if (this.resetCodeTimer) {
        clearInterval(this.resetCodeTimer)
        this.resetCodeTimer = null
      }
    },
    startCodeCountdown() {
      this.clearCodeTimer()
      this.codeCountdown = 300
      this.codeTimer = setInterval(() => {
        this.codeCountdown -= 1
        if (this.codeCountdown <= 0) this.clearCodeTimer()
      }, 1000)
    },
    startResetCodeCountdown() {
      this.clearResetCodeTimer()
      this.resetCodeCountdown = 300
      this.resetCodeTimer = setInterval(() => {
        this.resetCodeCountdown -= 1
        if (this.resetCodeCountdown <= 0) this.clearResetCodeTimer()
      }, 1000)
    },
    async submitLogin() {
      if (this.busy) return
      try {
        await this.$refs.loginForm.validate()
      } catch (_) {
        return
      }
      this.$emit('login', { ...this.form })
    },
    async onLoginSuccess() {
      if (this.form.rememberPassword) {
        setRememberPasswordPreference(true)
        await saveCredential(this.form.username, this.form.password)
      } else {
        setRememberPasswordPreference(false)
        await clearSavedCredential()
      }
      this.form.password = ''
    },
    async sendCode() {
      const email = (this.registerForm.email || '').trim()
      if (!email) {
        this.$message.warning('请输入邮箱地址')
        return
      }
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        this.$message.warning('请输入有效的邮箱地址')
        return
      }
      this.codeSending = true
      try {
        await sendEmailCode(email, 'REGISTER')
        this.$message.success('验证码发送成功，请查看邮箱')
        this.startCodeCountdown()
      } catch (error) {
        this.$message.error(error.message || '验证码发送失败')
      } finally {
        this.codeSending = false
      }
    },
    async sendResetCode() {
      const email = (this.forgotForm.email || '').trim()
      if (!email) {
        this.$message.warning('请输入注册邮箱')
        return
      }
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        this.$message.warning('请输入有效的邮箱地址')
        return
      }
      this.resetCodeSending = true
      try {
        await sendEmailCode(email, 'RESET_PASSWORD')
        this.$message.success('验证码发送成功，请查看邮箱')
        this.startResetCodeCountdown()
      } catch (error) {
        this.$message.error(error.message || '验证码发送失败')
      } finally {
        this.resetCodeSending = false
      }
    },
    async submitRegister() {
      if (this.registerBusy) return
      try {
        await this.$refs.registerForm.validate()
      } catch (_) {
        return
      }
      const email = this.registerForm.email.trim()
      this.registerBusy = true
      try {
        await register({
          username: email,
          email,
          nickname: this.registerForm.nickname.trim(),
          password: this.registerForm.password,
          confirmPassword: this.registerForm.confirmPassword,
          emailCode: this.registerForm.emailCode.trim()
        })
        this.$message.success('注册成功，请登录')
        this.form.username = email
        this.$refs.registerForm.resetFields()
        this.tab = 'login'
      } catch (error) {
        this.$message.error(error.message || '注册失败')
      } finally {
        this.registerBusy = false
      }
    },
    async submitForgot() {
      if (this.forgotBusy) return
      try {
        await this.$refs.forgotForm.validate()
      } catch (_) {
        return
      }
      const email = this.forgotForm.email.trim()
      this.forgotBusy = true
      try {
        await resetPassword({
          email,
          emailCode: this.forgotForm.emailCode.trim(),
          password: this.forgotForm.password,
          confirmPassword: this.forgotForm.confirmPassword
        })
        this.$message.success('密码已重置，请使用新密码登录')
        this.form.username = email
        this.form.password = ''
        this.$refs.forgotForm.resetFields()
        this.tab = 'login'
      } catch (error) {
        this.$message.error(error.message || '密码重置失败')
      } finally {
        this.forgotBusy = false
      }
    }
  }
}
</script>

<style scoped>
.account-auth {
  width: 100%;
}
.account-auth-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 18px;
  padding: 4px;
  border-radius: 10px;
  background: #f2f5fa;
}
.account-auth-tab {
  flex: 1;
  height: 34px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: #6b7280;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.18s ease;
}
.account-auth-tab.active {
  background: #fff;
  color: #315efb;
  box-shadow: 0 2px 8px rgba(31, 45, 61, 0.08);
}
.account-code-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
.account-code-row .el-button {
  flex-shrink: 0;
}
.account-auth-tip {
  margin: 10px 0 0;
  text-align: center;
  color: #94a3b8;
  font-size: 12px;
}
.account-login-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 6px;
}
.account-text-button {
  padding: 0;
  border: 0;
  background: transparent;
  color: #315efb;
  font-size: 12.5px;
  cursor: pointer;
}
.account-text-button:hover {
  color: #2448c9;
}
.account-forgot-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 20px;
}
.account-forgot-title {
  color: #1f2d3d;
  font-size: 18px;
  font-weight: 700;
}
.account-forgot-desc {
  margin-top: 6px;
  color: #8a94a6;
  font-size: 12.5px;
}
</style>
