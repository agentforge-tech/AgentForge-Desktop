import { request, post, getAccountToken, clearAccountToken } from "../client";
export const config = () => request("/api/account/config");
export const login = (data) => post("/api/account/login", data);
export const register = (data) => post("/api/account/register", data);
export const resetPassword = (data) => post("/api/account/reset-password", data);
export const sendEmailCode = (email, codeType) =>
  post(`/api/account/send-email-code?email=${encodeURIComponent(email)}&codeType=${encodeURIComponent(codeType || "REGISTER")}`, {});
export const status = () => getAccountToken() ? request("/api/account/status") : Promise.resolve({ loggedIn: false });
export const logout = () => { clearAccountToken(); return Promise.resolve(); };
export const credit = () => request("/api/account/credit");
export const keyInfo = () => request("/api/account/api-key");
export const resetKey = () => post("/api/account/api-key/reset");
export const setKey = (apiKey) => post("/api/account/api-key/set", { apiKey });
