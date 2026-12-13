function trim(n) {
  return n.toFixed(1).replace(/\.0$/, "");
}

export function formatToken(value) {
  const n = Number(value || 0);
  if (!Number.isFinite(n)) return "0";
  const abs = Math.abs(n);
  if (abs >= 1e9) return trim(n / 1e9) + "B";
  if (abs >= 1e6) return trim(n / 1e6) + "M";
  if (abs >= 1e3) return trim(n / 1e3) + "K";
  return n.toLocaleString("zh-CN", { maximumFractionDigits: 4 });
}
