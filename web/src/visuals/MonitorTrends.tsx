import { useState } from 'react';
import { Grid } from 'antd';
import { metricName, sourceName } from '../api/monitorLabels';
import type { BucketSize, EnvBucket, EnvSeries, EnvStatistics } from '../api/types';

const labelTime = (stamp: string) => stamp.slice(0, 16).replace('T', ' ');
const valueText = (value?: number | null) => value == null ? '—' : value.toLocaleString('zh-CN');
const seriesKey = (item: EnvSeries) => [item.regionId, item.sensorId, item.metricType, item.unit, item.sourceType].join('/');
const seriesLabel = (item: EnvSeries) =>
  (metricName[item.metricType] ?? item.metricType) + (item.unit ? '（' + item.unit + '）' : '') +
  ' · 测点 ' + item.sensorId + ' · ' + (sourceName[item.sourceType] ?? '未知来源') + ' · 片区 ' + item.regionId;

type Point = { time: number; min: number; max: number; mean: number };

function bounds(bucket: EnvBucket, start: number, end: number) {
  return {
    left: Math.max(start, Date.parse(bucket.bucketAt)),
    right: Math.min(end, Date.parse(bucket.bucketEnd)),
  };
}

function segments(buckets: EnvBucket[], start: number, end: number) {
  const groups: Point[][] = [];
  let next = '';
  for (const bucket of buckets) {
    if (bucket.avgValue == null) {
      next = '';
      continue;
    }
    const { left, right } = bounds(bucket, start, end);
    const point = {
      time: (left + right) / 2,
      min: bucket.minValue ?? bucket.avgValue,
      max: bucket.maxValue ?? bucket.avgValue,
      mean: bucket.avgValue,
    };
    if (next === bucket.bucketAt) groups[groups.length - 1].push(point);
    else groups.push([point]);
    next = bucket.bucketEnd;
  }
  return groups;
}

function TrendChart({ series, selected, start, end }: {
  series: EnvSeries;
  selected: EnvBucket;
  start: number;
  end: number;
}) {
  const width = Grid.useBreakpoint().sm === false ? 380 : 705;
  const height = 190;
  const left = 53;
  const right = width - 15;
  const top = 14;
  const bottom = height - 12;
  const groups = segments(series.buckets, start, end);
  const points = groups.flat();
  const min = points.length ? Math.min(...points.map((point) => point.min)) : 0;
  const max = points.length ? Math.max(...points.map((point) => point.max)) : 0;
  const x = (stamp: number) => left + (stamp - start) / (end - start) * (right - left);
  const y = (value: number) => bottom - 4 - (max === min ? .5 : (value - min) / (max - min)) * (bottom - top - 12);
  const pointPath = (group: Point[], field: 'mean' | 'min' | 'max') =>
    group.map((point) => x(point.time).toFixed(2) + ' ' + y(point[field]).toFixed(2)).join(' L');
  const selectedBounds = bounds(selected, start, end);
  const selectedX = x((selectedBounds.left + selectedBounds.right) / 2);
  const first = bounds(series.buckets[0], start, end);
  const last = bounds(series.buckets[series.buckets.length - 1], start, end);

  return (
    <svg viewBox={`0 0 ${width} ${height}`} role="img"
      aria-label={seriesLabel(series) + '，均值趋势和最小至最大范围，缺测断线，范围外留白'}>
      <rect className="trend-covered" x={x(first.left)} y={top} width={x(last.right) - x(first.left)} height={bottom - top} />
      {series.buckets.filter((item) => item.avgValue == null).map((item) => {
        const { left, right } = bounds(item, start, end);
        return (
          <rect key={item.bucketAt} className={item.missingCnt ? 'trend-missing' : 'trend-no-value'}
            x={x(left)} y={top} width={x(right) - x(left)} height={bottom - top}>
            <title>{labelTime(item.bucketAt) + ' UTC · ' + bucketStatus(item)}</title>
          </rect>
        );
      })}
      {points.length > 0 && [...new Set([min, (max + min) / 2, max])].map((tick) => (
        <g key={tick}>
          <text x="46" y={y(tick) + 4} textAnchor="end">{valueText(tick)}</text>
          <line x1={left} x2={right} y1={y(tick)} y2={y(tick)} />
        </g>
      ))}
      {groups.map((group) => (
        <g key={group[0].time}>
          {group.length === 1 ? (
            <path className="trend-whisker" d={'M' + pointPath(group, 'min') + ' L' + pointPath(group, 'max')} />
          ) : (
            <path className="trend-band"
              d={'M' + pointPath(group, 'min') + ' L' + pointPath(group.slice().reverse(), 'max') + ' Z'} />
          )}
          <path className="trend-mean" d={'M' + pointPath(group, 'mean')} />
          {group.length === 1 && <circle cx={x(group[0].time)} cy={y(group[0].mean)} r="3" />}
        </g>
      ))}
      <path className="trend-cursor" d={`M${selectedX} ${top} V${bottom}`} />
      {selected.avgValue != null && <circle cx={selectedX} cy={y(selected.avgValue)} r="4.5" />}
    </svg>
  );
}

