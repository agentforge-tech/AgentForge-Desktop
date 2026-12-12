import request from "../../utils/request";
export const overview = (params) =>
  request.get("/admin/api/dashboard/overview", { params });
export const trend = (params) =>
  request.get("/admin/api/dashboard/trend", { params });
export const topUsers = (params) =>
  request.get("/admin/api/dashboard/top-users", { params });
export const topModels = (params) =>
  request.get("/admin/api/dashboard/top-models", { params });
export const channels = (params) =>
  request.get("/admin/api/dashboard/channels", { params });
export const userDashboard = (id, params) =>
  request.get(`/admin/api/dashboard/user/${id}`, { params });
