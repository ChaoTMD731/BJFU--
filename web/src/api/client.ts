import { clearSession, getToken } from '../auth';
import type { AccountProfile } from '../auth';
import type {
  DeviceStatus, FeedbackDecision, FeedbackInput, FeedbackItem, MaintenanceInput, MaintenanceItem,
  OfflineDevice, RegionStock, ResourceApplication,
  ResourceApplicationDetail, ResourceApplicationInput, ResourceChange, ResourceItem,
  ResourceSummary, ReviewDecision, WarnDetail, WarnNotifications, WarnRecord, WarnRule,
} from './domainTypes';
import type {
  AccountCreationOptions,
  CreateAccountInput,
  CoreDevice,
  EnvStatistics,
  RegionBoundary,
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
async function fetchResponse(
  path: string,
  options: RequestInit,
  authenticated: boolean,
  accept: string,
): Promise<Response> {
  const headers = new Headers(options.headers);
  headers.set('Accept', accept);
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
  return response;
}

async function request<T>(
  path: string,
  options: RequestInit = {},
  authenticated = true,
): Promise<T> {
  const response = await fetchResponse(path, options, authenticated, 'application/json');
  return response.json();
}

async function reportArchive(id: string, signal: AbortSignal) {
  const response = await fetchResponse(
    'rpt/reports/' + encodeURIComponent(id) + '/download',
    { signal },
    true,
    'text/csv, application/json',
  );
  const disposition = response.headers.get('Content-Disposition') ?? '';
  const declaredName = /(?:^|;)\s*filename="([A-Za-z0-9_-]+[.]csv)"/i.exec(disposition)?.[1];
  return { file: await response.blob(), name: declaredName ?? ('report-' + id + '.csv') };
}

const boundaryCacheDuration = 60000;
type BoundaryRequest = { expiresAt: number; promise: Promise<RegionBoundary> };
let boundarySession: { token: string | null; requests: Map<string, BoundaryRequest> } | undefined;

async function boundary(id: string, signal: AbortSignal) {
  signal.throwIfAborted();
  const token = getToken();
  if (!boundarySession || boundarySession.token !== token) {
    boundarySession = { token, requests: new Map() };
  }
  const { requests } = boundarySession;
  const now = Date.now();
  const existing = requests.get(id);
  if (existing && existing.expiresAt > now) return existing.promise;
  for (const [key, value] of requests) {
    if (value.expiresAt <= now) requests.delete(key);
  }

  // 读取者自行丢弃已取消的结果，其他页面仍可等待这次请求。
  const entry: BoundaryRequest = {
    expiresAt: Infinity,
    promise: request<RegionBoundary>('core/regions/' + encodeURIComponent(id) + '/boundary'),
  };
  requests.set(id, entry);
  void entry.promise.then(
    () => { entry.expiresAt = Date.now() + boundaryCacheDuration; },
    () => { requests.delete(id); },
  );
  return entry.promise;
}

function filtered<T>(path: string, filters: Filters, signal: AbortSignal) {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(filters)) {
    if (value !== undefined && value !== '') query.set(key, String(value));
  }
  return request<T>(path + '?' + query, { signal });
}

