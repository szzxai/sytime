const { query } = require('../../../../../packages/db/src/client.ts');
const store = require('./store');

/* 三元坊必吃榜 · 高德服务端实时检索、步行路线自动补全与定期营业状态巡检
   - 所有高德 Web Service 请求仅在服务端发起，绝不向客户端泄露 AMAP_SERVICE_KEY
   - 支持注入 fetchImpl 以便离线单测 */

const CLOSED_RE = /暂停营业|已停业|已关闭|歇业|已关门|已迁址/;
const SEARCH_TTL_MS = 5 * 60 * 1000;
const ENRICH_TTL_MS = 30 * 60 * 1000;
const FRESHNESS_INTERVAL_MS = 24 * 60 * 60 * 1000;
const FRESHNESS_STALE_SEC = 14 * 24 * 60 * 60;
const FRESHNESS_BATCH_SIZE = 15;

function textField(value) {
  if (Array.isArray(value)) return textField(value[0]);
  if (value === null || value === undefined) return '';
  return String(value).trim();
}

function parsePoint(location) {
  const pair = textField(location).split(',').map(Number);
  return pair.length === 2 && pair.every(Number.isFinite) ? { lng: pair[0], lat: pair[1] } : null;
}

function haversineMeters(a, b) {
  const rad = Math.PI / 180;
  const dLat = (b.lat - a.lat) * rad;
  const dLng = (b.lng - a.lng) * rad;
  const x = dLng * Math.cos(((a.lat + b.lat) / 2) * rad);
  return Math.round(6371000 * Math.sqrt(x * x + dLat * dLat));
}

function durationMinutes(seconds) {
  const n = Number(seconds);
  return Number.isFinite(n) && n > 0 ? Math.max(1, Math.round(n / 60)) : null;
}

function safeDianpingUrl(value) {
  try {
    const raw = textField(value);
    if (!raw) return '';
    const url = new URL(raw);
    const host = url.hostname.toLowerCase();
    return url.protocol === 'https:' &&
      !url.username &&
      !url.password &&
      !url.port &&
      (host === 'dianping.com' || host.endsWith('.dianping.com'))
      ? url.toString()
      : '';
  } catch {
    return '';
  }
}

function classifyPoi(poi) {
  const name = textField(poi && poi.name);
  const category = textField(poi && poi.type);
  const text = name + ' ' + category;
  if (/甜点|甜品|蛋糕|糕饼|面包|烘焙|冰淇淋|冰激凌|糖水/.test(text)) return '甜点';
  if (/咖啡|奶茶|茶饮|饮品|冷饮|茶馆|茶社|果汁|酒吧|酒馆/.test(text)) return '饮品';
  if (/面馆|拉面|面条|米线|米粉|粉面|馄饨|云吞|汤面|牛肉面|炸酱面/.test(text)) return '面馆';
  if (/快餐|汉堡|炸鸡|便当|简餐|盖饭|外卖|西式快餐/.test(text)) return '快餐';
  if (/小吃|熟食|卤味|卤菜|生煎|烧麦|包子|锅贴|串串|臭豆腐|煎饼|早点|烧饼|鸭血粉丝/.test(text))
    return '小吃';
  if (/快餐|便利店/.test(category) && !/便利店/.test(name)) return '快餐';
  if (/糕饼|面包|甜品/.test(category)) return '甜点';
  if (/咖啡|饮品|冷饮/.test(category)) return '饮品';
  return '正餐';
}

function isExplicitlyClosed(poi) {
  return CLOSED_RE.test(textField(poi && poi.name) + ' ' + textField(poi && poi.type));
}

function parseMetroExitName(rawName) {
  const clean = textField(rawName);
  if (!clean) return { station: '', exit: '' };
  const idx = clean.indexOf('地铁站');
  if (idx >= 0) {
    const station = clean.slice(0, idx + 3).slice(0, store.LIMITS.metro_station);
    const rest = clean
      .slice(idx + 3)
      .replace(/^[\s\-—·()（）]+/, '')
      .replace(/[()（）]+$/, '');
    return {
      station,
      exit: (rest || '主出口').slice(0, store.LIMITS.metro_exit),
    };
  }
  const match = clean.match(/^(.+?站)\s*(.+)$/);
  if (match) {
    return {
      station: match[1].slice(0, store.LIMITS.metro_station),
      exit: match[2].slice(0, store.LIMITS.metro_exit),
    };
  }
  return {
    station: clean.slice(0, store.LIMITS.metro_station),
    exit: '出入口',
  };
}

