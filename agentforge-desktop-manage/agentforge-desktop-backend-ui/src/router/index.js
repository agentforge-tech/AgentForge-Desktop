import Vue from "vue";
import VueRouter from "vue-router";
Vue.use(VueRouter);
const router = new VueRouter({
  routes: [
    { path: "/login", component: () => import("../views/auth/LoginPage.vue") },
    {
      path: "/",
      component: () => import("../views/layout/AdminLayout.vue"),
      redirect: "/dashboard",
      children: [
        {
          path: "users/:id/usage",
          component: () => import("../views/users/UsageDashboard.vue"),
          meta: { title: "用户消费看板" },
        },
        {
          path: "dashboard",
          component: () => import("../views/dashboard/index.vue"),
          meta: { title: "使用数据看板" },
        },
        {
          path: "users",
          component: () => import("../views/users/index.vue"),
          meta: { title: "用户账号" },
        },
        {
          path: "groups",
          component: () => import("../views/modelGroups/index.vue"),
          meta: { title: "路由分组" },
        },
        {
          path: "channels",
          component: () => import("../views/channels/index.vue"),
          meta: { title: "上游渠道" },
        },
        {
          path: "models",
          component: () => import("../views/models/index.vue"),
          meta: { title: "平台模型" },
        },
        {
          path: "mappings",
          component: () => import("../views/channelMappings/index.vue"),
          meta: { title: "渠道模型映射" },
        },
        {
          path: "usage",
          component: () => import("../views/usage/index.vue"),
          meta: { title: "用量明细" },
        },
        {
          path: "credit-center",
          component: () => import("../views/config/index.vue"),
          meta: { title: "积分换算中心" },
        },
      ],
    },
    { path: "*", redirect: "/dashboard" },
  ],
});
router.beforeEach((to, from, next) => {
  if (to.path != "/login" && !sessionStorage.getItem("admin.token"))
    return next("/login");
  next();
});
export default router;