function list<T>(path: string, filters: Filters, signal: AbortSignal) {
  return filtered<PageResult<T>>(path, filters, signal);
}
function command<T>(path: string, method: 'POST' | 'PATCH', body: object, key: string) {
  return request<T>(path, {
    method,
    body: JSON.stringify(body),
    headers: { 'Idempotency-Key': key },
  });
}
export const api = {
  registrationContact: (signal: AbortSignal) =>
    request<{ phone: string }>('auth/registration-contact', { signal }, false),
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
  boundary,
  devices: (q: Filters, s: AbortSignal) => filtered<CoreDevice[]>('core/devices', q, s),
  statistics: (q: Filters, s: AbortSignal) => filtered<EnvStatistics>('env/statistics', q, s),
  monitor: (q: Filters, s: AbortSignal) => list<MonitorData>('env/monitor-data', q, s),
  warnRecords: (q: Filters, s: AbortSignal) => list<WarnRecord>('warn/records', q, s),
  warnRules: (q: Filters, s: AbortSignal) => list<WarnRule>('warn/rules', q, s),
  warnDetail: (id: string, signal: AbortSignal) =>
    request<WarnDetail>('warn/records/' + encodeURIComponent(id), { signal }),
  warnNotifications: (id: string, signal: AbortSignal) =>
    request<WarnNotifications>('warn/records/' + encodeURIComponent(id) + '/notifications', { signal }),
  handleWarning: (id: string, body: { handleStatus: 'PROCESSING' | 'CLOSED'; handlerId: string; handleResult?: string }, key: string) =>
    command<WarnDetail>('warn/records/' + encodeURIComponent(id) + '/handle', 'PATCH', body, key),
  feedbackQueue: (q: Filters, signal: AbortSignal) => list<FeedbackItem>('warn/public-reports', q, signal),
  feedbackDetail: (id: string, signal: AbortSignal) =>
    request<FeedbackItem>('warn/public-reports/' + encodeURIComponent(id), { signal }),
  submitFeedback: (body: FeedbackInput) => request<FeedbackItem>('warn/public-reports', {
    method: 'POST', body: JSON.stringify(body),
  }),
  reviewFeedback: (id: string, body: { decision: FeedbackDecision; reason?: string }) =>
    request<FeedbackItem>('warn/public-reports/' + encodeURIComponent(id) + '/review', {
      method: 'PATCH', body: JSON.stringify(body),
    }),
  resources: (q: Filters, s: AbortSignal) => list<ResourceItem>('res/resources', q, s),
  resourceChanges: (q: Filters, s: AbortSignal) => list<ResourceChange>('res/changes', q, s),
  regionStock: (q: Filters, s: AbortSignal) =>
    filtered<{ items: RegionStock[] }>('res/statistics/region-stock', q, s),
  resourceSummary: (q: Filters, s: AbortSignal) =>
    filtered<{ items: ResourceSummary[]; total: number }>('res/statistics/type-summary', q, s),
  resourceApplications: (q: Filters, signal: AbortSignal) => list<ResourceApplication>('res/change-requests', q, signal),
  resourceApplication: (id: string, signal: AbortSignal) =>
    request<ResourceApplicationDetail>('res/change-requests/' + encodeURIComponent(id), { signal }),
  submitResourceApplication: (body: ResourceApplicationInput, key: string) =>
    command<ResourceApplicationDetail>('res/change-requests', 'POST', body, key),
  reviewResourceApplication: (id: string, body: { decision: ReviewDecision; version: number; reason?: string }, key: string) =>
    command<ResourceApplicationDetail>('res/change-requests/' + encodeURIComponent(id) + '/review', 'POST', body, key),
  offlineDevices: (signal: AbortSignal) =>
    request<{ items: OfflineDevice[]; total: number }>('ops/devices/offline', { signal }),
  deviceStatus: (id: string, q: Filters, signal: AbortSignal) =>
    filtered<PageResult<DeviceStatus> & { actions?: 'recordMaintenance'[] }>(
      'ops/devices/' + encodeURIComponent(id) + '/status', q, signal),
  maintenances: (q: Filters, s: AbortSignal) => list<MaintenanceItem>('ops/maintenances', q, s),
  createMaintenance: (body: MaintenanceInput, key: string) =>
    command<MaintenanceItem>('ops/maintenances', 'POST', body, key),
  templates: (q: Filters, s: AbortSignal) => list<RptTemplate>('rpt/templates', q, s),
  accounts: (q: Filters, s: AbortSignal) => list<ManagedAccount>('platform/accounts', q, s),
  accountCreationOptions: (signal: AbortSignal) =>
    request<AccountCreationOptions>('platform/accounts/creation-options', { signal }),
  createAccount: (input: CreateAccountInput) => request<ManagedAccount>('platform/accounts', {
    method: 'POST', body: JSON.stringify(input),
  }),
  deleteAccount: async (id: string) => {
    await fetchResponse('platform/accounts/' + encodeURIComponent(id), { method: 'DELETE' }, true, 'application/json');
  },
  remoteAccessCode: () => request<{ code: string }>('platform/accounts/remote-access-code', { cache: 'no-store' }),
  accountStatus: (id: string, active: boolean) =>
    request<ManagedAccount>('platform/accounts/' + encodeURIComponent(id) + '/status', {
      method: 'PUT',
      body: JSON.stringify({ active }),
    }),
  reportContent: (id: string, page: number, signal: AbortSignal) =>
    request<ReportContent>('rpt/reports/' + encodeURIComponent(id) + '/content?page=' + page, {
      signal,
    }),
  reportArchive,
  reports: (q: Filters, s: AbortSignal) => list<RptReport>('rpt/reports', q, s),
};
