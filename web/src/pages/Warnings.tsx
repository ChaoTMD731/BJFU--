import { useCallback, useState } from 'react';
import { Alert, Button, Input, Modal, Table, Tag } from 'antd';
import { api } from '../api/client';
import type { WarnDetail, WarnNotification, WarnRecord, WarnRule } from '../api/domainTypes';
import type { AccountProfile } from '../auth';
import { NamedFilter } from '../choices';
import { href, type Params } from '../navigation';
import { Heading, Pager, Result, pagination, tableLocale, TimeFields, useQuery } from '../query';
import { CommandError, DomainFilters, DomainTabs, SelectField, UtcTime } from './DomainControls';
import { FeedbackReview } from './Feedback';
import { useCommand } from './useCommand';

const hazards: Record<string, string> = { FIRE: '火险', DROUGHT: '干旱', PEST: '病虫害' };
const levels: Record<string, string> = { GENERAL: '一般', MODERATE: '较重', SEVERE: '严重', CRITICAL: '特别严重' };
const statuses: Record<string, string> = { PENDING: '待处理', PROCESSING: '处理中', CLOSED: '已结案' };
const delivery: Record<string, string> = { PENDING: '待发送', SENT: '已发送', ACKED: '已确认', FAILED: '发送失败' };
const metrics: Record<string, string> = { TEMP: '温度', HUMIDITY: '湿度', SOIL_MOISTURE: '土壤湿度', WIND_SPEED: '风速', RAINFALL: '降水' };
const comparisons: Record<string, string> = { GE: '≥', LE: '≤', GT: '>', LT: '<', EQ: '=' };
const tabs = [['records', '预警记录'], ['rules', '触发规则']] as const;

function RecordList({ params }: { params: Params }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.warnRecords({
    ...pagination(params), regionId: params.regionId, warnLevel: params.warnLevel,
    handleStatus: params.handleStatus, from: params.from, to: params.to,
  }, signal), [params]));
  return <>
    <DomainFilters view="warnings" defaults={{ tab: 'records' }}>
      <NamedFilter kind="region" value={params.regionId} />
      <SelectField label="预警级别" name="warnLevel" value={params.warnLevel} options={levels} />
      <SelectField label="处置状态" name="handleStatus" value={params.handleStatus} options={statuses} />
      <TimeFields params={params} />
    </DomainFilters>
    <Result state={state}>{(data) => <>
      <Table<WarnRecord> rowKey="warnId" dataSource={data.items} pagination={false} locale={tableLocale} scroll={{ x: 730 }} columns={[
        { title: '预警', render: (_, row) => <><a href={href('warnings', { ...params, warnId: row.warnId })}>{hazards[row.hazardType] ?? row.hazardType}</a><small>{row.warnCode}</small></> },
        { title: '管护片区', dataIndex: 'regionName' },
        { title: '预警级别', render: (_, row) => <Tag color={row.warnLevel === 'CRITICAL' || row.warnLevel === 'SEVERE' ? 'volcano' : 'gold'}>{levels[row.warnLevel] ?? row.warnLevel}</Tag> },
        { title: '处置状态', render: (_, row) => statuses[row.handleStatus] ?? row.handleStatus },
        { title: '触发时间（UTC）', render: (_, row) => <UtcTime value={row.triggeredAt} /> },
      ]} />
      <Pager view="warnings" params={params} total={data.total} />
    </>}</Result>
  </>;
}

function Rules({ params }: { params: Params }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.warnRules({
    ...pagination(params), hazardType: params.hazardType, isActive: params.isActive,
  }, signal), [params]));
  return <>
    <DomainFilters view="warnings" defaults={{ tab: 'rules' }}>
      <SelectField label="灾害类型" name="hazardType" value={params.hazardType} options={hazards} />
      <SelectField label="规则状态" name="isActive" value={params.isActive} options={{ true: '已启用', false: '已停用' }} />
    </DomainFilters>
    <Result state={state}>{(data) => <>
      <Table<WarnRule> rowKey="ruleId" dataSource={data.items} pagination={false} locale={tableLocale} scroll={{ x: 580 }} columns={[
        { title: '规则', render: (_, row) => <><strong>{row.ruleName}</strong><small>{row.ruleCode}</small></> },
        { title: '预警级别', render: (_, row) => levels[row.warnLevel] ?? row.warnLevel },
        { title: '触发条件', render: (_, row) => row.conditionText || row.description || '—' },
        { title: '状态', render: (_, row) => row.isActive ? '已启用' : '已停用' },
      ]} />
      <Pager view="warnings" params={params} total={data.total} />
    </>}</Result>
  </>;
}

