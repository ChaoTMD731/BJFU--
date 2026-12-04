#!/usr/bin/env python3
"""把 rpt_report 里登记的报告落盘为真实 CSV（供前端"下载"使用）。

用法（仓库根目录）：
    python ops/verify/make-report-csv.py

- 读取 rpt_report 的 file_path 与模板指标；
- 按指标从对应统计视图取数，写到 `data/reports/<file>`；
- 文件编码 UTF-8 with BOM（Excel 直接打开不乱码）；
- 只读数据库，不修改任何表。
"""
from __future__ import annotations

import os
import subprocess
import sys

MYSQL = os.environ.get("LINCAO_MYSQL", r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe")
MYSQL_PORT = os.environ.get("LINCAO_MYSQL_PORT", "3307")
DB_ARGS = ["-h127.0.0.1", f"--port={MYSQL_PORT}", "-uroot", "--default-character-set=utf8mb4", "lincao", "-N", "-B"]


def query(sql: str) -> list[list[str]]:
    out = subprocess.run(
        [MYSQL, *DB_ARGS, "-e", sql], capture_output=True, check=True
    ).stdout.decode("utf-8")
    return [line.split("\t") for line in out.splitlines() if line]


def main() -> int:
    rows = query(
        "SELECT r.report_id, r.file_path, t.stat_metric, "
        "DATE_FORMAT(r.period_start,'%Y-%m-%d'), DATE_FORMAT(r.period_end,'%Y-%m-%d') "
        "FROM rpt_report r JOIN rpt_report_template t ON t.template_id=r.template_id "
        "ORDER BY r.report_id"
    )
    if not rows:
        print("rpt_report 为空，先执行 db/testdata/rpt/01_rpt_testdata.sql")
        return 1

    archive = os.path.join("data", "reports")
    os.makedirs(archive, exist_ok=True)
    written = 0

    for report_id, file_path, metric, start, end in rows:
        if not file_path:
            print(f"skip {report_id}: file_path 为空")
            continue
        name = os.path.basename(file_path)
        if metric == "ENV_DAILY":
            header = ["日期(UTC)", "片区", "指标", "有效采样数", "平均值", "最低值", "最高值"]
            data = query(
                "SELECT stat_date, region_name, metric_type, sample_cnt, avg_value, min_value, max_value "
                f"FROM v_rpt_env_daily WHERE stat_date>='{start}' AND stat_date<'{end}' "
                "ORDER BY stat_date, region_id, metric_type"
            )
        elif metric == "RES_STOCK":
            header = ["片区", "资源类型", "生长状态", "单元数", "树木数量(棵)", "草地面积(公顷)"]
            data = query(
                "SELECT region_name, resource_type, growth_status, unit_cnt, tree_quantity, grass_area_ha "
                "FROM v_rpt_res_stock ORDER BY region_id, resource_type, growth_status"
            )
        elif metric == "WARN_COUNT":
            header = ["片区", "灾害类型", "预警级别", "处理状态", "预警次数", "首次触发", "最近触发"]
            data = query(
                "SELECT region_name, hazard_type, warn_level, handle_status, warn_cnt, "
                "first_triggered_at, last_triggered_at FROM v_rpt_warn_by_region "
                f"WHERE last_triggered_at>='{start}' ORDER BY region_id, hazard_type"
            )
        elif metric == "DEVICE_ONLINE":
            header = ["组织", "设备数", "正常", "故障", "离线", "在线率(%)"]
            data = query(
                "SELECT org_id, device_cnt, normal_cnt, fault_cnt, offline_cnt, online_rate_pct "
                "FROM v_rpt_device_online ORDER BY org_id"
            )
        else:
            print(f"skip {report_id}: 未知指标 {metric}")
            continue

        target = os.path.join(archive, name)
        with open(target, "w", encoding="utf-8-sig", newline="") as fh:
            fh.write(",".join(header) + "\n")
            for line in data:
                fh.write(",".join("" if c == "NULL" else c for c in line) + "\n")
        print(f"written {target}  ({len(data)} 行, 指标 {metric}, 周期 {start}~{end})")
        written += 1

    print(f"完成：{written} 份")
    return 0


if __name__ == "__main__":
    sys.exit(main())
