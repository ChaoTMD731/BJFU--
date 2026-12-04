import { useCallback, useMemo, useState } from 'react';
import { Alert, Button, Input, Modal, Table, Tag } from 'antd';
import { api } from '../api/client';
import type { DeviceStatus, MaintenanceInput, MaintenanceItem, MaintenanceType, OfflineDevice, RunStatus } from '../api/domainTypes';
import type { CoreDevice } from '../api/types';
import type { AccountProfile } from '../auth';
import { NamedFilter, regionChoices } from '../choices';
import { go, href, type Params } from '../navigation';
import { Heading, Pager, Result, pagination, tableLocale, TimeFields, useQuery } from '../query';
import { CommandError, displayNumber, DomainFilters, DomainTabs, SelectField, UtcTime } from './DomainControls';
import { useCommand } from './useCommand';

const tabs = [['devices', '设备清单'], ['offline', '离线设备'], ['history', '维护履历']] as const;
const deviceTypes: Record<string, string> = { SENSOR: '监测设备', CAMERA: '摄像设备', ALARM: '报警设备' };
const runStatuses: Record<RunStatus, string> = { NORMAL: '正常', FAULT: '故障', OFFLINE: '离线' };
const maintenanceTypes: Record<MaintenanceType, string> = { INSPECT: '巡检', REPAIR: '维修', REPLACE: '更换' };
const outcomes: Record<MaintenanceItem['result'], string> = { DONE: '完成', PARTIAL: '部分完成', FAILED: '未完成' };
const sources = { DEVICE_REPORT: '设备上报', SYSTEM_INFER: '系统推断', MANUAL: '人工记录' };
const templates: Record<MaintenanceType, string> = {
  INSPECT: '检查供电、通信和设备外观。现场情况：',
  REPAIR: '故障现象：\n维修措施与复测结果：',
  REPLACE: '更换原因与部件：\n更换后复测结果：',
};

function DeviceList({ params }: { params: Params }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.devices({ regionId: params.regionId }, signal), [params.regionId]));
  const regions = useQuery(regionChoices);
  const names = useMemo(() => new Map(regions.data?.map((item) => [item.id, item.name])), [regions.data]);
  return <>
    <DomainFilters view="operations" defaults={{ tab: 'devices' }}><NamedFilter kind="region" value={params.regionId} /></DomainFilters>
    <Result state={state}>{(devices) => <Table<CoreDevice> rowKey="deviceId" dataSource={devices} locale={tableLocale}
      pagination={devices.length > 10 ? { pageSize: 10 } : false} scroll={{ x: 650 }} columns={[
        { title: '设备', render: (_, row) => <a href={href('operations', { tab: 'devices', deviceId: row.deviceId, regionId: params.regionId ?? '' })}>{row.deviceName}</a> },
        { title: '管护片区', render: (_, row) => names.get(row.regionId) ?? '—' },
        { title: '类型', render: (_, row) => row.virtual ? '虚拟测点' : deviceTypes[row.deviceType] ?? row.deviceType },
        { title: '关联传感器', render: (_, row) => row.sensors.length },
        { title: '维护', render: (_, row) => <a href={href('operations', { tab: 'history', deviceId: row.deviceId })}>查看履历</a> },
      ]} />}</Result>
  </>;
}

function Offline() {
  const state = useQuery(useCallback((signal: AbortSignal) => api.offlineDevices(signal), []));
  return <section className="domain-panel">
    <h2>当前离线清单</h2>
    <Result state={state}>{(data) => <>
      <p className="range">离线设备 {data.total} 台，时长从最近一次上报计算。</p>
      <Table<OfflineDevice> rowKey="deviceId" dataSource={data.items} locale={tableLocale} pagination={false} scroll={{ x: 650 }} columns={[
        { title: '设备', render: (_, row) => <><a href={href('operations', { tab: 'devices', deviceId: row.deviceId })}>{row.deviceName}</a><small>{row.deviceCode}</small></> },
        { title: '最近上报（UTC）', render: (_, row) => <UtcTime value={row.lastReportedAt} /> },
        { title: '离线时长', render: (_, row) => displayNumber(row.offlineHours, ' 小时') },
        { title: '维护', render: (_, row) => <a href={href('operations', { tab: 'history', deviceId: row.deviceId })}>查看履历</a> },
      ]} />
    </>}</Result>
  </section>;
}

