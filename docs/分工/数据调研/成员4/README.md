# 成员4 数据调研 · 样本说明

> 对应报告：`docs/分工/数据调研/成员4.md`

## 文件

| 文件 | 内容 | 行数 | sha256 |
| --- | --- | --- | --- |
| `sample.csv` | NASA POWER 逐时 7 天样本，2024-07-01 00:00 ～ 07-07 23:00 UTC | 168（不含表头） | `A84B040E58623F62981E3D985408B2AB38A4FF5E5C71B277F6655066BA41192E` |

## 来源

- 数据集：NASA POWER（MERRA-2 再分析）Hourly Point API
- 端点：`https://power.larc.nasa.gov/api/temporal/hourly/point`
- 参数：`parameters=T2M,RH2M,T2MDEW,PRECTOTCORR,WS2M`、`community=RE`、`longitude=115.8`、`latitude=40.5`、`format=CSV`、`time-standard=UTC`
- 下载日期：2026-12-01
- 是否需注册：**否**（无 key、无账号；原始返回含 12 行 header 块，sha256 `3383FCCCCC8444FBF7A7C6F83F3F276148A3D0F40AF5830242EE4F30D97621A0`）

## 列

| 列 | 含义 | 单位 | 说明 |
| --- | --- | --- | --- |
| `valid_time` | 采集时间（UTC） | — | 由返回的 `YEAR/MO/DY/HR` 拼装 |
| `T2M` | 2 m 气温 | ℃ | 源已是摄氏度，未换算 |
| `RH2M` | 2 m 相对湿度 | % | 源已 0–100 截断 |
| `T2MDEW` | 2 m 露点 | ℃ | 仅用于 RH 交叉校验，不入库 |
| `PRECTOTCORR` | 降水（订正） | mm/h | 受 `metric_type` 冻结枚举限制，本期不入库 |
| `WS2M` | 2 m 风速 | m/s | 同上 |

## 复现

```bash
curl -sS "https://power.larc.nasa.gov/api/temporal/hourly/point?parameters=T2M,RH2M,T2MDEW,PRECTOTCORR,WS2M&community=RE&longitude=115.8&latitude=40.5&format=CSV&time-standard=UTC&start=20240701&end=20240707" -o power_7d_raw.csv
```

再按报告 §9 的 Python 片段剥掉 `-BEGIN HEADER- … -END HEADER-` 段，重排为 `valid_time,T2M,RH2M,T2MDEW,PRECTOTCORR,WS2M`，应得 168 行、哈希一致。

## 注意

- 本样本是 **MERRA-2 再分析格点（40.5N/115.8E）** 的值，不是松山实地测点观测。
- 该格点为 0.5°×0.625°（约 53×56 km），整保护区落在一个格点内；空间代表性见报告 §6。
- 3 年全量（26,304 行）**不入 Git**，只存 URL + sha256（`2BE3EF…6B6`）。
