import request from "../../utils/request";
export const list = () => request.get("/admin/api/config/list");
export const update = (data) => request.post("/admin/api/config/update", data);
