import { useCallback, useState } from 'react';
import { Button, Table } from 'antd';
import { NamedFilter } from '../choices';
import { ApiError, api } from '../api/client';
import { sensorLabel, sourceName } from '../api/monitorLabels';
import type { BucketSize } from '../api/types';
import { MonitorTrends } from '../visuals/MonitorTrends';
import { go, href, type Params } from '../navigation';
import {
  Heading, Pager, Result, TimeFields, pagination, readFilters, tableLocale, useQuery,
} from '../query';

const hour = 3600000;
const day = 24 * hour;
type Period = { from: string; to: string; bucket: BucketSize };

function SensorFilter({ regionId, value }: { regionId: string; value: string }) {
  const catalog = useQuery(useCallback((signal) => api.devices({ regionId }, signal), [regionId]));
  const [sensorId, setSensorId] = useState(value);
  return (
    <label>
      设备与测点
      <select name="sensorId" value={sensorId} onChange={(event) => setSensorId(event.target.value)}>
        <option value="">全部测点</option>
        {sensorId && !catalog.data?.some((device) => device.sensors.some((sensor) => sensor.sensorId === sensorId))
          && <option value={sensorId}>测点 {sensorId}</option>}
        {catalog.data?.filter((device) => device.sensors.length > 0).map((device) => (
          <optgroup key={device.deviceId} label={device.deviceName}>
            {device.sensors.map((sensor) => (
              <option key={sensor.sensorId} value={sensor.sensorId}>
                {sensorLabel(sensor)} · 测点 {sensor.sensorId}
              </option>
            ))}
          </optgroup>
        ))}
      </select>
      {catalog.error && <small>测点目录暂不可用 <button type="button" onClick={catalog.retry}>重试</button></small>}
    </label>
  );
}

function MonitorResults({ params, period, sensorId }: { params: Params; period: Period; sensorId: string }) {
  const { regionId } = params;
  const { page, size } = pagination({ size: '50', ...params });
  const { from, to, bucket } = period;
  const stats = useQuery(useCallback(
    (signal) => api.statistics({ regionId, sensorId, from, to, bucket }, signal),
    [regionId, sensorId, from, to, bucket],
  ));
  const samples = useQuery(useCallback(
    (signal) => api.monitor({ regionId, sensorId, from, to, page, size }, signal),
    [regionId, sensorId, from, to, page, size],
  ));
  return (
    <>
      <p className="range">查询区间（UTC）　{from.replace('.000', '')} 至 {to.replace('.000', '')}（不含）</p>
      <Result state={stats}>
        {(data) => <MonitorTrends data={data} bucket={bucket} from={from} to={to} />}
      </Result>
      <h2>采样明细</h2>
      <Result state={samples}>
        {(result) => (
          <>
            <Table
              dataSource={result.items}
              locale={result.total === 0 ? { emptyText: '此片区和时段没有采样记录，可切换片区或调整时间。' } : tableLocale}
              rowKey="dataId"
              pagination={false}
              scroll={{ x: 710 }}
              columns={[
                { title: '采集时间（UTC）', dataIndex: 'collectAt' },
                {
                  title: '测点',
                  render: (_, row) => (
                    <a href={href('monitor', { ...params, from, to, regionId: row.regionId, sensorId: row.sensorId, page: '1' })}>
                      {row.sensorId}
                    </a>
                  ),
                },
                { title: '采样值', dataIndex: 'metricValue' },
                {
                  title: '片区位置',
                  render: (_, row) => (
                    <a href={href('regions', { layout: 'map', focus: row.regionId })}
                      aria-label={'在地形图查看片区 ' + row.regionId}>
                      片区 {row.regionId} ↗
                    </a>
                  ),
                },
                { title: '来源', render: (_, row) => sourceName[row.sourceType] ?? '未知' },
                { title: '状态', render: (_, row) => ({ VALID: '有效', INVALID: '无效' })[row.dataStatus] ?? '未知' },
              ]}
            />
            <Pager view="monitor" params={{ size: '50', ...params, from, to, bucket }} total={result.total} />
          </>
        )}
      </Result>
    </>
  );
}

