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

export interface RegionBoundary {
  regionId: string;
  version: string;
  layer: 'RESERVE' | 'SUBRESERVE';
  source: 'OFFICIAL' | 'OSM' | 'SCHEMATIC';
  precisionM: number | null;
  validFrom: string;
  validEnd?: string | null;
  geojson: unknown;
}

export type MetricType = 'TEMP' | 'HUMIDITY' | 'SOIL' | 'IMAGE';
export type SourceType = 'REAL_DEVICE' | 'REANALYSIS' | 'SIMULATED' | 'MANUAL';
export type BucketSize = 'hour' | 'day';

export interface CoreSensor {
  sensorId: string;
  sensorCode?: string;
  metricType: MetricType;
  unit?: string | null;
  rangeMin?: number | null;
  rangeMax?: number | null;
}

export interface CoreDevice {
  deviceId: string;
  deviceName: string;
  deviceType: 'SENSOR' | 'CAMERA' | 'ALARM';
  regionId: string;
  deployedRegionId?: string | null;
  deployedRegionName?: string | null;
  deploymentId?: string | null;
  startAt?: string | null;
  endAt?: string | null;
  longitude?: number | null;
  latitude?: number | null;
  coordinateSource: 'SURVEY' | 'SCHEMATIC' | 'SATELLITE' | 'UNKNOWN';
  precisionM?: number | null;
  virtual?: boolean;
  sensors: CoreSensor[];
}

export interface EnvBucket {
  bucketAt: string;
  bucketEnd: string;
  validCnt: number;
  invalidCnt: number;
  expectedCnt: number | null;
  missingCnt: number | null;
  avgValue?: number | null;
  minValue?: number | null;
  maxValue?: number | null;
}

export interface EnvSeries {
  regionId: string;
  sensorId: string;
  metricType: string;
  unit?: string | null;
  sourceType: SourceType;
  buckets: EnvBucket[];
}

export interface EnvStatistics {
  coverage?: {
    firstAt?: string | null;
    lastAt?: string | null;
    expectedIntervalSec?: number | null;
  };
  series: EnvSeries[];
}

export interface MonitorData {
  dataId: string;
  sensorId: string;
  regionId: string;
  collectAt: string;
  metricValue: number;
  dataStatus: 'VALID' | 'INVALID';
  sourceType: SourceType;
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
  // 兼容尚未提供归档状态的旧构建。
  canDownload?: boolean;
  fileState?: 'ARCHIVED' | 'EXPIRED' | 'MISSING' | 'NONE';
  generatedAt?: string;
  reportStatus: 'GENERATED' | 'FAILED' | 'EXPIRED';
}

export interface ManagedAccount {
  accountId: string;
  accountName: string;
  orgName: string;
  roleCodes: string;
  active: boolean;
}
export interface AccountCreationOptions {
  organizations: { orgId: string; orgName: string }[];
  people: { personId: string; personName: string; orgId: string }[];
}
export interface CreateAccountInput {
  accountName: string;
  password: string;
  orgId: string;
  personId?: string;
  roles: string[];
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
