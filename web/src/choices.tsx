import { useCallback } from 'react';
import { api } from './api/client';
import type { PageResult } from './api/types';
import { Result, useQuery } from './query';

async function choices<T>(
  read: (page: number) => Promise<PageResult<T>>,
  option: (item: T) => { id: string; name: string },
) {
  const first = await read(1);
  const options = first.items.map(option);
  for (let page = 2; page <= Math.ceil(first.total / first.size); page++) {
    const next = await read(page);
    options.push(...next.items.map(option));
  }
  return options;
}
export function regionChoices(signal: AbortSignal) {
  return choices(
    (page) => api.regions({ page, size: 100 }, signal),
    (region) => ({ id: region.regionId, name: region.regionName }),
  );
}
export function NamedFilter({
  kind,
  value,
  onChange,
  label,
  emptyLabel,
}: {
  kind: 'region' | 'template';
  value?: string;
  onChange?: (value: string) => void;
  label?: string;
  emptyLabel?: string;
}) {
  const regions = kind === 'region';
  const field = regions ? 'regionId' : 'templateId';
  const state = useQuery(
    useCallback(
      (signal: AbortSignal) =>
        regions
          ? regionChoices(signal)
          : choices(
              (page) => api.templates({ page, size: 100, activeOnly: false }, signal),
              (t) => ({ id: t.templateId, name: t.templateName }),
            ),
      [regions],
    ),
  );
  return (
    <div>
      {!state.data && <input type="hidden" name={field} value={value ?? ''} />}
      <Result state={state}>
        {(items) => (
          <label>
            {label ?? (regions ? '管护片区' : '报表名称')}
            <select name={field} defaultValue={value ?? ''} onChange={(e) => onChange?.(e.target.value)}>
              <option value="">{emptyLabel ?? (regions ? '全部可见片区' : '全部报表')}</option>
              {value && !items.some((item) => item.id === value) && (
                <option value={value}>当前筛选项（已不可选）</option>
              )}
              {items.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </Result>
    </div>
  );
}
