import type { CoreSensor, SourceType } from './types';

export const metricName: Record<string, string> = {
  TEMP: '温度',
  HUMIDITY: '湿度',
  SOIL: '土壤含水量',
  IMAGE: '影像',
};

export const sourceName: Record<SourceType, string> = {
  REAL_DEVICE: '现场实测',
  REANALYSIS: '历史再分析',
  SIMULATED: '模拟演示',
  MANUAL: '人工记录',
};

export function sensorLabel(sensor: CoreSensor) {
  const name = metricName[sensor.metricType] ?? sensor.metricType;
  return name + (sensor.unit ? '（' + sensor.unit + '）' : '');
}
