import request from "../../utils/request";
const root = "/admin/api/channel";
export const list = (params) => request.get(root + "/list", { params });
export const save = (data) => request.post(root + "/upsert", data);
export const remove = (id) => request.delete(root + "/" + id);
export const test = (id) => request.post(root + "/" + id + "/test");
