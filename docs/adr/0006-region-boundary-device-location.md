# ADR-0006 片区边界与设备坐标的建模

- 状态：已采纳（2026-12-03）
- 背景：前端要画"片区 → 测点 → 趋势"，但 `core_region` 只有中心点、`core_device` 没有坐标。
- 决策：
  1. **片区边界独立成表** `core_region_boundary`，按时态版本化（`valid_from/valid_end`），
     两级边界用 `layer`（`RESERVE` / `SUBRESERVE`）区分，不另开表或接口。
  2. **设备坐标独立成表** `core_device_location`，时态化；允许经度/纬度同时为空（位置未知）。
     与 `core_device_deployment` 分离：**位置 ≠ 归属**（设备可在同一片区内移动）。
  3. **几何列使用 SRID 0（平面）**，坐标按标准 GeoJSON 顺序 `(经度, 纬度)` 存储。
- 理由（为什么不用 SRID 4326）：
  - MySQL 对 SRID 4326 强制轴序 `(纬度, 经度)`；直接存 `(lon, lat)` 会报
    `Latitude 115.79 out of range`。
  - 若改用 `(lat, lon)` 存储，`ST_AsGeoJSON` 默认又按轴序输出，前后端都要交换坐标，
    极易出错。
  - SRID 0 保持 `(lon, lat)` 直观，`ST_AsGeoJSON` 直接输出标准 GeoJSON；
    `SPATIAL INDEX` 依然可用。
- 代价与缓解：
  - SRID 0 下 `ST_Area/ST_Distance` 按平面度计算，不能用于地理量算 →
    面积用 `core_region.area_ha` 预计算字段，距离由应用层按球面公式计算。
- 数据来源与诚实标注：
  - 现有数据全部 `SCHEMATIC`（示意多边形/示意坐标），种子 `V092`；
  - 接口返回 `source`/`coordinateSource`/`precisionM`，前端必须展示"示意"标识；
  - 拿到官方矢量或实测坐标后，只需新增一条 `version` 记录并把旧记录 `valid_end` 置位，
    不改表结构、不改接口。
- 一致性与校验：
  - `ck_rb_valid` / `ck_dl_valid` 保证区间合法；
  - `ck_dl_pair` 保证经纬度同时为空或同时有效且在合法范围；
  - `v_region_boundary_current` / `v_device_current_location` 提供"当前有效"读取口径。
- 影响：新增迁移 `V060`、`V061`，种子 `V092`；接口 F01/F02 依赖本决策。
