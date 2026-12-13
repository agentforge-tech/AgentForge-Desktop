import request from "../../utils/request";
const root = "/admin/api/channel-model";
export const list = (params) => request.get(root + "/list", { params });
export const save = (data) => request.post(root + "/upsert", data);
export const remove = (id) => request.delete(root + "/" + id);
export const candidates = (channelId) =>
  request.post("/admin/api/channel/" + channelId + "/model-candidates");
export const batchSave = (data) => request.post(root + "/batch", data);
