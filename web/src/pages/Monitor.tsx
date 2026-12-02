import { useEffect, useState } from 'react';
import { Alert, Input, Table, Tag, Typography } from 'antd';
import { api, ApiError } from '../api/client';
import type { MonitorData } from '../api/types';

export default function Monitor() {
  const [sensorId, setSensorId] = useState('404');
  const [rows, setRows] = useState<MonitorData[]>([]);
  const [total, setTotal] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!sensorId.trim()) {
      return;
    }
    setLoading(true);
    setError(null);
    api
      .monitor(sensorId.trim(), 20)
      .then((page) => {
        setRows(page.items);
        setTotal(page.total);
      })
      .catch((e) => setError(e instanceof ApiError ? e.message : '加载失败'))
      .finally(() => setLoading(false));
  }, [sensorId]);

  return (
    <div>
      <Typography.Title level={4}>监测数据</Typography.Title>
      <Typography.Paragraph type="secondary">
        传感器 404 = 温度，405 = 湿度；数据为 2022–2024 年 ERA5-Land 再分析值（每点位 26,304 小时）。
      </Typography.Paragraph>
      <Input
        style={{ width: 220, marginBottom: 16 }}
        addonBefore="传感器 ID"
        value={sensorId}
        onChange={(e) => setSensorId(e.target.value)}
        placeholder="404"
      />
      {error && <Alert type="error" message={error} showIcon style={{ marginBottom: 16 }} />}
      <Table<MonitorData>
        rowKey="dataId"
        loading={loading}
        dataSource={rows}
        pagination={false}
        caption={<span>共 {total} 条，按采集时间倒序</span>}
        columns={[
          { title: '采集时间(UTC)', dataIndex: 'collectAt', width: 220 },
          { title: '数值', dataIndex: 'metricValue', width: 120 },
          { title: '区域', dataIndex: 'regionId', width: 100 },
          {
            title: '来源',
            dataIndex: 'sourceType',
            width: 140,
            render: (v: string) => <Tag color={v === 'REANALYSIS' ? 'blue' : 'default'}>{v}</Tag>,
          },
          { title: '状态', dataIndex: 'dataStatus', width: 100 },
        ]}
      />
    </div>
  );
}
