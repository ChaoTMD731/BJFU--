# 松山 ERA5-Land 正式回填 · 字段映射与处理说明

脚本针对 `main` 上冻结的 [环境监测数据契约 v1.0](https://github.com/ChaoTMD731/BJFU--/blob/337030272afa440e05111936c4a2e5eda1c6f6bf/docs/db/%E7%8E%AF%E5%A2%83%E7%9B%91%E6%B5%8B%E6%95%B0%E6%8D%AE%E5%A5%91%E7%BA%A6.md)。正式执行要求部署目标已应用 V010。

## 来源与空间代表性

| 项目 | 核对结果 |
| --- | --- |
| 产品与标识 | Copernicus CDS `reanalysis-era5-land-timeseries`，ERA5-Land 逐小时 ARCO 点时序。目录发布日期为 2025-06-04，DOI 为 [10.24381/ee82e357](https://doi.org/10.24381/ee82e357)，上游全量产品 DOI 为 [10.24381/cds.e2161bac](https://doi.org/10.24381/cds.e2161bac)。DataCite 未登记独立版本号，复现使用产品 ID、请求参数和文件 SHA-256 |
| 许可 | Copernicus CDS 目录 API 标记为 **CC BY 4.0**。引用时署名 Copernicus Climate Change Service（C3S）和 ECMWF，附目录 DOI，并注明单位换算、湿度推导和截断。 [官方目录元数据](https://cds.climate.copernicus.eu/api/catalogue/v1/collections/reanalysis-era5-land-timeseries) |
| 目标格点 | **40.500000°N、115.800000°E**，采用经纬度规则格网。前期 Open-Meteo 导出坐标为 40.5°N、115.80002°E。脚本检查 CDS CSV 的坐标，接受不超过 0.0001° 的序列化差异 |
| 空间分辨率 | CDS 导出格网为 **0.1° × 0.1°**，ERA5-Land 原生尺度标称约 **9 km**。在 40.5°N，规则格点相邻间距约为南北 11.1 km、东西 8.5 km |
| 保护区总面积 | **6,212.96 公顷**，为北京市生态环境局公布的保护区总面积 |
| 代表性 | 该点落在官方经纬度外接范围内，作为保护区附近的单格点气象背景。一个格点无法反映各坡向、海拔或不同片区的微气候，现有资料也无法把网格点或保护区总面积直接归给某个片区 |

来源与官方范围见 [CDS 逐小时时序目录](https://cds.climate.copernicus.eu/datasets/reanalysis-era5-land-timeseries?tab=overview)、[ECMWF 引用说明](https://confluence.ecmwf.int/pages/viewpage.action?pageId=453672965)、[北京市生态环境局保护区范围与面积](https://sthjj.beijing.gov.cn/bjhrb/resource/cms/2017/01/2017011211044437634.pdf)。

## 字段映射

| V010 字段 | 值或来源 | 处理 |
| --- | --- | --- |
| `data_id` | 应用生成的 BIGINT 雪花 ID | UTC 采集时刻作时间部分，回填节点号由执行参数给定，同一小时用两个序号区分要素。脚本检查与已存在记录的主键冲突 |
| `sensor_id` | `404`、`405` | 气温使用设备 `305` 的 `TEMP` 测点，相对湿度使用设备 `306` 的 `HUMIDITY` 测点 |
| `region_id` | `201` | 预检两台设备在整个窗口内的唯一部署，均须映射到松山区域 201。与逐条回读核对 |
| `collect_at` | CDS `time` 或 `valid_time` | 按原始 UTC 整点写 `DATETIME`。重复或缺失时点整批报错 |
| `metric_value`，温度 | `t2m` 或 `2m_temperature`（K） | `T = t2m − 273.15`，单位 ℃。按四舍五入保留两位小数 |
| `metric_value`，湿度 | `t2m` 与 `d2m`，或 `2m_temperature` 与 `2m_dewpoint_temperature`（K） | 两个字段先转摄氏度，再按下述公式推导 RH，单位 % |
| `data_status` | `VALID` | 此回填只接受完整有效的输入，缺测和无法解析的记录触发整批预检失败 |
| `source_type` | `REANALYSIS` | ERA5-Land 历史回填 |
| `created_at` | 数据库默认值 | 导入会话固定为 UTC |

组织 1、设备 ID 和指标类型用于校验正式绑定。冻结事实表通过传感器和区域记录归属，指标类型、单位可从测点字典得出。

### 温度与湿度算法

`T = t2m − 273.15`、`Td = d2m − 273.15`，两者均以 ℃参与计算。相对湿度采用 Alduchov & Eskridge（1996）液态水 Magnus 系数 `a = 17.625`、`b = 243.04 °C`。

```text
RH_raw = 100 × exp(a × Td / (b + Td) − a × T / (b + T))
RH = min(100, max(0, RH_raw))
```

**做 0–100 截断。** 先用未经舍入的 T 和 Td 计算，再截断 RH，最后把两个入库值分别四舍五入到两位小数。脚本输出实际被截断的小时数 `humidity_clipped`。温度从 K 转 ℃，温度本身按冻结契约的 −40 至 50 °C 范围检查。 [Magnus 系数原论文](https://journals.ametsoc.org/doi/abs/10.1175/1520-0450%281996%29035%3C0601%3AIMFAOS%3E2.0.CO%3B2) · [CDS 变量与 K 单位](https://confluence.ecmwf.int/pages/viewpage.action?pageId=627854121)

前期 Open-Meteo 文件中的温度与露点已由服务以 °C 输出，相对湿度也是服务提供值。正式脚本使用 CDS Kelvin 原始列，两种来源分别留痕。当前环境的 CDS 和 ARCO 原始访问要求登录，尚未取得这批正式 K 文件。

## 运行和正式入库门槛

1. 在 [CDS 下载页](https://cds.climate.copernicus.eu/datasets/reanalysis-era5-land-timeseries?tab=download) 登录并接受许可，选择 2 米气温与 2 米露点，点位 40.5°N、115.8°E，时间 2022-01-01 到 2024-12-31，导出 CSV。保存原始导出和取数日期。可一次导出，也可拆成三个年度 CSV。
2. 在仓库根目录先运行无数据库写入的预检。完整窗口预期 26,304 小时、52,608 条记录，脚本打印输入 SHA-256 及 RH 截断数。

```powershell
python db/testdata/import_era5_songshan.py path/to/cds-songshan.csv
python db/testdata/import_era5_songshan.py path/to/cds-songshan.csv --start 2024-07-01 --end 2024-07-08
```

3. 正式登记要求组织 `1`，类型 `FARM`，路径 `/1/`，名称「北京松山国家级自然保护区管理处」。区域 `201` 的名称为「北京松山国家级自然保护区」，类型 `FOREST`，归属 `org_id=1`，设备 305/306 也归属组织 1。两台设备从 `2022-01-01 00:00:00` UTC 起部署到 201，**`end_at=NULL`**。脚本用 `--start`、`--end` 控制数据窗口，含起点、不含结束。
4. 仓库已登记编号和开放部署。所查 `main` 提交 `3370302` 的区域 201 仍名为「松山保护区·东沟片区」，区域与两台设备都归属组织 2。正式种子维护者按第 3 步对齐后，脚本才能通过归属预检。 [当前种子](https://github.com/ChaoTMD731/BJFU--/blob/337030272afa440e05111936c4a2e5eda1c6f6bf/db/seed/V090__seed.sql)
5. V010 合并且目标库完成迁移后，用已配置的 MySQL 客户端执行。以下参数值以团队目标库及分配给本回填的雪花节点号为准。随后以相同参数重跑，把两次输出保存为验收证据。

```powershell
python db/testdata/import_era5_songshan.py path/to/cds-songshan.csv --apply --database lincao --snowflake-node 1023
```

数据库写入在同一事务中完成。首跑的空目标窗口预期 `inserted=52608`，重跑预期 `inserted=0`。两遍均应返回 `actual=expected=52608`。同一测点和时点如已存在完整一致的记录则复用，发现数值、区域、状态或来源冲突则中止并保留已存在记录。

隔离 MySQL 8.0.36 使用按冻结契约建的表和 Kelvin 测试数据。测试确认 293.15 K 写成 20.00 ℃，露点 283.15 K 时相对湿度写成 52.54%，超 100% 的计算值写成 100.00%。七天首跑写入 336 条，全量首跑写入 52,608 条，各自重跑新增 0 条。缺表、正式归属不符和已有记录内容冲突均被拦截。这些结果是隔离验收记录，正式批次的 CDS 文件校验值与导入日志须在实际执行时记录。
