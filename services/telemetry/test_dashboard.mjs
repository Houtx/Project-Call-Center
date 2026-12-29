import assert from 'node:assert/strict';
import fs from 'node:fs';
import { JSDOM } from 'jsdom';

const html = fs.readFileSync(new URL('./static/dashboard.html', import.meta.url), 'utf8');
const css = fs.readFileSync(new URL('./static/app.css', import.meta.url), 'utf8');
const qrScript = fs.readFileSync(new URL('./static/qrcode.js', import.meta.url), 'utf8');
const script = fs.readFileSync(new URL('./static/dashboard.js', import.meta.url), 'utf8');
const trend = Array.from({ length: 30 }, (_, index) => ({
  date: `2026-07-${String(index + 1).padStart(2, '0')}`,
  installations: index % 4,
  calls: index,
  connected: Math.floor(index / 2),
}));
const sample = {
  generatedAt: '2026-08-20T05:00:00Z',
  rangeDays: 30,
  retentionDays: 30,
  metrics: {
    activeToday: 3,
    activeRange: 9,
    observedInstallations: 12,
    ipCount: 4,
    callCount: 20,
    connectedCount: 8,
    notConnectedCount: 10,
    unknownCount: 2,
    connectionRate: 8 / 18,
    totalDurationSeconds: 600,
    averageDurationSeconds: 75,
  },
  trend,
  dimensions: {
    versions: [{ label: '0.6.6', value: 3 }],
    androidVersions: [{ label: 35, value: 3 }],
    modes: [{ label: 'offline', value: 3 }],
    countries: [{ label: 'CN', value: 3 }],
    timezones: [{ label: 'Asia/Shanghai', value: 3 }],
    ipRegions: [{ label: '江苏省 宿迁市', value: 3 }],
    ipIsps: [{ label: '中国电信', value: 3 }],
  },
  recent: [{
    installation: 'a1b2c3d4e5',
    device_key: 'a1b2c3d4e5000000000000000000000000000000000000000000000000000001',
    last_seen_at: '2026-08-20T05:00:00Z',
    app_version: '0.6.6',
    android_api: 35,
    mode: 'offline',
    locale: 'zh-CN',
    timezone: 'Asia/Shanghai',
    country_code: 'CN',
    ip_address: '203.0.113.89',
    ip_masked: '203.0.113.*',
    ip_region: '江苏省 宿迁市',
    location_region: '江苏省 宿迁市',
    resolved_region: '江苏省 宿迁市',
    region_source: 'ip',
    location_mismatch: false,
    ip_isp: '中国电信',
  }],
  notice: '仅统计当前已启用匿名使用统计的安装。',
};
const release = {
  schemaVersion: 1,
  versionCode: 16,
  versionName: '0.7.0',
  releaseTag: 'v0.7.0',
  packageName: 'com.company.callcenter',
  apkAsset: 'project-call-center-agent-v0.7.0.apk',
  sha256: '33de6f5ed45d78a0db138065abcb09b641ca65ac5a29aaef0b3c18af7cb8fd66',
  sizeBytes: 2228562,
};
const announcements = {
  items: [{
    id: 3,
    title: '服务通知',
    content: '请所有坐席阅读。',
    publishedAt: '2026-08-20T05:00:00Z',
    revision: 2,
    updatedAt: '2026-08-20T06:00:00Z',
    active: true,
  }],
};

const styledHtml = html.replace('<link rel="stylesheet" href="/assets/app.css">', `<style>${css}</style>`);
const dom = new JSDOM(styledHtml, { runScripts: 'outside-only', url: 'https://call.example.test/admin' });
const fetchCalls = [];
dom.window.confirm = () => true;
dom.window.fetch = async (url, options = {}) => {
  fetchCalls.push({ url, options });
  if (url === '/admin/api/announcements' && options.method === 'POST') {
    return {
      ok: true,
      status: 201,
      json: async () => ({
        id: 4,
        title: options.body.get('title'),
        content: options.body.get('content'),
        publishedAt: '2026-08-21T05:00:00Z',
        revision: 1,
        updatedAt: '2026-08-21T05:00:00Z',
        active: true,
      }),
    };
  }
  if (url === '/admin/api/announcements/3' && options.method === 'PUT') {
    return {
      ok: true,
      status: 200,
      json: async () => ({
        ...announcements.items[0],
        title: options.body.get('title'),
        content: options.body.get('content'),
        revision: 3,
      }),
    };
  }
  if (url === '/admin/api/announcements/3' && options.method === 'DELETE') {
    return { ok: true, status: 200, json: async () => ({ deleted: true, id: 3 }) };
  }
  return {
    ok: true,
    status: 200,
    json: async () => url === '/release.json'
      ? release
      : url === '/admin/api/announcements'
        ? announcements
        : sample,
  };
};
const dashboardFetch = dom.window.fetch;
dom.window.eval(qrScript);
dom.window.eval(script);
await new Promise((resolve) => setTimeout(resolve, 0));

