import { clearSession, getToken } from '../auth';
import type { AccountProfile } from '../auth';
import type {
  LoginResponse,
  MonitorData,
  ManagedAccount,
  ReportContent,
  PageResult,
  Region,
  RptReport,
  RptTemplate,
} from './types';

export class ApiError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string,
    public traceId?: string,
  ) {
    super(message);
  }
}

type Filters = Record<string, string | number | boolean | undefined>;
async function request<T>(
  path: string,
  options: RequestInit = {},
  authenticated = true,
): Promise<T> {
  const headers = new Headers({ Accept: 'application/json' });
  const token = authenticated ? getToken() : null;
  if (token) headers.set('Authorization', 'Bearer ' + token);
  if (options.body) headers.set('Content-Type', 'application/json');
  const response = await fetch((import.meta.env.VITE_API_BASE ?? '') + '/api/v1/' + path, {
    ...options,
    headers,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    if (response.status === 401 && token && token === getToken() && !options.signal?.aborted)
      clearSession();
    throw new ApiError(
      response.status,
      body.code ?? String(response.status),
      body.message ?? '服务暂时不可用',
      body.traceId,
    );
  }
  return response.json();
}

function list<T>(path: string, filters: Filters, signal: AbortSignal) {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(filters)) {
    if (value !== undefined && value !== '') query.set(key, String(value));
  }
  return request<PageResult<T>>(path + '?' + query, { signal });
}
export const api = {
  login: (accountName: string, password: string) =>
    request<LoginResponse>(
      'auth/login',
      {
        method: 'POST',
        body: JSON.stringify({ accountName, password }),
      },
      false,
    ),
  me: (signal: AbortSignal) => request<AccountProfile>('auth/me', { signal }),
  regions: (q: Filters, s: AbortSignal) => list<Region>('core/regions', q, s),
  monitor: (q: Filters, s: AbortSignal) => list<MonitorData>('env/monitor-data', q, s),
  templates: (q: Filters, s: AbortSignal) => list<RptTemplate>('rpt/templates', q, s),
  accounts: (q: Filters, s: AbortSignal) => list<ManagedAccount>('platform/accounts', q, s),
  accountStatus: (id: string, active: boolean) =>
    request<ManagedAccount>('platform/accounts/' + encodeURIComponent(id) + '/status', {
      method: 'PUT',
      body: JSON.stringify({ active }),
    }),
  reportContent: (id: string, page: number, signal: AbortSignal) =>
    request<ReportContent>('rpt/reports/' + encodeURIComponent(id) + '/content?page=' + page, {
      signal,
    }),
  reports: (q: Filters, s: AbortSignal) => list<RptReport>('rpt/reports', q, s),
};
