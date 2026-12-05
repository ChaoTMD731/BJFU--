import { useEffect, useState } from 'react';
import { Alert, Button, Form, Input } from 'antd';
import { api, ApiError } from '../api/client';
import { saveSession } from '../auth';

export default function Login({ onSuccess }: { onSuccess: () => void }) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState('');
  const [registrationContact, setRegistrationContact] = useState<string>(
    import.meta.env.VITE_REGISTRATION_CONTACT?.trim() ?? '',
  );
  useEffect(() => {
    document.title = '登录 · 智慧林草系统';
    const controller = new AbortController();
    void api.registrationContact(controller.signal).then(({ phone }) => {
      if (phone && !controller.signal.aborted) setRegistrationContact(phone);
    }).catch(() => {
      // 联系信息暂不可用时仍可登录。
    });
    return () => controller.abort();
  }, []);
  async function login({ accountName, password }: { accountName: string; password: string }) {
    setBusy(true);
    setError('');
    try {
      const session = await api.login(accountName.trim(), password);
      saveSession(session.token);
      onSuccess();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : '连接失败，请稍后再试');
    } finally {
      setBusy(false);
    }
  }
  return (
    <>
      <header className="mast">
        <div className="bar">
          <b className="brand">智慧林草系统</b>
        </div>
      </header>
      <main className="login-layout">
        <div className="cover" aria-hidden="true" />
        <section className="login">
          <h1>账号登录</h1>
          <p>登录后查看管护区域、环境监测与统计报表。</p>
          {error && <Alert type="error" message={error} showIcon />}
          <Form layout="vertical" onFinish={login} requiredMark={false}>
            <Form.Item
              label="账号"
              name="accountName"
              rules={[{ required: true, whitespace: true, message: '请输入账号' }]}
            >
              <Input autoComplete="username" autoFocus />
            </Form.Item>
            <Form.Item
              label="密码"
              name="password"
              rules={[{ required: true, message: '请输入密码' }]}
            >
              <Input.Password autoComplete="current-password" />
            </Form.Item>
            <Button type="primary" htmlType="submit" loading={busy} block>
              登录
            </Button>
          </Form>
          <p className="login-contact">
            注册请联系管理员
            {registrationContact && (
              <>（<a href={`tel:${registrationContact.replace(/[^\d+]/g, '')}`}>{registrationContact}</a>）</>
            )}
          </p>
        </section>
      </main>
    </>
  );
}
