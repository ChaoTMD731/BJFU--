#!/usr/bin/env python3
"""核对 rpt_report.row_count 与归档 CSV 的实际数据行数。

用法（仓库根目录）：
    python ops/verify/check-report-reconcile.py

规则：
- 以 `rpt_report.file_path` 定位文件（相对仓库根目录）；
- 数据行 = 文件总行数 - 1（表头）；
- 不一致则列出并返回退出码 1，便于挂进本地验收/CI 前置检查。
"""
from __future__ import annotations

import os
import subprocess
import sys

MYSQL = os.environ.get("LINCAO_MYSQL", r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe")
MYSQL_PORT = os.environ.get("LINCAO_MYSQL_PORT", "3307")
DB_ARGS = ["-h127.0.0.1", f"--port={MYSQL_PORT}", "-uroot", "--default-character-set=utf8mb4", "lincao", "-N", "-B"]


def query(sql: str) -> list[list[str]]:
    out = subprocess.run([MYSQL, *DB_ARGS, "-e", sql], capture_output=True, check=True).stdout
    return [line.split("\t") for line in out.decode("utf-8").splitlines() if line]


def main() -> int:
    rows = query(
        "SELECT report_id, file_path, row_count, DATE_FORMAT(period_start,'%Y-%m-%d'), "
        "DATE_FORMAT(period_end,'%Y-%m-%d') FROM rpt_report ORDER BY report_id"
    )
    if not rows:
        print("rpt_report 为空")
        return 1

    bad = 0
    print(f"{'报告':<8}{'DB行数':>8}{'文件行数':>10}{'周期':<26}{'状态':<8}文件")
    for report_id, file_path, row_count, start, end in rows:
        actual = -1
        if file_path and os.path.isfile(file_path):
            with open(file_path, "r", encoding="utf-8-sig") as fh:
                actual = sum(1 for _ in fh) - 1
        ok = actual == int(row_count)
        if not ok:
            bad += 1
        print(
            f"{report_id:<8}{row_count:>8}{actual:>10}  {start}~{end:<12}"
            f"{'一致' if ok else '不一致':<8}{file_path or '(空)'}"
        )

    print()
    if bad:
        print(f"RESULT: {bad} 份不一致")
        return 1
    print(f"RESULT: 全部一致（{len(rows)} 份）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