function createLruCache(maxEntries, ttlMs) {
  const map = new Map();
  return {
    get(key) {
      const entry = map.get(key);
      if (!entry) return null;
      if (Date.now() - entry.at > ttlMs) {
        map.delete(key);
        return null;
      }
      map.delete(key);
      map.set(key, entry);
      return entry.value;
    },
    set(key, value) {
      map.delete(key);
      map.set(key, { value, at: Date.now() });
      while (map.size > maxEntries) {
        map.delete(map.keys().next().value);
      }
    },
    clear() {
      map.clear();
    },
  };
}

function createAmapClient(options) {
  const opt = options || {};
  const serviceKey = String(opt.serviceKey || '').trim();
  const fetchImpl = opt.fetchImpl || globalThis.fetch;
  const searchCache = createLruCache(200, SEARCH_TTL_MS);
  const enrichCache = createLruCache(200, ENRICH_TTL_MS);

  async function requestJson(endpoint, params) {
    if (!serviceKey) {
      throw new store.ShopError(503, '高德地图检索服务未配置');
    }
    const url = new URL('https://restapi.amap.com' + endpoint);
    Object.entries({ ...params, key: serviceKey }).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== '') url.searchParams.set(k, String(v));
    });
    let response;
    try {
      response = await fetchImpl(url.toString(), { signal: AbortSignal.timeout(12000) });
    } catch {
      throw new store.ShopError(502, '高德地图服务暂时不可用，请稍后重试');
    }
    if (!response || !response.ok) {
      throw new store.ShopError(502, '高德地图服务暂时不可用，请稍后重试');
    }
    const data = await response.json();
    if (!data || data.status !== '1') {
      throw new store.ShopError(502, '高德地图服务返回异常，请稍后重试');
    }
    return data;
  }

  async function searchPois(keyword, config) {
    const clean = textField(keyword).slice(0, 60);
    if (!clean) return [];
    const cached = searchCache.get(clean.toLowerCase());
    if (cached) return cached;

    const polygon = config && config.area && config.area.polygon;
    const campus = (config &&
      config.anchors &&
      config.anchors.campus &&
      config.anchors.campus.point) || {
      lat: 31.295509,
      lng: 120.62238,
    };
    const data = await requestJson('/v3/place/text', {
      keywords: clean,
      types: '050000',
      city: '320508',
      citylimit: 'true',
      offset: '25',
      page: '1',
      extensions: 'all',
    });
    const seen = new Set();
    const results = [];
    for (const poi of data.pois || []) {
      const id = textField(poi.id);
      const name = textField(poi.name).slice(0, store.LIMITS.name);
      const pt = parsePoint(poi.location);
      if (!id || !name || !pt || seen.has(id)) continue;
      if (isExplicitlyClosed(poi)) continue;
      if (
        Array.isArray(polygon) &&
        polygon.length >= 3 &&
        !store.insidePolygon(pt.lat, pt.lng, polygon)
      )
        continue;
      seen.add(id);
      results.push({
        amap_poi_id: id,
        name,
        address: textField(poi.address).slice(0, store.LIMITS.address),
        type: classifyPoi(poi),
        lat: Number(pt.lat.toFixed(6)),
        lng: Number(pt.lng.toFixed(6)),
        location_note: textField(poi.business_area).slice(0, store.LIMITS.location_note),
        dianping_url: safeDianpingUrl(poi.website),
        approx_distance_m: haversineMeters(campus, pt),
      });
    }
    results.sort(
      (a, b) =>
        a.approx_distance_m - b.approx_distance_m || a.name.localeCompare(b.name, 'zh-Hans-CN'),
    );
    searchCache.set(clean.toLowerCase(), results);
    return results;
  }

  async function resolveWalkingEnrichment(point, config, extra) {
    const lat = Number(point && point.lat);
    const lng = Number(point && point.lng);
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
      throw new store.ShopError(422, '坐标格式无效');
    }
    const polygon = config && config.area && config.area.polygon;
    const insideArea =
      !Array.isArray(polygon) || polygon.length < 3 || store.insidePolygon(lat, lng, polygon);
    const campus = (config &&
      config.anchors &&
      config.anchors.campus &&
      config.anchors.campus.point) || {
      lat: 31.295509,
      lng: 120.62238,
    };
    const poiId = textField(extra && extra.amap_poi_id);
    const inputAddress = textField(extra && extra.address);
    const cacheKey = `${lat.toFixed(5)},${lng.toFixed(5)}:${poiId}:${inputAddress}`;
    const cached = enrichCache.get(cacheKey);
    if (cached) return cached;

    let address = inputAddress;
    if (!address) {
      try {
        const regeo = await requestJson('/v3/geocode/regeo', {
          location: `${lng},${lat}`,
          extensions: 'base',
          radius: '100',
          roadlevel: '1',
        });
        const comp = (regeo.regeocode && regeo.regeocode.addressComponent) || {};
        const sn = comp.streetNumber || {};
        const street = textField(sn.street);
        const num = textField(sn.number);
        const formatted = textField(regeo.regeocode && regeo.regeocode.formatted_address);
        address = (street && num ? `${street}${num}` : formatted).slice(0, store.LIMITS.address);
      } catch {
        address = '';
      }
    }

    let campusDistanceM = null;
    let campusWalkMin = null;
    try {
      const distData = await requestJson('/v3/distance', {
        origins: `${campus.lng},${campus.lat}`,
        destination: `${lng},${lat}`,
        type: '3',
      });
      const row = Array.isArray(distData.results) ? distData.results[0] : null;
      const meters = row && Number(row.distance);
      const mins = row && durationMinutes(row.duration);
      if (Number.isFinite(meters) && meters > 0 && mins) {
        campusDistanceM = Math.min(store.LIMITS.distance_m[1], Math.max(1, Math.round(meters)));
        campusWalkMin = Math.min(store.LIMITS.walk_min[1], mins);
      }
    } catch {
      /* fallback below */
    }
    if (!campusDistanceM || !campusWalkMin) {
      const straight = Math.max(20, Math.round(haversineMeters(campus, { lat, lng }) * 1.25));
      campusDistanceM = Math.min(store.LIMITS.distance_m[1], straight);
      campusWalkMin = Math.min(store.LIMITS.walk_min[1], Math.max(1, Math.round(straight / 75)));
    }

    let metroStation = '';
    let metroExit = '';
    let metroDistanceM = 0;
    let metroWalkMin = 0;
    try {
      const exitsData = await requestJson('/v3/place/around', {
        location: `${lng},${lat}`,
        keywords: '地铁出入口',
        types: '150500',
        radius: '3000',
        sortrule: 'distance',
        offset: '3',
        page: '1',
        extensions: 'base',
      });
      const exits = (exitsData.pois || [])
        .map((p) => ({ name: textField(p.name), pt: parsePoint(p.location) }))
        .filter((e) => e.name && e.pt);
      if (exits.length) {
        const matrix = await requestJson('/v3/distance', {
          origins: exits.map((e) => `${e.pt.lng},${e.pt.lat}`).join('|'),
          destination: `${lng},${lat}`,
          type: '3',
        });
        const rows = Array.isArray(matrix.results) ? matrix.results : [];
        const ranked = exits
          .map((exit, idx) => {
            const row = rows[idx] || {};
            const meters = Number(row.distance);
            const mins = durationMinutes(row.duration);
            return Number.isFinite(meters) && meters > 0 && mins
              ? { exit, meters: Math.round(meters), mins }
              : null;
          })
          .filter(Boolean)
          .sort((a, b) => a.meters - b.meters || a.mins - b.mins);
        const best = ranked[0];
        if (best) {
          const parsed = parseMetroExitName(best.exit.name);
          metroStation = parsed.station;
          metroExit = parsed.exit;
          metroDistanceM = Math.min(store.LIMITS.distance_m[1], Math.max(1, best.meters));
          metroWalkMin = Math.min(store.LIMITS.walk_min[1], best.mins);
        }
      }
    } catch {
      /* metro is optional when lookup fails */
    }

    const result = {
      inside_area: insideArea,
      address: address.slice(0, store.LIMITS.address),
      campus_distance_m: campusDistanceM,
      campus_walk_min: campusWalkMin,
      metro_station: metroStation,
      metro_exit: metroExit,
      metro_distance_m: metroDistanceM,
      metro_walk_min: metroWalkMin,
    };
    enrichCache.set(cacheKey, result);
    return result;
  }

  async function verifyPoiFreshness(amapPoiId) {
    const cleanId = textField(amapPoiId);
    if (!cleanId) return { checked: false, reason: '未关联高德地点编号' };
    const data = await requestJson('/v3/place/detail', { id: cleanId });
    const pois = Array.isArray(data.pois) ? data.pois : [];
    if (!pois.length) {
      return {
        checked: true,
        alive: false,
        reason: '高德地图已无此地点记录，疑似停业或迁址',
      };
    }
    const poi = pois[0];
    if (isExplicitlyClosed(poi)) {
      return {
        checked: true,
        alive: false,
        reason: '高德地图标注该店已暂停营业或关闭',
      };
    }
    return {
      checked: true,
      alive: true,
      name: textField(poi.name),
      address: textField(poi.address),
      location: parsePoint(poi.location),
    };
  }

  return {
    configured: !!serviceKey,
    searchPois,
    resolveWalkingEnrichment,
    verifyPoiFreshness,
    clearCaches() {
      searchCache.clear();
      enrichCache.clear();
    },
  };
}

