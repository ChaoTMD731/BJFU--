import { useCallback, useState } from 'react';
import { api } from '../api/client';
import type { MonitorData, PageResult } from '../api/types';
import { Result, useQuery } from '../query';

const names: Record<string, string> = { '404': '温度（℃）', '405': '湿度（%）' };
const compactTime = (stamp: string) => stamp.slice(5, 16).replace('T', ' ');
function Series({ id, rows }: { id: string; rows: MonitorData[] }) {
  const [index, setIndex] = useState<number>();
  const valid = rows.filter((row) => row.dataStatus === 'VALID');
  if (!valid.length) return <p>当前范围内没有有效采样。</p>;
  const selected = valid[Math.min(index ?? valid.length - 1, valid.length - 1)];
  const values = valid.map((r) => r.metricValue);
  const min = Math.min(...values),
    max = Math.max(...values);
  const start = Date.parse(rows[0].collectAt),
    end = Date.parse(rows[rows.length - 1].collectAt);
  const x = (r: MonitorData) =>
    50 + (end === start ? 0.5 : (Date.parse(r.collectAt) - start) / (end - start)) * 523;
  const y = (v: number) => 128 - (max === min ? 0.5 : (v - min) / (max - min)) * 106;
  let previous: MonitorData | undefined;
  const segments: string[] = [];
  for (const r of rows) {
    if (r.dataStatus !== 'VALID') {
      previous = undefined;
      continue;
    }
    const join =
      previous &&
      Date.parse(r.collectAt) - Date.parse(previous.collectAt) <= 3600000 &&
      previous.regionId === r.regionId &&
      previous.sourceType === r.sourceType;
    segments.push((join ? 'L' : 'M') + x(r) + ' ' + y(r.metricValue));
    previous = r;
  }
  return (
    <div className="series">
      <div className="series-title">
        <h3>
          {names[id] ?? '采样值'} <small>传感器 {id}</small>
        </h3>
        <span>{valid.length} 个有效采样</span>
      </div>
      <svg
        viewBox="0 0 590 145"
        role="img"
        aria-label={(names[id] ?? id) + '趋势，使用下方滑块读取采样'}
      >
        {[...new Set([min, (max + min) / 2, max])].map((v) => (
          <g key={v}>
            <text x="43" y={y(v) + 4} textAnchor="end">
              {v.toFixed(1)}
            </text>
            <line x1="50" x2="573" y1={y(v)} y2={y(v)} />
          </g>
        ))}
        <path d={segments.join(' ')} fill="none" stroke="currentColor" strokeWidth="2.5" />
        {valid.map((r, i) => (
          <circle
            key={r.dataId}
            cx={x(r)}
            cy={y(r.metricValue)}
            r={r === selected ? 5 : 2.7}
            fill="currentColor"
            onPointerEnter={() => setIndex(i)}
          >
            <title>
              {r.collectAt} · {r.metricValue}
            </title>
          </circle>
        ))}
      </svg>
      <div className="axis">
        <span>{compactTime(rows[0].collectAt)}</span>
        <span>{compactTime(rows[rows.length - 1].collectAt)} UTC</span>
      </div>
      <label className="sample-read">
        <span>
          读取采样　{compactTime(selected.collectAt)} UTC　<strong>{selected.metricValue}</strong>
        </span>
        <input
          type="range"
          min={0}
          max={valid.length - 1}
          value={Math.min(index ?? valid.length - 1, valid.length - 1)}
          disabled={valid.length === 1}
          aria-label={'读取传感器 ' + id + ' 的采样'}
          onChange={(e) => setIndex(Number(e.target.value))}
        />
      </label>
      <dl className="series-stats">
        {[
          ['最低', min],
          ['平均', values.reduce((a, b) => a + b, 0) / values.length],
          ['最高', max],
        ].map(([key, v]) => (
          <div key={key}>
            <dt>{key}</dt>
            <dd>{Number(v).toFixed(2)}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}
function SeriesPicker({ rows, scope }: { rows: MonitorData[]; scope: string }) {
  const [choice, setChoice] = useState('');
  const groups = new Map<string, MonitorData[]>();
  for (const row of rows) {
    const group = groups.get(row.sensorId) ?? [];
    group.push(row);
    groups.set(row.sensorId, group);
  }
  const ids = [...groups.keys()].sort();
  const id = groups.has(choice) ? choice : ids[0];
  if (!id) return null;
  const points = groups
    .get(id)!
    .slice()
    .sort((a, b) => Date.parse(a.collectAt) - Date.parse(b.collectAt));
  return (
    <section className="trends">
      <div className="trends-head">
        <div>
          <h2>采样趋势</h2>
          <p>{scope} · 按传感器分别统计</p>
        </div>
        {ids.length > 1 && (
          <label>
            查看指标{' '}
            <select value={id} onChange={(e) => setChoice(e.target.value)}>
              {ids.map((key) => (
                <option key={key} value={key}>
                  {names[key] ?? '传感器'} · {key}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      <Series key={id} id={id} rows={points} />
    </section>
  );
}
export function MonitorTrends({
  result,
  regionId,
  sensorId,
  from,
  to,
}: {
  result: PageResult<MonitorData>;
  regionId?: string;
  sensorId: string;
  from?: string;
  to?: string;
}) {
  const needsMore = result.total > result.items.length && result.total <= 300;
  const load = useCallback(
    async (signal: AbortSignal) => {
      if (!needsMore) return result.items;
      const pages = await Promise.all(
        Array.from({ length: Math.ceil(result.total / 100) }, (_, i) =>
          api.monitor({ regionId, sensorId, from, to, size: 100, page: i + 1 }, signal),
        ),
      );
      return pages.flatMap((p) => p.items);
    },
    [result, regionId, sensorId, from, to, needsMore],
  );
  const state = useQuery(load);
  if (!result.items.length) return null;
  return (
    <Result state={state}>
      {(rows) => (
        <SeriesPicker
          rows={rows}
          scope={result.total > 300 ? '当前页（查询超过 300 条）' : '整个查询时段'}
        />
      )}
    </Result>
  );
}
