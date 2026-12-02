import extent from '../assets/songshan-relief.json';

// Imported geometry is previewed locally. Bind only to IDs returned by the regional query.
export interface Boundary {
  regionId: string;
  path: string;
}
export function readBoundaries(input: unknown, visible: ReadonlySet<string>): Boundary[] {
  const object = (v: unknown): Record<string, unknown> =>
    v !== null && typeof v === 'object' ? (v as Record<string, unknown>) : {};
  const collection = object(input);
  if (
    collection.type !== 'FeatureCollection' ||
    !Array.isArray(collection.features) ||
    collection.crs
  )
    throw Error('请选择使用 WGS84 经纬度、无自定义 CRS 的 GeoJSON FeatureCollection。');
  function ring(raw: unknown) {
    if (!Array.isArray(raw) || raw.length < 4) throw Error('边界环至少需要四个坐标，并闭合。');
    const points = raw.map((point: unknown) => {
      if (!Array.isArray(point)) throw Error('坐标格式无效。');
      const [lon, lat] = point;
      if (
        !Number.isFinite(lon) ||
        !Number.isFinite(lat) ||
        Math.abs(lon) > 180 ||
        Math.abs(lat) > 90
      )
        throw Error('坐标必须是有效经纬度。');
      return [lon as number, lat as number];
    });
    const [first, last] = [points[0], points[points.length - 1]];
    if (first[0] !== last[0] || first[1] !== last[1]) throw Error('边界环未闭合。');
    return (
      points
        .map(([lon, lat], i) => {
          const x = ((lon - extent.west) / (extent.east - extent.west)) * extent.width;
          const y = ((extent.north - lat) / (extent.north - extent.south)) * extent.height;
          return (i ? 'L' : 'M') + x.toFixed(2) + ' ' + y.toFixed(2);
        })
        .join(' ') + 'Z'
    );
  }
  const result: Boundary[] = [];
  for (const entry of collection.features) {
    const feature = object(entry);
    const regionId = object(feature.properties).regionId;
    if (typeof regionId !== 'string' || !visible.has(regionId)) continue;
    const geometry = object(feature.geometry);
    const polygons =
      geometry.type === 'MultiPolygon'
        ? geometry.coordinates
        : geometry.type === 'Polygon'
          ? [geometry.coordinates]
          : null;
    if (!Array.isArray(polygons) || !polygons.length)
      throw Error('已匹配片区需要 Polygon 或 MultiPolygon 边界。');
    const path = polygons
      .map((p) => {
        if (!Array.isArray(p) || !p.length) throw Error('边界缺少坐标环。');
        return p.map(ring).join(' ');
      })
      .join(' ');
    result.push({ regionId, path });
  }
  if (!result.length)
    throw Error('没有匹配本页片区。请将 properties.regionId 填为字符串形式的片区 ID。');
  return result;
}