class ShopFreshnessService {
  constructor(db, amapClient) {
    this.db = db;
    this.amap = amapClient;
    this.timer = null;
    this.initialTimer = null;
    this.running = false;
  }

  async verifyShop(shopId) {
    const shop = store.get(this.db, shopId);
    if (!shop) throw new store.ShopError(404, '店铺不存在或已被删除');
    if (!shop.amap_poi_id) {
      return { checked: false, shop, reason: '该店铺未关联高德地图地点' };
    }
    const check = await this.amap.verifyPoiFreshness(shop.amap_poi_id);
    const nowTs = Math.floor(Date.now() / 1000);
    if (!check.checked) return { checked: false, shop, reason: check.reason };
    if (!check.alive) {
      if ((shop.status || 'active') === 'active') {
        query(
          this.db,
          "UPDATE shops SET status = 'closed_suspected', status_note = ?, last_verified_at = ?, updated_at = unixepoch() WHERE id = ?",
        ).run(check.reason, nowTs, shopId);
      } else {
        query(this.db, 'UPDATE shops SET last_verified_at = ? WHERE id = ?').run(nowTs, shopId);
      }
      return {
        checked: true,
        alive: false,
        reason: check.reason,
        shop: store.get(this.db, shopId),
      };
    }
    query(this.db, 'UPDATE shops SET last_verified_at = ? WHERE id = ?').run(nowTs, shopId);
    return { checked: true, alive: true, reason: '', shop: store.get(this.db, shopId) };
  }