export default function Monitor({ params }: { params: Params }) {
  const { regionId, from, to, bucket } = params;
  const hours = params.hours === '720' ? 720 : params.hours === '72' ? 72 : 24;
  const sensorId = params.sensorId === 'all' ? '' : (params.sensorId ?? '');
  const [formRegion, setFormRegion] = useState(regionId ?? '');
  const [resetCount, setResetCount] = useState(0);
  const period = useQuery(useCallback(async (signal): Promise<Period | null> => {
    let start = from ? Date.parse(from) : undefined;
    let end = to ? Date.parse(to) : undefined;
    if (start === undefined && end === undefined) {
      const latest = await api.monitor({ regionId, sensorId, page: 1, size: 1 }, signal);
      if (!latest.items.length) return null;
      end = (Math.floor(Date.parse(latest.items[0].collectAt) / hour) + 1) * hour;
      if (hours === 720) end = Math.ceil(end / day) * day;
    }
    start ??= (end ?? NaN) - hours * hour;
    end ??= start + hours * hour;
    if (!Number.isFinite(start) || !Number.isFinite(end) || start >= end)
      throw new ApiError(400, 'ENV_0422', '查询时间无效，结束时间须晚于起始时间');
    const scale = bucket === 'hour' || bucket === 'day' ? bucket : end - start > 7 * day ? 'day' : 'hour';
    return { from: new Date(start).toISOString(), to: new Date(end).toISOString(), bucket: scale };
  }, [regionId, sensorId, from, to, hours, bucket]));

  const filters = (
    <form className="filters" onSubmit={(event) => {
      event.preventDefault();
      const q = readFilters(event.currentTarget);
      if (q) go('monitor', { ...q, size: '50', hours: String(hours) });
    }}>
      <NamedFilter kind="region" value={regionId} onChange={setFormRegion} />
      <SensorFilter key={formRegion + ':' + resetCount} regionId={formRegion} value={formRegion === (regionId ?? '') ? sensorId : ''} />
      <TimeFields params={params} />
      <label>
        统计粒度
        <select name="bucket" defaultValue={bucket ?? ''}>
          <option value="">自动</option><option value="hour">按小时</option><option value="day">按天</option>
        </select>
      </label>
      <Button htmlType="submit" type="primary">查询</Button>
      <Button htmlType="reset" onClick={() => { setFormRegion(regionId ?? ''); setResetCount((count) => count + 1); go('monitor'); }}>重置</Button>
    </form>
  );
  return (
    <div className="monitor-view">
      <Heading title="环境监测">
        按片区和测点查看趋势、有效采样与缺测情况。默认时段跟随所选测点最近一次采集。
      </Heading>
      <div className="monitor-controls">
        <nav className="time-links" aria-label="监测快捷时段">
          {[24, 72, 720].map((n) => (
            <a key={n} aria-current={!from && !to && hours === n ? 'page' : undefined}
              href={href('monitor', { ...params, from: '', to: '', page: '1', hours: String(n), bucket: n === 720 ? 'day' : 'hour' })}>
              {n === 720 ? '最新 30 天' : '最新 ' + n + ' 小时'}
            </a>
          ))}
          <a className="to-map" href={href('regions', { layout: 'map', focus: regionId ?? '' })}>浏览片区地形 →</a>
        </nav>
        <details className="monitor-filter">
          <summary>筛选监测数据</summary>
          {filters}
        </details>
      </div>
      <Result state={period}>
        {(data) => data ? <MonitorResults params={params} period={data} sensorId={sensorId} /> :
          <p>该片区或测点暂无监测记录。可以选择其他测点，或输入查询时间。</p>}
      </Result>
    </div>
  );
}
