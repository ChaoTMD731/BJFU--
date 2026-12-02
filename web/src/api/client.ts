import { clearSession, getToken } from '../auth';

/** 后端基址：开发期走 Vite 代理（空串=同源），部署时用 VITE_API_BASE 覆盖。 */
const BASE = import.meta.env.VITE_API_BASE ?? '';

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

/** 未登录回调：401 时由 App 注册，用于跳回登录页。 */
let onUnauthorized: (() => void) | null = null;
export function setUnauthorizedHandler(fn: () => void): void {
  onUnauthorized = fn;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  const token = getToken();
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }
  if (init.body) {
    headers.set('Content-Type', 'application/json');
  }

  const resp = await fetch(`${BASE}${path}`, { ...init, headers });
  if (resp.status === 401) {
    clearSession();
    onUnauthorized?.();
    throw new ApiError(401, 'COMMON_0401', '登录已过期，请重新登录');
  }
  if (!resp.ok) {
    let code = `COMMON_0${resp.status}`;
    let message = `请求失败（${resp.status}）`;
    try {
      const body = await resp.json();
      code = body.code ?? code;
      message = body.message ?? message;
    } catch {
      /* 非 JSON 错误体，保留默认提示 */
    }
    throw new ApiError(resp.status, code, message);
  }
  return (await resp.json()) as T;
}

export const api = {
  login: (accountName: string, password: string) =>
    request<import('./types').LoginResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: JSON.stringify({ accountName, password }),
    }),
  me: () => request<import('../auth').AccountProfile>('/api/v1/auth/me'),
  regions: (size = 20) =>
    request<import('./types').PageResult<import('./types').Region>>(
      `/api/v1/core/regions?size=${size}`,
    ),
  monitor: (sensorId: string, size = 20) =>
    request<import('./types').PageResult<import('./types').MonitorData>>(
      `/api/v1/env/monitor-data?sensorId=${encodeURIComponent(sensorId)}&size=${size}`,
    ),
  rptTemplates: (size = 20) =>
    request<import('./types').PageResult<import('./types').RptTemplate>>(
      `/api/v1/rpt/templates?size=${size}`,
    ),
  rptReports: (size = 20) =>
    request<import('./types').PageResult<import('./types').RptReport>>(
      `/api/v1/rpt/reports?size=${size}`,
    ),
};
