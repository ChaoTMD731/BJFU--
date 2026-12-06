import { useCallback, useMemo, useState } from 'react';
import { Alert, Button, Input, Modal, Table, Tag } from 'antd';
import { api } from '../api/client';
import type {
  ChangeKind, GrowthStatus, RegionStock, ResourceApplication, ResourceApplicationDetail, ResourceApplicationItem,
  ResourceChange, ResourceItem, ReviewDecision,
} from '../api/domainTypes';
import type { AccountProfile } from '../auth';
import { NamedFilter, regionChoices } from '../choices';
import { go, href, type Params } from '../navigation';
import { Heading, Pager, Result, pagination, tableLocale, TimeFields, useQuery } from '../query';
import { CommandError, displayNumber, DomainFilters, DomainTabs, SelectField, UtcTime } from './DomainControls';
import { useCommand } from './useCommand';

const growthLabels: Record<GrowthStatus, string> = { SEEDLING: '幼苗期', GROWING: '成长期', MATURE: '成熟期' };
const types = { TREE: '林木', GRASS: '草地' };
const changeKinds: Record<ChangeKind, string> = { INCREASE: '增加', DECREASE: '减少', MIGRATE: '迁区', STATUS_UPDATE: '生长状态调整' };
const requestLabels = { PENDING_REVIEW: '待审核', APPROVED: '已生效', REJECTED: '已退回' };
const steps: Partial<Record<GrowthStatus, GrowthStatus>> = { SEEDLING: 'GROWING', GROWING: 'MATURE' };

function Ledger({ params, canSubmit }: { params: Params; canSubmit: boolean }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.resources({
    ...pagination(params), regionId: params.regionId, resourceType: params.resourceType,
    growthStatus: params.growthStatus, keyword: params.keyword,
  }, signal), [params]));
  const regions = useQuery(regionChoices);
  const names = useMemo(() => new Map(regions.data?.map((row) => [row.id, row.name])), [regions.data]);
  const [selected, setSelected] = useState<ResourceItem[]>([]);
  const [composing, setComposing] = useState(false);
  const anchor = selected[0];
  const growthStatus = anchor ? steps[anchor.growthStatus] : undefined;
  const selectionTitle = selected.length
    ? `已选 ${selected.length} 条 · ${growthLabels[anchor.growthStatus]} → ${growthStatus ? growthLabels[growthStatus] : '—'}`
    : '勾选同一组织、同一生长阶段的资源后申请调整。';

  return <>
    <DomainFilters view="resources" defaults={{ tab: 'ledger' }}>
      <NamedFilter kind="region" value={params.regionId} />
      <SelectField name="resourceType" label="资源类型" value={params.resourceType} options={types} />
      <SelectField name="growthStatus" label="生长状态" value={params.growthStatus} options={growthLabels} />
      <label>品种或编号<Input name="keyword" defaultValue={params.keyword} maxLength={64} /></label>
    </DomainFilters>
    {canSubmit && <div className="domain-toolbar domain-selection">
      <span aria-live="polite">{selectionTitle}</span>
      <div className="domain-actions">
        {anchor && <Button onClick={() => setSelected([])}>清除选择</Button>}
        <Button type="primary" disabled={!growthStatus} onClick={() => setComposing(true)}>申请调整</Button>
      </div>
    </div>}
    <Result state={state}>{(data) => <>
      <Table<ResourceItem> rowKey="resourceId" dataSource={data.items} pagination={false} locale={tableLocale} scroll={{ x: 730 }}
        rowSelection={canSubmit ? {
          selectedRowKeys: selected.map((row) => row.resourceId),
          hideSelectAll: true,
          onChange: (_, rows) => setSelected(rows),
          getCheckboxProps: (row) => ({
            disabled: !steps[row.growthStatus] || Boolean(anchor &&
              (anchor.growthStatus !== row.growthStatus || anchor.orgId !== row.orgId)),
            'aria-label': '选择 ' + row.resourceCode,
          }),
        } : undefined}
        columns={[
          { title: '资源', render: (_, row) => <><strong>{row.speciesName}</strong><small>{row.resourceCode}</small></> },
          { title: '管护片区', render: (_, row) => names.get(row.regionId) ?? '—' },
          { title: '类型', render: (_, row) => types[row.resourceType] ?? row.resourceType },
          { title: '数量 / 面积', render: (_, row) => row.resourceType === 'TREE' ? displayNumber(row.quantity, ' 棵') : displayNumber(row.areaHa, ' 公顷') },
          { title: '生长状态', render: (_, row) => growthLabels[row.growthStatus] ?? row.growthStatus },
          { title: '变动', render: (_, row) => <a href={href('resources', { tab: 'changes', resourceId: row.resourceId, resourceCode: row.resourceCode })}>查看流水</a> },
        ]} />
      <Pager view="resources" params={params} total={data.total} />
    </>}</Result>
    {composing && growthStatus && <ApplicationForm rows={selected} target={growthStatus} dismiss={() => setComposing(false)} />}
  </>;
}

