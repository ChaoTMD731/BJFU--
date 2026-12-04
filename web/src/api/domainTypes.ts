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
  actions?: ('handle' | 'close')[];
  rule?: {
    ruleName: string;
    conditions: { seqNo: number; metricType: string; comparator: string; thresholdValue: number; unit?: string | null; logicOp?: string | null }[];
  } | null;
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

export type FeedbackType = 'FIRE' | 'PEST' | 'ILLEGAL' | 'OTHER';
export type FeedbackStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CONVERTED';
export type FeedbackDecision = 'ACCEPT' | 'REJECT';

export interface FeedbackInput {
  reportType: FeedbackType;
  description: string;
  regionId?: string;
  reporterName?: string;
  reporterPhone?: string;
  longitude?: number;
  latitude?: number;
}

export interface FeedbackItem {
  reportId: string;
  reportCode: string;
  reportType: FeedbackType;
  reportStatus: FeedbackStatus;
  description: string;
  regionName?: string | null;
  reporterName?: string | null;
  reporterPhone?: string | null;
  longitude?: number | null;
  latitude?: number | null;
  reviewedByName?: string | null;
  reviewedAt?: string | null;
  reviewNote?: string | null;
  createdAt: string;
  actions: ('accept' | 'reject')[];
}

export type ResourceType = 'TREE' | 'GRASS';
export type GrowthStatus = 'SEEDLING' | 'GROWING' | 'MATURE';
export type ChangeKind = 'INCREASE' | 'DECREASE' | 'MIGRATE' | 'STATUS_UPDATE';

export interface ResourceItem {
  resourceId: string;
  resourceCode: string;
  resourceType: ResourceType;
  regionId: string;
  orgId: string;
  speciesName: string;
  quantity?: number | null;
  areaHa?: number | null;
  growthStatus: GrowthStatus;
  plantedAt?: string | null;
  updatedAt: string;
}

export type ResourceRequestStatus = 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED';
export type ReviewDecision = 'APPROVE' | 'REJECT';
export interface ResourceApplicationInput {
  resourceIds: string[];
  growthStatus: GrowthStatus;
  reason: string;
}
interface Actor {
  accountId: string;
  displayName?: string | null;
}
export interface ResourceApplication {
  requestId: string;
  requestCode: string;
  status: ResourceRequestStatus;
  version: number;
  reason: string;
  growthStatus: GrowthStatus;
  itemCount: number;
  submittedBy: Actor;
  submittedAt: string;
  reviewedBy?: Actor | null;
  reviewedAt?: string | null;
  reviewReason?: string | null;
  appliedAt?: string | null;
  updated: number;
  changeIds: string[];
  actions: ('approve' | 'reject')[];
}
export interface ResourceApplicationItem {
  resourceId: string;
  resourceCode: string;
  speciesName?: string | null;
  regionName?: string | null;
  beforeGrowthStatus: GrowthStatus;
  afterGrowthStatus: GrowthStatus;
}
export interface ResourceApplicationDetail {
  summary: ResourceApplication;
  items: ResourceApplicationItem[];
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

export interface MaintenanceInput {
  deviceId: string;
  maintenanceType: MaintenanceType;
  startedAt: string;
  finishedAt?: string;
  plannedAt?: string;
  maintainerId: string;
  content: string;
  result: MaintenanceItem['result'];
  afterStatus?: RunStatus;
  cost?: number;
}

