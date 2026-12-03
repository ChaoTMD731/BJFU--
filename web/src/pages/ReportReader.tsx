import { useCallback, useState } from 'react';
import { Button, Modal } from 'antd';
import { ApiError, api } from '../api/client';
import { previewCsv } from './reportCsv';
import type { RptReport } from '../api/types';
import { Result, useQuery } from '../query';

const labels: Record<string, string> = {
  TEMP: '温度（℃）',
  HUMIDITY: '湿度（%）',
  TREE: '树木',
  GRASS: '草地',
  SEEDLING: '幼苗',
  GROWING: '生长期',
  MATURE: '成熟期',
  FIRE: '火灾',
  DROUGHT: '干旱',
  PEST: '病虫害',
  GENERAL: '一般',
  MODERATE: '较重',
  SEVERE: '严重',
  CRITICAL: '特别严重',
};
function ReportTable({
  columns,
  rows,
}: {
  columns: string[];
  rows: (string | null)[][];
}) {
  if (!rows.length) return <p>该统计范围内没有对应的业务记录。</p>;
  return (
    <div className="reader-scroll" tabIndex={0} aria-label="报告数据表">
      <table className="reader-table">
        <thead>
          <tr>
            {columns.map((name, index) => <th scope="col" key={index}>{name}</th>)}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, index) => (
            <tr key={index}>
              {columns.map((_, column) => {
                const value = row[column];
                return <td key={column}>{!value ? '—' : (labels[value] ?? value)}</td>;
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function ArchivePreview({ csv, registeredRows }: { csv: string; registeredRows: number }) {
  const preview = previewCsv(csv);
  return (
    <>
      <p>
        文件实际 {preview.total} 行
        {preview.total !== registeredRows && ' · 生成记录为 ' + registeredRows + ' 行，数据待对账'}
        {preview.rows.length < preview.total && ' · 预览前 ' + preview.rows.length + ' 行'}
      </p>
      <ReportTable columns={preview.columns} rows={preview.rows} />
    </>
  );
}

export function ReportReader({ report, close }: { report: RptReport; close: () => void }) {
  const [page, setPage] = useState(1);
  const { reportId, canDownload, canRead } = report;
  const state = useQuery(
    useCallback(async (signal) => {
      try {
        return await api.reportContent(reportId, page, signal);
      } catch (error) {
        if (!(error instanceof ApiError) || error.code !== 'COMMON_0404') throw error;
        if (canRead && canDownload === true && page === 1) {
          const { file } = await api.reportArchive(reportId, signal);
          return {
            source: 'ARCHIVE' as const,
            note: '归档 CSV',
            rows: [],
            columns: [],
            csv: await file.text(),
            hasNext: false,
          };
        }
        throw new ApiError(error.status, error.code, '当前服务尚未开放报告正文', error.traceId);
      }
    }, [reportId, page, canDownload, canRead]),
  );
  return (
    <Modal open width={920} title={report.templateName} footer={null} onCancel={close}>
      <p>
        统计周期（UTC）　{report.periodStart} 至 {report.periodEnd}（不含）
      </p>
      <Result state={state}>
        {(content) => (
          <>
            <p>{content.source === 'ARCHIVE' ? '归档报告' : content.note}</p>
            {content.source === 'ARCHIVE' ? (
              <ArchivePreview csv={content.csv ?? ''} registeredRows={report.rowCount} />
            ) : (
              <>
                <ReportTable columns={content.columns} rows={content.rows} />
                {(page > 1 || content.hasNext) && (
                  <footer className="pager">
                    <Button disabled={page === 1} onClick={() => setPage(page - 1)}>
                      上一页
                    </Button>
                    <span aria-live="polite">第 {page} 页</span>
                    <Button disabled={!content.hasNext} onClick={() => setPage(page + 1)}>
                      下一页
                    </Button>
                  </footer>
                )}
              </>
            )}
          </>
        )}
      </Result>
    </Modal>
  );
}
