import { useEffect, useState } from 'react';
import { Alert, Table, Tag, Typography } from 'antd';
import { api, ApiError } from '../api/client';
import type { RptReport, RptTemplate } from '../api/types';

export default function Reports() {
  const [templates, setTemplates] = useState<RptTemplate[]>([]);
  const [reports, setReports] = useState<RptReport[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    Promise.all([api.rptTemplates(50), api.rptReports(50)])
      .then(([tpl, rep]) => {
        setTemplates(tpl.items);
        setReports(rep.items);
      })
      .catch((e) => setError(e instanceof ApiError ? e.message : '加载失败'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div>
      <Typography.Title level={4}>报表模板</Typography.Title>
      {error && <Alert type="error" message={error} showIcon style={{ marginBottom: 16 }} />}
      <Table<RptTemplate>
        rowKey="templateId"
        loading={loading}
        dataSource={templates}
        pagination={false}
        columns={[
          { title: '模板编号', dataIndex: 'templateCode', width: 190 },
          { title: '名称', dataIndex: 'templateName' },
          { title: '维度', dataIndex: 'statDimension', width: 110 },
          { title: '指标', dataIndex: 'statMetric', width: 150 },
          { title: '周期', dataIndex: 'periodType', width: 100 },
          {
            title: '启用',
            dataIndex: 'isActive',
            width: 90,
            render: (v: boolean) => (v ? <Tag color="green">启用</Tag> : <Tag>停用</Tag>),
          },
        ]}
      />

      <Typography.Title level={4} style={{ marginTop: 32 }}>
        报表生成记录
      </Typography.Title>
      <Table<RptReport>
        rowKey="reportId"
        loading={loading}
        dataSource={reports}
        pagination={false}
        columns={[
          { title: '报表ID', dataIndex: 'reportId', width: 180 },
          { title: '模板', dataIndex: 'templateName' },
          { title: '周期起(UTC)', dataIndex: 'periodStart', width: 200 },
          { title: '周期止(UTC)', dataIndex: 'periodEnd', width: 200 },
          { title: '行数', dataIndex: 'rowCount', width: 90 },
          { title: '触发', dataIndex: 'triggerMode', width: 100 },
          {
            title: '状态',
            dataIndex: 'reportStatus',
            width: 120,
            render: (v: string) => <Tag color={v === 'GENERATED' ? 'green' : 'default'}>{v}</Tag>,
          },
        ]}
      />
    </div>
  );
}
