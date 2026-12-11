import { SiteLink } from '../components/SiteLink';
import {
  defaultShopOrder,
  roleLabels,
  shopSortHasOrder,
  shopSorts,
  type Role,
  type Shop,
  type ShopDiscoverCandidate,
} from '@sytime/shared';
import { useQuery } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { Pager } from '../components/Collections';
import { ShopCard } from '../components/ShopCard';
import { ShopMap, shopHue, type ShopMeta } from '../components/ShopMap';
import { Empty, ErrorState, Icon, Loading, PageHead } from '../components/ui';
import { distance, endpoint, loginUrl } from '../lib/api';
import { useSession } from '../lib/session';
import { SHOPS_PAGE_SIZE, shopFilters, shopMapPointsPath, shopsPath } from '../lib/navigation';
import { useUrlSearch } from '../lib/useUrlSearch';
function buildRecommendHref(c: ShopDiscoverCandidate) {
  const qs = new URLSearchParams({
    amap_poi_id: c.amap_poi_id,
    name: c.name,
    address: c.address,
    type: c.type,
    lat: String(c.lat),
    lng: String(c.lng),
  });
  if (c.location_note) qs.set('location_note', c.location_note);
  if (c.dianping_url) qs.set('dianping_url', c.dianping_url);
  return `/shop-new?${qs.toString()}`;
}
const ranges = [
  {
    label: '距苏州中学本部（米）',
    min: 'distance_min_m',
    max: 'distance_max_m',
    ids: ['distanceMin', 'distanceMax'],
    limit: 50000,
    step: 50,
  },
  {
    label: '步行时间（分钟）',
    min: 'walk_min',
    max: 'walk_max',
    ids: ['walkMin', 'walkMax'],
    limit: 240,
    step: 1,
  },
  {
    label: '点赞数',
    min: 'likes_min',
    max: 'likes_max',
    ids: ['likesMin', 'likesMax'],
    limit: 1000000,
    step: 1,
  },
  {
    label: '评价数',
    min: 'reviews_min',
    max: 'reviews_max',
    ids: ['reviewsMin', 'reviewsMax'],
    limit: 1000000,
    step: 1,
  },
  {
    label: '评分（1–5）',
    min: 'rating_min',
    max: 'rating_max',
    ids: ['ratingMin', 'ratingMax'],
    limit: 5,
    step: 0.1,
  },
];
export function ShopsPage() {
  const { user, token } = useSession();
  const [paramsState, updateSearch] = useUrlSearch({ pendingSearch: true });
  const filters = useMemo<Record<string, string>>(
    () => shopFilters(paramsState, user),
    [paramsState, user],
  );
  const page = Math.max(1, Number(paramsState.page) || 1);
  const setPage = (value: number) =>
    updateSearch({ ...filters, page: value > 1 ? String(value) : undefined });
  const [search, setSearch] = useState(filters.q || '');
  const [discoverExpanded, setDiscoverExpanded] = useState(false);
  useEffect(() => {
    const timer = setTimeout(() => {
      setSearch(filters.q || '');
      setDiscoverExpanded(false);
    }, 250);
    return () => clearTimeout(timer);
  }, [filters.q]);
  // Make initial defaults shareable and keep an open list independent of later preference saves.
  useEffect(() => {
    if (
      paramsState.sort !== filters.sort ||
      paramsState.order !== filters.order ||
      paramsState.type === undefined
    )
      updateSearch({ sort: filters.sort, order: filters.order, type: filters.type });
  }, [
    paramsState.sort,
    paramsState.order,
    paramsState.type,
    filters.sort,
    filters.order,
    filters.type,
    updateSearch,
  ]);
  const query = useQuery(
    endpoint<{
      shops: Shop[];
      total: number;
      types: { all: string[] };
      can_create: boolean;
      create_min_role: Role;
      area: { text: string };
    }>(shopsPath({ ...filters, q: search, page: String(page) })),
  );
  const meta = useQuery(endpoint<ShopMeta>('/api/shops/meta'));
  const mapEnabled = !!(meta.data?.map.static_map_configured || meta.data?.map.key_configured);
  const mapPoints = useQuery({
    ...endpoint<{ points: Shop[]; total: number }>(
      shopMapPointsPath({ ...filters, q: search }),
      false,
    ),
    enabled: mapEnabled,
  });
  const trimmedSearch = search.trim();
  const discoverEnabled = !!(meta.data?.poi_search_configured && trimmedSearch.length >= 2);
  const discover = useQuery({
    ...endpoint<{ configured: boolean; query: string; candidates: ShopDiscoverCandidate[] }>(
      `/api/shops/discover?q=${encodeURIComponent(trimmedSearch)}`,
      false,
    ),
    enabled: discoverEnabled,
  });
  const discoverNew = (discover.data?.candidates || []).filter((c) => !c.in_list);
  const rows = query.data?.shops || [];
  const total = query.data?.total ?? rows.length;
  const pages = Math.max(1, Math.ceil(total / SHOPS_PAGE_SIZE));
  const current = Math.min(page, pages);
  useEffect(() => {
    if (query.isSuccess && total > 0 && page > pages) {
      updateSearch({ ...filters, page: pages > 1 ? String(pages) : undefined }, { replace: true });
    }
  }, [query.isSuccess, total, page, pages, filters, updateSearch]);
  function change(key: string, value: string) {
    updateSearch(
      {
        sort: filters.sort,
        order: key === 'sort' ? defaultShopOrder(value) : filters.order,
        type: filters.type,
        [key]: value,
        page: undefined,
      },
      { replace: key !== 'sort' && key !== 'order' },
    );
  }
  return (
    <main id="main" className="workspace workspace--shops">
      <aside className="workspace__sidebar" aria-label="美食筛选">
        <PageHead
          title="三元坊必吃榜"
          eyebrow="同学精选周边美食"
          description="由同学们共同推荐与评价沉淀的校园周边好店。搜索可联动周边地图地点，一键推荐未上榜店铺；距离与步行时间均为步行路线距离。"
        >
          <span id="createAction">
            {meta.data?.can_create && (
              <SiteLink className="btn btn--primary" href="/shop-new">
                <Icon name="plus" className="icon--sm" />
                推荐店铺
              </SiteLink>
            )}
          </span>
        </PageHead>
        <div className="stack u-mb-4">
          <div className="filter-bar" id="typeFilter" role="radiogroup" aria-label="店铺类型筛选">
            {['', ...(meta.data?.types.all || [])].map((type) => (
              <label className="chip" key={type}>
                <input
                  className="chip__input"
                  type="radio"
                  name="type"
                  value={type}
                  checked={(filters.type || '') === type}
                  onChange={() => change('type', type)}
                />
                <span className="chip__face">{type || '全部'}</span>
              </label>
            ))}
          </div>
          <div className="shop-sort-controls">
            <div className="field">
              <label className="field__label" htmlFor="sortSelect">
                排序方式
              </label>
              <select
                className="select select--sm"
                id="sortSelect"
                value={filters.sort}
                onChange={(e) => change('sort', e.target.value)}
              >
                {Object.entries(shopSorts).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </div>
            {shopSortHasOrder(filters.sort) && (
              <div className="field">
                <label className="field__label" htmlFor="sortOrderSelect">
                  排序顺序
                </label>
                <select
                  className="select select--sm"
                  id="sortOrderSelect"
                  value={filters.order}
                  onChange={(e) => change('order', e.target.value)}
                >
                  <option value="asc">从低到高</option>
                  <option value="desc">从高到低</option>
                </select>
              </div>
            )}
          </div>
        </div>
        <section className="card shop-search u-mb-4" aria-labelledby="searchTitle">
          <div className="shop-search__grid">
            <div className="field shop-search__text">
              <label className="field__label" id="searchTitle" htmlFor="shopSearch">
                搜索店名、道路或商场
              </label>
              <input
                className="input"
                id="shopSearch"
                type="search"
                maxLength={80}
                placeholder="例如：十全街、购物中心、面馆"
                autoComplete="off"
                value={filters.q || ''}
                onChange={(e) => change('q', e.target.value)}
              />
            </div>
            {ranges.map((r) => (
              <fieldset className="shop-search__range" key={r.min}>
                <legend>{r.label}</legend>
                <label className="sr-only" htmlFor={r.ids[0]}>
                  最小{r.label}
                </label>
                <input
                  className="input"
                  id={r.ids[0]}
                  type="number"
                  min="0"
                  max={r.limit}
                  step={r.step}
                  inputMode="decimal"
                  placeholder="最小"
                  value={filters[r.min] || ''}
                  onChange={(e) => change(r.min, e.target.value)}
                />
                <span aria-hidden="true">至</span>
                <label className="sr-only" htmlFor={r.ids[1]}>
                  最大{r.label}
                </label>
                <input
                  className="input"
                  id={r.ids[1]}
                  type="number"
                  min="0"
                  max={r.limit}
                  step={r.step}
                  inputMode="decimal"
                  placeholder="最大"
                  value={filters[r.max] || ''}
                  onChange={(e) => change(r.max, e.target.value)}
                />
              </fieldset>
            ))}
            <button
              type="button"
              className="btn btn--sm shop-search__clear"
              id="clearShopFilters"
              onClick={() => {
                updateSearch(
                  Object.fromEntries([
                    ...Object.keys(filters).map((key) => [key, undefined]),
                    ['sort', 'campus'],
                    ['order', 'asc'],
                    ['type', ''],
                    ['page', undefined],
                  ]),
                );
              }}
            >
              清除筛选
            </button>
          </div>
        </section>
      </aside>
      <div className="workspace__content">
        <section className="card u-mb-6" aria-labelledby="mapTitle">
          <div className="row row--between u-mb-4">
            <div>
              <h2 className="section__title" id="mapTitle">
                附近地图
              </h2>
              <p className="u-muted u-fs-sm" id="areaText">
                覆盖范围：{meta.data?.area.text || '加载中…'}
              </p>
            </div>
          </div>
          <ShopMap meta={meta.data} shops={mapPoints.data?.points ?? rows} />
        </section>
        <p className="u-muted u-fs-sm u-mb-4" id="shopSummary" role="status">
          {query.isPending
            ? '正在加载店铺…'
            : query.error
              ? '店铺加载失败，请重试'
              : `共 ${total} 家店铺 · 第 ${current} / ${pages} 页`}
        </p>
        <span className="sr-only" aria-live="polite" id="shopLive">
          {query.isSuccess
            ? `找到 ${total} 家店铺，${shopSorts[filters.sort as keyof typeof shopSorts]}${shopSortHasOrder(filters.sort) ? (filters.order === 'asc' ? '，从低到高' : '，从高到低') : ''}`
            : ''}
        </span>
        {query.isPending ? (
          <Loading />
        ) : query.error ? (
          <ErrorState error={query.error} retry={query.refetch} />
        ) : (
          <div className="grid grid--lg" id="shopGrid">
            {rows.length ? (
              rows.map((shop) => <ShopCard shop={shop} key={shop.id} />)
            ) : (
              <Empty
                title={
                  trimmedSearch || filters.type
                    ? '榜单中暂未找到相关店铺'
                    : '必吃榜正在等待第一家好店'
                }
                description={
                  discoverEnabled
                    ? '可在下方查看高德周边实时候选并一键推荐上榜，或尝试其他筛选条件。'
                    : meta.data?.can_create
                      ? '还没有收录符合条件的店铺，欢迎推荐你吃过的周边好店。'
                      : '试试其他关键词或清除筛选。'
                }
                icon="store"
              >
                {meta.data?.can_create && (
                  <SiteLink className="btn btn--primary btn--sm" href="/shop-new">
                    <Icon name="plus" className="icon--sm" />
                    推荐新店铺
                  </SiteLink>
                )}
              </Empty>
            )}
          </div>
        )}
        {discoverEnabled && (
          <section className="card shop-discover u-mt-6" aria-labelledby="discoverTitle">
            <div className="row row--between u-mb-3">
              <div>
                <h2 className="section__title" id="discoverTitle">
                  高德周边实时候选
                </h2>
                <p className="u-muted u-fs-sm">
                  搜索「{trimmedSearch}」找到的姑苏区门店，按距苏州中学本部由近到远排列
                </p>
              </div>
              {discoverNew.length > 0 && (
                <span className="u-muted u-fs-xs">共 {discoverNew.length} 家未上榜</span>
              )}
            </div>
            {discover.isPending ? (
              <Loading />
            ) : discover.error ? (
              <p className="u-muted u-fs-sm">周边地图检索暂不可用，可前往「推荐店铺」手动录入。</p>
            ) : discoverNew.length > 0 ? (
              <>
                <div className="shop-discover__list">
                  {discoverNew.slice(0, 4).map((c) => (
                    <div className="shop-discover__item" key={c.amap_poi_id}>
                      <div className="shop-discover__info">
                        <div className="row row--sm">
                          <strong>{c.name}</strong>
                          <span className="tag" data-hue={shopHue(c.type)}>
                            {c.type}
                          </span>
                          {c.approx_distance_m != null && (
                            <span
                              className={`shop-dist-pill${c.approx_distance_m <= 800 ? ' is-near' : ''}`}
                            >
                              距校约 {distance(c.approx_distance_m)}
                            </span>
                          )}
                          {c.pending && (
                            <span className="tag" data-hue="ochre">
                              审核中
                            </span>
                          )}
                        </div>
                        <p className="u-muted u-fs-sm">{c.address || '姑苏区周边'}</p>
                      </div>
                      <div className="shop-discover__action">
                        {c.pending ? (
                          <span className="u-muted u-fs-xs">待审核收录</span>
                        ) : meta.data?.can_create ? (
                          <SiteLink
                            className="btn btn--primary btn--sm"
                            href={buildRecommendHref(c)}
                          >
                            <Icon name="plus" className="icon--sm" />
                            推荐并上榜
                          </SiteLink>
                        ) : (
                          <SiteLink className="btn btn--sm" href={loginUrl()}>
                            登录后推荐
                          </SiteLink>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
                {discoverNew.length > 4 && (
                  <>
                    <div
                      className={`shop-picker-collapse${discoverExpanded ? ' is-open' : ''}`}
                      aria-hidden={!discoverExpanded}
                    >
                      <div className="shop-picker-collapse__inner">
                        <div className="shop-discover__list u-mt-3">
                          {discoverNew.slice(4).map((c) => (
                            <div className="shop-discover__item" key={c.amap_poi_id}>
                              <div className="shop-discover__info">
                                <div className="row row--sm">
                                  <strong>{c.name}</strong>
                                  <span className="tag" data-hue={shopHue(c.type)}>
                                    {c.type}
                                  </span>
                                  {c.approx_distance_m != null && (
                                    <span className="shop-dist-pill">
                                      距校约 {distance(c.approx_distance_m)}
                                    </span>
                                  )}
                                  {c.pending && (
                                    <span className="tag" data-hue="ochre">
                                      审核中
                                    </span>
                                  )}
                                </div>
                                <p className="u-muted u-fs-sm">{c.address || '姑苏区周边'}</p>
                              </div>
                              <div className="shop-discover__action">
                                {c.pending ? (
                                  <span className="u-muted u-fs-xs">待审核收录</span>
                                ) : meta.data?.can_create ? (
                                  <SiteLink
                                    className="btn btn--primary btn--sm"
                                    href={buildRecommendHref(c)}
                                    tabIndex={discoverExpanded ? undefined : -1}
                                  >
                                    <Icon name="plus" className="icon--sm" />
                                    推荐并上榜
                                  </SiteLink>
                                ) : (
                                  <SiteLink
                                    className="btn btn--sm"
                                    href={loginUrl()}
                                    tabIndex={discoverExpanded ? undefined : -1}
                                  >
                                    登录后推荐
                                  </SiteLink>
                                )}
                              </div>
                            </div>
                          ))}
                        </div>
                      </div>
                    </div>
                    <button
                      type="button"
                      className="shop-expand-btn u-mt-3"
                      aria-expanded={discoverExpanded}
                      onClick={() => setDiscoverExpanded((v) => !v)}
                    >
                      <span>
                        {discoverExpanded
                          ? '收起较远门店'
                          : `展开其余 ${discoverNew.length - 4} 家较远门店`}
                      </span>
                      <span
                        className={`shop-expand-btn__chevron${discoverExpanded ? ' is-open' : ''}`}
                        aria-hidden="true"
                      >
                        ▾
                      </span>
                    </button>
                  </>
                )}
              </>
            ) : (
              <p className="u-muted u-fs-sm">
                没有更多未上榜的周边匹配店铺。
                {meta.data?.can_create && (
                  <>
                    {' '}
                    如果是巷口小店或流动摊位，可前往{' '}
                    <SiteLink href="/shop-new?mode=manual">手动录入</SiteLink>。
                  </>
                )}
              </p>
            )}
          </section>
        )}
        <Pager
          id="pager"
          page={current}
          totalPages={pages}
          onChange={(p) => {
            setPage(p);
            document.getElementById('shopSummary')?.scrollIntoView({ block: 'start' });
          }}
        />
        <div className="callout u-mt-6" id="addHint" hidden={!token || meta.data?.can_create}>
          <span className="callout__text" id="addHintText">
            添加店铺需要「{roleLabels[(meta.data?.create_min_role || 'student') as Role]}
            」及以上权限，当前账号暂无此权限。
          </span>
          <span className="callout__actions" id="addHintActions" />
        </div>
      </div>
    </main>
  );
}
