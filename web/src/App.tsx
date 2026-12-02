import { useEffect, useState } from 'react';
import { ConfigProvider, Layout, Menu, Space, Tag, Typography, Button } from 'antd';
import zhCN from 'antd/locale/zh_CN';
import { clearSession, getAccount, getToken, type AccountProfile } from './auth';
import { setUnauthorizedHandler } from './api/client';
import Login from './pages/Login';
import Regions from './pages/Regions';
import Monitor from './pages/Monitor';
import Reports from './pages/Reports';

type PageKey = 'regions' | 'monitor' | 'reports';

const PAGE_TITLE: Record<PageKey, string> = {
  regions: '区域列表',
  monitor: '监测数据',
  reports: '统计分析',
};

export default function App() {
  const [logged, setLogged] = useState<boolean>(Boolean(getToken()));
  const [account, setAccount] = useState<AccountProfile | null>(getAccount());
  const [page, setPage] = useState<PageKey>('regions');

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setLogged(false);
      setAccount(null);
    });
  }, []);

  if (!logged) {
    return (
      <ConfigProvider locale={zhCN}>
        <Login
          onSuccess={(acc) => {
            setAccount(acc);
            setLogged(true);
          }}
        />
      </ConfigProvider>
    );
  }

  return (
    <ConfigProvider locale={zhCN}>
      <Layout style={{ minHeight: '100vh' }}>
        <Layout.Header style={{ display: 'flex', alignItems: 'center', gap: 24 }}>
          <Typography.Title level={4} style={{ color: '#fff', margin: 0, whiteSpace: 'nowrap' }}>
            智慧林草系统
          </Typography.Title>
          <Menu
            theme="dark"
            mode="horizontal"
            selectedKeys={[page]}
            onClick={({ key }) => setPage(key as PageKey)}
            items={[
              { key: 'regions', label: '区域列表' },
              { key: 'monitor', label: '监测数据' },
              { key: 'reports', label: '统计分析' },
            ]}
            style={{ flex: 1, minWidth: 0 }}
          />
          <Space>
            <Typography.Text style={{ color: '#fff' }}>{account?.personName ?? account?.accountName}</Typography.Text>
            <Tag color="blue">{account?.roles?.join(',')}</Tag>
            <Tag>{account?.orgPath}</Tag>
            <Button
              size="small"
              onClick={() => {
                clearSession();
                setLogged(false);
                setAccount(null);
              }}
            >
              退出
            </Button>
          </Space>
        </Layout.Header>
        <Layout.Content style={{ padding: 24 }}>
          <Typography.Title level={5} style={{ marginTop: 0 }}>
            {PAGE_TITLE[page]}
          </Typography.Title>
          {page === 'regions' && <Regions />}
          {page === 'monitor' && <Monitor />}
          {page === 'reports' && <Reports />}
        </Layout.Content>
      </Layout>
    </ConfigProvider>
  );
}
