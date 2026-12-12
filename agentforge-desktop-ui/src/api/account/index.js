import { request, post } from "../client";
export const config = () => request("/api/account/config");
export const login = (data) => post("/api/account/login", data);
export const status = () => request("/api/account/status");
export const logout = () => post("/api/account/logout");
export const credit = () => request("/api/account/credit");
export const keyInfo = () => request("/api/account/api-key");
export const resetKey = () => post("/api/account/api-key/reset");
export const setKey = (apiKey) => post("/api/account/api-key/set", { apiKey });
