import request from "../../utils/request";
const root = "/admin/api/model";
export const list = (params) => request.get(root + "/list", { params });
export const save = (data) => request.post(root + "/upsert", data);
export const copy = (id, data) => request.post(root + "/" + id + "/copy", data);
export const remove = (id) => request.delete(root + "/" + id);
