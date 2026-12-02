import { useState } from 'react';
import type { Region } from '../api/types';
import { href } from '../navigation';
import { readBoundaries, type Boundary } from './regionBoundaries';
import relief from '../assets/songshan-relief.webp';
import extent from '../assets/songshan-relief.json';

function inside(r: Region) {
  return (
    r.longitude >= extent.west &&
    r.longitude <= extent.east &&
    r.latitude >= extent.south &&
    r.latitude <= extent.north
  );
}

export default function RegionMap({ regions, focus }: { regions: Region[]; focus?: string }) {
  const [id, setId] = useState<string | undefined>(focus);
  const [terrain, setTerrain] = useState(true);
  const [weather, setWeather] = useState(false);
  // The imported ERA5-Land series have a documented virtual grid point in region 201.
  const hasWeatherRegion = regions.some((region) => region.regionId === '201');
  const [boundaries, setBoundaries] = useState<Boundary[]>([]);
  const [feedback, setFeedback] = useState('');
  const [reading, setReading] = useState(false);
  async function importFile(file: File) {
    setReading(true);
    try {
      if (file.size > 2 * 1024 * 1024) throw Error('请选择小于 2 MiB 的片区边界文件。');
      const shapes = readBoundaries(
        JSON.parse(await file.text()),
        new Set(regions.map((r) => r.regionId)),
      );
      setBoundaries(shapes);
      setFeedback(
        file.name + ' · 已匹配 ' + new Set(shapes.map((s) => s.regionId)).size + ' 个片区',
      );
    } catch (err) {
      setFeedback(
        err instanceof SyntaxError
          ? '文件内容不是有效 JSON。'
          : err instanceof Error
            ? err.message
            : '读取失败',
      );
    } finally {
      setReading(false);
    }
  }
  const selected = regions.find((r) => r.regionId === id) ?? regions[0];
  if (!selected) return <p>当前筛选条件下没有片区。</p>;
  const kmWidth =
    111.195 *
    (extent.east - extent.west) *
    Math.cos((((extent.north + extent.south) / 2) * Math.PI) / 180);
  return (
    <section className="atlas" aria-label="片区地形图">
      <div className="atlas-heading">
        <div>
          <h2>松山片区地形</h2>
          <p>选择参考点查看片区和采样记录。</p>
        </div>
        <div className="atlas-layers">
          {hasWeatherRegion && (
            <label>
              <input
                type="checkbox"
                checked={weather}
                onChange={(e) => setWeather(e.target.checked)}
              />{' '}
              ERA5-Land 格点
            </label>
          )}
          <label>
            <input
              type="checkbox"
              checked={terrain}
              onChange={(e) => setTerrain(e.target.checked)}
            />{' '}
            地形底图
          </label>
        </div>
      </div>
      <div className="atlas-body">
        <div className="atlas-map" style={{ aspectRatio: extent.width + '/' + extent.height }}>
          {terrain && <img src={relief} alt="松山地表高程晕渲，等高线间隔 100 米" />}
          {boundaries.length > 0 && (
            <svg
              className="boundary-layer"
              viewBox={'0 0 ' + extent.width + ' ' + extent.height}
              aria-label="本地导入的片区边界"
            >
              {boundaries.map((shape, i) => (
                <path
                  key={i}
                  d={shape.path}
                  fillRule="evenodd"
                  className={shape.regionId === selected.regionId ? 'selected' : ''}
                />
              ))}
            </svg>
          )}
          {hasWeatherRegion && weather && (
            <span
              className="grid-point"
              title="ERA5-Land 虚拟格点，115.8°E / 40.5°N"
              style={{
                left: (100 * (115.8 - extent.west)) / (extent.east - extent.west) + '%',
                top: (100 * (extent.north - 40.5)) / (extent.north - extent.south) + '%',
              }}
            />
          )}
          <span className="map-north" aria-label="上方为北">
            ↑ 北
          </span>
          {regions.filter(inside).map((r) => (
            <button
              type="button"
              key={r.regionId}
              className="map-pin"
              aria-label={r.regionName}
              aria-pressed={selected.regionId === r.regionId}
              onClick={() => setId(r.regionId)}
              style={{
                left: (100 * (r.longitude - extent.west)) / (extent.east - extent.west) + '%',
                top: (100 * (extent.north - r.latitude)) / (extent.north - extent.south) + '%',
              }}
            >
              <span>{r.regionId}</span>
            </button>
          ))}
          <div className="map-scale" style={{ width: (2 / kmWidth) * 100 + '%' }}>
            2 km
          </div>
        </div>
        <aside>
          <h3>本页可见片区 · {regions.length}</h3>
          <div className="map-index">
            {regions.map((r) => (
              <button
                key={r.regionId}
                type="button"
                onClick={() => setId(r.regionId)}
                aria-pressed={r === selected}
              >
                <span>{r.regionName}</span>
                <small>{r.regionId}</small>
              </button>
            ))}
          </div>
          <div className="map-info">
            <strong>{selected.regionName}</strong>
            <p>
              片区 ID　{selected.regionId}
              <br />
              经度　{selected.longitude}°<br />
              纬度　{selected.latitude}°
            </p>
            {!inside(selected) && <p>该参考点超出松山底图范围。</p>}
            <a href={href('monitor', { regionId: selected.regionId })}>查看该片区的监测 →</a>
          </div>
        </aside>
      </div>
      {hasWeatherRegion && weather && (
        <div className="weather-key">
          <strong>◇ ERA5-Land 虚拟格点</strong>
          <span>115.8°E / 40.5°N · 2022–2024 年区域背景估算</span>
          <a href={href('monitor', { regionId: '201', sensorId: '404' })}>查看温度 404</a>
          <a href={href('monitor', { regionId: '201', sensorId: '405' })}>查看湿度 405</a>
        </div>
      )}
      <p className="map-legend">
        ● 片区参考点（示意）　{terrain ? '地表高程晕渲 · 100 米等高线' : '经纬度位置图'}
      </p>
      <details className="atlas-credit">
        <summary>叠加本地片区边界</summary>
        <p>
          选择 WGS84 GeoJSON FeatureCollection，使用 Polygon 或 MultiPolygon，并在
          properties.regionId 中填写片区 ID 字符串。仅在本页预览，切换页面后清除。
        </p>
        <input
          type="file"
          accept=".geojson,.json"
          aria-label="选择片区边界文件"
          disabled={reading}
          onChange={(e) => {
            const file = e.currentTarget.files?.[0];
            e.currentTarget.value = '';
            if (file) void importFile(file);
          }}
        />
        {boundaries.length > 0 && (
          <button
            type="button"
            onClick={() => {
              setBoundaries([]);
              setFeedback('已移除边界图层');
            }}
          >
            移除边界
          </button>
        )}
        <p role="status">{feedback}</p>
      </details>
      <details className="atlas-credit">
        <summary>点位含义与底图来源 · Copernicus GLO-30</summary>
        <p>
          点位采用课程项目的片区示意中心。现场传感器坐标和正式片区边界待接入。底图显示地表起伏，图幅内高程约{' '}
          {extent.minElevation}–{extent.maxElevation} 米，北向上。
        </p>
        <p lang="en">
          produced using Copernicus WorldDEM-30 © DLR e.V. 2010-2014 and © Airbus Defence and
          Space GmbH 2014-2018 provided under COPERNICUS by the European Union and ESA; all rights
          reserved.
        </p>
        <a href="https://registry.opendata.aws/copernicus-dem/" target="_blank" rel="noreferrer">
          数据集说明
        </a>
      </details>
    </section>
  );
}
