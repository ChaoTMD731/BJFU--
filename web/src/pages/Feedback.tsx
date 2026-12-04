import { useCallback, useState } from 'react';
import { Alert, Button, Input, Modal, Table, Tag } from 'antd';
import { api } from '../api/client';
import type { FeedbackDecision, FeedbackInput, FeedbackItem, FeedbackStatus, FeedbackType } from '../api/domainTypes';
import type { AccountProfile } from '../auth';
import { NamedFilter } from '../choices';
import { go, href, type Params } from '../navigation';
import { Heading, Pager, pagination, Result, tableLocale, useQuery } from '../query';
import { CommandError, DomainFilters, DomainTabs, SelectField, UtcTime } from './DomainControls';
import { useCommand } from './useCommand';

const types: Record<FeedbackType, string> = { FIRE: '疑似火情', PEST: '病虫害', ILLEGAL: '违规行为', OTHER: '其他情况' };
const statuses: Record<FeedbackStatus, string> = { PENDING: '待核实', ACCEPTED: '已采纳', REJECTED: '已退回', CONVERTED: '已转办' };
const publicTabs = [['submit', '提交反馈'], ['receipts', '我的回执']] as const;

interface Receipt {
  reportId: string;
  reportCode: string;
}

function recentReceipts(accountId: string): Receipt[] {
  try {
    const values: unknown = JSON.parse(localStorage.getItem('lincao.receipts.' + accountId) ?? '[]');
    return Array.isArray(values) ? values.filter((row) => row &&
      typeof row.reportId === 'string' && /^\d+$/.test(row.reportId) && typeof row.reportCode === 'string').slice(0, 6) : [];
  } catch {
    return [];
  }
}

function rememberReceipt(accountId: string, { reportId, reportCode }: Receipt) {
  const entries = recentReceipts(accountId).filter((entry) => entry.reportId !== reportId);
  try {
    localStorage.setItem('lincao.receipts.' + accountId, JSON.stringify([{ reportId, reportCode }, ...entries].slice(0, 6)));
  } catch {
    // 回执始终随提交结果显示，存储受限时仍可记下查询号。
  }
}

function SubmitFeedback({ accountId }: { accountId: string }) {
  const command = useCommand();
  const [validation, setValidation] = useState('');
  async function submit(form: HTMLFormElement) {
    const data = new FormData(form);
    const get = (field: string) => String(data.get(field) ?? '').trim();
    const description = get('description');
    const longitude = get('longitude');
    const latitude = get('latitude');
    if (!description) {
      setValidation('请描述你看到的异常情况。');
      return;
    }
    if (Boolean(longitude) !== Boolean(latitude)) {
      setValidation('填写位置时请同时提供经度和纬度。');
      return;
    }
    setValidation('');
    const body: FeedbackInput = {
      reportType: get('reportType') as FeedbackType, description,
      regionId: get('regionId') || undefined, reporterName: get('reporterName') || undefined,
      reporterPhone: get('reporterPhone') || undefined,
      longitude: longitude ? Number(longitude) : undefined, latitude: latitude ? Number(latitude) : undefined,
    };
    const result = await command.run(body, () => api.submitFeedback(body), '连接中断，提交结果未确认。请先联系管理员核对，避免重复提交。');
    if (result) {
      rememberReceipt(accountId, result);
      go('feedback', { tab: 'receipts', reportId: result.reportId });
    }
  }
  return <section className="domain-panel feedback-form">
    <form onSubmit={(event) => { event.preventDefault(); void submit(event.currentTarget); }}>
      <fieldset className="domain-form" disabled={command.busy}>
        <div className="domain-form-grid">
          <label className="domain-field">异常类型<select name="reportType" required defaultValue="">
            <option value="">请选择</option>
            {Object.entries(types).map(([key, text]) => <option value={key} key={key}>{text}</option>)}
          </select></label>
          <div className="domain-field"><NamedFilter kind="region" label="发现片区（选填）" emptyLabel="不确定片区" /></div>
        </div>
        <label className="domain-field">情况描述<Input.TextArea name="description" rows={4} maxLength={500}
          required showCount placeholder="写下你看到的情况，例如哪里出现烟雾、何时发现。" /></label>
        <details className="domain-advanced">
          <summary>补充联系方式或位置（选填）</summary>
          <div className="domain-form-grid">
            <label className="domain-field">联系人<Input name="reporterName" maxLength={32} /></label>
            <label className="domain-field">联系电话<Input name="reporterPhone" type="tel" maxLength={20} /></label>
            <label className="domain-field">经度<Input name="longitude" type="number" step="any" min="-180" max="180" /></label>
            <label className="domain-field">纬度<Input name="latitude" type="number" step="any" min="-90" max="90" /></label>
          </div>
        </details>
        {validation && <Alert className="operation-feedback" type="error" showIcon message={validation} />}
        <CommandError error={command.error} />
        <Button type="primary" htmlType="submit" loading={command.busy}>提交反馈</Button>
      </fieldset>
    </form>
  </section>;
}

