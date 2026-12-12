<script>
import { hello } from "@/api/demo";

export default {
  name: "HelloWorld",
  props: {
    msg: String,
  },
  data() {
    return {
      count: 0,
      value: true,
    };
  },
  created() {
    console.log("import.meta.env=>", import.meta.env);
    console.log("import.meta.env.VITE_API_URL=>", import.meta.env.VITE_API_URL);

    hello()
      .then((data) => {
        console.log(data);
      })
      .catch((err) => console.log(err));
  },
};
</script>

<template>
  <div>
    <h1>{{ msg }}</h1>

    <img src="@/assets/images/demo.png" alt="" />

    <el-switch
      v-model="value"
      active-color="#13ce66"
      inactive-color="#ff4949"
    ></el-switch>

    <div class="card">
      <button type="button" @click="count++">count is {{ count }}</button>
      <p>
        Edit
        <code>components/HelloWorld.vue</code>
        to test HMR
      </p>
    </div>

    <p>
      Check out
      <a href="https://vuejs.org/guide/quick-start.html#local" target="_blank">
        create-vue
      </a>
      , the official Vue + Vite starter
    </p>
    <p>
      Learn more about IDE Support for Vue in the
      <a
        href="https://vuejs.org/guide/scaling-up/tooling.html#ide-support"
        target="_blank"
      >
        Vue Docs Scaling up Guide
      </a>
      .
    </p>
    <p class="read-the-docs">Click on the Vite and Vue logos to learn more</p>
  </div>
</template>

<style scoped>
.read-the-docs {
  color: #888;
}
</style>
