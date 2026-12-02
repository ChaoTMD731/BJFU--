/** 与 docs/api 契约一致的 DTO 类型（ID 一律字符串，时间 ISO-8601 UTC）。 */
export interface PageResult<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface Region {
  regionId: string;
  regionCode: string;
  regionName: string;
  regionType: 'FOREST' | 'GRASS';
  orgId: string;
  longitude: number;
  latitude: number;
  areaHa?: number | null;
  isActive: boolean;
}

export interface MonitorData {
  dataId: string;
  sensorId: string;
  regionId: string;
  collectAt: string;
  metricValue: number;
  dataStatus: 'VALID' | 'INVALID';
  sourceType: 'REAL_DEVICE' | 'REANALYSIS' | 'SIMULATED' | 'MANUAL';
}

export interface RptTemplate {
  templateId: string;
  templateCode: string;
  templateName: string;
  orgId: string;
  statDimension: 'REGION' | 'TYPE' | 'TIME' | 'DEVICE';
  statMetric: 'RES_STOCK' | 'ENV_DAILY' | 'WARN_COUNT' | 'DEVICE_ONLINE';
  periodType: 'DAILY' | 'WEEKLY' | 'MONTHLY';
  isActive: boolean;
}

export interface RptReport {
  reportId: string;
  templateId: string;
  templateName: string;
  orgId: string;
  periodStart: string;
  periodEnd: string;
  triggerMode: 'AUTO' | 'MANUAL';
  filePath: string;
  rowCount: number;
  canRead: boolean;
  reportStatus: 'GENERATED' | 'FAILED' | 'EXPIRED';
}

export interface ManagedAccount {
  accountId: string;
  accountName: string;
  orgName: string;
  roleCodes: string;
  active: boolean;
}
export interface ReportContent {
  source: 'ARCHIVE' | 'RECOMPUTED';
  note: string;
  columns: string[];
  rows: (string | null)[][];
  csv?: string;
  hasNext: boolean;
}
export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresIn: number;
  account: import('../auth').AccountProfile;
}
