import request from "@/utils/request";

// hello
export function hello() {
  return request({
    url: "/api/demo/hello",
    method: "get",
  });
}
