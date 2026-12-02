"""生成 V040 设备运维域的测试数据 SQL（仅本地测试库使用，不参与 CI）。

用法：
    python gen_ops_testdata.py > 01_ops_testdata.sql

设计要点：
1. 6 台设备 × 24 小时连续状态序列 = 144 行，覆盖"正常→故障/离线→正常"跃迁；
2. 跃迁共 10 次，正好让触发器生成 10 条告警（满足"每表 ≥10 条"）；
3. 电量只出现在便携设备 303（ALARM）；其余设备 battery_pct 为 NULL；
4. 维护记录 12 条，before_status 与状态序列严格一致，否则触发器会拒绝。
"""

from datetime import datetime, timedelta

BASE = datetime(2026, 12, 1, 7, 0, 0)
HOURS = 24
STATUS_ID_BASE = 900000
MAINT_ID_BASE = 910000

# device_id -> (type, 故障小时, 离线小时集合, 来源类型, 信号强度)
PLAN = {
    301: ("SENSOR", {6}, {18}, "DEVICE_REPORT", -70),
    302: ("CAMERA", {8, 9}, {20}, "DEVICE_REPORT", -55),
    303: ("ALARM", {3, 4}, {10, 11}, "DEVICE_REPORT", -65),
    304: ("SENSOR", {15}, set(), "DEVICE_REPORT", -80),
    305: ("SENSOR", {12}, set(), "SYSTEM_INFER", None),
    306: ("SENSOR", {5}, {20, 21, 22, 23}, "SYSTEM_INFER", None),
}


def series(device_id):
    _, faults, offlines, source, signal = PLAN[device_id]
    rows = []
    for h in range(HOURS):
        ts = BASE + timedelta(hours=h)
        if h in offlines:
            status = "OFFLINE"
        elif h in faults:
            status = "FAULT"
        else:
            status = "NORMAL"
        battery = None
        if device_id == 303:
            battery = max(60, 100 - h)
        rows.append((ts, status, battery, signal, source))
    return rows


def sql_str(value):
    if value is None:
        return "NULL"
    if isinstance(value, str):
        return "'" + value.replace("'", "''") + "'"
    return str(value)


def main():
    print("-- 设备运维域测试数据（生成脚本：gen_ops_testdata.py）")
    print("-- 仅用于本地/隔离测试库，不参与 CI；重复执行前先清空本域三表。")
    print()
    print("DELETE FROM ops_status_alert;")
    print("DELETE FROM ops_maintenance;")
    print("DELETE FROM ops_device_status;")
    print()
    print("-- 1) 状态时序：6 台设备 × 24 小时（2026-12-01 07:00 ～ 2026-12-02 06:00 UTC）")
    print("INSERT INTO ops_device_status")
    print("  (status_id, device_id, region_id, collect_at, run_status, battery_pct, signal_strength, source_type) VALUES")
    values = []
    sid = STATUS_ID_BASE
    for device_id in sorted(PLAN):
        for ts, status, battery, signal, source in series(device_id):
            sid += 1
            values.append(
                f"  ({sid}, {device_id}, NULL, '{ts:%Y-%m-%d %H:%M:%S}', '{status}', "
                f"{sql_str(battery)}, {sql_str(signal)}, '{source}')"
            )
    print(",\n".join(values) + ";")
    print()
    print("-- 2) 维护记录：12 条（巡检 5 / 维修 5 / 更换 2），before_status 与状态序列一致")
    # (device_id, type, 开始偏移小时, 结束偏移小时, person, before, after, content, result, cost)
    maintenance = [
        (301, "INSPECT", 1.0, 3.0, 101, "NORMAL", "NORMAL", "例行巡检：外观、接线、固定件", "DONE", 0),
        (302, "REPAIR", 8.5, 9.5, 102, "FAULT", "NORMAL", "镜头结霜导致图像模糊，清理并更换加热片", "DONE", 320.00),
        (303, "REPAIR", 4.5, 5.5, 103, "FAULT", "NORMAL", "电池接触不良，重新压接端子", "DONE", 80.00),
        (304, "INSPECT", 17.0, 18.0, 104, "NORMAL", "NORMAL", "土壤探头校准，记录含水率偏差", "DONE", 0),
        (305, "INSPECT", 18.0, 18.5, 102, "NORMAL", "NORMAL", "虚拟测点数据源核对，与 ERA5 口径比对", "DONE", 0),
        (306, "REPLACE", 21.0, 23.0, 102, "OFFLINE", "NORMAL", "湿度测点通信模块整体更换", "DONE", 460.00),
        (301, "REPAIR", 6.5, 7.5, 101, "FAULT", "NORMAL", "故障复位后重刷固件", "DONE", 50.00),
        (302, "INSPECT", 19.0, 20.0, 102, "NORMAL", "NORMAL", "巡检：供电与网络链路", "DONE", 0),
        (303, "INSPECT", 22.0, 22.5, 103, "NORMAL", "NORMAL", "巡检：外壳与背带磨损", "PARTIAL", 0),
        (304, "REPAIR", 15.5, 16.5, 104, "FAULT", "NORMAL", "探头接触不良，重新埋设", "DONE", 120.00),
        (305, "INSPECT", 6.0, 6.5, 102, "NORMAL", "NORMAL", "虚拟测点采样窗口核对", "DONE", 0),
        (302, "REPLACE", 20.5, 22.0, 102, "OFFLINE", "NORMAL", "电源模块失效，整体更换", "DONE", 680.00),
    ]
    print("INSERT INTO ops_maintenance")
    print("  (maintenance_id, maintenance_code, device_id, maintenance_type, planned_at, started_at, finished_at,")
    print("   maintainer_id, before_status, after_status, content, result, cost) VALUES")
    lines = []
    for i, (dev, mtype, start_h, end_h, person, before, after, content, result, cost) in enumerate(maintenance, start=1):
        mid = MAINT_ID_BASE + i
        code = f"MNT-20261202-{i:05d}"
        started = (BASE + timedelta(hours=start_h)).strftime("%Y-%m-%d %H:%M:%S")
        finished = (BASE + timedelta(hours=end_h)).strftime("%Y-%m-%d %H:%M:%S")
        planned = started
        lines.append(
            f"  ({mid}, '{code}', {dev}, '{mtype}', '{planned}', '{started}', '{finished}', "
            f"{person}, '{before}', '{after}', '{content}', '{result}', {cost})"
        )
    print(",\n".join(lines) + ";")
    print()


if __name__ == "__main__":
    main()
