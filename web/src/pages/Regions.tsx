import { useEffect, useState } from 'react';
import { Alert, Table, Tag, Typography } from 'antd';
import { api, ApiError } from '../api/client';
import type { Region } from '../api/types';

export default function Regions() {
  const [rows, setRows] = useState<Region[]>([]);
  const [total, setTotal] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api
      .regions(50)
      .then((page) => {
        setRows(page.items);
        setTotal(page.total);
      })
      .catch((e) => setError(e instanceof ApiError ? e.message : '加载失败'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div>
      <Typography.Title level={4}>区域列表</Typography.Title>
      <Typography.Paragraph type="secondary">
        共 {total} 条。此处只显示当前登录账号组织范围内的区域（管理员 4 条，护林员 2 条）。
      </Typography.Paragraph>
      {error && <Alert type="error" message={error} showIcon style={{ marginBottom: 16 }} />}
      <Table<Region>
        rowKey="regionId"
        loading={loading}
        dataSource={rows}
        pagination={false}
        columns={[
          { title: '区域编号', dataIndex: 'regionId', width: 120 },
          { title: '名称', dataIndex: 'regionName' },
          {
            title: '类型',
            dataIndex: 'regionType',
            width: 100,
            render: (v: string) => <Tag color={v === 'FOREST' ? 'green' : 'gold'}>{v}</Tag>,
          },
          { title: '所属组织', dataIndex: 'orgId', width: 110 },
          { title: '经度', dataIndex: 'longitude', width: 110 },
          { title: '纬度', dataIndex: 'latitude', width: 110 },
        ]}
      />
    </div>
  );
}
