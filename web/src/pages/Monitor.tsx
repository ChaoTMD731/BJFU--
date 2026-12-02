import { useCallback } from 'react';
import { Button, Input, Table } from 'antd';
import { NamedFilter } from '../choices';
import { api } from '../api/client';
import { MonitorTrends } from '../visuals/MonitorTrends';
import { go, href, type Params } from '../navigation';
import {
  Heading,
  Pager,
  Result,
  TimeFields,
  pagination,
  readFilters,
  tableLocale,
  useQuery,
} from '../query';

export default function Monitor({ params }: { params: Params }) {
  const { regionId, from, to } = params;
  const hours = params.hours === '72' ? 72 : 24;
  const sensorId = params.sensorId === 'all' ? '' : (params.sensorId ?? (regionId ? '' : '404'));
  const { page, size } = pagination({ size: '50', ...params });
  const state = useQuery(
    useCallback(
      async (s: AbortSignal) => {
        let range = { from, to };
        if (!from && !to) {
          const latest = await api.monitor({ regionId, sensorId, page: 1, size: 1 }, s);
          if (!latest.items.length) return { result: { ...latest, page, size }, range };
          const end = Date.parse(latest.items[0].collectAt) + 3600000;
          range = {
            from: new Date(end - hours * 3600000).toISOString(),
            to: new Date(end).toISOString(),
          };
        }
        const result = await api.monitor({ regionId, sensorId, ...range, page, size }, s);
        return { result, range };
      },
      [regionId, sensorId, from, to, page, size, hours],
    ),
  );
  return (
    <>
      <Heading title="环境监测">
        查看片区内的温度、湿度等采样记录与变化趋势。 选择时段后可逐点读取采样值。
      </Heading>
      <form
        className="filters"
        onSubmit={(e) => {
          e.preventDefault();
          const q = readFilters(e.currentTarget);
          if (q)
            go('monitor', {
              ...q,
              sensorId: q.sensorId || 'all',
              size: '50',
              hours: String(hours),
            });
        }}
      >
        <NamedFilter kind="region" value={regionId} />
        <label>
          传感器（编号）
          <Input
            name="sensorId"
            list="sensor-choices"
            defaultValue={sensorId}
            placeholder="全部传感器"
            pattern="[0-9]+"
          />
        </label>
        <datalist id="sensor-choices">
          <option value="404">温度</option>
          <option value="405">湿度</option>
        </datalist>
        <TimeFields params={params} />
        <Button htmlType="submit" type="primary">
          查询
        </Button>
        <Button htmlType="reset" onClick={() => go('monitor')}>
          重置
        </Button>
      </form>
      <nav className="time-links" aria-label="监测快捷时段">
        {[24, 72].map((n) => (
          <a
            key={n}
            aria-current={!from && !to && hours === n ? 'page' : undefined}
            href={href('monitor', { ...params, from: '', to: '', page: '1', hours: String(n) })}
          >
            最新 {n} 小时
          </a>
        ))}
        <a className="to-map" href={href('regions', { layout: 'map', focus: regionId ?? '' })}>
          浏览片区地形 →
        </a>
      </nav>
      <Result state={state}>
        {({ result, range }) => (
          <>
            {range.from && range.to && (
              <p className="range">
                查询区间（UTC）　{range.from.replace('.000', '')} 至 {range.to.replace('.000', '')}
                （不含）
              </p>
            )}
            <MonitorTrends
              result={result}
              regionId={regionId}
              sensorId={sensorId}
              from={range.from}
              to={range.to}
            />
            <h2>采样明细</h2>
            <Table
              dataSource={result.items}
              locale={
                result.total === 0
                  ? { emptyText: '此片区和时段没有采样记录，可切换片区或调整时间。' }
                  : tableLocale
              }
              rowKey="dataId"
              pagination={false}
              scroll={{ x: 710 }}
              columns={[
                { title: '采集时间（UTC）', dataIndex: 'collectAt' },
                {
                  title: '传感器',
                  render: (_, r) => (
                    <a href={href('monitor', { ...params, sensorId: r.sensorId, page: '1' })}>
                      {r.sensorId}
                    </a>
                  ),
                },
                { title: '采样值', dataIndex: 'metricValue' },
                {
                  title: '片区位置',
                  render: (_, r) => (
                    <a
                      href={href('regions', { layout: 'map', focus: r.regionId })}
                      aria-label={'在地形图查看片区 ' + r.regionId}
                    >
                      片区 {r.regionId} ↗
                    </a>
                  ),
                },
                {
                  title: '来源',
                  render: (_, r) =>
                    ({
                      REAL_DEVICE: '设备实测',
                      REANALYSIS: '气象网格估算',
                      SIMULATED: '模拟',
                      MANUAL: '人工',
                    })[r.sourceType] ?? '未知',
                },
                {
                  title: '状态',
                  render: (_, r) => ({ VALID: '有效', INVALID: '无效' })[r.dataStatus] ?? '未知',
                },
              ]}
            />
            <Pager view="monitor" params={{ size: '50', ...params }} total={result.total} />
          </>
        )}
      </Result>
    </>
  );
}
