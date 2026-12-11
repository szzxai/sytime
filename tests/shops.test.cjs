const test=require('node:test'),assert=require('node:assert/strict');const shopStore=require('../apps/api/src/domain/shops/store');const {fixture,SHOP}=require('./helpers/accounts-fixture.cjs');
test("已配置覆盖区域多边形后端限制上传坐标（边界点允许）", () => {
  const polygon = [[31.3, 120.61], [31.31, 120.61], [31.31, 120.63], [31.3, 120.63]];
  assert.equal(shopStore.insidePolygon(31.3065, 120.6221, polygon), true);
  assert.equal(shopStore.insidePolygon(31.32, 120.6221, polygon), false);
  assert.equal(shopStore.insidePolygon(31.3, 120.6221, polygon), true);
  assert.throws(() => shopStore.validate({
    name: "区域外店铺", address: "十梓街 1 号", type: "面馆", lat: 31.32, lng: 120.6221,
    campus_distance_m: 100, campus_walk_min: 2,
    metro_station: "乐桥", metro_exit: "1 号口", metro_distance_m: 100, metro_walk_min: 2
  }, polygon), (error) => error.status === 422 && /不在苏州市姑苏区行政范围内/.test(error.fields.lat));
});
test('店铺字段校验与审核发布后列表、筛选、详情、互动',async t=>{
 const f=await fixture(t),admin=await f.account('shop_admin','admin'),student=await f.account('shop_student','student'),user=await f.account('shop_user');
 assert.equal((await f.api('/api/shops')).data.shops.length,0);
 assert.equal((await f.api('/api/shops/meta',{token:user.token})).data.can_create,false);
 for(const fields of [{address:'没有门牌'},{campus_distance_m:-1},{metro_walk_min:-1},{dianping_url:'https://evil.example/'}])assert.equal((await f.api('/api/shops',{method:'POST',token:student.token,body:{...SHOP,...fields}})).status,422);
 const submitted=await f.api('/api/shops',{method:'POST',token:student.token,body:SHOP});assert.equal(submitted.status,202);assert.equal((await f.api('/api/shops')).data.total,0);
 const approved=await f.decide(admin,submitted.data.id);assert.equal(approved.status,200);const id=approved.data.published_id;
 assert.equal((await f.api('/api/shops/'+id)).data.shop.name,SHOP.name);
 for(const name of ['阿婆面馆','Blue Cup咖啡']){const s=await f.api('/api/shops',{method:'POST',token:student.token,body:{...SHOP,name,type:name.startsWith('Blue')?'饮品':'面馆'}});assert.equal((await f.decide(admin,s.data.id)).status,200);}
 assert.equal((await f.api('/api/shops?type='+encodeURIComponent('饮品'))).data.shops.length,1);
 const duplicate=await f.api('/api/shops',{method:'POST',token:student.token,body:SHOP});assert.equal(duplicate.status,409);assert.equal(duplicate.data.existing_id,id);
 assert.equal((await f.api('/api/shops/'+id+'/like',{method:'POST',token:user.token})).status,403);
 assert.equal((await f.api('/api/shops/'+id+'/like',{method:'POST',token:student.token})).data.liked,true);
 assert.equal((await f.api('/api/shops/'+id+'/like',{method:'POST',token:student.token})).data.liked,false);
 for(const value of ['no-id','99999999','-1'])assert.equal((await f.api('/api/shops/'+value)).status,404);
});
test('高德 JS 地图海量点位按视口聚合渲染，不卡死主线程且支持簇展开与重合列表', async () => {
  const { ShopsMap } = await import('../apps/web/src/maps/shops.js');
  const prevWindow = globalThis.window;
  const prevDoc = globalThis.document;
  const prevRaf = globalThis.requestAnimationFrame;
  const prevCancelRaf = globalThis.cancelAnimationFrame;
  let addedBatches = [];
  let openedInfo = null;
  let zoomState = 11;
  let centerState = { lat: 31.3177, lng: 120.598 };
  const handlers = {};
  class FakePixel {
    constructor(x, y) { this.x = x; this.y = y; }
  }
  class FakeBounds {
    constructor(sw, ne) { this.sw = sw; this.ne = ne; }
    getSouthWest() { return { lat: this.sw[1], lng: this.sw[0] }; }
    getNorthEast() { return { lat: this.ne[1], lng: this.ne[0] }; }
  }
  class FakeMarker {
    constructor(opts) { this.opts = opts; this.listeners = {}; }
    on(ev, fn) { this.listeners[ev] = fn; }
    getPosition() { return this.opts.position; }
    trigger(ev) { if (this.listeners[ev]) this.listeners[ev](); }
  }
  class FakeInfoWindow {
    constructor() { this.content = ''; }
    setContent(html) { this.content = html; }
    open(_map, pos) { openedInfo = { content: this.content, pos }; }
    close() { openedInfo = null; }
  }
  class FakeMap {
    constructor(_el, opts) {
      zoomState = opts.zoom;
      centerState = { lat: opts.center[1], lng: opts.center[0] };
      this.overlays = new Set();
    }
    add(items) {
      const list = Array.isArray(items) ? items : [items];
      addedBatches.push(list.length);
      list.forEach((m) => this.overlays.add(m));
    }
    remove(items) {
      const list = Array.isArray(items) ? items : [items];
      list.forEach((m) => this.overlays.delete(m));
    }
    getZoom() { return zoomState; }
    getCenter() { return centerState; }
    getSize() { return { width: 900, height: 310 }; }
    getBounds() {
      const span = 0.25 / Math.pow(2, zoomState - 11);
      return new FakeBounds(
        [centerState.lng - span, centerState.lat - span * 0.5],
        [centerState.lng + span, centerState.lat + span * 0.5],
      );
    }
    setZoomAndCenter(z, c) {
      zoomState = z;
      centerState = { lng: c[0], lat: c[1] };
      (handlers.zoomend || []).forEach((fn) => fn());
    }
    zoomIn() { zoomState = Math.min(18, zoomState + 1); }
    zoomOut() { zoomState = Math.max(9, zoomState - 1); }
    on(ev, fn) { (handlers[ev] = handlers[ev] || []).push(fn); }
    off(ev, fn) { handlers[ev] = (handlers[ev] || []).filter((f) => f !== fn); }
    destroy() { this.overlays.clear(); }
  }
  const makeNode = () => ({
    className: '',
    innerHTML: '',
    textContent: '',
    parentNode: null,
    children: [],
    setAttribute() {},
    addEventListener() {},
    appendChild(child) { child.parentNode = this; this.children.push(child); },
    removeChild(child) { child.parentNode = null; },
  });
  globalThis.window = {
    AMap: { Map: FakeMap, Marker: FakeMarker, InfoWindow: FakeInfoWindow, Pixel: FakePixel, Bounds: FakeBounds },
  };
  globalThis.document = { createElement: makeNode };
  globalThis.requestAnimationFrame = (fn) => { fn(); return 1; };
  globalThis.cancelAnimationFrame = () => {};
  try {
    const shops = [];
    for (let i = 0; i < 6000; i += 1) {
      shops.push({
        id: i + 1,
        name: '测试店铺' + (i + 1),
        type: i % 2 === 0 ? '面馆' : '饮品',
        lat: 31.26 + ((i * 7919) % 1000) * 0.00011,
        lng: 120.54 + ((i * 6271) % 1000) * 0.00011,
      });
    }
    const started = performance.now();
    const res = ShopsMap.render(makeNode(), {
      center: { lat: 31.3177, lng: 120.598, zoom: 11 },
      shops,
    });
    const elapsed = performance.now() - started;
    assert.equal(res.ok, true);
    assert.ok(elapsed < 500, `6000 点位聚合渲染耗时过长: ${elapsed.toFixed(1)}ms`);
    assert.ok(
      res.map.__szzxMarkers.length > 0 && res.map.__szzxMarkers.length < 200,
      `实际挂载标记数应远小于 6000，当前为 ${res.map.__szzxMarkers.length}`,
    );
    assert.equal(addedBatches.length, 1, '应批量一次性挂载可见标记');
    // 点击簇标记放大展开
    const cluster = res.map.__szzxMarkers.find((m) => m.opts.content.includes('shop-map__amap-cluster'));
    assert.ok(cluster, '应存在聚合簇标记');
    cluster.trigger('click');
    assert.ok(zoomState > 11, '点击聚合簇后应放大地图');
    // 位置完全重合的多家店铺点击后弹出列表
    const sameSpot = [
      { id: 9001, name: '同楼甲店', type: '面馆', lat: 31.3, lng: 120.62 },
      { id: 9002, name: '同楼乙店', type: '饮品', lat: 31.3, lng: 120.62 },
    ];
    ShopsMap.update(res.map, sameSpot, {
      center: { lat: 31.3, lng: 120.62, zoom: 16 },
      anchors: [{ key: 'campus', name: '江苏省苏州中学本部', lat: 31.295509, lng: 120.62238, configured: true }],
    });
    assert.equal(res.map.__szzxMarkers.length, 1);
    res.map.__szzxMarkers[0].trigger('click');
    assert.ok(openedInfo && openedInfo.content.includes('同楼甲店') && openedInfo.content.includes('同楼乙店'));
    // 学校位置标注独立挂载且点击展示学校说明
    assert.equal(res.map.__szzxAnchorMarkers.length, 1, '应挂载苏州中学本部学校标注');
    assert.ok(res.map.__szzxAnchorMarkers[0].opts.content.includes('shop-map__amap-campus'));
    assert.ok(res.map.__szzxAnchorMarkers[0].opts.content.includes('苏州中学'));
    assert.equal(res.map.__szzxAnchorMarkers[0].opts.zIndex, 130);
    res.map.__szzxAnchorMarkers[0].trigger('click');
    assert.ok(openedInfo && openedInfo.content.includes('江苏省苏州中学本部'));
    res.map.destroy();
    assert.equal(res.map.__szzxAnchorMarkers.length, 0);
  } finally {
    globalThis.window = prevWindow;
    globalThis.document = prevDoc;
    globalThis.requestAnimationFrame = prevRaf;
    globalThis.cancelAnimationFrame = prevCancelRaf;
  }
});
test('按需入库：首评随推荐联发、高德 POI 去重、选填地铁、状态反馈与管理员上下架', async (t) => {
  const f = await fixture(t);
  const admin = await f.account('plan_a_admin', 'admin');
  const student1 = await f.account('plan_a_stu1', 'student');
  const student2 = await f.account('plan_a_stu2', 'student');
  const user = await f.account('plan_a_user');

  // 未配置 AMAP_SERVICE_KEY 时 discover 优雅降级
  const discOff = await f.api('/api/shops/discover?q=' + encodeURIComponent('锅贴'));
  assert.equal(discOff.status, 200);
  assert.equal(discOff.data.configured, false);
  assert.deepEqual(discOff.data.candidates, []);

  // 关联高德 POI 且省去地铁字段 + 随推荐附带首条评价
  const rec = await f.api('/api/shops', {
    method: 'POST',
    token: student1.token,
    body: {
      name: '小姜锅贴(十全街店)',
      address: '十全街地铁站旁',
      type: '小吃',
      lat: 31.297968,
      lng: 120.624057,
      amap_poi_id: 'B0FFTESTPOI01',
      source: 'amap_pick',
      campus_distance_m: 380,
      campus_walk_min: 6,
      initial_review: {
        rating: 5,
        content: '鲜肉锅贴很酥脆，放学走路 6 分钟就到',
        guests: 2,
        total_price: 28,
      },
    },
  });
  assert.equal(rec.status, 202);
  const approved = await f.decide(admin, rec.data.id);
  assert.equal(approved.status, 200);
  const shopId = approved.data.published_id;

  const detail = await f.api('/api/shops/' + shopId);
  assert.equal(detail.status, 200);
  assert.equal(detail.data.shop.amap_poi_id, 'B0FFTESTPOI01');
  assert.equal(detail.data.shop.source, 'amap_pick');
  assert.equal(detail.data.shop.status, 'active');
  assert.equal(detail.data.shop.metro_station, '');
  assert.equal(detail.data.shop.reviews_count, 1);
  assert.equal(detail.data.shop.rating_avg, 5);

  // 同一个 amap_poi_id 即使改名提交也被去重拦截
  const dupPoi = await f.api('/api/shops', {
    method: 'POST',
    token: student2.token,
    body: {
      name: '小姜锅贴别名',
      address: '十全街 1019 号',
      type: '小吃',
      lat: 31.297968,
      lng: 120.624057,
      amap_poi_id: 'B0FFTESTPOI01',
      campus_distance_m: 380,
      campus_walk_min: 6,
    },
  });
  assert.equal(dupPoi.status, 409);
  assert.equal(dupPoi.data.existing_id, shopId);
  assert.equal(dupPoi.data.shop_id, shopId);

  // 普通用户无权反馈状态
  const unauthReport = await f.api(`/api/shops/${shopId}/report`, {
    method: 'POST',
    token: user.token,
    body: { reason_type: 'closed', note: '关门了' },
  });
  assert.equal(unauthReport.status, 403);

  // 第一位学生反馈闭店：不立即自动标疑似停业；同一学生重复提交返回 409
  const r1 = await f.api(`/api/shops/${shopId}/report`, {
    method: 'POST',
    token: student1.token,
    body: { reason_type: 'closed', note: '路过看到卷帘门拉着' },
  });
  assert.equal(r1.status, 201);
  assert.equal(r1.data.auto_flagged, false);
  const r1Dup = await f.api(`/api/shops/${shopId}/report`, {
    method: 'POST',
    token: student1.token,
    body: { reason_type: 'closed' },
  });
  assert.equal(r1Dup.status, 409);

  // 第二位学生反馈闭店：自动标记为 closed_suspected
  const r2 = await f.api(`/api/shops/${shopId}/report`, {
    method: 'POST',
    token: student2.token,
    body: { reason_type: 'closed', note: '贴了旺铺转让' },
  });
  assert.equal(r2.status, 201);
  assert.equal(r2.data.auto_flagged, true);
  assert.equal(r2.data.shop.status, 'closed_suspected');

  // 管理员查看状态反馈队列并确认停业：从公开列表隐藏，但详情仍可访问
  const queue = await f.api('/api/shops/admin/reports', { token: admin.token });
  assert.equal(queue.status, 200);
  assert.equal(queue.data.reports.length, 2);
  assert.equal(queue.data.flagged_shops.length, 1);

  const closeRes = await f.api(`/api/shops/${shopId}/status`, {
    method: 'PATCH',
    token: admin.token,
    body: { status: 'closed', status_note: '实地核实已闭店' },
  });
  assert.equal(closeRes.status, 200);
  assert.equal(closeRes.data.shop.status, 'closed');
  assert.equal((await f.api('/api/shops')).data.total, 0);
  assert.equal((await f.api('/api/shops/map-points')).data.total, 0);
  assert.equal((await f.api('/api/shops/' + shopId)).data.shop.status, 'closed');

  // 管理员恢复营业：重新出现在公开榜单且待处理反馈已结案
  const reopenRes = await f.api(`/api/shops/${shopId}/status`, {
    method: 'PATCH',
    token: admin.token,
    body: { status: 'active', status_note: '' },
  });
  assert.equal(reopenRes.status, 200);
  assert.equal((await f.api('/api/shops')).data.total, 1);
  const queueAfter = await f.api('/api/shops/admin/reports', { token: admin.token });
  assert.equal(queueAfter.data.reports.length, 0);
  assert.equal(queueAfter.data.flagged_shops.length, 0);
});
test('高德服务端检索、步行路线自动补全与定时营业状态巡检（离线 mock）', async () => {
  const { createAmapClient, ShopFreshnessService } = require('../apps/api/src/domain/shops/amap');
  const { createDatabase, query } = require('../packages/db/src/client.ts');
  const mockFetch = async (urlStr) => {
    const u = new URL(urlStr);
    if (u.pathname === '/v3/place/text') {
      return {
        ok: true,
        async json() {
          return {
            status: '1',
            pois: [
              {
                id: 'B0FFFAR001',
                name: '远一点的测试面馆',
                type: '餐饮服务;中餐厅;面馆',
                address: '观前街 100 号',
                location: '120.625000,31.312000',
                business_area: '观前街',
                website: [],
              },
              {
                id: 'B0FFALIVE1',
                name: '十全街好味道面馆',
                type: '餐饮服务;中餐厅;面馆',
                address: '十全街 888 号',
                location: '120.624000,31.298000',
                business_area: '十全街',
                website: [],
              },
              {
                id: 'B0FFCLOSED',
                name: '已停业旧店(暂停营业)',
                type: '餐饮服务;快餐厅',
                address: '人民路 1 号',
                location: '120.622000,31.296000',
              },
              {
                id: 'B0FFOUTSIDE',
                name: '园区外门店',
                type: '餐饮服务;中餐厅',
                address: '星湖街 1 号',
                location: '120.730000,31.320000',
              },
            ],
          };
        },
      };
    }
    if (u.pathname === '/v3/place/around') {
      return {
        ok: true,
        async json() {
          return {
            status: '1',
            pois: [{ id: 'EXIT1', name: '三元坊地铁站1号口', location: '120.623800,31.297700' }],
          };
        },
      };
    }
    if (u.pathname === '/v3/distance') {
      return {
        ok: true,
        async json() {
          return { status: '1', results: [{ distance: '360', duration: '300' }] };
        },
      };
    }
    if (u.pathname === '/v3/place/detail') {
      const id = u.searchParams.get('id');
      return {
        ok: true,
        async json() {
          return id === 'B0FFGONE01'
            ? { status: '1', pois: [] }
            : { status: '1', pois: [{ id, name: '仍在营业店', type: '餐饮服务', address: '十全街 1 号', location: '120.624,31.298' }] };
        },
      };
    }
    throw new Error('unexpected url ' + urlStr);
  };

  const config = shopStore.loadConfig(process.cwd());
  const amap = createAmapClient({ serviceKey: 'test-key', fetchImpl: mockFetch });
  const found = await amap.searchPois('面馆', config);
  assert.equal(found.length, 2);
  assert.equal(found[0].amap_poi_id, 'B0FFALIVE1', '离校更近的门店应排在最前面');
  assert.equal(found[1].amap_poi_id, 'B0FFFAR001');
  assert.ok(found[0].approx_distance_m < found[1].approx_distance_m);
  assert.equal(found[0].type, '面馆');
  assert.ok(found[0].approx_distance_m > 0);

  const enriched = await amap.resolveWalkingEnrichment({ lat: 31.298, lng: 120.624 }, config, {
    amap_poi_id: 'B0FFALIVE1',
    address: '十全街 888 号',
  });
  assert.equal(enriched.inside_area, true);
  assert.equal(enriched.campus_distance_m, 360);
  assert.equal(enriched.campus_walk_min, 5);
  assert.equal(enriched.metro_station, '三元坊地铁站');
  assert.equal(enriched.metro_exit, '1号口');

  // 巡检服务：对关联了已下线 POI 的店铺自动标为 closed_suspected
  const db = createDatabase(':memory:');
  try {
    shopStore.migrate(db);
    const created = shopStore.create(
      db,
      {
        name: '即将下线测试店',
        address: '十全街 99 号',
        type: '面馆',
        lat: 31.298,
        lng: 120.624,
        amap_poi_id: 'B0FFGONE01',
        campus_distance_m: 360,
        campus_walk_min: 5,
      },
      { id: 1, username: 'tester' },
      config,
    );
    query(db, 'UPDATE shops SET last_verified_at = 1 WHERE id = ?').run(created.id);
    const svc = new ShopFreshnessService(db, amap);
    const sweep = await svc.runSweep();
    assert.equal(sweep.checked, 1);
    assert.equal(sweep.flagged, 1);
    const after = shopStore.get(db, created.id);
    assert.equal(after.status, 'closed_suspected');
    assert.ok(after.status_note.includes('疑似停业'));
  } finally {
    db.$client.close();
  }
});
