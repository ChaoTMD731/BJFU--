import { useCallback, useState } from 'react';
import type { CoreDevice, Region, RegionBoundary } from '../api/types';
import { ApiError, api } from '../api/client';
import { sensorLabel } from '../api/monitorLabels';
import { href } from '../navigation';
import { Result, useQuery } from '../query';
import { parseRegionBoundary, project, readBoundaries, type Boundary } from './regionBoundaries';
import relief from '../assets/songshan-relief.webp';
import extent from '../assets/songshan-relief.json';

const deviceNames = { SENSOR: '传感设备', CAMERA: '摄像头', ALARM: '警报器' };
const locationNames = { SURVEY: '测绘坐标', SCHEMATIC: '示意坐标', SATELLITE: '卫星定位', UNKNOWN: '坐标来源未知' };
const boundaryNames = { OFFICIAL: '官方边界', OSM: 'OpenStreetMap 边界', SCHEMATIC: '示意边界' };
const boundaryLayers = { RESERVE: '保护区总界', SUBRESERVE: '片区边界' };
type Position = ReturnType<typeof project>;
const visibleOnMap = ({ x, y }: Position) => x >= 0 && x <= 1 && y >= 0 && y <= 1;
const positionStyle = ({ x, y }: Position) => ({ left: x * 100 + '%', top: y * 100 + '%' });
const nearby = (a: Position, b: Position) => Math.hypot(a.x - b.x, a.y - b.y) < 0.05;

function devicePosition(device: CoreDevice) {
  if (typeof device.longitude !== 'number' || typeof device.latitude !== 'number') return;
  return project(device.longitude, device.latitude);
}

function devicePins(devices: CoreDevice[]) {
  const pins: Array<{ position: Position; devices: CoreDevice[] }> = [];
  for (const device of devices) {
    const position = devicePosition(device);
    if (!position || !visibleOnMap(position)) continue;
    const pin = pins.find((item) => nearby(item.position, position));
    if (pin) pin.devices.push(device);
    else pins.push({ position, devices: [device] });
  }
  return pins;
}

async function readRegionGeometry(ids: string[], signal: AbortSignal) {
  const items: Array<RegionBoundary & { path: string }> = [];
  let failed = 0;
  for (let offset = 0; offset < ids.length; offset += 8) {
    signal.throwIfAborted();
    const batch = await Promise.allSettled(ids.slice(offset, offset + 8).map(async (id) =>
      parseRegionBoundary(await api.boundary(id, signal), id),
    ));
    for (const result of batch) {
      if (result.status === 'fulfilled') items.push(result.value);
      else if (!(result.reason instanceof ApiError && result.reason.status === 404)) failed++;
    }
  }
  return { items, failed };
}

function DeviceList({ devices }: { devices: CoreDevice[] }) {
  if (!devices.length) return <p>该片区暂无设备目录记录。</p>;
  return (
    <ul className="device-list">
      {devices.map((device) => {
        const position = devicePosition(device);
        const positionLabel = !position ? '位置未知' : !visibleOnMap(position)
          ? '超出当前底图范围' : locationNames[device.coordinateSource];
        return (
          <li key={device.deviceId}>
            <strong>{device.deviceName}</strong>
            <small>
              {device.virtual ? '虚拟气象格点' : deviceNames[device.deviceType]} · {positionLabel}
              {position && device.precisionM != null ? '（精度约 ' + device.precisionM + ' m）' : ''}
            </small>
            {device.sensors.length > 0 && (
              <div className="device-links">
                {device.sensors.map((sensor) => (
                  <a key={sensor.sensorId} href={href('monitor', {
                    regionId: device.regionId, sensorId: sensor.sensorId,
                  })}>
                    {sensorLabel(sensor)} <small>测点 {sensor.sensorId}</small> →
                  </a>
                ))}
              </div>
            )}
          </li>
        );
      })}
    </ul>
  );
}

