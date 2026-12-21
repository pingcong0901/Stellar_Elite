// CSV 导出：RFC 4180 转义；防公式注入（= + - @ 开头的文本前加 '）；带 BOM 方便 Excel 打开中文

export type CsvCell = string | number | boolean | null | undefined;

export function csvCell(v: CsvCell): string {
  if (v === null || v === undefined) return "";
  if (typeof v === "number") return Number.isFinite(v) ? String(v) : "";
  if (typeof v === "boolean") return v ? "true" : "false";
  let s = v;
  if (/^[=+\-@\t\r]/.test(s)) s = `'${s}`;
  if (/[",\r\n]/.test(s)) s = `"${s.replace(/"/g, '""')}"`;
  return s;
}

export function toCsv(headers: string[], rows: CsvCell[][], withBom = true): string {
  const lines = [headers, ...rows].map((r) => r.map(csvCell).join(","));
  return (withBom ? "\uFEFF" : "") + lines.join("\r\n") + "\r\n";
}
