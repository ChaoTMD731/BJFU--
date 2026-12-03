import extent from '../assets/songshan-relief.json';
import type { RegionBoundary } from '../api/types';

export interface Boundary {
  regionId: string;
  path: string;
}

function object(value: unknown): Record<string, unknown> {
  return value !== null && typeof value === 'object' ? value as Record<string, unknown> : {};
}

export function project(lon: number, lat: number) {
  return {
    x: (lon - extent.west) / (extent.east - extent.west),
    y: (extent.north - lat) / (extent.north - extent.south),
  };
}

function ring(raw: unknown) {
  if (!Array.isArray(raw) || raw.length < 4) throw Error('边界环至少需要四个坐标，并闭合。');
  const coordinates = raw.map((point: unknown) => {
    if (!Array.isArray(point)) throw Error('坐标格式无效。');
    const [lon, lat] = point;
    if (!Number.isFinite(lon) || !Number.isFinite(lat) || Math.abs(lon) > 180 || Math.abs(lat) > 90)
      throw Error('坐标必须是有效经纬度。');
    return [lon as number, lat as number];
  });
  const [first, last] = [coordinates[0], coordinates[coordinates.length - 1]];
  if (first[0] !== last[0] || first[1] !== last[1]) throw Error('边界环未闭合。');
  return coordinates.map(([lon, lat], index) => {
    const { x, y } = project(lon, lat);
    return (index ? 'L' : 'M') + (x * extent.width).toFixed(2) + ' ' + (y * extent.height).toFixed(2);
  }).join(' ') + 'Z';
}

export function geometryPath(input: unknown): string {
  const geojson = object(input);
  const geometry = geojson.type === 'Feature' ? object(geojson.geometry) : geojson;
  const polygons = geometry.type === 'MultiPolygon'
    ? geometry.coordinates
    : geometry.type === 'Polygon' ? [geometry.coordinates] : null;
  if (!Array.isArray(polygons) || !polygons.length)
    throw Error('已匹配片区需要 Polygon 或 MultiPolygon 边界。');
  return polygons.map((polygon) => {
    if (!Array.isArray(polygon) || !polygon.length) throw Error('边界缺少坐标环。');
    return polygon.map(ring).join(' ');
  }).join(' ');
}

export function parseRegionBoundary(boundary: RegionBoundary, regionId: string) {
  const geojson = object(boundary.geojson);
  const properties = geojson.type === 'Feature' ? object(geojson.properties) : {};
  if (boundary.regionId !== regionId || (properties.regionId !== undefined && properties.regionId !== regionId))
    throw Error('片区边界不匹配。');
  const { source, layer, version, validFrom, validEnd, precisionM } = properties;
  return {
    ...boundary,
    source: source === 'OFFICIAL' || source === 'OSM' || source === 'SCHEMATIC' ? source : boundary.source,
    layer: layer === 'RESERVE' || layer === 'SUBRESERVE' ? layer : boundary.layer,
    version: typeof version === 'string' ? version : boundary.version,
    validFrom: typeof validFrom === 'string' ? validFrom : boundary.validFrom,
    validEnd: typeof validEnd === 'string' || validEnd === null ? validEnd : boundary.validEnd,
    precisionM: typeof precisionM === 'number' || precisionM === null ? precisionM : boundary.precisionM,
    path: geometryPath(geojson),
  };
}

export function readBoundaries(input: unknown, visible: ReadonlySet<string>): Boundary[] {
  const collection = object(input);
  if (collection.type !== 'FeatureCollection' || !Array.isArray(collection.features) || collection.crs)
    throw Error('请选择使用 WGS84 经纬度、无自定义 CRS 的 GeoJSON FeatureCollection。');
  const result: Boundary[] = [];
  for (const entry of collection.features) {
    const feature = object(entry);
    const regionId = object(feature.properties).regionId;
    if (typeof regionId !== 'string' || !visible.has(regionId)) continue;
    result.push({ regionId, path: geometryPath(feature.geometry) });
  }
  if (!result.length)
    throw Error('没有匹配本页片区。请将 properties.regionId 填为字符串形式的片区 ID。');
  return result;
}