function ApplicationForm({ rows, target, dismiss }: { rows: ResourceItem[]; target: GrowthStatus; dismiss: () => void }) {
  const [reason, setReason] = useState('');
  const command = useCommand();
  async function submit() {
    const body = { resourceIds: rows.map((row) => row.resourceId), growthStatus: target, reason: reason.trim() };
    const result = await command.run(body, (key) => api.submitResourceApplication(body, key));
    if (result) go('resources', { tab: 'mine', requestId: result.summary.requestId });
  }
  return <Modal title="提交生长状态调整" open onCancel={() => { if (!command.busy) dismiss(); }}
    onOk={() => void submit()} okText="提交审核" cancelText="返回" confirmLoading={command.busy}
    maskClosable={!command.busy} keyboard={!command.busy} okButtonProps={{ disabled: reason.trim().length < 2 }}>
    <Alert type="info" showIcon message="数据管理员通过后，调整才会写入正式台账。" />
    <p><b>目标状态</b>　{growthLabels[target]}</p>
    <ul className="domain-preview">
      {rows.map((row) => <li key={row.resourceId}>
        {row.speciesName} · {row.resourceCode}　{growthLabels[row.growthStatus]} → {growthLabels[target]}
      </li>)}
    </ul>
    <label className="domain-field">变更原因<Input.TextArea rows={3} value={reason} maxLength={255}
      onChange={(event) => setReason(event.target.value)} disabled={command.busy} showCount /></label>
    <CommandError error={command.error} />
  </Modal>;
}

function Changes({ params }: { params: Params }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.resourceChanges({
    ...pagination(params), resourceId: params.resourceId, regionId: params.regionId,
    changeKind: params.changeKind, from: params.from, to: params.to,
  }, signal), [params]));
  return <>
    {params.resourceId && <p className="domain-back">资源 {params.resourceCode || params.resourceId} · <a href={href('resources', { tab: 'changes' })}>查看全部流水</a></p>}
    <DomainFilters view="resources" defaults={{ tab: 'changes', resourceId: params.resourceId ?? '', resourceCode: params.resourceCode ?? '' }}>
      <NamedFilter kind="region" label="变更后片区" value={params.regionId} />
      <SelectField name="changeKind" label="变动类型" value={params.changeKind} options={changeKinds} />
      <TimeFields params={params} />
    </DomainFilters>
    <Result state={state}>{(data) => <>
      <Table<ResourceChange> rowKey="changeId" locale={tableLocale} dataSource={data.items} pagination={false} scroll={{ x: 850 }} columns={[
        { title: '资源', render: (_, row) => <>{row.speciesName}<small>{row.resourceCode}</small></> },
        { title: '类型', render: (_, row) => changeKinds[row.changeKind ?? (row.changeType === 'UPDATE' ? 'STATUS_UPDATE' : row.changeType)] },
        { title: '变动前 → 变动后', render: (_, row) => {
          if (row.changeKind === 'MIGRATE') return `${row.regionBeforeName ?? '—'} → ${row.regionAfterName ?? '—'}`;
          if (row.changeType === 'UPDATE') return `${row.growthBefore ? growthLabels[row.growthBefore] : '—'} → ${row.growthAfter ? growthLabels[row.growthAfter] : '—'}`;
          return row.resourceType === 'TREE'
            ? `${displayNumber(row.quantityBefore, ' 棵')} → ${displayNumber(row.quantityAfter, ' 棵')}`
            : `${displayNumber(row.areaBeforeHa, ' 公顷')} → ${displayNumber(row.areaAfterHa, ' 公顷')}`;
        } },
        { title: '变动原因', dataIndex: 'changeReason' },
        { title: '生效时间（UTC）', render: (_, row) => <><UtcTime value={row.changedAt} /><small>{row.operatorName}</small></> },
      ]} />
      <Pager view="resources" params={params} total={data.total} />
    </>}</Result>
  </>;
}

