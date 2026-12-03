import { useEffect, useRef, useState } from 'react';
import { Button, Space } from 'antd';
import { ApiError, api } from '../api/client';
import type { RptReport } from '../api/types';

function downloadStatus(report: RptReport) {
  if (report.fileState === 'EXPIRED' || report.reportStatus === 'EXPIRED') return '报告已过期';
  if (report.fileState === 'MISSING') return '归档文件不可用';
  if (report.fileState === 'NONE' || report.reportStatus === 'FAILED') return '未生成归档';
  if (report.canDownload === undefined) return '当前服务未提供下载状态';
  return '当前角色无下载授权';
}

export function ReportActions({ report, open }: { report: RptReport; open: () => void }) {
  const request = useRef<AbortController>();
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => () => request.current?.abort(), []);

  async function download() {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setLoading(true);
    setError('');
    try {
      const { file, name } = await api.reportArchive(report.reportId, controller.signal);
      if (controller.signal.aborted) return;
      const url = URL.createObjectURL(file);
      const link = document.createElement('a');
      link.href = url;
      link.download = name;
      document.body.append(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (cause) {
      if (controller.signal.aborted) return;
      setError(cause instanceof ApiError ? cause.message : '下载失败，请重试');
    } finally {
      request.current = undefined;
      if (!controller.signal.aborted) setLoading(false);
    }
  }

  return (
    <Space direction="vertical" size={4}>
      <Space wrap>
        {report.canRead && report.reportStatus === 'GENERATED' && <Button onClick={open}>查看正文</Button>}
        {report.canDownload === true ? (
          <Button type="primary" loading={loading} onClick={download}>下载 CSV</Button>
        ) : (
          <span>{downloadStatus(report)}</span>
        )}
      </Space>
      {!report.canRead && report.canDownload === true && <span>当前角色无阅读授权</span>}
      {error && <span role="alert">{error}</span>}
    </Space>
  );
}