function DeviceOptions({ devices }: { devices: CoreDevice[] }) {
  return <>{devices.map((row) => <option value={row.deviceId} key={row.deviceId}>{row.deviceName}</option>)}</>;
}

function History({ params }: { params: Params }) {
  const devices = useQuery(useCallback((signal: AbortSignal) => api.devices({}, signal), []));
  const state = useQuery(useCallback((signal: AbortSignal) => api.maintenances({
    ...pagination(params), deviceId: params.deviceId, maintenanceType: params.maintenanceType,
    from: params.from, to: params.to,
  }, signal), [params]));
  return <>
    {params.recorded && <Alert className="operation-feedback" type="success" showIcon message={`已登记维护记录 ${params.recorded}`} />}
    <DomainFilters view="operations" defaults={{ tab: 'history' }}>
      <label>设备<select name="deviceId" defaultValue={params.deviceId ?? ''}>
        <option value="">全部设备</option>
        {params.deviceId && !devices.data?.some((d) => d.deviceId === params.deviceId) &&
          <option value={params.deviceId}>当前设备</option>}
        <DeviceOptions devices={devices.data ?? []} />
      </select></label>
      <SelectField name="maintenanceType" label="维护类型" value={params.maintenanceType} options={maintenanceTypes} />
      <TimeFields params={params} />
    </DomainFilters>
    <Result state={state}>{(data) => <>
      <Table<MaintenanceItem> rowKey="maintenanceId" dataSource={data.items} locale={tableLocale} pagination={false} scroll={{ x: 890 }} columns={[
        { title: '设备 / 记录', render: (_, row) => <><a href={href('operations', { tab: 'devices', deviceId: row.deviceId })}>{row.deviceName ?? row.deviceCode ?? '查看设备'}</a><small>{row.maintenanceCode}</small></> },
        { title: '维护类型', render: (_, row) => maintenanceTypes[row.maintenanceType] ?? row.maintenanceType },
        { title: '开始时间（UTC）', render: (_, row) => <><UtcTime value={row.startedAt} /><small>{row.maintainerName}</small></> },
        { title: '设备状态前后', render: (_, row) => `${row.beforeStatus ? runStatuses[row.beforeStatus] : '未知'} → ${row.afterStatus ? runStatuses[row.afterStatus] : '未填写'}` },
        { title: '处理内容', dataIndex: 'content', className: 'domain-content-cell' },
        { title: '结果', render: (_, row) => outcomes[row.result] ?? row.result },
      ]} />
      <Pager view="operations" params={params} total={data.total} />
    </>}</Result>
  </>;
}