  async runSweep(limit = FRESHNESS_BATCH_SIZE) {
    if (!this.amap || !this.amap.configured || this.running) return { checked: 0, flagged: 0 };
    this.running = true;
    let checked = 0;
    let flagged = 0;
    try {
      const staleBefore = Math.floor(Date.now() / 1000) - FRESHNESS_STALE_SEC;
      const rows = query(
        this.db,
        `SELECT id FROM shops
         WHERE amap_poi_id <> ''
           AND COALESCE(status, 'active') = 'active'
           AND (last_verified_at IS NULL OR last_verified_at < ?)
         ORDER BY COALESCE(last_verified_at, 0) ASC, id ASC
         LIMIT ?`,
      ).all(staleBefore, limit);
      for (const row of rows) {
        try {
          const res = await this.verifyShop(Number(row.id));
          if (res.checked) checked += 1;
          if (res.checked && !res.alive) flagged += 1;
        } catch {
          /* continue on transient upstream errors */
        }
      }
    } finally {
      this.running = false;
    }
    return { checked, flagged };
  }

  start() {
    if (!this.amap || !this.amap.configured || this.timer) return;
    this.initialTimer = setTimeout(() => {
      this.runSweep().catch(() => {});
    }, 30 * 1000);
    if (typeof this.initialTimer.unref === 'function') this.initialTimer.unref();
    this.timer = setInterval(() => {
      this.runSweep().catch(() => {});
    }, FRESHNESS_INTERVAL_MS);
    if (typeof this.timer.unref === 'function') this.timer.unref();
  }

  close() {
    if (this.initialTimer) clearTimeout(this.initialTimer);
    if (this.timer) clearInterval(this.timer);
    this.initialTimer = null;
    this.timer = null;
  }
}

module.exports = {
  classifyPoi,
  isExplicitlyClosed,
  parseMetroExitName,
  haversineMeters,
  createAmapClient,
  ShopFreshnessService,
};
