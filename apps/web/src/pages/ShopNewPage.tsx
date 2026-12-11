import { SiteLink } from '../components/SiteLink';
import { useUnsavedForm } from '../lib/useUnsavedForm';
import type { Shop, ShopDiscoverCandidate } from '@sytime/shared';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Fragment, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { ShopMap, shopHue, type ShopMeta } from '../components/ShopMap';
import { Empty, ErrorState, Icon, Loading, Submit, useToast } from '../components/ui';
import { api, ApiError, distance, endpoint, loginUrl, money } from '../lib/api';
import { useSession } from '../lib/session';
import { ShopsMap } from '../maps/shops';

type ResolvedPoi = {
  configured: boolean;
  inside_area: boolean;
  duplicate_shop_id: number | null;
  address?: string;
  campus_distance_m?: number;
  campus_walk_min?: number;
  metro_station?: string;
  metro_exit?: string;
  metro_distance_m?: number;
  metro_walk_min?: number;
};

type WizardStep = 1 | 2 | 3;

const WIZARD_STEPS: { step: WizardStep; title: string; subtitle: string }[] = [
  { step: 1, title: '找店定位', subtitle: '搜索离校最近的门店并选定' },
  { step: 2, title: '核对信息', subtitle: '确认分类、地图位置与补充说明' },
  { step: 3, title: '首评与提交', subtitle: '顺手写条评价或直接提交上榜' },
];

function readInitialPoi(): ShopDiscoverCandidate | null {
  const qs = new URLSearchParams(location.search);
  const amap_poi_id = (qs.get('amap_poi_id') || '').trim();
  const name = (qs.get('name') || '').trim();
  const lat = Number(qs.get('lat'));
  const lng = Number(qs.get('lng'));
  if (!amap_poi_id || !name || !Number.isFinite(lat) || !Number.isFinite(lng)) return null;
  return {
    amap_poi_id,
    name,
    address: (qs.get('address') || '').trim(),
    type: (qs.get('type') || '正餐').trim(),
    lat,
    lng,
    location_note: (qs.get('location_note') || '').trim(),
    dianping_url: (qs.get('dianping_url') || '').trim(),
    in_list: false,
    shop_id: null,
    pending: false,
  };
}

function prefersReducedMotion() {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  );
}