function DeviceTimeline({ params, id, account }: { params: Params; id: string; account: AccountProfile }) {
  const asOf = params.asOf;
  const devices = useQuery(useCallback((signal: AbortSignal) => api.devices({ asOf }, signal), [asOf]));
  const regions = useQuery(regionChoices);
  const state = useQuery(useCallback((signal: AbortSignal) => api.deviceStatus(id, {
    ...pagination(params), from: params.from, to: params.to,
  }, signal), [params, id]));
  const [composing, setComposing] = useState(false);
  const device = devices.data?.find((row) => row.deviceId === id);
  const personId = account.personId;
  const canRecord = device && !device.virtual && personId && state.data?.actions?.includes('recordMaintenance');
  const currentRegion = regions.data?.find((row) => row.id === device?.regionId)?.name;

  return <>
    <a className="domain-back" href={href('operations', { tab: 'devices', regionId: params.regionId ?? '' })}>← 返回设备清单</a>
    <section className="domain-panel">
      <div className="domain-toolbar">
        <div><h2>{device?.deviceName ?? '设备状态'}</h2>
          {device?.virtual && <p>虚拟测点 · 状态来自系统推断或数据记录。</p>}
        </div>
        <div className="domain-actions">
          <a href={href('operations', { tab: 'history', deviceId: id })}>查看维护履历</a>
          {canRecord && <Button type="primary" onClick={() => setComposing(true)}>登记维护</Button>}
        </div>
      </div>
      <section className="deployment-history">
        <h2>设备归属</h2>
        <form className="domain-actions" onSubmit={(event) => {
          event.preventDefault();
          const value = String(new FormData(event.currentTarget).get('asOf') ?? '');
          const date = new Date(value + 'Z');
          if (Number.isFinite(date.getTime())) go('operations', { ...params, asOf: date.toISOString() });
        }}>
          <label className="domain-field">历史查询时点（UTC）<Input name="asOf" type="datetime-local" step="1"
            defaultValue={asOf?.slice(0, 19)} required /></label>
          <Button htmlType="submit">查询历史归属</Button>
          {asOf && <a href={href('operations', { ...params, asOf: '' })}>返回当前时点</a>}
        </form>
        <Result state={devices}>{() => device ? <dl className="domain-facts">
          <div><dt>当前归属片区</dt><dd>{currentRegion ?? device.regionId}</dd></div>
          <div><dt>{asOf ? '查询时点的部署片区' : '当前部署片区'}</dt>
            <dd>{device.deployedRegionName ?? device.deployedRegionId ?? '该时点无部署记录'}</dd></div>
          {device.startAt && <div><dt>部署开始（UTC）</dt><dd><UtcTime value={device.startAt} /></dd></div>}
          {device.endAt && <div><dt>部署结束（UTC，不含）</dt><dd><UtcTime value={device.endAt} /></dd></div>}
        </dl> : <p>当前账号的设备清单中没有此设备。</p>}</Result>
      </section>
      <h2>状态时间线</h2>
      <DomainFilters view="operations" defaults={{ tab: 'devices', deviceId: id, regionId: params.regionId ?? '', asOf: asOf ?? '' }}>
        <TimeFields params={params} />
      </DomainFilters>
      {!params.from && !params.to && <p className="range">默认查询最近 24 小时。可选历史时段查阅较早的状态。</p>}
      <Result state={state}>{(data) => <div aria-label="设备状态时间线">
        <Table<DeviceStatus> rowKey="statusId" dataSource={data.items} locale={tableLocale} pagination={false} scroll={{ x: 650 }} columns={[
          { title: '采集时间（UTC）', render: (_, row) => <UtcTime value={row.collectAt} /> },
          { title: '运行状态', render: (_, row) => <Tag color={row.runStatus === 'NORMAL' ? 'green' : 'volcano'}>{runStatuses[row.runStatus] ?? row.runStatus}</Tag> },
          { title: '电量', render: (_, row) => displayNumber(row.batteryPct, '%') },
          { title: '信号强度', render: (_, row) => displayNumber(row.signalStrength) },
          { title: '状态来源', render: (_, row) => sources[row.sourceType] ?? row.sourceType },
        ]} />
        <Pager view="operations" params={params} total={data.total} />
      </div>}</Result>
    </section>
    {composing && device && personId && <MaintenanceForm device={device} personId={personId}
      personName={account.personName || account.accountName} dismiss={() => setComposing(false)} />}
  </>;
}