function ReceiptLookup({ accountId }: { accountId: string }) {
  const recent = recentReceipts(accountId);
  return <section className="domain-panel feedback-form">
    {recent.length > 0 && <>
      <h2>最近提交</h2>
      <ul className="receipt-list">{recent.map((entry) => <li key={entry.reportId}>
        <a href={href('feedback', { tab: 'receipts', reportId: entry.reportId })}>{entry.reportCode}</a>
      </li>)}</ul>
    </>}
    <form className="domain-actions" onSubmit={(event) => {
      event.preventDefault();
      const reportId = String(new FormData(event.currentTarget).get('reportId') ?? '').trim();
      if (/^\d{1,19}$/.test(reportId)) go('feedback', { tab: 'receipts', reportId });
    }}>
      <label className="domain-field">回执查询号<Input name="reportId" inputMode="numeric" pattern="[0-9]{1,19}"
        maxLength={19} required placeholder="输入提交后显示的数字查询号" /></label>
      <Button htmlType="submit">查询回执</Button>
    </form>
  </section>;
}

function FeedbackBadge({ status }: { status: FeedbackStatus }) {
  const color = status === 'ACCEPTED' ? 'green' : status === 'PENDING' ? 'gold' : 'default';
  return <Tag color={color}>{statuses[status] ?? status}</Tag>;
}

function FeedbackDetail({ id, isReviewer }: { id: string; isReviewer?: boolean }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.feedbackDetail(id, signal), [id]));
  const command = useCommand();
  const [updated, setUpdated] = useState<FeedbackItem>();
  const [decision, setDecision] = useState<FeedbackDecision>();
  const [reason, setReason] = useState('');

  async function review() {
    if (!decision) return;
    const body = { decision, reason: reason.trim() || undefined };
    const data = await command.run(body, () => api.reviewFeedback(id, body), '连接中断，核实结果未确认。请刷新状态后再操作。');
    if (data) {
      setUpdated(data);
      setDecision(undefined);
    }
  }
  function refresh() {
    setDecision(undefined);
    setUpdated(undefined);
    command.clearError();
    state.retry();
  }
  function choose(value: FeedbackDecision) {
    setReason('');
    command.clearError();
    setDecision(value);
  }

  return <Result state={state}>{(original) => {
    const row = updated ?? original;
    return <section className="domain-panel feedback-form">
      <div className="domain-toolbar">
        <div><h2>{types[row.reportType] ?? row.reportType}</h2><p>{row.reportCode}</p></div>
        <FeedbackBadge status={row.reportStatus} />
      </div>
      <p className="domain-content-cell">{row.description}</p>
      <dl className="domain-facts">
        <div><dt>发现片区</dt><dd>{row.regionName || '未填写'}</dd></div>
        <div><dt>提交时间（UTC）</dt><dd><UtcTime value={row.createdAt} /></dd></div>
        {!isReviewer && <div><dt>回执查询号</dt><dd><code>{row.reportId}</code></dd></div>}
        {isReviewer && <div><dt>联系人</dt><dd>{row.reporterName || '匿名'}{row.reporterPhone ? ' · ' + row.reporterPhone : ''}</dd></div>}
        {isReviewer && row.longitude != null && row.latitude != null &&
          <div><dt>位置（经度、纬度）</dt><dd>{row.longitude}°，{row.latitude}°</dd></div>}
        {row.reviewedAt && <div><dt>核实时间（UTC）</dt><dd><UtcTime value={row.reviewedAt} /></dd></div>}
        {isReviewer && row.reviewedByName && <div><dt>核实人</dt><dd>{row.reviewedByName}</dd></div>}
      </dl>
      {row.reviewNote && <p><b>核实说明</b>　{row.reviewNote}</p>}
      {!isReviewer && row.reportStatus === 'PENDING' &&
        <Alert type="info" showIcon message="反馈已收到，请保留回执查询号以便查询核实结果。" />}
      {isReviewer && Boolean(row.actions?.length) && <div className="domain-actions">
        {row.actions.includes('accept') && <Button type="primary" onClick={() => choose('ACCEPT')}>采纳反馈</Button>}
        {row.actions.includes('reject') && <Button onClick={() => choose('REJECT')}>退回反馈</Button>}
      </div>}
      {isReviewer && <Modal title={decision === 'ACCEPT' ? '采纳反馈' : '退回反馈'} open={Boolean(decision)}
        onCancel={() => { if (!command.busy) setDecision(undefined); }}
        onOk={() => void review()} okText={decision === 'ACCEPT' ? '确认采纳' : '确认退回'} cancelText="返回"
        confirmLoading={command.busy} maskClosable={!command.busy} keyboard={!command.busy}
        okButtonProps={{ disabled: decision === 'REJECT' && !reason.trim() }}>
        <label className="domain-field">{decision === 'REJECT' ? '退回原因（必填）' : '核实说明（选填）'}
          <Input.TextArea value={reason} maxLength={255} rows={3} disabled={command.busy} onChange={(event) => setReason(event.target.value)} />
        </label>
        <CommandError error={command.error} retry={refresh} />
      </Modal>}
    </section>;
  }}</Result>;
}