export function ShopNewPage() {
  const { token } = useSession();
  const toast = useToast();
  const draft = useUnsavedForm();
  const meta = useQuery(endpoint<ShopMeta>('/api/shops/meta'));

  const initialPoi = useMemo(() => readInitialPoi(), []);
  const initialManual = useMemo(
    () => new URLSearchParams(location.search).get('mode') === 'manual',
    [],
  );

  const [mode, setMode] = useState<'search' | 'manual'>(
    initialPoi ? 'search' : initialManual ? 'manual' : 'search',
  );
  const [step, setStep] = useState<WizardStep>(1);
  const [stepDir, setStepDir] = useState<'forward' | 'backward'>('forward');

  const [searchInput, setSearchInput] = useState(initialPoi?.name || '');
  const [debouncedSearch, setDebouncedSearch] = useState(initialPoi?.name || '');
  const [selectedPoi, setSelectedPoi] = useState<ShopDiscoverCandidate | null>(initialPoi);
  const [pickerOpen, setPickerOpen] = useState(!initialPoi);
  const [showAllCandidates, setShowAllCandidates] = useState(false);
  const [pickingPoiId, setPickingPoiId] = useState<string | null>(null);
  const [resolving, setResolving] = useState(false);

  // Core shop fields
  const [name, setName] = useState(initialPoi?.name || '');
  const [address, setAddress] = useState(initialPoi?.address || '');
  const [locationNote, setLocationNote] = useState(initialPoi?.location_note || '');
  const [dianpingUrl, setDianpingUrl] = useState(initialPoi?.dianping_url || '');
  const [type, setType] = useState(initialPoi?.type || '');
  const [customType, setCustomType] = useState('');
  const [lat, setLat] = useState(initialPoi ? String(initialPoi.lat) : '');
  const [lng, setLng] = useState(initialPoi ? String(initialPoi.lng) : '');
  const [campusDist, setCampusDist] = useState('');
  const [campusWalk, setCampusWalk] = useState('');
  const [metroStation, setMetroStation] = useState('');
  const [metroExit, setMetroExit] = useState('');
  const [metroDist, setMetroDist] = useState('');
  const [metroWalk, setMetroWalk] = useState('');

  // Optional first review bundled with recommendation
  const [withReview, setWithReview] = useState(false);
  const [reviewRating, setReviewRating] = useState('');
  const [reviewContent, setReviewContent] = useState('');
  const [reviewGuests, setReviewGuests] = useState('');
  const [reviewTotal, setReviewTotal] = useState('');

  const [errors, setErrors] = useState<Record<string, string>>({});
  const [duplicate, setDuplicate] = useState<number | null>(null);
  const resolvedPoiRef = useRef<string>('');
  const collapseTimerRef = useRef<number | null>(null);
  const wizardTopRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const t = setTimeout(() => {
      setDebouncedSearch(searchInput.trim());
      setShowAllCandidates(false);
    }, 260);
    return () => clearTimeout(t);
  }, [searchInput]);

  useEffect(() => {
    return () => {
      if (collapseTimerRef.current !== null) window.clearTimeout(collapseTimerRef.current);
    };
  }, []);

  useEffect(() => {
    if (meta.data && !meta.data.poi_search_configured && !initialPoi) {
      setMode('manual');
    }
  }, [meta.data, initialPoi]);

  const discover = useQuery({
    ...endpoint<{ configured: boolean; query: string; candidates: ShopDiscoverCandidate[] }>(
      `/api/shops/discover?q=${encodeURIComponent(debouncedSearch)}`,
      false,
    ),
    enabled: !!(
      meta.data?.poi_search_configured &&
      mode === 'search' &&
      debouncedSearch.length >= 1
    ),
  });

  function goToStep(next: WizardStep) {
    if (next === step) return;
    setStepDir(next > step ? 'forward' : 'backward');
    setStep(next);
    setErrors({});
    if (wizardTopRef.current) {
      const rect = wizardTopRef.current.getBoundingClientRect();
      if (rect.top < 0 || rect.top > window.innerHeight * 0.4) {
        wizardTopRef.current.scrollIntoView({
          behavior: prefersReducedMotion() ? 'auto' : 'smooth',
          block: 'start',
        });
      }
    }
  }

  async function resolveRoute(
    pointLat: number,
    pointLng: number,
    opts?: { poiId?: string; poiName?: string; poiAddr?: string },
  ) {
    setResolving(true);
    setDuplicate(null);
    try {
      const qs = new URLSearchParams({
        lat: String(pointLat),
        lng: String(pointLng),
      });
      if (opts?.poiId) qs.set('amap_poi_id', opts.poiId);
      if (opts?.poiName) qs.set('name', opts.poiName);
      if (opts?.poiAddr) qs.set('address', opts.poiAddr);
      const res = await api<ResolvedPoi>(`/api/shops/resolve-poi?${qs.toString()}`);
      if (res.duplicate_shop_id) {
        setDuplicate(res.duplicate_shop_id);
      }
      if (!res.inside_area) {
        setErrors((prev) => ({ ...prev, sLat: '该位置不在苏州市姑苏区收录范围内' }));
      } else {
        setErrors((prev) => {
          const next = { ...prev };
          delete next.sLat;
          return next;
        });
      }
      if (res.address && !opts?.poiAddr) setAddress(res.address);
      if (res.campus_distance_m) setCampusDist(String(res.campus_distance_m));
      if (res.campus_walk_min) setCampusWalk(String(res.campus_walk_min));
      if (res.metro_station) {
        setMetroStation(res.metro_station);
        setMetroExit(res.metro_exit || '');
        setMetroDist(res.metro_distance_m ? String(res.metro_distance_m) : '');
        setMetroWalk(res.metro_walk_min ? String(res.metro_walk_min) : '');
      }
      if (!res.configured && meta.data?.map.key_configured) {
        const anchor = meta.data.map.anchors.find((a) => a.key === 'campus');
        if (anchor && anchor.lat != null && anchor.lng != null) {
          await ShopsMap.load(meta.data.map.js_key, meta.data.map.security_code);
          const route = await ShopsMap.walk(null, anchor, { lat: pointLat, lng: pointLng });
          setCampusDist(String(route.meters));
          setCampusWalk(String(route.minutes));
          toast('已按高德步行路线填入，请核对');
        }
      }
    } catch (e) {
      toast((e as Error).message || '自动测算失败，可手动填写距离', 'error');
    } finally {
      setResolving(false);
    }
  }

  useEffect(() => {
    if (!initialPoi || !meta.data?.can_create) return;
    if (resolvedPoiRef.current === initialPoi.amap_poi_id) return;
    resolvedPoiRef.current = initialPoi.amap_poi_id;
    void resolveRoute(initialPoi.lat, initialPoi.lng, {
      poiId: initialPoi.amap_poi_id,
      poiName: initialPoi.name,
      poiAddr: initialPoi.address,
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [initialPoi, meta.data?.can_create]);

  function selectCandidate(candidate: ShopDiscoverCandidate) {
    if (collapseTimerRef.current !== null) window.clearTimeout(collapseTimerRef.current);
    setPickingPoiId(candidate.amap_poi_id);
    setSelectedPoi(candidate);
    setName(candidate.name);
    setAddress(candidate.address || '');
    setLocationNote(candidate.location_note || '');
    setDianpingUrl(candidate.dianping_url || '');
    setType(candidate.type || '正餐');
    setCustomType('');
    setLat(String(candidate.lat));
    setLng(String(candidate.lng));
    setCampusDist('');
    setCampusWalk('');
    setMetroStation('');
    setMetroExit('');
    setMetroDist('');
    setMetroWalk('');
    setErrors({});
    resolvedPoiRef.current = candidate.amap_poi_id;
    void resolveRoute(candidate.lat, candidate.lng, {
      poiId: candidate.amap_poi_id,
      poiName: candidate.name,
      poiAddr: candidate.address,
    });
    const delay = prefersReducedMotion() ? 0 : 250;
    collapseTimerRef.current = window.setTimeout(() => {
      setPickerOpen(false);
      setPickingPoiId(null);
      collapseTimerRef.current = null;
    }, delay);
  }

  const mutation = useMutation({
    mutationFn: () => {
      const resolvedType = type === '__other' ? customType.trim() : type;
      const body: Record<string, unknown> = {
        name: name.trim(),
        address: address.trim(),
        location_note: locationNote.trim(),
        dianping_url: dianpingUrl.trim(),
        type: resolvedType,
        lat: Number(lat),
        lng: Number(lng),
        source: mode === 'search' && selectedPoi ? 'amap_pick' : 'manual',
      };
      if (mode === 'search' && selectedPoi?.amap_poi_id) {
        body.amap_poi_id = selectedPoi.amap_poi_id;
      }
      if (campusDist.trim()) body.campus_distance_m = Number(campusDist);
      if (campusWalk.trim()) body.campus_walk_min = Number(campusWalk);
      if (metroStation.trim()) {
        body.metro_station = metroStation.trim();
        body.metro_exit = metroExit.trim();
        body.metro_distance_m = Number(metroDist);
        body.metro_walk_min = Number(metroWalk);
      }
      if (withReview && reviewRating) {
        body.initial_review = {
          rating: Number(reviewRating),
          content: reviewContent.trim(),
          ...(reviewGuests.trim() ? { guests: Number(reviewGuests) } : {}),
          ...(reviewTotal.trim() ? { total_price: Number(reviewTotal) } : {}),
        };
      }
      return api<{ id?: number; status: string; published?: boolean; published_id?: number }>(
        '/api/shops',
        { method: 'POST', body },
      );
    },
    onSuccess: (data) => {
      draft.clean();
      if (data?.published && data?.published_id) {
        toast('店铺已直接发布上榜');
        location.href = `/shop?id=${String(data.published_id)}`;
        return;
      }
      toast(withReview ? '店铺推荐与首条评价已提交审核' : '店铺推荐已提交审核');
      location.href = '/profile';
    },
    onError: (e) => {
      toast(e.message, 'error');
      if (e instanceof ApiError) {
        if (e.data.existing_id) setDuplicate(Number(e.data.existing_id));
        if (e.data.fields && typeof e.data.fields === 'object') {
          setErrors(e.data.fields as Record<string, string>);
        }
      }
    },
  });

  if (meta.isPending)
    return (
      <main id="main" className="main container">
        <Loading />
      </main>
    );
  if (meta.error)
    return (
      <main id="main" className="main container">
        <ErrorState error={meta.error} retry={meta.refetch} />
      </main>
    );

  const can = !!(token && meta.data.can_create);
  const presetTypes = meta.data.types.presets || meta.data.types.preset || meta.data.types.all;
  const resolvedTypeLabel = (type === '__other' ? customType.trim() : type) || '未分类';
  const latNum = Number(lat);
  const lngNum = Number(lng);
  const hasPoint =
    lat.trim() !== '' && lng.trim() !== '' && Number.isFinite(latNum) && Number.isFinite(lngNum);
  const preview: Shop[] = hasPoint
    ? [
        {
          id: 0,
          name: name.trim() || '新店铺',
          type: resolvedTypeLabel,
          address: address.trim(),
          lat: latNum,
          lng: lngNum,
          campus_distance_m: Number(campusDist) || 0,
          campus_walk_min: Number(campusWalk) || 0,
          metro_distance_m: Number(metroDist) || 0,
          metro_walk_min: Number(metroWalk) || 0,
          metro_station: metroStation,
          metro_exit: metroExit,
          likes_count: 0,
          reviews_count: 0,
          ratings_count: 0,
          rating_avg: null,
          user_liked: false,
        },
      ]
    : [];

  const candidates = discover.data?.candidates || [];
  const primaryCandidates = candidates.slice(0, 4);
  const extraCandidates = candidates.slice(4);

  function validateStep2(): boolean {
    const next: Record<string, string> = {};
    if (!type || (type === '__other' && !customType.trim())) {
      next.typeField = '请选择或填写店铺类型';
    }
    if (dianpingUrl.trim()) {
      try {
        const u = new URL(dianpingUrl.trim());
        const host = u.hostname.toLowerCase();
        if (
          u.protocol !== 'https:' ||
          !(host === 'dianping.com' || host.endsWith('.dianping.com'))
        ) {
          next.dianping_url = '请输入 https://*.dianping.com/ 下的有效链接';
        }
      } catch {
        next.dianping_url = '请输入有效的大众点评链接';
      }
    }
    setErrors(next);
    return Object.keys(next).length === 0;
  }

  function handleSubmit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const next: Record<string, string> = {};
    if (mode === 'search' && !selectedPoi) {
      next.search = '请先搜索并选择一家店铺，或切换到「手动录入」';
    }
    if (!name.trim()) next.sName = '请填写店铺名称';
    if (!address.trim()) next.sAddr = '请填写店铺地址';
    else if (
      !(mode === 'search' && selectedPoi?.amap_poi_id) &&
      (!/[路街巷弄坊道河沿]/.test(address) || !/[0-9０-９]+\s*号/.test(address))
    ) {
      next.sAddr = '请填写道路/巷坊名与门牌号（如十梓街 123 号）';
    }
    if (!type || (type === '__other' && !customType.trim())) next.typeField = '请选择店铺类型';
    if (!hasPoint) next.sLat = '请提供有效的地图坐标';
    if (!campusDist.trim() && !meta.data?.poi_search_configured) {
      next.sCampusDist = '请填写校园步行距离';
    }
    if (!campusWalk.trim() && !meta.data?.poi_search_configured) {
      next.sCampusWalk = '请填写校园步行时间';
    }
    if (withReview && !reviewRating) {
      next.reviewRating = '请选择 1–5 星评分，或关闭“附带首条评价”';
    }
    setErrors(next);
    if (Object.keys(next).length) return;
    mutation.mutate();
  }

  function renderCandidateRow(c: ShopDiscoverCandidate, tabDisabled = false) {
    const isSelected = selectedPoi?.amap_poi_id === c.amap_poi_id;
    const isPicking = pickingPoiId === c.amap_poi_id;
    const isNear = c.approx_distance_m != null && c.approx_distance_m <= 800;
    const disabledPick = c.in_list || c.pending;
    return (
      <li
        key={c.amap_poi_id}
        className={`shop-new-picker__item${isSelected ? ' is-selected' : ''}${isPicking ? ' is-picking' : ''}${disabledPick ? ' is-disabled' : ''}`}
      >
        <div className="shop-new-picker__meta">
          <div className="row row--sm">
            <strong>{c.name}</strong>
            <span className="tag" data-hue={shopHue(c.type)}>
              {c.type}
            </span>
            {c.approx_distance_m != null && (
              <span className={`shop-dist-pill${isNear ? ' is-near' : ''}`}>
                距校约 {distance(c.approx_distance_m)}
              </span>
            )}
            {c.in_list && (
              <span className="tag" data-hue="bamboo">
                已在榜中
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
        <div className="shop-new-picker__action">
          {c.in_list && c.shop_id ? (
            <SiteLink
              className="btn btn--sm"
              href={`/shop?id=${c.shop_id}`}
              tabIndex={tabDisabled ? -1 : undefined}
            >
              查看详情
            </SiteLink>
          ) : c.pending ? (
            <span className="u-muted u-fs-xs">等待审核</span>
          ) : (
            <button
              type="button"
              className={`btn btn--sm shop-pick-btn${isSelected || isPicking ? ' btn--primary is-checked' : ''}`}
              tabIndex={tabDisabled ? -1 : undefined}
              onClick={() => selectCandidate(c)}
            >
              {isPicking ? (
                <>
                  <span className="shop-pick-btn__check" aria-hidden="true">
                    ✓
                  </span>
                  已选中
                </>
              ) : isSelected ? (
                '已选定'
              ) : (
                '选择这家'
              )}
            </button>
          )}
        </div>
      </li>
    );
  }

  return (
    <main id="main" className="main container container--form">
      <SiteLink className="back-link" href="/shops">
        <Icon name="arrow-left" className="icon--sm" />
        返回必吃榜
      </SiteLink>

      <div className="shop-new-head" ref={wizardTopRef}>
        <div>
          <h1
            className="page-head__title"
            style={{ fontSize: 'var(--fs-2xl)', marginBottom: 'var(--sp-1)' }}
          >
            推荐新店铺
          </h1>
          <p className="u-muted u-fs-sm" id="scopeText">
            收录范围：{meta.data.area.text} · 每位学生每天最多推荐 10 家
          </p>
        </div>
        {can && (
          <div
            className="segmented"
            role="tablist"
            aria-label="推荐店铺录入方式"
            id="shopNewModeTabs"
          >
            <button
              type="button"
              role="tab"
              className="segmented__item"
              aria-selected={mode === 'search'}
              disabled={!meta.data.poi_search_configured}
              onClick={() => {
                setMode('search');
                setStep(1);
                setErrors({});
              }}
            >
              <Icon name="search" className="icon--sm" />
              搜索周边（推荐）
            </button>
            <button
              type="button"
              role="tab"
              className="segmented__item"
              aria-selected={mode === 'manual'}
              onClick={() => {
                setMode('manual');
                setSelectedPoi(null);
                setErrors({});
              }}
            >
              <Icon name="edit" className="icon--sm" />
              手动录入
            </button>
          </div>
        )}
      </div>

      <div id="permNotice" hidden={can && !duplicate}>
        {!can ? (
          <Empty
            title={token ? '请通过社盟账号登录' : '登录后才能推荐店铺'}
            description="具备学生及以上权限后即可搜索并推荐周边好店，审核通过后上榜。"
          >
            <SiteLink className="btn btn--primary" href={loginUrl()}>
              {token ? '去认证' : '去登录'}
            </SiteLink>
          </Empty>
        ) : duplicate ? (
          <div className="callout u-mb-4">
            <span className="callout__text">
              这家店铺已经在必吃榜中了，可以直接前往查看或写评价。
            </span>
            <SiteLink className="btn btn--primary btn--sm" href={`/shop?id=${duplicate}`}>
              查看已有店铺
            </SiteLink>
          </div>
        ) : null}
      </div>

      {can && mode === 'search' && (
        <div className="shop-wizard">
          {/* 3-Step Visual Guided Stepper */}
          <nav className="shop-wizard__stepper" aria-label="推荐店铺步骤引导">
            <div className="shop-wizard__track" aria-hidden="true">
              <div
                className="shop-wizard__track-fill"
                style={{ width: `${((step - 1) / (WIZARD_STEPS.length - 1)) * 100}%` }}
              />
            </div>
            <ol className="shop-wizard__steps">
              {WIZARD_STEPS.map((item) => {
                const isDone = step > item.step;
                const isCurrent = step === item.step;
                const canJump =
                  item.step === 1 ||
                  (item.step === 2 && !!selectedPoi && !duplicate) ||
                  (item.step === 3 && !!selectedPoi && !duplicate && step >= 2);
                return (
                  <li
                    key={item.step}
                    className={`shop-wizard__step${isCurrent ? ' is-current' : ''}${isDone ? ' is-done' : ''}`}
                  >
                    <button
                      type="button"
                      className="shop-wizard__step-btn"
                      disabled={!canJump}
                      aria-current={isCurrent ? 'step' : undefined}
                      onClick={() => {
                        if (item.step === 3 && !validateStep2()) return;
                        goToStep(item.step);
                      }}
                    >
                      <span className="shop-wizard__badge" aria-hidden="true">
                        {isDone ? '✓' : item.step}
                      </span>
                      <span className="shop-wizard__step-text">
                        <strong>{item.title}</strong>
                        <small>{item.subtitle}</small>
                      </span>
                    </button>
                  </li>
                );
              })}
            </ol>
          </nav>

          <form
            id="shopForm"
            className="form"
            noValidate
            onInput={draft.onInput}
            onSubmit={handleSubmit}
          >
            {/* Step 1: Search & Pick POI */}
            {step === 1 && (
              <div key="wizard-step-1" className={`shop-wizard__stage is-${stepDir}`}>
                <section className="card shop-wizard__card" aria-labelledby="poiSearchTitle">
                  <div className="shop-wizard__guide">
                    <span className="shop-wizard__eyebrow">步骤 1 / 3</span>
                    <h2 className="section__title" id="poiSearchTitle">
                      先在地图里找到这家店
                    </h2>
                    <p className="u-muted u-fs-sm">
                      输入店名、道路或商圈，结果将按<strong>距苏州中学本部由近到远</strong>
                      排列；选中后自动补全坐标与步行路线。
                    </p>
                  </div>

                  <div className="shop-search-box">
                    <label className="sr-only" htmlFor="poiSearchInput">
                      搜索姑苏区周边门店
                    </label>
                    <Icon name="search" className="icon--sm shop-search-box__icon" />
                    <input
                      id="poiSearchInput"
                      className="input shop-search-box__input"
                      type="search"
                      maxLength={60}
                      autoComplete="off"
                      placeholder="例如：麦当劳、小姜锅贴、十全街咖啡"
                      value={searchInput}
                      onFocus={() => {
                        if (!selectedPoi) setPickerOpen(true);
                      }}
                      onChange={(e) => {
                        setSearchInput(e.target.value);
                        setPickerOpen(true);
                      }}
                    />
                    {selectedPoi && !pickerOpen && (
                      <button
                        type="button"
                        className="btn btn--sm shop-search-box__reopen"
                        onClick={() => setPickerOpen(true)}
                      >
                        展开搜索结果
                      </button>
                    )}
                  </div>
                  {errors.search && <div className="field__error u-mt-2">{errors.search}</div>}

                  {/* Smooth auto-collapsing candidate drawer */}
                  <div
                    className={`shop-picker-collapse${pickerOpen && debouncedSearch ? ' is-open' : ''}`}
                    aria-hidden={!(pickerOpen && debouncedSearch)}
                  >
                    <div className="shop-picker-collapse__inner">
                      <div
                        className="shop-new-picker u-mt-4"
                        role="region"
                        aria-label="周边门店搜索结果"
                      >
                        {discover.isPending ? (
                          <Loading />
                        ) : discover.error ? (
                          <p className="u-muted u-fs-sm">
                            地图搜索暂时不可用，请稍后重试或切换到「手动录入」。
                          </p>
                        ) : candidates.length > 0 ? (
                          <>
                            <div className="row row--between u-mb-2">
                              <span className="u-muted u-fs-xs">
                                共找到 {candidates.length} 家，已按离校距离由近到远排列
                              </span>
                              {selectedPoi && (
                                <button
                                  type="button"
                                  className="shop-inline-link"
                                  onClick={() => setPickerOpen(false)}
                                >
                                  收起列表
                                </button>
                              )}
                            </div>
                            <ul className="shop-new-picker__list">
                              {primaryCandidates.map((c) =>
                                renderCandidateRow(c, !(pickerOpen && debouncedSearch)),
                              )}
                            </ul>

                            {extraCandidates.length > 0 && (
                              <>
                                <div
                                  className={`shop-picker-collapse${showAllCandidates ? ' is-open' : ''}`}
                                  aria-hidden={!showAllCandidates}
                                >
                                  <div className="shop-picker-collapse__inner">
                                    <ul className="shop-new-picker__list u-mt-3">
                                      {extraCandidates.map((c) =>
                                        renderCandidateRow(
                                          c,
                                          !(pickerOpen && debouncedSearch && showAllCandidates),
                                        ),
                                      )}
                                    </ul>
                                  </div>
                                </div>
                                <button
                                  type="button"
                                  className="shop-expand-btn u-mt-3"
                                  id="expandMoreCandidates"
                                  aria-expanded={showAllCandidates}
                                  tabIndex={pickerOpen && debouncedSearch ? undefined : -1}
                                  onClick={() => setShowAllCandidates((v) => !v)}
                                >
                                  <span>
                                    {showAllCandidates
                                      ? '收起较远门店'
                                      : `展开其余 ${extraCandidates.length} 家较远门店`}
                                  </span>
                                  <span
                                    className={`shop-expand-btn__chevron${showAllCandidates ? ' is-open' : ''}`}
                                    aria-hidden="true"
                                  >
                                    ▾
                                  </span>
                                </button>
                              </>
                            )}
                          </>
                        ) : (
                          <div className="shop-new-picker__empty">
                            <p className="u-muted u-fs-sm">
                              在姑苏区未找到「{debouncedSearch}
                              」。如果是巷口小店或流动摊位，可切换到手动录入。
                            </p>
                            <button
                              type="button"
                              className="btn btn--sm u-mt-2"
                              onClick={() => {
                                setMode('manual');
                                setSelectedPoi(null);
                              }}
                            >
                              切换到手动录入
                            </button>
                          </div>
                        )}
                      </div>
                    </div>
                  </div>

                  {/* Selected POI Confirmation Card (appears smoothly when a POI is picked) */}
                  {selectedPoi && (
                    <div
                      key={selectedPoi.amap_poi_id}
                      className="shop-selected-card u-mt-4"
                      id="selectedPoiCard"
                    >
                      <div className="shop-selected-card__head">
                        <span className="shop-selected-card__pill">
                          <span aria-hidden="true">✓</span> 已选定门店
                        </span>
                        <button
                          type="button"
                          className="shop-inline-link"
                          onClick={() => setPickerOpen((v) => !v)}
                        >
                          {pickerOpen ? '收起候选' : '重新选择'}
                        </button>
                      </div>

                      <div className="shop-selected-card__body">
                        <div className="row row--sm">
                          <strong className="shop-selected-card__name">{name}</strong>
                          <span className="tag" data-hue={shopHue(type || '正餐')}>
                            {resolvedTypeLabel}
                          </span>
                        </div>
                        <p className="u-muted u-fs-sm">{address || '正在补全地址…'}</p>

                        {resolving ? (
                          <div className="shop-route-skeleton" role="status">
                            <span className="shop-route-skeleton__bar" />
                            <span className="u-muted u-fs-xs">正在自动测算校园与地铁步行路线…</span>
                          </div>
                        ) : (
                          <div className="shop-new-selected__routes">
                            {campusDist && campusWalk && (
                              <span className="shop-route-chip is-primary">
                                <Icon name="route" className="icon--sm" />
                                距苏中步行 {campusWalk} 分钟 · {distance(Number(campusDist))}
                              </span>
                            )}
                            {metroStation && (
                              <span className="shop-route-chip">
                                <Icon name="compass" className="icon--sm" />
                                {metroStation} {metroExit}
                                {metroDist ? ` · 步行 ${distance(Number(metroDist))}` : ''}
                              </span>
                            )}
                          </div>
                        )}
                      </div>

                      <div className="shop-wizard__actions">
                        <span className="u-muted u-fs-xs">
                          核对无误后进入下一步，可微调分类和补充说明
                        </span>
                        <button
                          type="button"
                          className="btn btn--primary"
                          id="wizardNextToStep2"
                          disabled={resolving || !!duplicate}
                          onClick={() => goToStep(2)}
                        >
                          下一步：核对信息 →
                        </button>
                      </div>
                    </div>
                  )}
                </section>
              </div>
            )}

            {/* Step 2: Confirm Category, Preview Map & Optional Info */}
            {step === 2 && selectedPoi && (
              <div key="wizard-step-2" className={`shop-wizard__stage is-${stepDir}`}>
                <div className="shop-context-strip u-mb-4">
                  <div className="shop-context-strip__main">
                    <strong>{name}</strong>
                    <span className="u-muted u-fs-xs">
                      {campusDist && campusWalk
                        ? `距校步行 ${campusWalk} 分钟 · ${distance(Number(campusDist))}`
                        : address}
                    </span>
                  </div>
                  <button
                    type="button"
                    className="shop-inline-link"
                    onClick={() => {
                      setPickerOpen(true);
                      goToStep(1);
                    }}
                  >
                    更换门店
                  </button>
                </div>

                <section className="card shop-wizard__card" aria-labelledby="baseTitle">
                  <div className="shop-wizard__guide">
                    <span className="shop-wizard__eyebrow">步骤 2 / 3</span>
                    <h2 className="section__title" id="baseTitle">
                      确认分类与补充细节
                    </h2>
                    <p className="u-muted u-fs-sm">
                      我们已根据高德信息自动预选了分类并标出位置，你可以按实际情况微调，也可留空选填项直接继续。
                    </p>
                  </div>

                  <div className="field" id="typeField">
                    <span className="field__label" id="typeLabel">
                      店铺类型
                    </span>
                    <div
                      className="chips"
                      id="typeChips"
                      role="radiogroup"
                      aria-labelledby="typeLabel"
                    >
                      {[...presetTypes, '__other'].map((t) => (
                        <label className="chip" key={t}>
                          <input
                            className="chip__input"
                            type="radio"
                            name="shopType"
                            value={t}
                            checked={type === t}
                            onChange={() => setType(t)}
                          />
                          <span className="chip__face">{t === '__other' ? '自定义' : t}</span>
                        </label>
                      ))}
                    </div>
                    {errors.typeField && <div className="field__error">{errors.typeField}</div>}
                    <div
                      className={`shop-picker-collapse${type === '__other' ? ' is-open' : ''}`}
                      aria-hidden={type !== '__other'}
                    >
                      <div className="shop-picker-collapse__inner">
                        <input
                          className="input u-mt-2"
                          id="customType"
                          type="text"
                          maxLength={8}
                          placeholder="自定义类型，8 字以内（如：烧烤、苏帮菜）"
                          aria-label="自定义店铺类型"
                          autoComplete="off"
                          tabIndex={type === '__other' ? undefined : -1}
                          value={customType}
                          onChange={(e) => setCustomType(e.target.value)}
                        />
                      </div>
                    </div>
                  </div>

                  {hasPoint && (
                    <div className="field">
                      <span className="field__label">位置预览（含学校参照点）</span>
                      <ShopMap
                        key={`${lat}:${lng}`}
                        meta={meta.data}
                        shops={preview}
                        id="previewMap"
                        detail
                      />
                    </div>
                  )}

                  <div className="form-grid form-grid--2">
                    <div className="field">
                      <label className="field__label" htmlFor="sNote">
                        补充位置描述 <span className="field__opt">（选填）</span>
                      </label>
                      <input
                        className="input"
                        id="sNote"
                        name="sNote"
                        type="text"
                        maxLength={40}
                        placeholder="例如：路口第二家 / 地下一层美食街"
                        autoComplete="off"
                        value={locationNote}
                        onChange={(e) => setLocationNote(e.target.value)}
                      />
                    </div>
                    <div className="field">
                      <label className="field__label" htmlFor="sDianping">
                        大众点评链接 <span className="field__opt">（选填）</span>
                      </label>
                      <input
                        className="input"
                        id="sDianping"
                        name="sDianping"
                        type="url"
                        maxLength={500}
                        placeholder="https://www.dianping.com/shop/..."
                        autoComplete="url"
                        value={dianpingUrl}
                        onChange={(e) => setDianpingUrl(e.target.value)}
                      />
                      {errors.dianping_url && (
                        <div className="field__error">{errors.dianping_url}</div>
                      )}
                    </div>
                  </div>

                  <div className="shop-wizard__actions">
                    <button type="button" className="btn" onClick={() => goToStep(1)}>
                      ← 上一步
                    </button>
                    <button
                      type="button"
                      className="btn btn--primary"
                      id="wizardNextToStep3"
                      onClick={() => {
                        if (validateStep2()) goToStep(3);
                      }}
                    >
                      下一步：首评与提交 →
                    </button>
                  </div>
                </section>
              </div>
            )}

            {/* Step 3: Optional First Review & Submit */}
            {step === 3 && selectedPoi && (
              <div key="wizard-step-3" className={`shop-wizard__stage is-${stepDir}`}>
                <section className="card shop-wizard__card" aria-labelledby="firstReviewTitle">
                  <div className="shop-wizard__guide">
                    <span className="shop-wizard__eyebrow">步骤 3 / 3</span>
                    <h2 className="section__title" id="firstReviewTitle">
                      顺手留下一条首评，或直接提交
                    </h2>
                    <p className="u-muted u-fs-sm">
                      吃过这家店的话可以顺便打个分；也可以先推荐上榜，等之后再去吃再写评价。
                    </p>
                  </div>

                  <label className="check-row shop-review-toggle">
                    <span className="check-row__text">
                      <span className="check-row__title">推荐同时写下我的第一条评价</span>
                      <span className="check-row__desc">
                        店铺通过审核上榜时，你的首条评分与体验会一并公开
                      </span>
                    </span>
                    <input
                      className="check"
                      type="checkbox"
                      id="withInitialReview"
                      checked={withReview}
                      onChange={(e) => setWithReview(e.target.checked)}
                    />
                  </label>

                  <div
                    className={`shop-picker-collapse${withReview ? ' is-open' : ''}`}
                    aria-hidden={!withReview}
                  >
                    <div className="shop-picker-collapse__inner">
                      <div className="shop-review-form u-mt-3">
                        <fieldset className="shop-rating-fieldset">
                          <legend className="field__label">评分（1–5 星）</legend>
                          <div
                            className="shop-rating-choices"
                            role="radiogroup"
                            aria-label="首条评价评分"
                          >
                            {[5, 4, 3, 2, 1].map((n) => (
                              <Fragment key={n}>
                                <input
                                  className="shop-rating-input"
                                  type="radio"
                                  name="initialRating"
                                  id={`initialRating${n}`}
                                  value={n}
                                  checked={reviewRating === String(n)}
                                  tabIndex={withReview ? undefined : -1}
                                  onChange={() => setReviewRating(String(n))}
                                />
                                <label className="shop-rating-choice" htmlFor={`initialRating${n}`}>
                                  <span className="sr-only">{n} 星</span>
                                  <span aria-hidden="true">★</span>
                                </label>
                              </Fragment>
                            ))}
                          </div>
                          {errors.reviewRating && (
                            <div className="field__error">{errors.reviewRating}</div>
                          )}
                        </fieldset>
                        <div className="field">
                          <label className="field__label" htmlFor="initialReviewContent">
                            推荐理由 / 就餐体验{' '}
                            <span className="field__opt">（选填，500 字内）</span>
                          </label>
                          <textarea
                            id="initialReviewContent"
                            className="input shop-review-textarea"
                            rows={3}
                            maxLength={500}
                            tabIndex={withReview ? undefined : -1}
                            placeholder="例如：招牌鲜肉锅贴很酥脆，放学过去 5 分钟不用排太久"
                            value={reviewContent}
                            onChange={(e) => setReviewContent(e.target.value)}
                          />
                        </div>
                        <div className="shop-review-numbers">
                          <label className="field shop-review-numbers__field">
                            就餐人数（选填）
                            <input
                              className="input"
                              type="number"
                              min="1"
                              max="99"
                              tabIndex={withReview ? undefined : -1}
                              value={reviewGuests}
                              onChange={(e) => setReviewGuests(e.target.value)}
                            />
                          </label>
                          <label className="field shop-review-numbers__field">
                            总价 / 元（选填）
                            <input
                              className="input"
                              type="number"
                              min="0"
                              max="100000"
                              step="0.01"
                              tabIndex={withReview ? undefined : -1}
                              value={reviewTotal}
                              onChange={(e) => setReviewTotal(e.target.value)}
                            />
                          </label>
                        </div>
                        {reviewGuests && reviewTotal && Number(reviewGuests) > 0 && (
                          <p className="u-muted u-fs-sm">
                            人均约 {money(Number(reviewTotal) / Number(reviewGuests))}
                          </p>
                        )}
                      </div>
                    </div>
                  </div>

                  {/* Pre-submit summary card */}
                  <div className="shop-summary-card u-mt-4">
                    <div className="shop-summary-card__title">提交前一览</div>
                    <dl className="shop-summary-card__grid">
                      <div>
                        <dt>店铺名称</dt>
                        <dd>{name}</dd>
                      </div>
                      <div>
                        <dt>分类</dt>
                        <dd>{resolvedTypeLabel}</dd>
                      </div>
                      <div>
                        <dt>地址</dt>
                        <dd>
                          {address}
                          {locationNote ? `（${locationNote}）` : ''}
                        </dd>
                      </div>
                      <div>
                        <dt>距校步行</dt>
                        <dd>
                          {campusDist && campusWalk
                            ? `${distance(Number(campusDist))} · 约 ${campusWalk} 分钟`
                            : '提交时自动测算'}
                        </dd>
                      </div>
                      <div>
                        <dt>首条评价</dt>
                        <dd>
                          {withReview && reviewRating
                            ? `附带 ${reviewRating}★ 评价`
                            : '暂不附带评价'}
                        </dd>
                      </div>
                    </dl>
                  </div>

                  <div className="shop-wizard__actions">
                    <button type="button" className="btn" onClick={() => goToStep(2)}>
                      ← 上一步
                    </button>
                    <Submit
                      pending={mutation.isPending}
                      disabled={resolving || !!duplicate}
                      id="shopSubmit"
                    >
                      {withReview ? '提交推荐与首条评价' : '提交店铺推荐'}
                    </Submit>
                  </div>
                </section>
              </div>
            )}
          </form>
        </div>
      )}

      {/* Manual Entry Mode (for alley stalls / places not on AMap) */}
      {can && mode === 'manual' && (
        <form
          id="shopForm"
          className="form shop-wizard__stage is-forward"
          noValidate
          onInput={draft.onInput}
          onSubmit={handleSubmit}
        >
          <section className="form__group" aria-labelledby="baseTitle">
            <h2 className="form__group-title section__title" id="baseTitle">
              基本信息
            </h2>
            <div className="field">
              <label className="field__label" htmlFor="sName">
                店铺名称
              </label>
              <input
                className="input"
                id="sName"
                name="sName"
                type="text"
                maxLength={30}
                autoComplete="off"
                value={name}
                aria-invalid={!!errors.sName}
                onChange={(e) => setName(e.target.value)}
              />
              {errors.sName && <div className="field__error">{errors.sName}</div>}
            </div>
            <div className="field">
              <label className="field__label" htmlFor="sAddr">
                店铺地址
              </label>
              <input
                className="input"
                id="sAddr"
                name="sAddr"
                type="text"
                maxLength={60}
                placeholder="例如：十梓街 123 号"
                autoComplete="off"
                value={address}
                aria-invalid={!!errors.sAddr}
                onChange={(e) => setAddress(e.target.value)}
              />
              {errors.sAddr && <div className="field__error">{errors.sAddr}</div>}
              <div className="field__hint">
                需要包含道路/巷坊名和门牌号，例如十梓街 123 号或滚绣坊 51 号
              </div>
            </div>
            <div className="field" id="typeField">
              <span className="field__label" id="typeLabel">
                店铺类型
              </span>
              <div className="chips" id="typeChips" role="radiogroup" aria-labelledby="typeLabel">
                {[...presetTypes, '__other'].map((t) => (
                  <label className="chip" key={t}>
                    <input
                      className="chip__input"
                      type="radio"
                      name="shopType"
                      value={t}
                      checked={type === t}
                      onChange={() => setType(t)}
                    />
                    <span className="chip__face">{t === '__other' ? '自定义' : t}</span>
                  </label>
                ))}
              </div>
              {errors.typeField && <div className="field__error">{errors.typeField}</div>}
              <input
                className="input u-mt-2"
                id="customType"
                type="text"
                maxLength={8}
                placeholder="自定义类型，8 字以内"
                aria-label="自定义店铺类型"
                autoComplete="off"
                hidden={type !== '__other'}
                value={customType}
                onChange={(e) => setCustomType(e.target.value)}
              />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="sNote">
                补充位置描述 <span className="field__opt">（选填）</span>
              </label>
              <input
                className="input"
                id="sNote"
                name="sNote"
                type="text"
                maxLength={40}
                placeholder="例如：路口第二家 / 二楼靠窗"
                autoComplete="off"
                value={locationNote}
                onChange={(e) => setLocationNote(e.target.value)}
              />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="sDianping">
                大众点评链接 <span className="field__opt">（选填）</span>
              </label>
              <input
                className="input"
                id="sDianping"
                name="sDianping"
                type="url"
                maxLength={500}
                placeholder="https://www.dianping.com/shop/..."
                autoComplete="url"
                value={dianpingUrl}
                onChange={(e) => setDianpingUrl(e.target.value)}
              />
              {errors.dianping_url && <div className="field__error">{errors.dianping_url}</div>}
            </div>
          </section>

          <section className="form__group" aria-labelledby="geoTitle">
            <h2 className="form__group-title section__title" id="geoTitle">
              位置与步行路线
            </h2>
            <div className="form-grid form-grid--2">
              <div className="field">
                <label className="field__label" htmlFor="sLat">
                  纬度（GCJ-02）
                </label>
                <input
                  className="input"
                  id="sLat"
                  name="sLat"
                  type="number"
                  step="0.000001"
                  inputMode="decimal"
                  placeholder="31.29xxxx"
                  value={lat}
                  aria-invalid={!!errors.sLat}
                  onChange={(e) => setLat(e.target.value)}
                />
                {errors.sLat && <div className="field__error">{errors.sLat}</div>}
              </div>
              <div className="field">
                <label className="field__label" htmlFor="sLng">
                  经度（GCJ-02）
                </label>
                <input
                  className="input"
                  id="sLng"
                  name="sLng"
                  type="number"
                  step="0.000001"
                  inputMode="decimal"
                  placeholder="120.62xxxx"
                  value={lng}
                  aria-invalid={!!errors.sLng}
                  onChange={(e) => setLng(e.target.value)}
                />
              </div>
            </div>
            <div className="row row--sm u-mb-3">
              <button
                type="button"
                className="btn btn--sm"
                id="measureCampus"
                disabled={resolving || !hasPoint}
                onClick={() => void resolveRoute(latNum, lngNum, { poiAddr: address })}
              >
                {resolving ? '测算中…' : '按坐标自动测算步行距离'}
              </button>
              <SiteLink
                className="u-fs-sm"
                href="https://lbs.amap.com/tools/picker"
                target="_blank"
                rel="noopener noreferrer"
              >
                打开高德坐标拾取器
              </SiteLink>
            </div>
            <div className="form-grid form-grid--2">
              <div className="field">
                <label className="field__label" htmlFor="sCampusDist">
                  距苏州中学本部（米）
                </label>
                <input
                  className="input"
                  id="sCampusDist"
                  name="sCampusDist"
                  type="number"
                  min="1"
                  max="20000"
                  value={campusDist}
                  aria-invalid={!!errors.sCampusDist}
                  onChange={(e) => setCampusDist(e.target.value)}
                />
                {errors.sCampusDist && <div className="field__error">{errors.sCampusDist}</div>}
              </div>
              <div className="field">
                <label className="field__label" htmlFor="sCampusWalk">
                  预计步行时间（分钟）
                </label>
                <input
                  className="input"
                  id="sCampusWalk"
                  name="sCampusWalk"
                  type="number"
                  min="1"
                  max="240"
                  value={campusWalk}
                  aria-invalid={!!errors.sCampusWalk}
                  onChange={(e) => setCampusWalk(e.target.value)}
                />
                {errors.sCampusWalk && <div className="field__error">{errors.sCampusWalk}</div>}
              </div>
            </div>
            <div className="form-grid form-grid--2">
              <div className="field">
                <label className="field__label" htmlFor="sMetro">
                  最近地铁站 <span className="field__opt">（选填）</span>
                </label>
                <input
                  className="input"
                  id="sMetro"
                  name="sMetro"
                  type="text"
                  maxLength={30}
                  placeholder="例如：三元坊地铁站"
                  value={metroStation}
                  onChange={(e) => setMetroStation(e.target.value)}
                />
              </div>
              <div className="field">
                <label className="field__label" htmlFor="sMetroExit">
                  最近出口 <span className="field__opt">（选填）</span>
                </label>
                <input
                  className="input"
                  id="sMetroExit"
                  name="sMetroExit"
                  type="text"
                  maxLength={20}
                  placeholder="例如：1 号口"
                  value={metroExit}
                  onChange={(e) => setMetroExit(e.target.value)}
                />
              </div>
            </div>
            <div className="form-grid form-grid--2">
              <div className="field">
                <label className="field__label" htmlFor="sMetroDist">
                  地铁步行距离（米）<span className="field__opt">（选填）</span>
                </label>
                <input
                  className="input"
                  id="sMetroDist"
                  name="sMetroDist"
                  type="number"
                  min="1"
                  max="20000"
                  value={metroDist}
                  onChange={(e) => setMetroDist(e.target.value)}
                />
              </div>
              <div className="field">
                <label className="field__label" htmlFor="sMetroWalk">
                  地铁步行时间（分钟）<span className="field__opt">（选填）</span>
                </label>
                <input
                  className="input"
                  id="sMetroWalk"
                  name="sMetroWalk"
                  type="number"
                  min="1"
                  max="240"
                  value={metroWalk}
                  onChange={(e) => setMetroWalk(e.target.value)}
                />
              </div>
            </div>
          </section>

          {hasPoint && (
            <section className="form__group" aria-labelledby="previewMapTitle">
              <h2 className="form__group-title section__title" id="previewMapTitle">
                位置预览（含学校参照点）
              </h2>
              <ShopMap
                key={`${lat}:${lng}`}
                meta={meta.data}
                shops={preview}
                id="previewMap"
                detail
              />
            </section>
          )}

          <section className="form__group" aria-labelledby="manualReviewTitle">
            <h2 className="form__group-title section__title" id="manualReviewTitle">
              首条评价（选填）
            </h2>
            <label className="check-row">
              <span className="check-row__text">
                <span className="check-row__title">推荐同时写下我的第一条评价</span>
                <span className="check-row__desc">
                  店铺通过审核上榜时，你的首条评分和体验会一并公开
                </span>
              </span>
              <input
                className="check"
                type="checkbox"
                id="withInitialReview"
                checked={withReview}
                onChange={(e) => setWithReview(e.target.checked)}
              />
            </label>
            <div
              className={`shop-picker-collapse${withReview ? ' is-open' : ''}`}
              aria-hidden={!withReview}
            >
              <div className="shop-picker-collapse__inner">
                <div className="shop-review-form u-mt-3">
                  <fieldset className="shop-rating-fieldset">
                    <legend className="field__label">评分（1–5 星）</legend>
                    <div
                      className="shop-rating-choices"
                      role="radiogroup"
                      aria-label="首条评价评分"
                    >
                      {[5, 4, 3, 2, 1].map((n) => (
                        <Fragment key={n}>
                          <input
                            className="shop-rating-input"
                            type="radio"
                            name="initialRating"
                            id={`initialRating${n}`}
                            value={n}
                            checked={reviewRating === String(n)}
                            tabIndex={withReview ? undefined : -1}
                            onChange={() => setReviewRating(String(n))}
                          />
                          <label className="shop-rating-choice" htmlFor={`initialRating${n}`}>
                            <span className="sr-only">{n} 星</span>
                            <span aria-hidden="true">★</span>
                          </label>
                        </Fragment>
                      ))}
                    </div>
                    {errors.reviewRating && (
                      <div className="field__error">{errors.reviewRating}</div>
                    )}
                  </fieldset>
                  <div className="field">
                    <label className="field__label" htmlFor="initialReviewContent">
                      推荐理由 / 就餐体验 <span className="field__opt">（选填，500 字内）</span>
                    </label>
                    <textarea
                      id="initialReviewContent"
                      className="input shop-review-textarea"
                      rows={3}
                      maxLength={500}
                      tabIndex={withReview ? undefined : -1}
                      placeholder="说说你的推荐理由与就餐体验"
                      value={reviewContent}
                      onChange={(e) => setReviewContent(e.target.value)}
                    />
                  </div>
                  <div className="shop-review-numbers">
                    <label className="field shop-review-numbers__field">
                      就餐人数（选填）
                      <input
                        className="input"
                        type="number"
                        min="1"
                        max="99"
                        tabIndex={withReview ? undefined : -1}
                        value={reviewGuests}
                        onChange={(e) => setReviewGuests(e.target.value)}
                      />
                    </label>
                    <label className="field shop-review-numbers__field">
                      总价 / 元（选填）
                      <input
                        className="input"
                        type="number"
                        min="0"
                        max="100000"
                        step="0.01"
                        tabIndex={withReview ? undefined : -1}
                        value={reviewTotal}
                        onChange={(e) => setReviewTotal(e.target.value)}
                      />
                    </label>
                  </div>
                </div>
              </div>
            </div>
          </section>

          <div className="form__actions form__actions--sticky">
            <Submit
              pending={mutation.isPending}
              disabled={resolving || !!duplicate}
              id="shopSubmit"
            >
              {withReview ? '提交店铺推荐与首条评价' : '提交店铺推荐'}
            </Submit>
          </div>
        </form>
      )}
    </main>
  );
}