const convertedShanghai = dom.window.eval('wgs84ToGcj02(31.230416, 121.473701)');
assert.ok(convertedShanghai[0] < 31.230416 - 0.001);
assert.ok(convertedShanghai[1] > 121.473701 + 0.001);
const roundTripShanghai = dom.window.eval(`gcj02ToWgs84(${convertedShanghai[0]}, ${convertedShanghai[1]})`);
assert.ok(Math.abs(roundTripShanghai[0] - 31.230416) < 0.0001);
assert.ok(Math.abs(roundTripShanghai[1] - 121.473701) < 0.0001);

const document = dom.window.document;
assert.equal(document.querySelectorAll('.metric-card').length, 8);
assert.equal(document.querySelectorAll('.section-nav a').length, 6);
assert.equal(document.querySelectorAll('.trend-svg rect.bar').length, 30);
assert.equal(document.querySelectorAll('.trend-svg rect.bar-connected').length, 30);
assert.equal(document.querySelectorAll('.trend-svg .gridline').length, 5);
assert.equal(document.querySelectorAll('.trend-svg .date-label').length, 10);
assert.equal(document.querySelector('.trend-svg .date-label').textContent, '07-01');
assert.equal(document.querySelector('.trend-svg .date-label:last-child').textContent, '07-30');
assert.equal(document.querySelectorAll('.bar-row .bar-fill').length, 7);
assert.match(document.querySelector('#ip-regions').textContent, /江苏省 宿迁市/);
assert.match(document.querySelector('#ip-isps').textContent, /中国电信/);
assert.equal(document.querySelectorAll('#recent tr').length, 1);
assert.equal(document.querySelectorAll('#recent tr:first-child td').length, 10);
assert.equal(document.querySelector('#recent .mode-tag').parentElement.tagName, 'TD');
assert.equal(document.querySelectorAll('.bar-row .bar-pct').length, 7);
assert.match(document.querySelector('#metrics').textContent, /外呼总量/);
assert.match(document.querySelector('#recent').textContent, /203\.0\.113\.89/);
assert.match(document.querySelector('#recent').textContent, /江苏省 宿迁市/);
assert.match(document.querySelector('#recent').textContent, /中国电信/);
assert.equal(document.querySelector('#error').hidden, true);
assert.equal(document.querySelector('#loading').hidden, true);
assert.equal(dom.window.getComputedStyle(document.querySelector('#loading')).display, 'none');
assert.equal(document.querySelector('#password-open').textContent, '修改密码');
assert.equal(document.querySelectorAll('#password-dialog input[type="password"]').length, 3);
assert.equal(document.querySelector('#apk-open').textContent, '下载最新 APK');
assert.equal(document.querySelector('#announcement-submit').textContent, '发布新公告');
assert.equal(document.querySelectorAll('#announcements .announcement-item').length, 1);
assert.match(document.querySelector('#announcements').textContent, /服务通知/);
assert.match(document.querySelector('#announcements').textContent, /请所有坐席阅读/);
assert.equal(document.querySelector('.announcement-status-tag').textContent, '当前');
assert.equal(document.querySelectorAll('.announcement-actions button').length, 2);
assert.match(document.querySelector('#announcement-summary').textContent, /当前公告 #3/);
assert.equal(document.querySelectorAll('#map-metric option').length, 7);
assert.equal(document.querySelector('#map-metric').value, 'devices');
assert.equal(document.querySelectorAll('#map-range option').length, 7);
assert.equal(document.querySelector('#map-range').value, '30');
assert.equal(document.querySelector('#map-date-picker-wrap').hidden, true);
assert.equal(document.querySelector('#map-track-panel').hidden, true);

// Test selecting single date mode
const mapRange = document.querySelector('#map-range');
mapRange.value = 'single';
mapRange.dispatchEvent(new dom.window.Event('change'));
assert.equal(document.querySelector('#map-date-picker-wrap').hidden, false);
assert.equal(document.querySelector('#map-single-date-box').hidden, false);
assert.equal(document.querySelector('#map-custom-date-box').hidden, true);

// Test selecting custom range mode
mapRange.value = 'custom';
mapRange.dispatchEvent(new dom.window.Event('change'));
assert.equal(document.querySelector('#map-date-picker-wrap').hidden, false);
assert.equal(document.querySelector('#map-single-date-box').hidden, true);
assert.equal(document.querySelector('#map-custom-date-box').hidden, false);

// Test selecting today mode
mapRange.value = 'today';
mapRange.dispatchEvent(new dom.window.Event('change'));
assert.equal(document.querySelector('#map-date-picker-wrap').hidden, true);

assert.equal(document.querySelector('#map-error').hidden, false);
assert.match(document.querySelector('#map-error').textContent, /地图组件加载失败/);

const trendBar = document.querySelector('.trend-svg .day-group');
assert.equal(trendBar.getAttribute('tabindex'), '0');
assert.match(trendBar.getAttribute('aria-label'), /外呼总量 0/);
trendBar.dispatchEvent(new dom.window.Event('pointerenter', { bubbles: true }));
assert.equal(document.querySelector('#chart-tooltip').hidden, false);
assert.match(document.querySelector('#chart-tooltip').textContent, /2026-07-01/);
assert.match(document.querySelector('#chart-tooltip').textContent, /外呼总量：0/);
trendBar.dispatchEvent(new dom.window.Event('pointerleave', { bubbles: true }));
assert.equal(document.querySelector('#chart-tooltip').hidden, true);

const dimensionBar = document.querySelector('.bar-row');
assert.equal(dimensionBar.getAttribute('tabindex'), '0');
assert.match(dimensionBar.getAttribute('aria-label'), /占比 100\.0%/);
dimensionBar.dispatchEvent(new dom.window.Event('pointerenter', { bubbles: true }));
assert.equal(document.querySelector('#chart-tooltip').hidden, false);
assert.match(document.querySelector('#chart-tooltip').textContent, /0\.6\.6/);
assert.match(document.querySelector('#chart-tooltip').textContent, /占该分类总量：100\.0%/);
dimensionBar.dispatchEvent(new dom.window.Event('pointerleave', { bubbles: true }));
assert.equal(document.querySelector('#chart-tooltip').hidden, true);

const apkDialog = document.querySelector('#apk-dialog');
apkDialog.showModal = () => { apkDialog.open = true; };
apkDialog.close = () => { apkDialog.open = false; };
document.querySelector('#apk-open').click();
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(apkDialog.open, true);
assert.equal(document.querySelector('#apk-loading').hidden, true);
assert.equal(document.querySelector('#apk-content').hidden, false);
assert.equal(document.querySelector('#apk-error').hidden, true);
assert.equal(document.querySelector('#apk-version').textContent, '0.7.0（版本号 16）');
assert.equal(document.querySelector('#apk-filename').textContent, 'project-call-center-agent-v0.7.0.apk');
assert.equal(document.querySelector('#apk-size').textContent, '2.13 MB');
assert.equal(
  document.querySelector('#apk-download').href,
  'https://call.example.test/releases/v0.7.0/project-call-center-agent-v0.7.0.apk',
);
assert.ok(document.querySelector('#apk-qr svg path').getAttribute('d').length > 100);

dom.window.fetch = async () => ({
  ok: true,
  status: 200,
  json: async () => ({ ...release, releaseTag: '../private' }),
});
document.querySelector('#apk-retry').click();
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(document.querySelector('#apk-content').hidden, true);
assert.equal(document.querySelector('#apk-error').hidden, false);
assert.equal(document.querySelector('#apk-error-message').textContent, '最新版本清单内容无效');
dom.window.fetch = dashboardFetch;

document.querySelector('#new-password').value = 'replacement password';
document.querySelector('#confirm-password').value = 'different password';
document.querySelector('#password-form').dispatchEvent(new dom.window.Event('submit', { bubbles: true, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(document.querySelector('#password-error').textContent, '两次输入的新密码不一致');
assert.equal(document.querySelector('#password-error').hidden, false);
document.querySelector('#announcement-title').value = '版本更新';
document.querySelector('#announcement-content').value = '请重新启动 APP。';
document.querySelector('#announcement-form').dispatchEvent(new dom.window.Event('submit', {
  bubbles: true,
  cancelable: true,
}));
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(document.querySelector('#announcement-status').textContent, '公告 #4 已发布');
assert.equal(document.querySelector('#announcement-submit').disabled, false);
const announcementRequest = fetchCalls.find((call) => call.options.method === 'POST');
assert.equal(announcementRequest.url, '/admin/api/announcements');
assert.equal(announcementRequest.options.credentials, 'same-origin');
assert.equal(announcementRequest.options.body.get('csrf'), '__CSRF_TOKEN__');
assert.equal(announcementRequest.options.body.get('title'), '版本更新');
assert.equal(announcementRequest.options.body.get('content'), '请重新启动 APP。');

const editDialog = document.querySelector('#announcement-edit-dialog');
editDialog.showModal = () => { editDialog.open = true; };
editDialog.close = () => { editDialog.open = false; };
document.querySelector('.announcement-actions button.secondary').click();
assert.equal(editDialog.open, true);
assert.equal(document.querySelector('#announcement-edit-title').value, '服务通知');
assert.equal(document.querySelector('#announcement-edit-content').value, '请所有坐席阅读。');
assert.match(document.querySelector('#announcement-edit-note').textContent, /再次弹出/);
document.querySelector('#announcement-edit-title').value = '服务通知（修订）';
document.querySelector('#announcement-edit-content').value = '请重新阅读。';
document.querySelector('#announcement-edit-form').dispatchEvent(new dom.window.Event('submit', {
  bubbles: true,
  cancelable: true,
}));
await new Promise((resolve) => setTimeout(resolve, 0));
const editRequest = fetchCalls.find((call) => call.options.method === 'PUT');
assert.equal(editRequest.url, '/admin/api/announcements/3');
assert.equal(editRequest.options.credentials, 'same-origin');
assert.equal(editRequest.options.body.get('csrf'), '__CSRF_TOKEN__');
assert.equal(editRequest.options.body.get('title'), '服务通知（修订）');
assert.equal(editRequest.options.body.get('content'), '请重新阅读。');
assert.equal(editDialog.open, false);

document.querySelector('.announcement-actions button.danger').click();
await new Promise((resolve) => setTimeout(resolve, 0));
const deleteRequest = fetchCalls.find((call) => call.options.method === 'DELETE');
assert.equal(deleteRequest.url, '/admin/api/announcements/3');
assert.equal(deleteRequest.options.credentials, 'same-origin');
assert.equal(deleteRequest.options.body.get('csrf'), '__CSRF_TOKEN__');
assert.equal(document.querySelector('#announcement-status').textContent, '公告 #3 已删除');
assert.deepEqual(fetchCalls.slice(0, 3).map((call) => call.url), [
  '/admin/api/dashboard?days=30',
  '/admin/api/announcements',
  '/release.json',
]);

// Test Track panel rendering
const sampleTrack = {
  installation: 'a1b2c3d4e5',
  startDate: '2026-08-14',
  endDate: '2026-08-20',
  totalPoints: 2,
  metrics: {
    calls: 25,
    connected: 10,
    notConnected: 12,
    unknown: 3,
    totalDurationSeconds: 400,
    connectionRate: 10 / 22,
    averageDurationSeconds: 40,
  },
  points: [
    {
      date: '2026-08-14',
      latitude: 31.23,
      longitude: 121.47,
      accuracyMeters: 15,
      capturedAt: '2026-08-14T09:00:00Z',
      calls: 10,
      connected: 4,
      notConnected: 5,
      unknown: 1,
      totalDurationSeconds: 160,
      connectionRate: 4 / 9,
      averageDurationSeconds: 40,
    },
    {
      date: '2026-08-20',
      latitude: 31.24,
      longitude: 121.48,
      accuracyMeters: 20,
      capturedAt: '2026-08-20T09:30:00Z',
      calls: 15,
      connected: 6,
      notConnected: 7,
      unknown: 2,
      totalDurationSeconds: 240,
      connectionRate: 6 / 13,
      averageDurationSeconds: 40,
    },
  ],
};

dom.window.eval(`renderDeviceTrack(${JSON.stringify(sampleTrack)})`);
assert.equal(document.querySelector('#map-track-panel').hidden, false);
assert.match(document.querySelector('#track-title').textContent, /设备 a1b2c3d4e5/);
assert.equal(document.querySelectorAll('#track-range-pills .track-pill').length, 3);
assert.equal(document.querySelectorAll('#track-summary .track-summary-item').length, 3);
assert.equal(document.querySelectorAll('#track-timeline .track-timeline-item').length, 2);
assert.match(document.querySelector('#track-timeline').textContent, /2026-08-14/);
assert.match(document.querySelector('#track-timeline').textContent, /2026-08-20/);

// Test exiting track view
document.querySelector('#track-exit-btn').click();
assert.equal(document.querySelector('#map-track-panel').hidden, true);
assert.equal(document.querySelectorAll('#track-timeline .track-timeline-item').length, 0);
assert.equal(document.querySelectorAll('#track-summary .track-summary-item').length, 0);

// Test device search validation, multi-match candidates, historical fallback, and table locate
const deviceSearchInput = document.querySelector('#map-device-search');
const deviceSearchForm = document.querySelector('#map-device-search-form');
assert.ok(deviceSearchInput);
assert.ok(document.querySelector('#recent .install-locate-btn'));

// Invalid short input shows validation error without hitting API
const callsBeforeInvalid = fetchCalls.length;
deviceSearchInput.value = 'ab';
deviceSearchForm.dispatchEvent(new dom.window.Event('submit', { bubbles: true, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(fetchCalls.length, callsBeforeInvalid);
assert.equal(document.querySelector('#map-error').hidden, false);
assert.match(document.querySelector('#map-error').textContent, /4 至 64 位/);

// Mock search & track endpoints
const dev1Key = 'a1b2c3d4e5000000000000000000000000000000000000000000000000000001';
const dev2Key = 'a1b2ffffff000000000000000000000000000000000000000000000000000002';
dom.window.fetch = async (url, options = {}) => {
  fetchCalls.push({ url, options });
  if (url.startsWith('/admin/api/device/search?')) {
    const q = new URL(url, 'https://call.example.test').searchParams.get('q');
    if (q === 'deadbeef') {
      return { ok: true, status: 200, json: async () => ({ query: q, truncated: false, matches: [] }) };
    }
    if (q === 'a1b2') {
      return {
        ok: true,
        status: 200,
        json: async () => ({
          query: q,
          truncated: false,
          matches: [
            {
              exists: true,
              installation: 'a1b2c3d4e5',
              deviceKey: dev1Key,
              mode: 'offline',
              appVersion: '0.7.7',
              androidApi: 35,
              countryCode: 'CN',
              resolvedRegion: '江苏省 宿迁市',
              ipAddress: '203.0.113.89',
              ipMasked: '203.0.113.*',
              lastSeenAt: '2026-08-20T05:00:00Z',
              locationCount: 2,
              latestLocationDate: '2026-08-20',
            },
            {
              exists: true,
              installation: 'a1b2ffffff',
              deviceKey: dev2Key,
              mode: 'online',
              appVersion: '0.7.6',
              androidApi: 34,
              countryCode: 'CN',
              resolvedRegion: '江苏省 徐州市',
              ipAddress: '203.0.113.90',
              ipMasked: '203.0.113.*',
              lastSeenAt: '2026-08-19T05:00:00Z',
              locationCount: 0,
              latestLocationDate: null,
            },
          ],
        }),
      };
    }
    return {
      ok: true,
      status: 200,
      json: async () => ({
        query: q,
        truncated: false,
        matches: [{
          exists: true,
          installation: 'a1b2c3d4e5',
          deviceKey: dev1Key,
          mode: 'offline',
          appVersion: '0.7.7',
          androidApi: 35,
          countryCode: 'CN',
          resolvedRegion: '江苏省 宿迁市',
          ipAddress: '203.0.113.89',
          ipMasked: '203.0.113.*',
          lastSeenAt: '2026-08-20T05:00:00Z',
          locationCount: 2,
          latestLocationDate: '2026-08-20',
        }],
      }),
    };
  }
  if (url.startsWith('/admin/api/device/track?')) {
    const parsed = new URL(url, 'https://call.example.test').searchParams;
    const inst = parsed.get('installation');
    const startDate = parsed.get('start_date');
    const endDate = parsed.get('end_date');
    if (inst === dev2Key) {
      return {
        ok: true,
        status: 200,
        json: async () => ({
          installation: 'a1b2ffffff',
          deviceKey: dev2Key,
          device: {
            exists: true,
            installation: 'a1b2ffffff',
            deviceKey: dev2Key,
            mode: 'online',
            appVersion: '0.7.6',
            androidApi: 34,
            countryCode: 'CN',
            resolvedRegion: '江苏省 徐州市',
            ipAddress: '203.0.113.90',
            ipMasked: '203.0.113.*',
            lastSeenAt: '2026-08-19T05:00:00Z',
            locationCount: 0,
            latestLocationDate: null,
          },
          startDate,
          endDate,
          totalPoints: 0,
          metrics: { calls: 0, connected: 0, notConnected: 0, unknown: 0, totalDurationSeconds: 0, connectionRate: 0, averageDurationSeconds: 0 },
          points: [],
        }),
      };
    }
    if (endDate === '2026-08-20') {
      return {
        ok: true,
        status: 200,
        json: async () => ({
          ...sampleTrack,
          deviceKey: dev1Key,
          device: {
            exists: true,
            installation: 'a1b2c3d4e5',
            deviceKey: dev1Key,
            mode: 'offline',
            appVersion: '0.7.7',
            androidApi: 35,
            countryCode: 'CN',
            resolvedRegion: '江苏省 宿迁市',
            ipAddress: '203.0.113.89',
            ipMasked: '203.0.113.*',
            lastSeenAt: '2026-08-20T05:00:00Z',
            locationCount: 2,
            latestLocationDate: '2026-08-20',
          },
        }),
      };
    }
    return {
      ok: true,
      status: 200,
      json: async () => ({
        installation: 'a1b2c3d4e5',
        deviceKey: dev1Key,
        device: {
          exists: true,
          installation: 'a1b2c3d4e5',
          deviceKey: dev1Key,
          mode: 'offline',
          appVersion: '0.7.7',
          androidApi: 35,
          countryCode: 'CN',
          resolvedRegion: '江苏省 宿迁市',
          ipAddress: '203.0.113.89',
          ipMasked: '203.0.113.*',
          lastSeenAt: '2026-08-20T05:00:00Z',
          locationCount: 2,
          latestLocationDate: '2026-08-20',
        },
        startDate,
        endDate,
        totalPoints: 0,
        metrics: { calls: 0, connected: 0, notConnected: 0, unknown: 0, totalDurationSeconds: 0, connectionRate: 0, averageDurationSeconds: 0 },
        points: [],
      }),
    };
  }
  return dashboardFetch(url, options);
};

// Not-found device shows friendly error
deviceSearchInput.value = 'deadbeef';
deviceSearchForm.dispatchEvent(new dom.window.Event('submit', { bubbles: true, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(document.querySelector('#map-error').hidden, false);
assert.match(document.querySelector('#map-error').textContent, /未找到匹配/);

// Multi-match prefix renders dropdown and selecting unlocated candidate shows profile + reason
deviceSearchInput.value = 'a1b2';
deviceSearchForm.dispatchEvent(new dom.window.Event('submit', { bubbles: true, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(document.querySelector('#map-search-results').hidden, false);
const options = document.querySelectorAll('#map-search-results .map-search-option');
assert.equal(options.length, 2);
assert.match(options[0].textContent, /江苏省 宿迁市/);
options[1].click();
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(document.querySelector('#map-search-results').hidden, true);
assert.equal(deviceSearchInput.value, 'a1b2ffffff');
assert.equal(document.querySelector('#track-device-meta').hidden, false);
assert.match(document.querySelector('#track-device-meta').textContent, /在线模式/);
assert.match(document.querySelector('#track-device-meta').textContent, /江苏省 徐州市/);
assert.match(document.querySelector('#track-timeline').textContent, /尚未产生定位快照/);

// Clicking recent table installation button loads track and offers historical fallback button
document.querySelector('#recent .install-locate-btn').click();
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(deviceSearchInput.value, 'a1b2c3d4e5');
assert.match(document.querySelector('#track-timeline').textContent, /历史最近定位为 2026-08-20/);
const histBtn = document.querySelector('#track-timeline .track-history-btn');
assert.ok(histBtn);
histBtn.click();
await new Promise((resolve) => setTimeout(resolve, 0));
assert.equal(document.querySelectorAll('#track-timeline .track-timeline-item').length, 2);
assert.equal(document.querySelector('#track-device-meta').hidden, false);

// Clear button exits track view and clears input
document.querySelector('#map-device-clear').click();
assert.equal(deviceSearchInput.value, '');
assert.equal(document.querySelector('#map-track-panel').hidden, true);

// Test trend mode switcher (calls -> installations -> rate) and day drill-down
const trendTabs = document.querySelectorAll('#trend-mode-tabs .segmented-tab');
assert.equal(trendTabs.length, 3);
trendTabs[1].click();
assert.equal(document.querySelectorAll('.trend-svg rect.bar-installations').length, 30);
trendTabs[2].click();
assert.ok(document.querySelector('.trend-svg path.rate-line'));
assert.equal(document.querySelectorAll('.trend-svg circle.rate-dot').length, 30);
trendTabs[0].click();
assert.equal(document.querySelectorAll('.trend-svg rect.bar').length, 30);

// Test live mobile announcement preview and length badge
const titleInput = document.querySelector('#announcement-title');
const contentInput = document.querySelector('#announcement-content');
titleInput.value = '版本更新说明';
titleInput.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
contentInput.value = '本次升级优化了 UI 与易用性。';
contentInput.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
assert.equal(document.querySelector('#announcement-preview-title').textContent, '版本更新说明');
assert.equal(document.querySelector('#announcement-preview-content').textContent, '本次升级优化了 UI 与易用性。');
assert.ok(document.querySelector('#announcement-length-badge').classList.contains('is-ok'));

// Test recent table region badges, filters, sort, and IPv4 location mismatch warning
const badgeRows = [
  {
    installation: 'gps1111111',
    last_seen_at: '2026-08-20T05:00:00Z',
    app_version: '0.7.7',
    android_api: 35,
    mode: 'offline',
    locale: 'zh-CN',
    timezone: 'Asia/Shanghai',
    country_code: 'CN',
    ip_address: '240e:3a4:3511::1',
    ip_region: '北京市',
    location_region: '江苏省 徐州市',
    resolved_region: '江苏省 徐州市',
    region_source: 'gps',
    location_mismatch: false,
    ip_isp: '电信',
    call_count: 42,
    connected_count: 21,
    connection_rate: 0.5,
    has_location: true,
    latest_location_date: '2026-08-20',
  },
  {
    installation: 'sub2222222',
    last_seen_at: '2026-08-20T04:00:00Z',
    app_version: '0.7.5',
    android_api: 35,
    mode: 'offline',
    locale: 'zh-CN',
    timezone: 'Asia/Shanghai',
    country_code: 'CN',
    ip_address: '240e:3a4:3522::2',
    ip_region: '北京市',
    location_region: '',
    resolved_region: '江苏省 徐州市',
    region_source: 'subnet_40',
    location_mismatch: false,
    ip_isp: '电信',
    call_count: 8,
    connected_count: 2,
    connection_rate: 0.25,
    has_location: false,
  },
  {
    installation: 'mis3333333',
    last_seen_at: '2026-08-20T03:00:00Z',
    app_version: '0.7.6',
    android_api: 35,
    mode: 'online',
    locale: 'zh-CN',
    timezone: 'Asia/Shanghai',
    country_code: 'CN',
    ip_address: '203.0.113.89',
    ip_region: '江苏省 南京市',
    location_region: '上海市',
    resolved_region: '上海市',
    region_source: 'gps',
    location_mismatch: true,
    ip_isp: '中国电信',
    call_count: 100,
    connected_count: 60,
    connection_rate: 0.6,
    has_location: true,
    latest_location_date: '2026-08-20',
  },
];
dom.window.eval(`renderRecent(${JSON.stringify(badgeRows)})`);
const renderedRows = document.querySelectorAll('#recent tr');
assert.equal(renderedRows.length, 3);
assert.equal(renderedRows[0].querySelector('.region-badge.gps').textContent, '定位');
assert.match(renderedRows[0].children[8].title, /来源：当日定位/);
assert.equal(renderedRows[1].querySelector('.region-badge.subnet').textContent, '网段学习');
assert.match(renderedRows[1].children[8].title, /网段学习 \/40/);
assert.equal(renderedRows[2].children[7].querySelector('.region-badge.proxy').textContent, '疑似代理IP');
assert.match(renderedRows[2].children[7].title, /疑似使用代理 IP/);
assert.equal(renderedRows[2].children[8].querySelector('.region-badge.gps').textContent, '定位');
assert.equal(renderedRows[2].children[8].querySelector('.region-badge.proxy'), null);
assert.match(renderedRows[2].children[8].title, /设备定位：上海市/);

// Filter by mismatch status and sort by calls
const statusSelect = document.querySelector('#recent-status-filter');
statusSelect.value = 'mismatch';
statusSelect.dispatchEvent(new dom.window.Event('change', { bubbles: true }));
assert.equal(document.querySelectorAll('#recent tr').length, 1);
assert.match(document.querySelector('#recent tr').textContent, /mis3333333/);
statusSelect.value = 'all';
statusSelect.dispatchEvent(new dom.window.Event('change', { bubbles: true }));
const sortSelect = document.querySelector('#recent-sort');
sortSelect.value = 'calls';
sortSelect.dispatchEvent(new dom.window.Event('change', { bubbles: true }));
assert.match(document.querySelector('#recent tr:first-child').textContent, /mis3333333/);

// Verify map zoom limits match Amap valid tile range [3, 18] via initDistributionMap and 100-row pagination
let capturedMapOptions = null;
let capturedTileOptions = null;
dom.window.L = {
  map: (_el, opts) => {
    capturedMapOptions = opts;
    const m = {
      setView: () => m,
      on: () => m,
      whenReady: () => m,
      getZoom: () => 4,
      getBounds: () => ({ getWest: () => 100, getEast: () => 120, getSouth: () => 25, getNorth: () => 40 }),
    };
    return m;
  },
  tileLayer: (_url, opts) => {
    capturedTileOptions = opts;
    return { addTo: () => ({}) };
  },
  layerGroup: () => ({ addTo: () => ({ clearLayers: () => {} }) }),
};
dom.window.eval('initDistributionMap()');
assert.equal(capturedMapOptions.minZoom, 3);
assert.equal(capturedMapOptions.maxZoom, 18);
assert.equal(capturedTileOptions.minZoom, 3);
assert.equal(capturedTileOptions.maxZoom, 18);
assert.equal(capturedTileOptions.maxNativeZoom, 18);

const manyRows = Array.from({ length: 105 }, (_, i) => ({
  ...badgeRows[0],
  installation: `dev${String(i).padStart(7, '0')}`,
  device_key: `dev${String(i).padStart(61, '0')}`,
}));
dom.window.eval(`renderRecent(${JSON.stringify(manyRows)})`);
assert.equal(document.querySelectorAll('#recent tr').length, 100);
assert.equal(document.querySelector('#recent-pagination').hidden, false);
document.querySelector('#recent-next-page').click();
assert.equal(document.querySelectorAll('#recent tr').length, 5);

// Verify overview cards display yesterday figures alongside today figures
dom.window.eval(`renderMetrics(${JSON.stringify({
  rangeDays: 30,
  retentionDays: 30,
  metrics: {
    activeToday: 16,
    activeYesterday: 26,
    activeRange: 40,
    previousActiveRange: 5,
    observedInstallations: 60,
    locatedDevices: 35,
    ipCount: 28,
    callCount: 2000,
    previousCallCount: 1500,
    callsToday: 120,
    connectedToday: 75,
    callsYesterday: 768,
    connectedYesterday: 514,
    connectedCount: 1200,
    notConnectedCount: 600,
    unknownCount: 200,
    connectionRate: 1200 / 1800,
    previousConnectionRate: 0.6,
    totalDurationSeconds: 7200,
    averageDurationSeconds: 60,
    latestVersion: '0.7.7',
    latestVersionDevices: 32,
    latestVersionRate: 0.8,
  },
})})`);
const overviewCards = [...document.querySelectorAll('#metrics .metric-card')];
assert.match(overviewCards[0].textContent, /今日活跃安装/);
assert.match(overviewCards[0].textContent, /昨日 26 台/);
assert.match(overviewCards[1].textContent, /今日外呼量/);
assert.match(overviewCards[1].textContent, /昨日 768 通/);
assert.match(overviewCards[1].textContent, /今日接通 75 通/);
assert.equal(overviewCards[2].querySelector('.metric-delta'), null);
assert.match(overviewCards[3].querySelector('.metric-delta').title, /前一个 30 天窗口/);

// Verify operational insights panels render quality, rhythm, and retention blocks
dom.window.eval(`renderInsights(${JSON.stringify({
  rangeDays: 30,
  insights: {
    quality: {
      overallUnknownRate: 0.16,
      unknownCount: 16,
      callCount: 100,
      proxyCount: 1,
      crossCityCount: 1,
      outdatedCount: 2,
      outdatedVersions: [{ version: '0.7.7', count: 2 }],
      unknownByApi: [{ label: 'Android API 35', calls: 100, unknown: 16, devices: 5, unknownRate: 0.16 }],
      unknownByVersion: [{ label: 'v0.7.10', calls: 100, unknown: 16, devices: 5, unknownRate: 0.16 }],
      anomalies: [{
        installation: 'anom123456',
        deviceKey: 'anom1234560000000000000000000000000000000000000000000000000001',
        appVersion: '0.7.10',
        androidApi: 35,
        resolvedRegion: '江苏省 徐州市',
        callCount: 40,
        tags: ['疑似代理IP', '未知率偏高'],
        detail: 'IP与定位冲突',
      }],
    },
    rhythm: {
      firstCallSamples: 12,
      medianFirstCallTime: '09:18',
      firstCallBuckets: [{ label: '09–10 点', count: 8 }, { label: '10–11 点', count: 4 }],
      weekdays: [
        { weekday: 0, label: '周一', dayCount: 4, totalCalls: 200, avgCalls: 50, connected: 100, notConnected: 80, connectionRate: 0.5556, avgDurationSeconds: 70 },
        { weekday: 1, label: '周二', dayCount: 4, totalCalls: 320, avgCalls: 80, connected: 180, notConnected: 100, connectionRate: 0.6429, avgDurationSeconds: 85 },
      ],
      peakCallsWeekday: '周二',
      bestRateWeekday: '周二',
      bestRateValue: 0.6429,
    },
    retention: {
      newToday: 2,
      newRange: 10,
      newWithCalls: 7,
      newConversionRate: 0.7,
      day1Eligible: 8,
      day1Retained: 6,
      day1Rate: 0.75,
      day7Eligible: 5,
      day7Retained: 4,
      day7Rate: 0.8,
      dailyCohort: [{ date: '2026-12-29', newDevices: 1, returningDevices: 9 }, { date: '2026-12-30', newDevices: 2, returningDevices: 8 }],
      todayZeroCallCount: 1,
      todayZeroCalls: [{ installation: 'zero123456', deviceKey: 'zero1234560000000000000000000000000000000000000000000000000001', appVersion: '0.7.10', resolvedRegion: '江苏省 徐州市', lastSeenAt: '2026-12-30T01:00:00Z' }],
      dormantCount: 1,
      dormantDevices: [{ installation: 'dorm123456', deviceKey: 'dorm1234560000000000000000000000000000000000000000000000000001', appVersion: '0.7.7', resolvedRegion: '江苏省 南京市', lastActiveDate: '2026-12-25', dormantDays: 5, activeDays: 4, totalCalls: 120 }],
    },
  },
})})`);
assert.match(document.querySelector('#quality-kpis').textContent, /16\.0%/);
assert.match(document.querySelector('#quality-anomalies').textContent, /anom123456/);
assert.match(document.querySelector('#rhythm-highlight').textContent, /中位首呼 09:18/);
assert.match(document.querySelector('#rhythm-weekdays').textContent, /周二/);
assert.match(document.querySelector('#retention-kpis').textContent, /75\.0%/);
assert.match(document.querySelector('#retention-alert-list').textContent, /沉默 5 天/);

console.log('Dashboard DOM rendering passed');