function Queue({ params }: { params: Params }) {
  const state = useQuery(useCallback((signal: AbortSignal) => api.feedbackQueue({
    ...pagination(params), reportStatus: params.reportStatus, reportType: params.reportType,
  }, signal), [params]));
  return <>
    <DomainFilters view="warnings" defaults={{ tab: 'feedback' }}>
      <SelectField name="reportStatus" label="核实状态" value={params.reportStatus}
        options={{ ACCEPTED: statuses.ACCEPTED, REJECTED: statuses.REJECTED, CONVERTED: statuses.CONVERTED }} all="待核实" />
      <SelectField name="reportType" label="异常类型" value={params.reportType} options={types} />
    </DomainFilters>
    <Result state={state}>{(data) => <>
      <Table<FeedbackItem> rowKey="reportId" dataSource={data.items} pagination={false} locale={tableLocale} scroll={{ x: 720 }} columns={[
        { title: '反馈编号', render: (_, row) => <a href={href('warnings', { ...params, reportId: row.reportId })}>{row.reportCode}</a> },
        { title: '异常类型', render: (_, row) => types[row.reportType] ?? row.reportType },
        { title: '发现片区', render: (_, row) => row.regionName || '未填写' },
        { title: '核实状态', render: (_, row) => <FeedbackBadge status={row.reportStatus} /> },
        { title: '提交时间（UTC）', render: (_, row) => <UtcTime value={row.createdAt} /> },
      ]} />
      <Pager view="warnings" params={params} total={data.total} />
    </>}</Result>
  </>;
}

export function FeedbackReview({ params }: { params: Params }) {
  const { reportId, ...filters } = params;
  if (!reportId) return <Queue params={params} />;
  return <>
    <a className="domain-back" href={href('warnings', filters)}>← 返回反馈队列</a>
    <FeedbackDetail id={reportId} isReviewer />
  </>;
}

export default function Feedback({ params, account }: { params: Params; account: AccountProfile }) {
  const active = params.tab === 'receipts' ? 'receipts' : 'submit';
  return <>
    <Heading title="公众反馈">提交在管护片区发现的异常情况，并用回执查看核实结果。</Heading>
    <DomainTabs view="feedback" active={active} tabs={publicTabs} />
    {active === 'submit' ? <SubmitFeedback accountId={account.accountId} /> :
      params.reportId ? <>
        <a className="domain-back" href={href('feedback', { tab: 'receipts' })}>← 返回我的回执</a>
        <FeedbackDetail id={params.reportId} />
      </> : <ReceiptLookup accountId={account.accountId} />}
  </>;
}
