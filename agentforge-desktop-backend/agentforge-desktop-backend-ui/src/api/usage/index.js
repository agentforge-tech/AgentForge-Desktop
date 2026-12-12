import request from "../../utils/request";
export const list = (params) =>
  request.get("/admin/api/usage/list", { params });
export const byModel = (params) =>
  request.get("/admin/api/usage/by-model", { params });
export const exportCsv = (params) =>
  request.get("/admin/api/usage/export", { params, responseType: "blob" });
