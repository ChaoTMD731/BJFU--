import { useCallback } from 'react';
import { Button, Input, Table } from 'antd';
import RegionMap from '../visuals/RegionMap';
import { api } from '../api/client';
import { go, href, type Params } from '../navigation';
import { Heading, Pager, Result, pagination, readFilters, tableLocale, useQuery } from '../query';

export default function Regions({ params, ranger }: { params: Params; ranger: boolean }) {
  const { page, size } = pagination(params);
  const { keyword, regionType } = params;
  const mapView = params.layout !== 'list';
  const state = useQuery(
    useCallback(
      async (signal) => {
        const read = (p:number) => api.regions({keyword,regionType,page:p,size},signal);
        const first = await read(page);
        if (!params.focus || params.page || params.layout === 'list' || first.items.some(r=>r.regionId===params.focus)) return first;
        for (let p=2;p<=Math.ceil(first.total/size);p++) {
          const next=await read(p);
          if(next.items.some(r=>r.regionId===params.focus)) return next;
        }
        return first;
      },
      [keyword, regionType, page, size, params.focus,params.page,params.layout],
    ),
  );
  const filters = (
    <form
      className="filters"
      onSubmit={(e) => {
        e.preventDefault();
        const q = readFilters(e.currentTarget);
        if (q) go('regions', { ...q, layout: params.layout ?? 'map' });
      }}
    >
      <label>
        区域名称
        <Input
          placeholder="请输入区域名称"
          name="keyword"
          defaultValue={keyword}
          maxLength={64}
        />
      </label>
      <label>
        区域类型
        <select name="regionType" defaultValue={regionType}>
          <option value="">全部</option>
          <option value="FOREST">林地</option>
          <option value="GRASS">草地</option>
        </select>
      </label>
      <Button type="primary" htmlType="submit">
        查询
      </Button>
      <Button htmlType="reset" onClick={() => go('regions')}>
        重置
      </Button>
    </form>
  );
  return (
    <div className={mapView ? 'region-map-view' : undefined}>
      <Heading title={ranger ? '我的管护片区' : '管护片区'}>
        {ranger
          ? '选择可管护的片区，查看当地的环境采样记录。'
          : '通过地图或明细查找管护片区，查看当地的环境采样。'}
      </Heading>
      <div className={mapView ? 'atlas-controls' : undefined}>
        <nav className="tabs" aria-label="片区展示方式">
          <a
            href={href('regions', { ...params, layout: 'map' })}
            aria-current={params.layout !== 'list' ? 'page' : undefined}
          >
            地形地图
          </a>
          <a
            href={href('regions', { ...params, layout: 'list' })}
            aria-current={params.layout === 'list' ? 'page' : undefined}
          >
            片区明细
          </a>
        </nav>
        {mapView ? (
          <details className="atlas-filter">
            <summary>{keyword || regionType ? '筛选片区（已应用）' : '筛选片区'}</summary>
            {filters}
          </details>
        ) : filters}
      </div>
      <Result state={state}>
        {(data) => (
          <>
            {mapView ? (
              <RegionMap regions={data.items} focus={params.focus} />
            ) : (
              <Table
                dataSource={data.items}
                rowKey="regionId"
                locale={tableLocale}
                pagination={false}
                scroll={{ x: 800 }}
                columns={[
                  {
                    title: '管护片区',
                    render: (_, r) => (
                      <>
                        <strong>
                          <a href={href('monitor', { regionId: r.regionId })}>{r.regionName}</a>
                        </strong>
                        {!ranger && <small>{r.regionCode}</small>}
                      </>
                    ),
                  },
                  {
                    title: '类型',
                    render: (_, r) => (
                      <span className={'chip ' + (r.regionType === 'GRASS' ? 'ochre' : '')}>
                        {{ FOREST: '林地', GRASS: '草地' }[r.regionType] ?? '未知'}
                      </span>
                    ),
                  },

                  {
                    title: '经纬度',
                    render: (_, r) => (
                      <div className="coords">
                        经度 {r.longitude}°<br />
                        纬度 {r.latitude}°
                      </div>
                    ),
                  },
                  {
                    title: '状态',
                    render: (_, r) =>
                      r.isActive === undefined ? '未知' : r.isActive ? '启用' : '停用',
                  },
                  {
                    title: '操作',
                    render: (_, r) => (
                      <a href={href('monitor', { regionId: r.regionId })}>查看监测 →</a>
                    ),
                  },
                ]}
              />
            )}
            <Pager view="regions" params={{...params,page:String(data.page)}} total={data.total} />
          </>
        )}
      </Result>
    </div>
  );
}
