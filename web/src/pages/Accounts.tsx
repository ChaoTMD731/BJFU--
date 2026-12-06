import { useCallback, useState } from 'react';
import { Alert, Button, Form, Input, Modal, Popconfirm, Select, Space, Table, Typography } from 'antd';
import { api } from '../api/client';
import type { CreateAccountInput, ManagedAccount } from '../api/types';
import { go, type Params } from '../navigation';
import { Heading, Pager, Result, pagination, tableLocale, useQuery } from '../query';

const roles: Record<string, string> = {
  SYS_ADMIN: '系统管理员',
  DATA_ADMIN: '数据管理员',
  RANGER: '护林员',
  SUPERVISOR: '监管人员',
  PUBLIC: '公众用户',
};
export const roleName = (code: string) => roles[code] ?? code;
const accountRoles = ['PUBLIC', 'RANGER', 'DATA_ADMIN', 'SUPERVISOR'].map((value) => ({ value, label: roleName(value) }));

function CreateAccountDialog({ onClose, onCreated }: { onClose: () => void; onCreated: (account: ManagedAccount) => void }) {
  const [form] = Form.useForm<CreateAccountInput>();
  const orgId = Form.useWatch('orgId', form);
  const selectedRoles = Form.useWatch('roles', form) ?? ['PUBLIC'];
  const needsPerson = selectedRoles.some((role) => role !== 'PUBLIC');
  const options = useQuery(api.accountCreationOptions);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function create(values: CreateAccountInput) {
    setBusy(true);
    setError('');
    try {
      onCreated(await api.createAccount({ ...values, accountName: values.accountName.trim() }));
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '新建账号失败，请重试');
      setBusy(false);
    }
  }

  return (
    <Modal open title="新建账号" okText="创建账号" cancelText="取消" confirmLoading={busy}
      okButtonProps={{ disabled: !options.data }} onOk={() => form.submit()} onCancel={() => { if (!busy) onClose(); }}>
      {error && <Alert type="error" showIcon message={error} />}
      <Result state={options}>{({ organizations, people }) => (
        <Form form={form} layout="vertical" onFinish={create} initialValues={{ roles: ['PUBLIC'] }}
          onValuesChange={(changed) => { if ('orgId' in changed) form.setFieldValue('personId', undefined); }}>
          <Form.Item label="登录账号" name="accountName" rules={[{ required: true, pattern: /^[A-Za-z0-9][A-Za-z0-9_.-]{2,63}$/, message: '请输入 3 至 64 位账号，以字母或数字开头' }]}>
            <Input autoComplete="off" placeholder="例如 ranger02" maxLength={64} />
          </Form.Item>
          <Form.Item label="初始密码" name="password" rules={[{ required: true, whitespace: true, min: 12, max: 128, message: '请输入 12 至 128 个字符的密码' }]}>
            <Input.Password autoComplete="new-password" maxLength={128} />
          </Form.Item>
          <Form.Item label="所属单位" name="orgId" rules={[{ required: true, message: '请选择所属单位' }]}>
            <Select options={organizations.map(({ orgId: value, orgName: label }) => ({ value, label }))} placeholder="选择单位" />
          </Form.Item>
          <Form.Item label="角色" name="roles" rules={[{ required: true, type: 'array', min: 1, message: '请至少选择一个角色' }]}>
            <Select mode="multiple" options={accountRoles} />
          </Form.Item>
          <Form.Item label="关联人员" name="personId" rules={[{ required: needsPerson, message: '业务角色需要关联在职人员' }]}>
            <Select disabled={!orgId} allowClear showSearch optionFilterProp="label"
              placeholder={needsPerson ? '选择单位内在职人员' : '公众账号可留空'}
              options={people.filter((person) => person.orgId === orgId).map(({ personId: value, personName: label }) => ({ value, label }))} />
          </Form.Item>
        </Form>
      )}</Result>
    </Modal>
  );
}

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
  const [creating, setCreating] = useState(false);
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
  async function remove(row: ManagedAccount) {
    setPending(row.accountId);
    try {
      await api.deleteAccount(row.accountId);
      setNotice({ success: true, text: row.accountName + ' 已删除' });
      if (page > 1 && state.data?.items.length === 1) go('accounts', { ...params, page: String(page - 1) });
      else state.retry();
    } catch (error) {
      setNotice({ success: false, text: error instanceof Error ? error.message : '删除账号失败，请重试' });
    } finally {
      setPending('');
    }
  }
  return (
    <>
      <Heading title="账号管理">新建账号、分配角色，管理账号的登录状态。</Heading>
      <RemoteAccessCode />
      {notice && (
        <Alert showIcon type={notice.success ? 'success' : 'error'} message={notice.text} />
      )}
      <section className="account-list">
        <div className="account-actions">
          <Button type="primary" disabled={!!pending} onClick={() => setCreating(true)}>新建账号</Button>
        </div>
        {creating && <CreateAccountDialog onClose={() => setCreating(false)} onCreated={(account) => {
          setCreating(false);
          setNotice({ success: true, text: account.accountName + ' 已创建，可以登录' });
          state.retry();
        }} />}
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
                        <Space wrap>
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
                        <Popconfirm title={'删除账号 ' + r.accountName + '？'}
                          description="账号将无法登录并从列表移除。已有业务记录会保留。"
                          okText="确认删除" okButtonProps={{ danger: true }} cancelText="取消" onConfirm={() => remove(r)}>
                          <Button danger disabled={!!pending}>删除账号</Button>
                        </Popconfirm>
                        </Space>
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
