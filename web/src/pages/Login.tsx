import { useState } from 'react';
import { Alert, Button, Card, Form, Input, Typography } from 'antd';
import { api, ApiError } from '../api/client';
import { saveSession, type AccountProfile } from '../auth';

interface Props {
  onSuccess: (account: AccountProfile) => void;
}

export default function Login({ onSuccess }: Props) {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (values: { accountName: string; password: string }) => {
    setLoading(true);
    setError(null);
    try {
      const resp = await api.login(values.accountName, values.password);
      saveSession(resp.token, resp.account);
      onSuccess(resp.account);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : '登录失败，请稍后重试');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div style={{ display: 'flex', justifyContent: 'center', paddingTop: 120 }}>
      <Card style={{ width: 380 }}>
        <Typography.Title level={4}>智慧林草系统</Typography.Title>
        <Typography.Paragraph type="secondary">
          演示账号：admin / wangRanger，口令均为 Passw0rd!
        </Typography.Paragraph>
        {error && <Alert type="error" message={error} showIcon style={{ marginBottom: 16 }} />}
        <Form layout="vertical" onFinish={handleSubmit} initialValues={{ accountName: 'admin' }}>
          <Form.Item name="accountName" label="账号" rules={[{ required: true }]}>
            <Input autoComplete="username" />
          </Form.Item>
          <Form.Item name="password" label="口令" rules={[{ required: true }]}>
            <Input.Password autoComplete="current-password" />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={loading}>
            登录
          </Button>
        </Form>
      </Card>
    </div>
  );
}