function RegionAtlas({ regions, focus }: { regions: Region[]; focus?: string }) {
  const [id, setId] = useState(focus);
  const [terrain, setTerrain] = useState(true);
  const [outline, setOutline] = useState(true);
  const [showDevices, setShowDevices] = useState(true);
  const [group, setGroup] = useState<string[]>([]);
  const [imported, setImported] = useState<Boundary[]>([]);
  const [feedback, setFeedback] = useState('');
  const [reading, setReading] = useState(false);
  const selected = regions.find((region) => region.regionId === id) ?? regions[0];
  const regionId = selected.regionId;
  const boundaryKey = regions.map((region) => region.regionId).sort().join(',');
  const boundaries = useQuery(useCallback(
    (signal) => readRegionGeometry(boundaryKey.split(','), signal),
    [boundaryKey],
  ));
  const devices = useQuery(useCallback((signal) => api.devices({ regionId }, signal), [regionId]));
  const currentDevices = devices.data?.filter((device) => device.regionId === regionId) ?? [];
  const pins = showDevices ? devicePins(currentDevices) : [];
  const boundary = boundaries.data?.items.find((item) => item.regionId === regionId);
  const kmWidth = 111.195 * (extent.east - extent.west) *
    Math.cos((((extent.north + extent.south) / 2) * Math.PI) / 180);

  function selectRegion(next: string) {
    setId(next);
    setGroup([]);
  }

  async function importFile(file: File) {
    setReading(true);
    try {
      if (file.size > 2 * 1024 * 1024) throw Error('请选择小于 2 MiB 的片区边界文件。');
      const shapes = readBoundaries(JSON.parse(await file.text()), new Set(regions.map((r) => r.regionId)));
      setImported(shapes);
      setFeedback('已匹配 ' + new Set(shapes.map((item) => item.regionId)).size + ' 个片区');
    } catch (error) {
      setFeedback(error instanceof SyntaxError ? '文件内容不是有效 JSON。' :
        error instanceof Error ? error.message : '读取失败');
    } finally {
      setReading(false);
    }
  }

  return (
    <section className="atlas" aria-label="片区地形图">
      <div className="atlas-heading">
        <div><h2>松山管护一张图</h2><p>选择片区，再点测点查看历史采样和趋势。</p></div>
        <div className="atlas-layers">
          <label><input type="checkbox" checked={terrain} onChange={(e) => setTerrain(e.target.checked)} /> 地形</label>
          <label><input type="checkbox" checked={outline} onChange={(e) => setOutline(e.target.checked)} /> 片区边界</label>
          <label><input type="checkbox" checked={showDevices} onChange={(e) => setShowDevices(e.target.checked)} /> 设备点位</label>
        </div>
      </div>
      <div className="atlas-body">
        <div className="atlas-map" style={{ aspectRatio: extent.width + '/' + extent.height }}>
          {terrain && <img src={relief} alt="松山地表高程晕渲，等高线间隔 100 米" />}
          <svg className="boundary-layer" viewBox={'0 0 ' + extent.width + ' ' + extent.height} aria-hidden="true">
            {outline && boundaries.data?.items.map((shape) => (
              <path key={shape.regionId} d={shape.path} fillRule="evenodd"
                className={[shape.regionId === regionId ? 'selected' : '', shape.source === 'SCHEMATIC' ? 'schematic' : ''].join(' ')}
                onClick={() => selectRegion(shape.regionId)} />
            ))}
            {imported.map((shape, index) => <path key={index} d={shape.path} fillRule="evenodd" className="imported" />)}
          </svg>
          <span className="map-north" aria-label="上方为北">↑ 北</span>
          {regions.map((region) => {
            const position = project(region.longitude, region.latitude);
            if (!visibleOnMap(position)) return null;
            const overlaps = pins.some((pin) => nearby(position, pin.position));
            return (
              <button type="button" key={region.regionId}
                className={'map-pin' + (overlaps ? ' offset' : '')} style={positionStyle(position)}
                aria-label={'地图片区：' + region.regionName} aria-pressed={region.regionId === regionId}
                onClick={() => selectRegion(region.regionId)}>
                <span>{region.regionName.split('·').pop()}</span>
              </button>
            );
          })}
          {pins.map(({ position, devices: members }) => (
            <button type="button" className="device-pin" key={members[0].deviceId} style={positionStyle(position)}
              aria-pressed={members.some((device) => group.includes(device.deviceId))}
              aria-label={members.length + ' 个设备：' + members.map((device) => device.deviceName).join('、')}
              onClick={() => setGroup(members.map((device) => device.deviceId))}>{members.length}</button>
          ))}
          <div className="map-scale" style={{ width: (2 / kmWidth) * 100 + '%' }}>2 km</div>
        </div>
        <aside>
          <h3>本页可见片区 · {regions.length}</h3>
          <div className="map-index">
            {regions.map((r) => (
              <button key={r.regionId} type="button" onClick={() => selectRegion(r.regionId)}
                aria-pressed={r.regionId === regionId}><span>{r.regionName}</span></button>
            ))}
          </div>
          <div className="map-info">
            <strong>{selected.regionName}</strong>
            <p>
              {boundary ? boundaryNames[boundary.source] + ' · ' + boundary.version +
                (boundary.precisionM != null ? ' · 精度约 ' + boundary.precisionM + ' m' : '')
                : boundaries.data ? '暂无边界，地图显示片区参考点' : '正在读取片区边界…'}
            </p>
            {boundary && <p>{boundaryLayers[boundary.layer]} · {boundary.validFrom.slice(0, 10)} 起（UTC）</p>}
            <a href={href('monitor', { regionId })}>查看该片区的监测 →</a>
          </div>
          <div className="map-devices">
            <div className="map-device-heading">
              <h3>设备与测点</h3>
              {group.length > 0 && <button type="button" onClick={() => setGroup([])}>查看全部设备</button>}
            </div>
            <Result state={devices}>
              {() => <DeviceList devices={group.length > 0 ? currentDevices.filter((device) => group.includes(device.deviceId)) : currentDevices} />}
            </Result>
          </div>
        </aside>
      </div>
      <p className="map-legend">
        片区名称标在参考点上。数字圆点表示附近的设备数。虚线边界为示意，设备位置以目录标注为准。
        {!!boundaries.data?.failed && <> 部分边界加载失败。 <button type="button" onClick={boundaries.retry}>重试边界</button></>}
      </p>
      <details className="atlas-credit">
        <summary>叠加本地片区边界</summary>
        <p>选择 WGS84 GeoJSON FeatureCollection，使用 Polygon 或 MultiPolygon，并在 properties.regionId 填写片区 ID 字符串。仅在本页预览。</p>
        <input type="file" accept=".geojson,.json" aria-label="选择片区边界文件" disabled={reading}
          onChange={(e) => {
            const file = e.currentTarget.files?.[0];
            e.currentTarget.value = '';
            if (file) void importFile(file);
          }} />
        {imported.length > 0 && <button type="button" onClick={() => { setImported([]); setFeedback('已移除本地图层'); }}>移除本地图层</button>}
        <p role="status">{feedback}</p>
      </details>
      <details className="atlas-credit">
        <summary>地形底图来源 · Copernicus GLO-30</summary>
        <p>地表高程晕渲，等高线间隔 100 米，图幅内高程约 {extent.minElevation}–{extent.maxElevation} 米。</p>
        <p lang="en">
          produced using Copernicus WorldDEM-30 © DLR e.V. 2010-2014 and © Airbus Defence and
          Space GmbH 2014-2018 provided under COPERNICUS by the European Union and ESA; all rights
          reserved.
        </p>
        <a href="https://registry.opendata.aws/copernicus-dem/" target="_blank" rel="noreferrer">数据集说明</a>
      </details>
    </section>
  );
}

export default function RegionMap({ regions, focus }: { regions: Region[]; focus?: string }) {
  return regions.length ? <RegionAtlas regions={regions} focus={focus} /> : <p>当前筛选条件下没有片区。</p>;
}
