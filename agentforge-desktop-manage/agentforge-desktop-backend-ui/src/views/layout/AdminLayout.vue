<template>
  <div class="admin">
    <aside class="admin-sidebar">
      <div class="brand">
        AGENTFORGE
        <small>CONSOLE</small>
      </div>
      <nav class="sidebar-nav" aria-label="后台导航">
        <div
          v-for="group in navGroups"
          :key="group.id"
          class="sidebar-group"
        >
          <h2 :id="'sidebar-' + group.id" class="sidebar-group-title">
            {{ group.title }}
          </h2>
          <ul :aria-labelledby="'sidebar-' + group.id">
            <li v-for="item in group.items" :key="item.path">
              <router-link :to="item.path" class="sidebar-link">
                <span
                  class="sidebar-icon"
                  :style="{ '--sidebar-icon': `url(&quot;${item.icon}&quot;)` }"
                  aria-hidden="true"
                />
                {{ item.name }}
              </router-link>
            </li>
          </ul>
        </div>
      </nav>
    </aside>
    <div class="admin-body">
      <header class="admin-header">
        <span>{{ $route.meta.title }}</span>
        <div>
          {{ username }}
          <el-button type="text" @click="logout">退出登录</el-button>
        </div>
      </header>
      <main><router-view /></main>
    </div>
  </div>
</template>
<script>
import { me } from "../../api/auth";
import dashboardIcon from "../../assets/navigation/dashboard.svg";
import usageIcon from "../../assets/navigation/usage.svg";
import usersIcon from "../../assets/navigation/users.svg";
import modelsIcon from "../../assets/navigation/models.svg";
import groupsIcon from "../../assets/navigation/groups.svg";
import channelsIcon from "../../assets/navigation/channels.svg";
import creditIcon from "../../assets/navigation/credit.svg";

const navGroups = [
  {
    id: "analytics",
    title: "用量监控",
    items: [
      { path: "/dashboard", name: "使用数据看板", icon: dashboardIcon },
      { path: "/usage", name: "用量明细", icon: usageIcon },
    ],
  },
  {
    id: "model-config",
    title: "模型配置",
    items: [
      { path: "/channels", name: "上游渠道", icon: channelsIcon },
      { path: "/groups", name: "路由分组", icon: groupsIcon },
      { path: "/models", name: "平台模型", icon: modelsIcon },
    ],
  },
  {
    id: "accounts",
    title: "账户管理",
    items: [{ path: "/users", name: "用户账号", icon: usersIcon }],
  },
  {
    id: "system",
    title: "系统设置",
    items: [{ path: "/credit-center", name: "积分换算中心", icon: creditIcon }],
  },
];

export default {
  data: () => ({
    username: "",
    navGroups,
  }),
  async created() {
    try {
      const u = await me();
      this.username = u.displayName || u.username;
    } catch (e) {
      this.logout();
    }
  },
  methods: {
    logout() {
      sessionStorage.removeItem("admin.token");
      this.$router.replace("/login");
    },
  },
};
</script>
