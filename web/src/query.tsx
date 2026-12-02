import { useEffect, useState } from 'react';
import { Alert, Button, Empty, Input, Pagination, Skeleton } from 'antd';
import type { ReactNode } from 'react';
import { ApiError } from './api/client';
import { go, type Params, type View } from './navigation';

export function useQuery<T>(load: (signal: AbortSignal) => Promise<T>) {
  const [data, setData] = useState<T>();
  const [error, setError] = useState('');
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setError('');
    setData(undefined);
    load(controller.signal)
      .then((value) => {
        if (!controller.signal.aborted) setData(value);
      })
      .catch((err) => {
        if (controller.signal.aborted) return;
        const msg =
          err instanceof ApiError
            ? err.message + (err.traceId ? ' · ' + err.traceId : '')
            : '连接失败，请检查服务后重试';
        setError(msg);
      });
    return () => controller.abort();
  }, [load, attempt]);
  return { data, error, retry: () => setAttempt((value) => value + 1) };
}
export function Result<T>({
  state,
  children,
}: {
  state: ReturnType<typeof useQuery<T>>;
  children: (data: T) => ReactNode;
}) {
  if (state.error)
    return (
      <Alert
        showIcon
        type="error"
        message={state.error}
        action={<Button onClick={state.retry}>重试</Button>}
      />
    );
  return state.data === undefined ? (
    <Skeleton active paragraph={{ rows: 4 }} />
  ) : (
    <>{children(state.data)}</>
  );
}
export function pagination(params: Params) {
  const page = Number(params.page ?? 1);
  const size = Number(params.size ?? 10);
  return {
    page: Number.isSafeInteger(page) && page > 0 ? page : 1,
    size: [10, 20, 50, 100].includes(size) ? size : 10,
  };
}
export function Pager({ view, params, total }: { view: View; params: Params; total: number }) {
  const { page, size } = pagination(params);
  return (
    <footer className="pager">
      <span>共 {total.toLocaleString()} 条</span>
      <Pagination
        current={page}
        pageSize={size}
        total={total}
        showSizeChanger
        pageSizeOptions={[10, 20, 50, 100]}
        onChange={(p, s) =>
          go(view, { ...params, page: String(s === size ? p : 1), size: String(s) })
        }
      />
    </footer>
  );
}
export const tableLocale = {
  emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="当前条件下没有记录" />,
};
export function Heading({ title, children }: { title: string; children: ReactNode }) {
  return (
    <header className="heading">
      <h1>{title}</h1>
      <p>{children}</p>
    </header>
  );
}
export function TimeFields({ params }: { params: Params }) {
  return (
    <>
      <label>
        起始时间（UTC）
        <Input type="datetime-local" name="from" defaultValue={params.from?.slice(0, 16)} />
      </label>
      <label>
        结束时间（不含，UTC）
        <Input type="datetime-local" name="to" defaultValue={params.to?.slice(0, 16)} />
      </label>
    </>
  );
}
export function readFilters(form: HTMLFormElement): Params | null {
  const values: Params = {};
  new FormData(form).forEach((v, k) => {
    values[k] = String(v).trim();
  });
  for (const key of ['from', 'to'])
    if (values[key]) values[key] = new Date(values[key] + 'Z').toISOString();
  const end = form.elements.namedItem('to') as HTMLInputElement | null;
  if (end && values.from && values.to && values.from >= values.to) {
    end.setCustomValidity('结束时间须晚于起始时间');
    end.reportValidity();
    end.setCustomValidity('');
    return null;
  }
  return values;
}
