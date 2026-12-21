import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");

/** @type {import('next').NextConfig} */
const nextConfig = {
  // 纯前端静态站：所有数据访问都在浏览器里经 Supabase Auth + RLS，服务器不持有任何密钥
  output: "export",
  trailingSlash: true,
  images: { unoptimized: true },
  transpilePackages: ["@se/shared"],
  outputFileTracingRoot: root,
};

export default nextConfig;