function Requests({ params, inbox }: { params: Params; inbox: boolean }) {
  const tab = inbox ? 'inbox' : 'mine';
  const state = useQuery(useCallback((signal: AbortSignal) => api.resourceApplications({
    ...pagination(params), view: inbox ? 'INBOX' : 'MINE', status: params.status,
  }, signal), [params, inbox]));
  return <>
    <DomainFilters view="resources" defaults={{ tab }}>
      <SelectField name="status" label="申请状态" value={params.status} options={inbox ? {
        APPROVED: requestLabels.APPROVED, REJECTED: requestLabels.REJECTED,
      } : requestLabels} all={inbox ? '待审核' : '全部状态'} />
    </DomainFilters>
    <Result state={state}>{(data) => <>
      <Table<ResourceApplication> rowKey="requestId" locale={tableLocale} dataSource={data.items} pagination={false} scroll={{ x: 740 }} columns={[
        { title: '申请', render: (_, row) => <><a href={href('resources', { ...params, tab, requestId: row.requestId })}>{row.requestCode}</a><small>{row.itemCount} 条资源 · {growthLabels[row.growthStatus]}</small></> },
        { title: '提交人', render: (_, row) => row.submittedBy.displayName || '—' },
        { title: '变更原因', dataIndex: 'reason' },
        { title: '状态', render: (_, row) => <RequestStatus row={row} /> },
        { title: '提交时间（UTC）', render: (_, row) => <UtcTime value={row.submittedAt} /> },
      ]} />
      <Pager view="resources" params={params} total={data.total} />
    </>}</Result>
  </>;
}

function RequestStatus({ row }: { row: ResourceApplication }) {
  return <Tag color={row.status === 'APPROVED' ? 'green' : row.status === 'PENDING_REVIEW' ? 'gold' : 'default'}>{requestLabels[row.status] ?? row.status}</Tag>;
}

function RequestDetail({ id }: { id: string }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.resourceApplication(id, signal), [id]));
  const command = useCommand();
  const [updated, setUpdated] = useState<ResourceApplicationDetail>();
  const [decision, setDecision] = useState<ReviewDecision>();
  const [reason, setReason] = useState('');

  async function review(summary: ResourceApplication) {
    if (!decision) return;
    const body = { decision, version: summary.version, reason: reason.trim() || undefined };
    const data = await command.run(body, (key) => api.reviewResourceApplication(id, body, key));
    if (data) {
      setUpdated(data);
      setDecision(undefined);
    }
  }

  function refresh() {
    command.clearError();
    setDecision(undefined);
    setUpdated(undefined);
    state.retry();
  }

  return <Result state={state}>{(initial) => {
    const { summary, items } = updated ?? initial;
    return <>
      <section className="domain-panel">
        <div className="domain-toolbar"><h2>{summary.requestCode}</h2><RequestStatus row={summary} /></div>
        <p><b>变更原因</b>　{summary.reason}</p>
        <dl className="domain-facts">
          <div><dt>提交人</dt><dd>{summary.submittedBy.displayName || '—'}</dd></div>
          <div><dt>提交时间（UTC）</dt><dd><UtcTime value={summary.submittedAt} /></dd></div>
          <div><dt>审核人</dt><dd>{summary.reviewedBy?.displayName || '—'}</dd></div>
          <div><dt>审核时间（UTC）</dt><dd><UtcTime value={summary.reviewedAt} /></dd></div>
          {summary.appliedAt && <div><dt>生效时间（UTC）</dt><dd><UtcTime value={summary.appliedAt} /></dd></div>}
        </dl>
        {summary.reviewReason && <p><b>审核说明</b>　{summary.reviewReason}</p>}
        {summary.status === 'PENDING_REVIEW' && <Alert showIcon type="info" message="等待数据管理员审核，正式台账尚未变更。" />}
        {summary.status === 'APPROVED' && <Alert showIcon type="success" message={`已更新 ${summary.updated} 条资源，变动已写入流水。`} />}
        {summary.status === 'REJECTED' && <Alert showIcon type="warning" message="申请已退回，正式台账保持原状态。" />}
        {summary.actions?.length > 0 && <div className="domain-actions">
          {summary.actions.includes('approve') && <Button type="primary" onClick={() => { setReason(''); setDecision('APPROVE'); }}>审核通过</Button>}
          {summary.actions.includes('reject') && <Button onClick={() => { setReason(''); setDecision('REJECT'); }}>退回申请</Button>}
        </div>}
      </section>
      <section className="domain-panel">
        <h2>变更前后</h2>
        <Table<ResourceApplicationItem> rowKey="resourceId" size="middle" dataSource={items} pagination={false} locale={tableLocale} scroll={{ x: 540 }} columns={[
          { title: '资源', render: (_, row) => <>{row.speciesName || row.resourceCode}<small>{row.resourceCode}</small></> },
          { title: '片区', dataIndex: 'regionName' },
          { title: '变更前', render: (_, row) => growthLabels[row.beforeGrowthStatus] ?? row.beforeGrowthStatus },
          { title: '申请变更后', render: (_, row) => growthLabels[row.afterGrowthStatus] ?? row.afterGrowthStatus },
          ...(summary.status === 'APPROVED' ? [{ title: '流水', render: (_: unknown, row: ResourceApplicationItem) =>
            <a href={href('resources', { tab: 'changes', resourceId: row.resourceId, resourceCode: row.resourceCode })}>查看流水</a> }] : []),
        ]} />
      </section>
      <Modal title={decision === 'APPROVE' ? '确认通过' : '退回申请'} open={Boolean(decision)}
        onCancel={() => { if (!command.busy) { setDecision(undefined); command.clearError(); } }}
        onOk={() => void review(summary)} okText={decision === 'APPROVE' ? '通过并生效' : '确认退回'} cancelText="返回"
        confirmLoading={command.busy} maskClosable={!command.busy} keyboard={!command.busy}
        okButtonProps={{ disabled: decision === 'REJECT' && !reason.trim() }}>
        {decision === 'APPROVE' && <p>通过后将更新 {summary.itemCount} 条资源的正式台账与变动流水。</p>}
        <label className="domain-field">{decision === 'REJECT' ? '退回原因（必填）' : '审核说明（选填）'}
          <Input.TextArea rows={3} value={reason} maxLength={255} onChange={(event) => setReason(event.target.value)} disabled={command.busy} />
        </label>
        <CommandError error={command.error} retry={refresh} />
      </Modal>
    </>;
  }}</Result>;
}

