import { useRef, useState } from 'react';
import { ApiError } from '../api/client';

function newKey() {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID();
  // 随机请求键也要适用于演示时使用的 HTTP 局域网地址。
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('');
  return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-');
}

export function useCommand() {
  const inFlight = useRef(false);
  const last = useRef<{ payload: string; key: string }>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | Error>();

  async function run<T>(body: object, send: (key: string) => Promise<T>,
    unknownErrorMessage = '连接失败，可重试本次提交。'): Promise<T | undefined> {
    if (inFlight.current) return;
    const payload = JSON.stringify(body);
    if (last.current?.payload !== payload) {
      last.current = { payload, key: newKey() };
    }
    inFlight.current = true;
    setBusy(true);
    setError(undefined);
    try {
      const result = await send(last.current.key);
      last.current = undefined;
      return result;
    } catch (cause) {
      setError(cause instanceof ApiError ? cause : new Error(unknownErrorMessage));
    } finally {
      inFlight.current = false;
      setBusy(false);
    }
  }

  return { busy, error, clearError: () => setError(undefined), run };
}