function bucketStatus(item: EnvBucket) {
  if (item.avgValue != null) return '';
  if (item.invalidCnt > 0 && item.validCnt === 0) return '只有无效采样';
  if (item.missingCnt == null) return '无采样，缺测数未知';
  return item.missingCnt > 0 ? '该时段缺测' : '该时段无应采样本';
}

function Series({ series, bucket, from, to }: { series: EnvSeries; bucket: BucketSize; from: string; to: string }) {
  const [index, setIndex] = useState(series.buckets.length - 1);
  const selected = series.buckets[index];
  if (!selected) return <p>该序列暂无统计桶。</p>;
  const start = Date.parse(from);
  const end = Date.parse(to);
  const selectedBounds = bounds(selected, start, end);
  const first = bounds(series.buckets[0], start, end);
  const last = bounds(series.buckets[series.buckets.length - 1], start, end);
  const outsideCoverage = first.left > start || last.right < end;
  const total = series.buckets.reduce((sum, item) => ({
    valid: sum.valid + item.validCnt,
    invalid: sum.invalid + item.invalidCnt,
    missing: sum.missing + (item.missingCnt ?? 0),
    missingKnown: sum.missingKnown && item.missingCnt != null,
  }), { valid: 0, invalid: 0, missing: 0, missingKnown: true });
  return (
    <div className="series" data-source={series.sourceType}>
      <div className="series-title">
        <h3>{metricName[series.metricType] ?? series.metricType} {series.unit && <small>{series.unit}</small>}</h3>
        <span className="trend-source">{sourceName[series.sourceType] ?? '未知来源'}</span>
      </div>
      <div className="trend-legend"><span>均值</span><span>最小至最大</span><span className="missing-key">缺测</span></div>
      <TrendChart series={series} selected={selected} start={start} end={end} />
      <div className="axis"><span>{labelTime(from)}</span><span>{labelTime(to)} UTC</span></div>
      {outsideCoverage && <p className="trend-gap">数据覆盖范围外留白。</p>}
      <dl className="series-stats chart-summary">
        <div><dt>后端返回</dt><dd>{series.buckets.length} 桶</dd></div>
        <div><dt>有效采样</dt><dd>{total.valid.toLocaleString()}</dd></div>
        <div><dt>无效采样</dt><dd>{total.invalid.toLocaleString()}</dd></div>
        <div><dt>覆盖期内缺测</dt><dd>{total.missingKnown ? total.missing.toLocaleString() : '未知'}</dd></div>
      </dl>
      <label className="sample-read">
        <span>
          <strong>{labelTime(new Date(selectedBounds.left).toISOString())} 至 {labelTime(new Date(selectedBounds.right).toISOString())} UTC</strong>
          {' · '}{bucket === 'hour' ? '小时' : '日'}统计
          {selected.avgValue == null ? ' · ' + bucketStatus(selected) : ''}
        </span>
        <input type="range" min={0} max={series.buckets.length - 1} value={index}
          aria-label="读取统计时间桶" disabled={series.buckets.length === 1}
          onChange={(event) => setIndex(Number(event.target.value))} />
      </label>
      <dl className="series-stats">
        <div><dt>最小</dt><dd>{valueText(selected.minValue)}</dd></div>
        <div><dt>均值</dt><dd>{valueText(selected.avgValue)}</dd></div>
        <div><dt>最大</dt><dd>{valueText(selected.maxValue)}</dd></div>
        <div><dt>有效 / 应采</dt><dd>{selected.validCnt} / {selected.expectedCnt ?? '未知'}</dd></div>
        <div><dt>缺测</dt><dd>{selected.missingCnt ?? '未知'}</dd></div>
      </dl>
    </div>
  );
}

export function MonitorTrends({ data, bucket, from, to }: {
  data: EnvStatistics;
  bucket: BucketSize;
  from: string;
  to: string;
}) {
  const [choice, setChoice] = useState('');
  const selected = data.series.find((item) => seriesKey(item) === choice) ?? data.series[0];
  const { firstAt, lastAt } = data.coverage ?? {};
  return (
    <section className="trends" aria-label="监测统计趋势">
      <div className="trends-head">
        <div>
          <h2>采样趋势</h2>
          <p>服务端{bucket === 'day' ? '逐日' : '逐小时'}统计 · 独立于明细分页</p>
        </div>
        {selected && data.series.length > 1 && (
          <label>监测序列{' '}
            <select value={seriesKey(selected)} onChange={(event) => setChoice(event.target.value)}>
              {data.series.map((item) => <option key={seriesKey(item)} value={seriesKey(item)}>{seriesLabel(item)}</option>)}
            </select>
          </label>
        )}
      </div>
      {firstAt && lastAt && <p className="trend-coverage">查询区间内采样覆盖 {labelTime(firstAt)} 至 {labelTime(lastAt)} UTC</p>}
      {selected ? <Series key={seriesKey(selected)} series={selected} bucket={bucket} from={from} to={to} />
        : <p>该查询区间没有可显示的监测序列。</p>}
    </section>
  );
}
