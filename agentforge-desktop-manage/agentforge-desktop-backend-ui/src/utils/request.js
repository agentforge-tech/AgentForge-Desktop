import axios from "axios";
import { Message } from "element-ui";
const service = axios.create({
  baseURL: import.meta.env.VITE_API_URL || "",
  timeout: 30000,
});
service.interceptors.request.use((config) => {
  const token = sessionStorage.getItem("admin.token");
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});
service.interceptors.response.use(
  (response) => {
    if (response.config.responseType === "blob") return response.data;
    const body = response.data;
    if (body.code !== 200) {
      const e = new Error(body.msg || "请求失败");
      Message.error(e.message);
      return Promise.reject(e);
    }
    return body.data;
  },
  (error) => {
    if (error.response?.status === 401) {
      sessionStorage.removeItem("admin.token");
      if (!location.hash.startsWith("#/login")) location.hash = "#/login";
    }
    const e = new Error(
      error.response?.data?.msg || error.message || "请求失败",
    );
    Message.error(e.message);
    return Promise.reject(e);
  },
);
export default service;
