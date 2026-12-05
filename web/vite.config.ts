import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

// 开发期通过 Vite 代理转发到后端，避免浏览器 CORS。
// 代理目标可用 VITE_PROXY_TARGET 覆盖：
//   - 后端与本机同机（默认）：http://127.0.0.1:8080
//   - 前端跑在 Linux/另一台机器，后端在本机 Windows：http://<windows-ip>:8080
// 生产/内网穿透用 VITE_API_BASE 指向真实网关，代理只用于本地开发。
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const target = env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080';

  return {
    plugins: [react()],
    define: mode === 'desktop' ? { 'import.meta.env.VITE_API_BASE': JSON.stringify('') } : undefined,
    server: {
      port: 5173,
      host: true, // 允许局域网/虚拟机访问开发服务器
      proxy: {
        '/api': { target, changeOrigin: true },
        '/actuator': { target, changeOrigin: true },
      },
    },
  };
});
