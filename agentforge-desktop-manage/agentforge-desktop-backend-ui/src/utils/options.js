export const statuses = [
  { value: "ACTIVE", label: "启用" },
  { value: "DISABLED", label: "禁用" },
];
export async function allOptions(api, label = "name", value = "id") {
  let page = 1,
    out = [];
  while (true) {
    const data = await api.list({ currentPage: page, pageSize: 200 });
    out.push(
      ...data.data.map((r) => ({ label: r[label], value: r[value] })),
    );
    if (page * 200 >= data.totalCount) break;
    page++;
  }
  return out;
}
