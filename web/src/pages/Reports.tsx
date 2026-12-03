import { useCallback, useState } from 'react';
import { Button, Grid, Table } from 'antd';
import { NamedFilter } from '../choices';
import { ReportReader } from './ReportReader';
import { ReportActions } from './ReportActions';
import type { RptReport } from '../api/types';
import { api } from '../api/client';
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

const metrics: Record<string, string> = {
  RES_STOCK: '资源存量',
  ENV_DAILY: '环境日统计',
  WARN_COUNT: '预警数量',
  DEVICE_ONLINE: '设备在线',
};
function Templates({ params }: { params: Params }) {
  const { page, size } = pagination(params);
  const { statMetric, activeOnly = 'true' } = params;
  const state = useQuery(
    useCallback(
      (s) => api.templates({ page, size, statMetric, activeOnly }, s),
      [page, size, statMetric, activeOnly],
    ),
  );
  return (
    <>
      <form
        className="filters"
        onSubmit={(e) => {
          e.preventDefault();
          const q = readFilters(e.currentTarget);
          if (q) go('reports', q);
        }}
      >
        <label>
          统计指标
          <select name="statMetric" defaultValue={statMetric}>
            <option value="">全部指标</option>
            {Object.entries(metrics).map(([key, label]) => (
              <option key={key} value={key}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label>
          方案范围
          <select name="activeOnly" defaultValue={activeOnly}>
            <option value="true">仅启用</option>
            <option value="false">全部模板</option>
          </select>
        </label>
        <Button htmlType="submit" type="primary">
          查询
        </Button>
        <Button htmlType="reset" onClick={() => go('reports')}>
          重置
        </Button>
      </form>
      <Result state={state}>
        {(data) => (
          <>
            <Table
              dataSource={data.items}
              locale={tableLocale}
              rowKey="templateId"
              pagination={false}
              scroll={{ x: 730 }}
              columns={[
                {
                  title: '报表方案',
                  render: (_, r) => (
                    <>
                      <strong>{r.templateName}</strong>
                      <small>{r.templateCode}</small>
                    </>
                  ),
                },
                { title: '指标', render: (_, r) => metrics[r.statMetric] ?? '未知' },
                {
                  title: '维度',
                  render: (_, r) =>
                    ({ REGION: '区域', TYPE: '类型', TIME: '时间', DEVICE: '设备' })[
                      r.statDimension
                    ] ?? '未知',
                },
                {
                  title: '周期',
                  render: (_, r) =>
                    ({ DAILY: '日报', WEEKLY: '周报', MONTHLY: '月报' })[r.periodType] ?? '未知',
                },
                { title: '状态', render: (_, r) => (r.isActive ? '启用' : '停用') },
                {
                  title: '操作',
                  render: (_, r) => (
                    <a href={href('reports', { tab: 'records', templateId: r.templateId })}>
                      查看各期报告 →
                    </a>
                  ),
                },
              ]}
            />
            <Pager view="reports" params={params} total={data.total} />
          </>
        )}
      </Result>
    </>
  );
}
const reportStatuses = { GENERATED: '已生成', FAILED: '失败', EXPIRED: '已过期' };
const reportTriggers = { AUTO: '自动', MANUAL: '手动' };

function GeneratedTime({ value }: { value?: string }) {
  if (!value) return null;
  return (
    <small>
      生成于 <time dateTime={value}>{value.replace('T', ' ').replace(/Z$/, ' UTC')}</time>
    </small>
  );
}

function ReportCards({
  reports,
  open,
}: {
  reports: RptReport[];
  open: (report: RptReport) => void;
}) {
  if (!reports.length) return tableLocale.emptyText;
  return (
    <div className="report-cards">
      {reports.map((report) => (
        <article className="report-card" key={report.reportId}>
          <h2>{report.templateName}</h2>
          <GeneratedTime value={report.generatedAt} />
          <p>{reportStatuses[report.reportStatus]} · {report.rowCount} 行 · {reportTriggers[report.triggerMode]}</p>
          <p className="report-card-period">
            <span>统计周期（UTC）</span>
            <time dateTime={report.periodStart}>{report.periodStart}</time>
            <span>至 <time dateTime={report.periodEnd}>{report.periodEnd}</time>（不含）</span>
          </p>
          <ReportActions report={report} open={() => open(report)} />
        </article>
      ))}
    </div>
  );
}

function Records({ params }: { params: Params }) {
  const { page, size } = pagination(params);
  const { templateId, from, to } = params;
  const [selected, setSelected] = useState<RptReport>();
  const compact = Grid.useBreakpoint().md === false;
  const state = useQuery(
    useCallback(
      (s) => api.reports({ templateId, from, to, page, size }, s),
      [templateId, from, to, page, size],
    ),
  );
  return (
    <>
      <form
        className="filters"
        onSubmit={(e) => {
          e.preventDefault();
          const q = readFilters(e.currentTarget);
          if (q) go('reports', { ...q, tab: 'records' });
        }}
      >
        <NamedFilter kind="template" value={templateId} />
        <TimeFields params={params} />
        <Button htmlType="submit" type="primary">
          查询
        </Button>
        <Button htmlType="reset" onClick={() => go('reports', { tab: 'records' })}>
          重置
        </Button>
      </form>
      <Result state={state}>
        {(data) => (
          <>
            {compact ? (
              <ReportCards reports={data.items} open={setSelected} />
            ) : (
              <Table
                dataSource={data.items}
                locale={tableLocale}
                rowKey="reportId"
                pagination={false}
                scroll={{ x: 940 }}
                columns={[
                  {
                    title: '报表名称',
                    render: (_, r) => (
                      <>
                        <strong>{r.templateName}</strong>
                        <GeneratedTime value={r.generatedAt} />
                      </>
                    ),
                  },
                  {
                    title: '统计周期（UTC）',
                    render: (_, r) => (
                      <>
                        {r.periodStart}
                        <small>至 {r.periodEnd}（不含）</small>
                      </>
                    ),
                  },
                  { title: '行数', dataIndex: 'rowCount' },
                  {
                    title: '触发方式',
                    render: (_, r) => reportTriggers[r.triggerMode] ?? '未知',
                  },
                  {
                    title: '状态',
                    render: (_, r) =>
                      reportStatuses[r.reportStatus] ?? '未知',
                  },
                  {
                    title: '正文与归档',
                    render: (_, r) => <ReportActions report={r} open={() => setSelected(r)} />,
                  },
                ]}
              />
            )}
            <Pager view="reports" params={params} total={data.total} />
          </>
        )}
      </Result>
      {selected && <ReportReader report={selected} close={() => setSelected(undefined)} />}
    </>
  );
}
export default function Reports({ params }: { params: Params }) {
  const records = params.tab === 'records';
  return (
    <>
      <Heading title="统计报表">
        {records
          ? '按名称和统计周期查找报告。可查看授权正文，或下载已归档的 CSV。'
          : '报表方案规定统计什么、按什么维度汇总、多久出一份。选择方案可查看各期报告。'}
      </Heading>
      <nav className="tabs" aria-label="报表视图">
        <a aria-current={!records ? 'page' : undefined} href={href('reports')}>
          报表方案
        </a>
        <a aria-current={records ? 'page' : undefined} href={href('reports', { tab: 'records' })}>
          各期报告
        </a>
      </nav>
      {records ? <Records params={params} /> : <Templates params={params} />}
    </>
  );
}
