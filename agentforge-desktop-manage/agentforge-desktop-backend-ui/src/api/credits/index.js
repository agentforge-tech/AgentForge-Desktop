import request from "../../utils/request";
export const add = (id, data) =>
  request.post(`/admin/api/user/${id}/credit-add`, data);
export const setUnlimited = (id, unlimited) =>
  request.post(`/admin/api/user/${id}/unlimited`, { unlimited });
export const records = (id, params) =>
  request.get(`/admin/api/user/${id}/credit-record/list`, { params });