function MaintenanceForm({ device, personId, personName, dismiss }: {
  device: CoreDevice; personId: string; personName: string; dismiss: () => void;
}) {
  const command = useCommand();
  const [type, setType] = useState<MaintenanceType>('INSPECT');
  const [content, setContent] = useState('');
  const [validation, setValidation] = useState('');
  async function submit(form: HTMLFormElement) {
    const data = new FormData(form);
    const time = (name: string) => data.get(name) ? new Date(data.get(name) + 'Z').toISOString() : undefined;
    const startedAt = time('startedAt');
    const finishedAt = time('finishedAt');
    const result = data.get('result') as MaintenanceItem['result'];
    const afterStatus = (data.get('afterStatus') || undefined) as RunStatus | undefined;
    if (!startedAt || !content.trim() || !result) {
      setValidation('请填写开始时间、处理内容并选择结果。');
      return;
    }
    if (finishedAt && finishedAt < startedAt) {
      setValidation('结束时间须晚于或等于开始时间。');
      return;
    }
    setValidation('');
    const body: MaintenanceInput = {
      deviceId: device.deviceId, maintainerId: personId, maintenanceType: type, startedAt, finishedAt,
      plannedAt: time('plannedAt'), content: content.trim(), result, afterStatus,
      cost: data.get('cost') ? Number(data.get('cost')) : undefined,
    };
    const saved = await command.run(body, (key) => api.createMaintenance(body, key));
    if (saved) go('operations', { tab: 'history', deviceId: device.deviceId, recorded: saved.maintenanceCode });
  }
  return <Modal title="登记维护" open onCancel={() => { if (!command.busy) dismiss(); }} okText="保存维护记录"
    okButtonProps={{ form: 'maintenance-entry', htmlType: 'submit' }} confirmLoading={command.busy} cancelText="返回"
    maskClosable={!command.busy} keyboard={!command.busy}>
    <p>{device.deviceName} · 维护人 {personName}</p>
    <form id="maintenance-entry" onSubmit={(event) => { event.preventDefault(); void submit(event.currentTarget); }}>
      <fieldset className="domain-form" disabled={command.busy}>
        <div className="domain-form-grid">
          <label className="domain-field">维护类型<select value={type} onChange={(event) => setType(event.target.value as MaintenanceType)}>
            {Object.entries(maintenanceTypes).map(([key, label]) => <option value={key} key={key}>{label}</option>)}
          </select></label>
          <label className="domain-field">开始时间（UTC）<Input type="datetime-local" name="startedAt" defaultValue={new Date().toISOString().slice(0, 16)} required /></label>
          <label className="domain-field">维护结果<select name="result" required defaultValue="">
            <option value="">请选择</option>
            {Object.entries(outcomes).map(([key, label]) => <option value={key} key={key}>{label}</option>)}
          </select></label>
          <label className="domain-field">{type === 'REPLACE' ? '更换后状态（必填）' : '维护后状态（选填）'}<select name="afterStatus" required={type === 'REPLACE'} defaultValue="">
            <option value="">请选择</option>
            {Object.entries(runStatuses).map(([key, label]) => <option value={key} key={key}>{label}</option>)}
          </select></label>
        </div>
        <div className="domain-toolbar"><span>处理内容</span>
          <Button size="small" onClick={() => setContent((current) => current.trim() ? current : templates[type])} disabled={Boolean(content.trim())}>套用{maintenanceTypes[type]}模板</Button>
        </div>
        <Input.TextArea aria-label="处理内容" value={content} rows={4} maxLength={500} required showCount onChange={(event) => setContent(event.target.value)} />
        <details className="domain-advanced">
          <summary>补充时间与费用</summary>
          <div className="domain-form-grid">
            <label className="domain-field">结束时间（UTC）<Input type="datetime-local" name="finishedAt" /></label>
            <label className="domain-field">计划时间（UTC）<Input type="datetime-local" name="plannedAt" /></label>
            <label className="domain-field">费用（元）<Input type="number" min="0" step="0.01" name="cost" /></label>
          </div>
        </details>
      </fieldset>
    </form>
    {validation && <Alert className="operation-feedback" type="error" showIcon message={validation} />}
    <CommandError error={command.error} />
  </Modal>;
}

export default function Operations({ params, account }: { params: Params; account: AccountProfile }) {
  const active = params.tab === 'offline' || params.tab === 'history' ? params.tab : 'devices';
  return <>
    <Heading title="设备运维">查看设备运行情况、离线清单和现场维护履历。</Heading>
    <DomainTabs view="operations" active={active} tabs={tabs} />
    {active === 'offline' ? <Offline /> : active === 'history' ? <History params={params} /> :
      params.deviceId ? <DeviceTimeline params={params} id={params.deviceId} account={account} /> : <DeviceList params={params} />}
  </>;
}
