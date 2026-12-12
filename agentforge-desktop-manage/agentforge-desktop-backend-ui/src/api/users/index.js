import request from "../../utils/request";
const root = "/admin/api/user";
export const list = (params) => request.get(root + "/list", { params });
export const save = (data) => request.post(root + "/upsert", data);
export const remove = (id) => request.delete(root + "/" + id);
export const resetPassword = (id, password) =>
  request.post(root + "/" + id + "/reset-password", { password });
export const resetKey = (id) =>
  request.post(root + "/" + id + "/api-key/reset");
