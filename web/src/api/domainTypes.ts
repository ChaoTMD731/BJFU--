export type HazardType = 'FIRE' | 'DROUGHT' | 'PEST';
export type WarnLevel = 'GENERAL' | 'MODERATE' | 'SEVERE' | 'CRITICAL';
export type HandleStatus = 'PENDING' | 'PROCESSING' | 'CLOSED';

export interface WarnRecord {
  warnId: string;
  warnCode: string;
  ruleId: string;
  regionId: string;
  regionName: string;
  orgId: string;
  triggeredAt: string;
  hazardType: HazardType;
  warnLevel: WarnLevel;
  handleStatus: HandleStatus;
  handlerId?: string | null;
  handlerName?: string | null;
  handledAt?: string | null;
  handleResult?: string | null;
  content?: string | null;
}

export interface WarnDetail extends WarnRecord {
  triggerSnapshot?: Record<string, number> | null;
  notifyTotal: number;
  notifyAcked: number;
  ackRatePct?: number | null;
}

export interface WarnRule {
  ruleId: string;
  ruleCode: string;
  ruleName: string;
  orgId: string;
  hazardType: HazardType;
  warnLevel: WarnLevel;
  isActive: boolean;
  description?: string | null;
  conditionCount?: number | null;
  conditionText?: string | null;
}

export interface WarnNotification {
  notifyId: string;
  personName: string;
  channel: 'SMS' | 'SYSTEM';
  recvStatus: 'PENDING' | 'SENT' | 'ACKED' | 'FAILED';
  sentAt?: string | null;
  ackAt?: string | null;
  retryCount?: number;
}

export interface WarnNotifications {
  items: WarnNotification[];
  totalNotify: number;
  ackedCount: number;
}

export type ResourceType = 'TREE' | 'GRASS';
export type GrowthStatus = 'SEEDLING' | 'GROWING' | 'MATURE';
export type ChangeKind = 'INCREASE' | 'DECREASE' | 'MIGRATE' | 'STATUS_UPDATE';

export interface ResourceItem {
  resourceId: string;
  resourceCode: string;
  resourceType: ResourceType;
  regionId: string;
  speciesName: string;
  quantity?: number | null;
  areaHa?: number | null;
  growthStatus: GrowthStatus;
  plantedAt?: string | null;
  updatedAt: string;
}

export interface ResourceChange {
  changeId: string;
  resourceId: string;
  resourceCode: string;
  speciesName: string;
  resourceType: ResourceType;
  changeType: 'INCREASE' | 'DECREASE' | 'UPDATE';
  changeKind?: ChangeKind;
  changeReason?: string | null;
  quantityBefore?: number | null;
  quantityAfter?: number | null;
  areaBeforeHa?: number | null;
  areaAfterHa?: number | null;
  growthBefore?: GrowthStatus | null;
  growthAfter?: GrowthStatus | null;
  regionBefore?: string | null;
  regionBeforeName?: string | null;
  regionAfter?: string | null;
  regionAfterName?: string | null;
  operatorName?: string | null;
  changedAt: string;
}

export interface RegionStock {
  regionId: string;
  regionName: string;
  regionType: 'FOREST' | 'GRASS';
  treeQuantity: number;
  grassAreaHa: number;
  resourceCount: number;
  lastUpdatedAt?: string | null;
}

export interface ResourceSummary {
  orgId: string;
  resourceType: ResourceType;
  growthStatus: GrowthStatus;
  resourceCount: number;
  totalQuantity?: number | null;
  totalAreaHa?: number | null;
}

export type RunStatus = 'NORMAL' | 'FAULT' | 'OFFLINE';
export type MaintenanceType = 'INSPECT' | 'REPAIR' | 'REPLACE';
export interface OfflineDevice {
  deviceId: string;
  deviceCode: string;
  deviceName: string;
  regionId?: string | null;
  lastReportedAt: string;
  offlineHours?: number | null;
}

export interface DeviceStatus {
  statusId: string;
  deviceId: string;
  regionId: string;
  collectAt: string;
  runStatus: RunStatus;
  batteryPct?: number | null;
  signalStrength?: number | null;
  sourceType: 'DEVICE_REPORT' | 'SYSTEM_INFER' | 'MANUAL';
}

export interface MaintenanceItem {
  maintenanceId: string;
  maintenanceCode: string;
  deviceId: string;
  deviceName?: string | null;
  deviceCode?: string | null;
  maintenanceType: MaintenanceType;
  startedAt: string;
  finishedAt?: string | null;
  maintainerName?: string | null;
  beforeStatus?: RunStatus | null;
  afterStatus?: RunStatus | null;
  content: string;
  result: 'DONE' | 'PARTIAL' | 'FAILED';
  cost?: number | null;
}

