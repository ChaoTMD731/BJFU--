import { useCallback, useState } from 'react';
import { Alert, Button, Popconfirm, Space, Table, Typography } from 'antd';
import { api } from '../api/client';
import type { ManagedAccount } from '../api/types';
import type { Params } from '../navigation';
import { Heading, Pager, Result, pagination, tableLocale, useQuery } from '../query';

const roles: Record<string, string> = {
  SYS_ADMIN: '系统管理员',
  DATA_ADMIN: '数据管理员',
  RANGER: '护林员',
  SUPERVISOR: '监管人员',
  PUBLIC: '公众用户',
};
export const roleName = (code: string) => roles[code] ?? code;

function RemoteAccessCode() {
  const [code, setCode] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  async function reveal() {
    setLoading(true);
    setError('');
    try {
      const result = await api.remoteAccessCode();
      setCode(result.code);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '暂时无法获取安全码');
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="domain-panel" aria-labelledby="remote-access-heading">
      <h2 id="remote-access-heading">非局域网访问身份验证安全码</h2>
      <p>组员从外网连接时需要输入此码。请私下提供给需要访问的组员。</p>
      {error && <Alert type="error" message={error} showIcon />}
      {code ? (
        <Space wrap>
          <Typography.Text code copyable={{ tooltips: ['复制安全码', '已复制'] }}>
            {code}
          </Typography.Text>
          <Button onClick={() => setCode('')}>隐藏安全码</Button>
        </Space>
      ) : <Button loading={loading} onClick={() => void reveal()}>查看安全码</Button>}
    </section>
  );
}

export default function Accounts({ params }: { params: Params }) {
  const { page, size } = pagination(params);
  const state = useQuery(useCallback((s) => api.accounts({ page, size }, s), [page, size]));
  const [pending, setPending] = useState('');
  const [notice, setNotice] = useState<{ success: boolean; text: string }>();
  async function change(row: ManagedAccount) {
    setPending(row.accountId);
    try {
      const updated = await api.accountStatus(row.accountId, !row.active);
      setNotice({
        success: true,
        text: updated.accountName + ' 已' + (updated.active ? '启用' : '停用'),
      });
      state.retry();
    } catch (error) {
      setNotice({
        success: false,
        text: error instanceof Error ? error.message : '操作失败，请重试',
      });
    } finally {
      setPending('');
    }
  }
  return (
    <>
      <Heading title="账号管理">查看用户的角色和所属单位，管理账号能否登录系统。</Heading>
      <RemoteAccessCode />
      {notice && (
        <Alert showIcon type={notice.success ? 'success' : 'error'} message={notice.text} />
      )}
      <section className="account-list">
        <Result state={state}>
          {(data) => (
            <>
              <Table
                dataSource={data.items}
                rowKey="accountId"
                pagination={false}
                locale={tableLocale}
                scroll={{ x: 650 }}
                columns={[
                  { title: '登录账号', dataIndex: 'accountName' },
                  {
                    title: '角色',
                    render: (_, r) => r.roleCodes.split(',').map(roleName).join('、') || '未分配',
                  },
                  { title: '所属单位', dataIndex: 'orgName' },
                  { title: '登录状态', render: (_, r) => (r.active ? '已启用' : '已停用') },
                  {
                    title: '操作',
                    render: (_, r) =>
                      r.roleCodes.split(',').includes('SYS_ADMIN') ? (
                        '管理员账号受保护'
                      ) : (
                        <Popconfirm
                          title={(r.active ? '停用 ' : '启用 ') + r.accountName + '？'}
                          description={
                            r.active ? '该账号已登录的会话也会失效。' : '启用后可以重新登录。'
                          }
                          okText="确认"
                          cancelText="取消"
                          onConfirm={() => change(r)}
                        >
                          <Button disabled={!!pending} loading={pending === r.accountId}>
                            {r.active ? '停用账号' : '启用账号'}
                          </Button>
                        </Popconfirm>
                      ),
                  },
                ]}
              />
              <Pager view="accounts" params={params} total={data.total} />
            </>
          )}
        </Result>
      </section>
    </>
  );
}
