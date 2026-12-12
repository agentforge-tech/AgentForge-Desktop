<template>
  <div class="admin">
    <aside>
      <div class="brand">
        AGENTFORGE
        <small>CONSOLE</small>
      </div>
      <el-menu
        router
        :default-active="$route.path"
        background-color="#14243a"
        text-color="#bfcbdd"
        active-text-color="#70c5ff"
      >
        <el-menu-item v-for="item in nav" :key="item.path" :index="item.path">
          <i :class="item.icon" />
          {{ item.name }}
        </el-menu-item>
      </el-menu>
      <div class="aside-footer">统一模型 · 账号 · 积分</div>
    </aside>
    <div class="admin-body">
      <nav>
        <span>{{ $route.meta.title }}</span>
        <div>
          {{ username }}
          <el-button type="text" @click="logout">退出登录</el-button>
        </div>
      </nav>
      <main><router-view /></main>
    </div>
  </div>
</template>
<script>
import { me } from "../../api/auth";
export default {
  data: () => ({
    username: "",
    nav: [
      {
        path: "/dashboard",
        name: "使用数据看板",
        icon: "el-icon-data-analysis",
      },
      { path: "/users", name: "用户账号", icon: "el-icon-user" },
      { path: "/groups", name: "模型分组", icon: "el-icon-folder" },
      { path: "/channels", name: "模型渠道", icon: "el-icon-connection" },
      { path: "/models", name: "内置模型", icon: "el-icon-cpu" },
      { path: "/mappings", name: "渠道模型映射", icon: "el-icon-share" },
      { path: "/usage", name: "用量明细", icon: "el-icon-document" },
    ],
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