function WarningDetail({ id, account }: { id: string; account: AccountProfile }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.warnDetail(id, signal), [id]));
  const notifications = useQuery(useCallback((signal: AbortSignal) => api.warnNotifications(id, signal), [id]));
  const command = useCommand();
  const [updated, setUpdated] = useState<WarnDetail>();
  const [closing, setClosing] = useState(false);
  const [reason, setReason] = useState('');
  const [feedback, setFeedback] = useState('');

  async function handle(handleStatus: 'PROCESSING' | 'CLOSED') {
    if (!account.personId) return;
    const body = { handleStatus, handlerId: account.personId,
      handleResult: handleStatus === 'CLOSED' ? reason.trim() : undefined };
    const result = await command.run(body, (key) => api.handleWarning(id, body, key));
    if (result) {
      setUpdated(result);
      setClosing(false);
      setFeedback(handleStatus === 'CLOSED' ? '预警已结案。' : '已接警，状态更新为处理中。');
    }
  }

  function refresh() {
    command.clearError();
    setUpdated(undefined);
    setClosing(false);
    setFeedback('');
    state.retry();
  }

  return <Result state={state}>{(initial) => {
    const row = updated ?? initial;
    const conditions = row.rule?.conditions ?? [];
    const canHandle = row.actions?.includes('handle') && account.personId;
    const canClose = row.actions?.includes('close') && account.personId;
    return <>
      <section className="domain-panel">
        <div className="domain-toolbar">
          <div><h2>{hazards[row.hazardType] ?? row.hazardType} · {row.regionName}</h2><p>{row.warnCode}</p></div>
          <Tag color={row.handleStatus === 'CLOSED' ? 'default' : 'volcano'}>{statuses[row.handleStatus] ?? row.handleStatus}</Tag>
        </div>
        <p>{row.content || '—'}</p>
        <dl className="domain-facts">
          <div><dt>预警级别</dt><dd>{levels[row.warnLevel] ?? row.warnLevel}</dd></div>
          <div><dt>触发时间（UTC）</dt><dd><UtcTime value={row.triggeredAt} /></dd></div>
          <div><dt>处理人</dt><dd>{row.handlerName || '—'}</dd></div>
          <div><dt>最近处置（UTC）</dt><dd><UtcTime value={row.handledAt} /></dd></div>
          <div><dt>通知已确认</dt><dd>{row.notifyAcked} / {row.notifyTotal}</dd></div>
        </dl>
        {row.handleResult && <p><b>处置结果</b>　{row.handleResult}</p>}
        {feedback && <Alert className="operation-feedback" type="success" showIcon message={feedback} />}
        {closing ? null : <CommandError error={command.error} retry={refresh} />}
        {(canHandle || canClose) && <div className="domain-actions">
          {canHandle && <Button type="primary" loading={command.busy && !closing} disabled={closing} onClick={() => void handle('PROCESSING')}>接警</Button>}
          {canClose && <Button type={canHandle ? 'default' : 'primary'} disabled={command.busy} onClick={() => { command.clearError(); setClosing(true); }}>填写结果并结案</Button>}
        </div>}
      </section>
      <section className="domain-panel">
        <h2>触发依据</h2>
        {row.rule && <p>{row.rule.ruleName}</p>}
        <dl className="domain-facts">
          {Object.entries(row.triggerSnapshot ?? {}).map(([metric, value]) => <div key={metric}>
            <dt>{metrics[metric] ?? metric}</dt><dd>{typeof value === 'number' ? value : '—'} {conditions.find((c) => c.metricType === metric)?.unit}</dd>
          </div>)}
        </dl>
        {conditions.length > 0 && <ul>{conditions.map((c) => <li key={c.seqNo}>
          {metrics[c.metricType] ?? c.metricType} {comparisons[c.comparator] ?? c.comparator} {c.thresholdValue} {c.unit}
          {c.logicOp === 'OR' ? '（满足其一）' : ''}
        </li>)}</ul>}
      </section>
      <section className="domain-panel">
        <h2>通知记录</h2>
        <Result state={notifications}>{(data) => <Table<WarnNotification> size="small" rowKey="notifyId" dataSource={data.items}
          pagination={false} locale={tableLocale} scroll={{ x: 540 }} columns={[
            { title: '接收人', dataIndex: 'personName' },
            { title: '送达渠道', render: (_, n) => ({ SMS: '短信', SYSTEM: '系统通知' })[n.channel] ?? n.channel },
            { title: '状态', render: (_, n) => delivery[n.recvStatus] ?? n.recvStatus },
            { title: '确认时间（UTC）', render: (_, n) => <UtcTime value={n.ackAt} /> },
          ]} />}</Result>
      </section>
      <Modal title="填写处置结果" open={closing} onCancel={() => { if (!command.busy) { setClosing(false); command.clearError(); } }}
        onOk={() => void handle('CLOSED')} okText="确认结案" cancelText="返回" confirmLoading={command.busy}
        okButtonProps={{ disabled: reason.trim().length < 2 }} maskClosable={!command.busy} keyboard={!command.busy}>
        <div className="domain-actions">
          <Button size="small" onClick={() => setReason('现场已处置，复核后风险已解除。')}>现场已处置</Button>
          <Button size="small" onClick={() => setReason('现场复核为误报，已完成核实记录。')}>误报，已核实</Button>
        </div>
        <label className="domain-field">处置结果<Input.TextArea value={reason} onChange={(event) => setReason(event.target.value)} maxLength={255} rows={4} showCount disabled={command.busy} /></label>
        <CommandError error={command.error} retry={refresh} />
      </Modal>
    </>;
  }}</Result>;
}

export default function Warnings({ params, account }: { params: Params; account: AccountProfile }) {
  const { warnId, ...listParams } = params;
  const canReview = account.roles.includes('DATA_ADMIN');
  const availableTabs = canReview ? [...tabs, ['feedback', '公众反馈核实'] as const] : tabs;
  const active = availableTabs.find(([key]) => key === params.tab)?.[0] ?? 'records';
  return <>
    <Heading title="灾害预警">查看触发依据、通知送达和现场处置进度。</Heading>
    {warnId ? <>
      <a className="domain-back" href={href('warnings', listParams)}>← 返回预警记录</a>
      <WarningDetail id={warnId} account={account} />
    </> : <>
      <DomainTabs view="warnings" active={active} tabs={availableTabs} />
      {active === 'rules' ? <Rules params={params} /> : active === 'feedback'
        ? <FeedbackReview params={params} /> : <RecordList params={params} />}
    </>}
  </>;
}
