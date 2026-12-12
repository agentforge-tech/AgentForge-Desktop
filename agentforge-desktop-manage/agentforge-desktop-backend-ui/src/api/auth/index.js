import request from "../../utils/request";
export const login = (data) => request.post("/admin/api/auth/login", data);
export const me = () => request.get("/admin/api/auth/me");
