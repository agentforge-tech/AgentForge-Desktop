import Vue from 'vue'
import ElementUI from 'element-ui'
import 'element-ui/lib/theme-chalk/index.css'
import App from './App.vue'
import router from './router'
import './styles/app.css'
import './styles/chat.css'

Vue.config.ignoredElements = ['webview']
Vue.use(ElementUI, { size: 'small' })

new Vue({
  router,
  render: (h) => h(App)
}).$mount('#app')
