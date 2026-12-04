import { Alert, Button } from 'antd';
import type { ReactNode } from 'react';
import { ApiError } from '../api/client';
import { go, href, type Params, type View } from '../navigation';
import { readFilters } from '../query';

export function DomainTabs({ view, active, tabs, params }: {
  view: View;
  active: string;
  tabs: ReadonlyArray<readonly [string, string]>;
  params?: Params;
}) {
  return (
    <nav className="tabs domain-tabs" aria-label="模块视图">
      {tabs.map(([key, label]) => (
        <a key={key} href={href(view, { ...params, tab: key })}
          aria-current={active === key ? 'page' : undefined}>{label}</a>
      ))}
    </nav>
  );
}

export function DomainFilters({ view, defaults, pinned, children }: {
  view: View;
  defaults: Params;
  pinned?: Params;
  children: ReactNode;
}) {
  return (
    <form className="filters domain-filters" onSubmit={(event) => {
      event.preventDefault();
      const filters = readFilters(event.currentTarget);
      if (filters) go(view, { ...defaults, ...pinned, ...filters });
    }}>
      {children}
      <Button type="primary" htmlType="submit">查询</Button>
      <Button htmlType="reset" onClick={() => go(view, defaults)}>重置</Button>
    </form>
  );
}

export function SelectField({ label, name, value, options, all = '全部' }: {
  label: string;
  name: string;
  value?: string;
  options: Record<string, string>;
  all?: string;
}) {
  return (
    <label>{label}
      <select name={name} defaultValue={value ?? ''}>
        <option value="">{all}</option>
        {Object.entries(options).map(([key, name]) => <option key={key} value={key}>{name}</option>)}
      </select>
    </label>
  );
}

export function UtcTime({ value }: { value?: string | null }) {
  if (!value) return <>—</>;
  return <time dateTime={value}>{value.replace('T', ' ').replace(/(?:\.\d+)?Z$/, '')}</time>;
}

export function displayNumber(value?: number | null, unit = '') {
  return value == null ? '—' : value.toLocaleString('zh-CN', { maximumFractionDigits: 4 }) + unit;
}

export function CommandError({ error, retry }: { error?: Error; retry?: () => void }) {
  if (!error) return null;
  const details = error instanceof ApiError ? [error.code, error.traceId].filter(Boolean).join(' · ') : undefined;
  return (
    <Alert className="operation-feedback" showIcon type="error" message={error.message} description={details}
      action={error instanceof ApiError && error.status === 409 && retry
        ? <Button size="small" onClick={retry}>刷新状态</Button> : undefined} />
  );
}