function Stock() {
  const state = useQuery(useCallback((signal: AbortSignal) => api.regionStock({}, signal), []));
  return <section className="domain-panel">
    <h2>片区资源存量</h2>
    <Result state={state}>{(data) => <Table<RegionStock> rowKey="regionId" dataSource={data.items} pagination={false}
      locale={tableLocale} scroll={{ x: 560 }} columns={[
        { title: '管护片区', render: (_, row) => <a href={href('resources', { tab: 'ledger', regionId: row.regionId })}>{row.regionName}</a> },
        { title: '林木（棵）', render: (_, row) => displayNumber(row.treeQuantity) },
        { title: '草地（公顷）', render: (_, row) => displayNumber(row.grassAreaHa) },
        { title: '台账记录', render: (_, row) => displayNumber(row.resourceCount) },
      ]} />}</Result>
  </section>;
}

export default function Resources({ params, account }: { params: Params; account: AccountProfile }) {
  const auditor = account.roles.includes('DATA_ADMIN');
  const canSubmit = auditor || account.roles.includes('RANGER');
  const tabs: [string, string][] = [['ledger', '资源台账'], ['stock', '片区存量'], ['changes', '变动流水']];
  if (canSubmit) tabs.push(['mine', '我的申请']);
  if (auditor) tabs.push(['inbox', '审核工作台']);
  const active = tabs.find(([key]) => key === params.tab)?.[0] ?? 'ledger';
  const { requestId, ...listParams } = params;
  return <>
    <Heading title="资源管理">查片区资源存量、正式台账和变动记录。生长状态调整通过审核后生效。</Heading>
    {requestId ? <>
      <a className="domain-back" href={href('resources', listParams)}>← 返回申请列表</a>
      <RequestDetail id={requestId} />
    </> : <>
      <DomainTabs view="resources" active={active} tabs={tabs} />
      {active === 'stock' ? <Stock /> : active === 'changes' ? <Changes params={params} /> :
        active === 'mine' || active === 'inbox' ? <Requests params={params} inbox={active === 'inbox'} /> :
        <Ledger params={params} canSubmit={canSubmit} />}
    </>}
  </>;
}
