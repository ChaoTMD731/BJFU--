# ADR-0004 瘦客户端：Electron，主进程承担 BFF

- **状态**：已采纳（2026-11-28）
- **决策人**：全组
- **相关**：`AGENTS.md` §1、`docs/api/conventions.md` §12

## 背景

需求：后端与数据库只跑在"服务器那台机器"上，用户下载**一个 exe** 即可使用；
且真正做过 4 人并行开发的团队都知道，CORS 与 token 管理是最容易白屏的两处。

## 选项

| 选项 | 体积 | 工具链 | 风险 |
| --- | --- | --- | --- |
| Tauri 2 | 8–15 MB | 需 Rust + MSVC（约 1.5 h） | 工具链失败即卡住 |
| **Electron** | 90–150 MB | 零额外依赖（Node 已有） | 体积大，但对课设无影响 |
| PWA / 纯网页 | 0 | 无 | 不满足"下载一个程序"的诉求 |

## 决策

选 **Electron**，并让 **主进程充当 BFF**：

- renderer（React）通过 `contextBridge` 暴露的白名单方法调用 `ipcMain`；
- 主进程统一发 HTTP、附加 `Authorization`、管理服务器地址与多地址记忆、做探活与错误翻译；
- 安全三件套：`contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`。

## 后果

- ✅ 请求由主进程发出，**不受 CORS 约束**（renderer 用 `file://` 时 Origin 为 `null`，这是 Electron 最常见的坑）。
- ✅ token 存 `safeStorage`（DPAPI 加密），renderer 被 XSS 也拿不到。
- ✅ 服务器地址只在一处维护，切换地址无需重载页面。
- ⚠️ 体积约 90–150 MB（portable exe），可分发包压缩到 60–75 MB。
- ⚠️ 未签名 exe 会触发 SmartScreen，需在 README 说明"更多信息 → 仍要运行"。
- ⚠️ 内网穿透预留：`apiBaseUrl` 从 `config.json` 读取，禁止硬编码。
