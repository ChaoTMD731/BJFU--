import { useCallback, useState } from 'react';
import { Button, Modal } from 'antd';
import { api } from '../api/client';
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
export function ReportReader({ report, close }: { report: RptReport; close: () => void }) {
  const [page, setPage] = useState(1);
  const state = useQuery(
    useCallback((s) => api.reportContent(report.reportId, page, s), [report.reportId, page]),
  );
  return (
    <Modal open width={920} title={report.templateName} footer={null} onCancel={close}>
      <p>
        统计周期（UTC）　{report.periodStart} 至 {report.periodEnd}（不含）
      </p>
      <Result state={state}>
        {(content) => (
          <>
            <p>{content.note}</p>
            {content.source === 'ARCHIVE' ? (
              <pre className="archive-text">{content.csv}</pre>
            ) : (
              <>
                {content.rows.length ? (
                  <div className="reader-scroll">
                    <table className="reader-table">
                      <thead>
                        <tr>
                          {content.columns.map((name) => (
                            <th key={name}>{name}</th>
                          ))}
                        </tr>
                      </thead>
                      <tbody>
                        {content.rows.map((row, i) => (
                          <tr key={i}>
                            {row.map((v, j) => (
                              <td key={j}>{v == null ? '—' : (labels[v] ?? v)}</td>
                            ))}
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                ) : (
                  <p>该统计范围内没有对应的业务记录。</p>
                )}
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
