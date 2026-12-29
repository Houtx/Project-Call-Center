const byId = (id) => document.getElementById(id);
const number = new Intl.NumberFormat('zh-CN');
const dateTime = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' });
const chartTooltip = byId('chart-tooltip');

function numeric(value) {
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : 0;
}

function positionChartTooltip(clientX, clientY, anchor) {
  const margin = 12;
  const gap = 14;
  const tooltipRect = chartTooltip.getBoundingClientRect();
  const viewportWidth = window.innerWidth || document.documentElement.clientWidth || 1024;
  const viewportHeight = window.innerHeight || document.documentElement.clientHeight || 768;
  const anchorRect = anchor?.getBoundingClientRect?.();
  const hasPointerPosition = Number.isFinite(clientX) && Number.isFinite(clientY);
  let left = hasPointerPosition
    ? clientX + gap
    : (anchorRect ? anchorRect.left + anchorRect.width / 2 : margin);
  let top = hasPointerPosition
    ? clientY + gap
    : (anchorRect ? anchorRect.top : margin);

  if (left + tooltipRect.width + margin > viewportWidth) {
    left = Math.max(margin, viewportWidth - tooltipRect.width - margin);
  }
  if (top + tooltipRect.height + margin > viewportHeight) {
    top = Math.max(margin, top - tooltipRect.height - gap);
  }
  chartTooltip.style.left = `${Math.round(Math.max(margin, left))}px`;
  chartTooltip.style.top = `${Math.round(Math.max(margin, top))}px`;
}

function showChartTooltip(lines, event, anchor) {
  chartTooltip.textContent = lines.join('\n');
  chartTooltip.hidden = false;
  positionChartTooltip(event?.clientX, event?.clientY, anchor);
}

function hideChartTooltip() {
  chartTooltip.hidden = true;
}

function bindChartTooltip(node, lines) {
  const show = (event) => showChartTooltip(lines, event, node);
  node.addEventListener('pointerenter', show);
  node.addEventListener('pointermove', (event) => {
    if (!chartTooltip.hidden) positionChartTooltip(event.clientX, event.clientY, node);
  });
  node.addEventListener('pointerleave', () => {
    if (document.activeElement !== node) hideChartTooltip();
  });
  node.addEventListener('focus', show);
  node.addEventListener('blur', hideChartTooltip);
}

function duration(seconds) {
  const value = Math.round(Number(seconds) || 0);
  const hours = Math.floor(value / 3600);
  const minutes = Math.floor((value % 3600) / 60);
  const rest = value % 60;
  return hours ? `${hours} 小时 ${minutes} 分` : minutes ? `${minutes} 分 ${rest} 秒` : `${rest} 秒`;
}

function formatDelta(current, previous, suffix = '较昨日', isPercentPoints = false) {
  if (previous === undefined || previous === null) return null;
  const cur = Number(current);
  const prev = Number(previous);
  if (!Number.isFinite(cur) || !Number.isFinite(prev)) return null;
  if (isPercentPoints) {
    if (prev <= 0 && cur <= 0) return null;
    const diffPp = (cur - prev) * 100;
    if (Math.abs(diffPp) < 0.05) return { text: `持平`, tone: 'is-flat' };
    const sign = diffPp > 0 ? '+' : '';
    return { text: `${sign}${diffPp.toFixed(1)}pp ${suffix}`, tone: diffPp > 0 ? 'is-up' : 'is-down' };
  }
  const diff = Math.round(cur - prev);
  if (diff === 0) return prev > 0 ? { text: `持平 ${suffix}`, tone: 'is-flat' } : null;
  const sign = diff > 0 ? '+' : '';
  return { text: `${sign}${number.format(diff)} ${suffix}`, tone: diff > 0 ? 'is-up' : 'is-down' };
}

function metric(label, value, note, tone, options = {}) {
  const node = document.createElement('article');
  node.className = `metric-card tone-${tone}`;
  const head = document.createElement('div');
  head.className = 'metric-head';
  const title = document.createElement('span');
  title.className = 'metric-label';
  title.textContent = label;
  head.append(title);
  if (options.delta) {
    const badge = document.createElement('span');
    badge.className = `metric-delta ${options.delta.tone}`;
    badge.textContent = options.delta.text;
    if (options.deltaTitle) badge.title = options.deltaTitle;
    head.append(badge);
  }
  const strong = document.createElement('strong');
  strong.textContent = value;
  const small = document.createElement('small');
  small.textContent = note;
  small.title = options.noteTitle || note;
  node.append(head, strong);
  if (typeof options.progress === 'number' && Number.isFinite(options.progress)) {
    const track = document.createElement('div');
    track.className = 'metric-progress';
    track.setAttribute('aria-hidden', 'true');
    const fill = document.createElement('span');
    fill.className = 'metric-progress-fill';
    fill.style.width = `${Math.max(0, Math.min(100, options.progress * 100)).toFixed(1)}%`;
    track.append(fill);
    node.append(track);
  }
  node.append(small);
  return node;
}

function renderMetrics(data) {
  const m = data.metrics;
  const activeYesterday = m.activeYesterday !== undefined ? numeric(m.activeYesterday) : null;
  const callsToday = m.callsToday !== undefined ? numeric(m.callsToday) : null;
  const connectedToday = m.connectedToday !== undefined ? numeric(m.connectedToday) : 0;
  const callsYesterday = m.callsYesterday !== undefined ? numeric(m.callsYesterday) : null;
  const connectedYesterday = m.connectedYesterday !== undefined ? numeric(m.connectedYesterday) : null;
  const locatedDevices = m.locatedDevices !== undefined ? numeric(m.locatedDevices) : null;
  const hasLatestVersion = Boolean(m.latestVersion);
  const latestVersionRate = numeric(m.latestVersionRate);
  const previousWindowTitle = `对比前一个 ${data.rangeDays} 天窗口（第 ${data.rangeDays + 1}~${data.rangeDays * 2} 天前）`;
  const values = [
    [
      '今日活跃安装',
      number.format(m.activeToday),
      activeYesterday !== null
        ? `昨日 ${number.format(activeYesterday)} 台 · 已启用匿名统计`
        : '已启用匿名统计',
      'primary',
      {
        delta: formatDelta(m.activeToday, m.activeYesterday, '较昨日'),
        deltaTitle: activeYesterday !== null
          ? `今日 ${number.format(m.activeToday)} 台，昨日 ${number.format(activeYesterday)} 台`
          : '',
      },
    ],
    callsToday !== null
      ? [
        '今日外呼量',
        number.format(callsToday),
        callsYesterday !== null
          ? `昨日 ${number.format(callsYesterday)} 通 · 今日接通 ${number.format(connectedToday)} 通`
          : `今日接通 ${number.format(connectedToday)} 通`,
        'teal',
        {
          delta: formatDelta(callsToday, m.callsYesterday, '较昨日'),
          deltaTitle: callsYesterday !== null
            ? `今日 ${number.format(callsToday)} 通，昨日 ${number.format(callsYesterday)} 通`
            : '',
          noteTitle: callsYesterday !== null && connectedYesterday !== null
            ? `今日外呼 ${number.format(callsToday)} 通（接通 ${number.format(connectedToday)}）· 昨日外呼 ${number.format(callsYesterday)} 通（接通 ${number.format(connectedYesterday)}）`
            : '',
        },
      ]
      : [
        '来源 IP 数',
        number.format(m.ipCount),
        '按来源 IP 去重统计',
        'neutral',
      ],
    [
      `近 ${data.rangeDays} 天活跃`,
      number.format(m.activeRange),
      locatedDevices !== null
        ? `累计观测 ${number.format(m.observedInstallations)} · 已定位 ${number.format(locatedDevices)}`
        : `观测安装 ${number.format(m.observedInstallations)}`,
      'teal',
      {
        delta: data.rangeDays * 2 <= (data.retentionDays || 30)
          ? formatDelta(m.activeRange, m.previousActiveRange, '较上期')
          : null,
        deltaTitle: previousWindowTitle,
      },
    ],
    [
      '外呼总量',
      number.format(m.callCount),
      `接通 ${number.format(m.connectedCount)} · 未接 ${number.format(m.notConnectedCount)}`,
      'teal',
      {
        delta: formatDelta(m.callCount, m.previousCallCount, '较上期'),
        deltaTitle: previousWindowTitle,
      },
    ],
    [
      '有效接通率',
      `${(numeric(m.connectionRate) * 100).toFixed(1)}%`,
      `未知 ${number.format(m.unknownCount)} 通不计入分母`,
      'primary',
      {
        delta: formatDelta(m.connectionRate, m.previousConnectionRate, '较上期', true),
        deltaTitle: previousWindowTitle,
        progress: numeric(m.connectionRate),
      },
    ],
    ['总通话时长', duration(m.totalDurationSeconds), '仅汇总已接通通话', 'amber'],
    ['平均通话时长', duration(m.averageDurationSeconds), '按接通通话计算', 'amber'],
    hasLatestVersion
      ? [
        `最新版 v${m.latestVersion} 覆盖`,
        `${(latestVersionRate * 100).toFixed(1)}%`,
        `${number.format(m.latestVersionDevices || 0)} / ${number.format(m.activeRange)} 台活跃 · 来源 IP ${number.format(m.ipCount)}`,
        'teal',
        { progress: latestVersionRate },
      ]
      : ['来源 IP 数', number.format(m.ipCount), `明细保留 ${data.retentionDays} 天`, 'neutral'],
  ];
  byId('metrics').replaceChildren(...values.map((item) => metric(...item)));
}

let lastTrendRows = [];
let activeTrendMode = 'calls';

function rowEffectiveRate(row) {
  const connected = numeric(row.connected);
  if (row.not_connected !== undefined && row.not_connected !== null) {
    const denom = connected + numeric(row.not_connected);
    return denom > 0 ? connected / denom : 0;
  }
  const calls = numeric(row.calls);
  return calls > 0 ? Math.min(1, connected / calls) : 0;
}

function updateTrendLegend() {
  const legend = byId('trend-legend');
  if (!legend) return;
  const items = activeTrendMode === 'installations'
    ? [['installations', '日活设备数']]
    : activeTrendMode === 'rate'
      ? [['rate', '有效接通率']]
      : [['total', '外呼总量'], ['connected', '接通量']];
  legend.replaceChildren(...items.map(([cls, text]) => {
    const span = document.createElement('span');
    const swatch = document.createElement('i');
    swatch.className = `legend-swatch ${cls}`;
    span.append(swatch, document.createTextNode(text));
    return span;
  }));
}

function drillToMapDate(dateStr) {
  if (!dateStr) return;
  const mapRange = byId('map-range');
  const singleDateInput = byId('map-single-date');
  const pickerWrap = byId('map-date-picker-wrap');
  const singleBox = byId('map-single-date-box');
  const customBox = byId('map-custom-date-box');
  if (mapRange) mapRange.value = 'single';
  if (singleDateInput) singleDateInput.value = dateStr;
  if (pickerWrap) pickerWrap.hidden = false;
  if (singleBox) singleBox.hidden = false;
  if (customBox) customBox.hidden = true;
  if (activeTrackInstallation) {
    exitDeviceTrack({ skipLoad: true, skipRestoreView: true });
  }
  const mapSection = byId('map-section');
  if (mapSection && typeof mapSection.scrollIntoView === 'function') {
    mapSection.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
  loadMap();
}

function renderTrend(rows) {
  hideChartTooltip();
  lastTrendRows = Array.isArray(rows) ? rows : [];
  updateTrendLegend();
  const isRateMode = activeTrendMode === 'rate';
  const isInstallMode = activeTrendMode === 'installations';
  const values = lastTrendRows.map((row) => (
    isRateMode ? rowEffectiveRate(row) * 100 : isInstallMode ? numeric(row.installations) : numeric(row.calls)
  ));
  let tickStep;
  let graphMaximum;
  if (isRateMode) {
    tickStep = 25;
    graphMaximum = 100;
  } else {
    const maximum = Math.max(1, ...values);
    const targetStep = maximum / 4;
    const magnitude = 10 ** Math.floor(Math.log10(targetStep));
    const residual = targetStep / magnitude;
    const niceFactor = residual <= 1 ? 1 : residual <= 2 ? 2 : residual <= 5 ? 5 : 10;
    tickStep = Math.max(1, niceFactor * magnitude);
    graphMaximum = tickStep * 4;
  }
  const svgNamespace = 'http://www.w3.org/2000/svg';
  const dailyWidth = lastTrendRows.length > 90 ? 14 : 24;
  const width = Math.max(760, lastTrendRows.length * dailyWidth + 60, byId('trend').clientWidth || 0);
  const height = 250;
  const plotLeft = 46;
  const plotRight = width - 10;
  const plotTop = 18;
  const baseline = 210;
  const plotHeight = baseline - plotTop;
  const labelCount = Math.min(10, lastTrendRows.length);
  const labelIndexes = new Set(Array.from({ length: labelCount }, (_, index) => (
    labelCount === 1 ? 0 : Math.round(index * (lastTrendRows.length - 1) / (labelCount - 1))
  )));
  const svg = document.createElementNS(svgNamespace, 'svg');
  svg.classList.add('trend-svg');
  svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
  svg.setAttribute('preserveAspectRatio', 'none');
  svg.style.width = `${width}px`;
  svg.style.minWidth = `${width}px`;
  const gridGroup = document.createElementNS(svgNamespace, 'g');
  gridGroup.setAttribute('aria-hidden', 'true');
  [0, 1, 2, 3, 4].forEach((tick) => {
    const ratio = tick / 4;
    const y = baseline - plotHeight * ratio;
    const gridline = document.createElementNS(svgNamespace, 'line');
    gridline.classList.add('gridline');
    gridline.setAttribute('x1', String(plotLeft));
    gridline.setAttribute('x2', String(plotRight));
    gridline.setAttribute('y1', String(y));
    gridline.setAttribute('y2', String(y));
    const label = document.createElementNS(svgNamespace, 'text');
    label.classList.add('y-axis-label');
    label.setAttribute('x', String(plotLeft - 8));
    label.setAttribute('y', String(y + 3));
    label.setAttribute('text-anchor', 'end');
    label.textContent = isRateMode ? `${tickStep * tick}%` : number.format(tickStep * tick);
    gridGroup.append(gridline, label);
  });
  svg.append(gridGroup);
  const axis = document.createElementNS(svgNamespace, 'line');
  axis.classList.add('axis');
  axis.setAttribute('x1', String(plotLeft));
  axis.setAttribute('x2', String(plotRight));
  axis.setAttribute('y1', String(baseline));
  axis.setAttribute('y2', String(baseline));
  svg.append(axis);

  const slot = (plotRight - plotLeft) / Math.max(1, lastTrendRows.length);
  if (isRateMode && lastTrendRows.length > 0) {
    const coords = lastTrendRows.map((row, index) => {
      const cx = plotLeft + index * slot + slot / 2;
      const pct = values[index];
      const cy = baseline - (pct / graphMaximum) * plotHeight;
      return [cx, cy];
    });
    const linePath = coords.map(([cx, cy], idx) => `${idx === 0 ? 'M' : 'L'}${cx.toFixed(1)} ${cy.toFixed(1)}`).join(' ');
    const areaPath = `${linePath} L${coords[coords.length - 1][0].toFixed(1)} ${baseline} L${coords[0][0].toFixed(1)} ${baseline} Z`;
    const areaEl = document.createElementNS(svgNamespace, 'path');
    areaEl.classList.add('rate-area');
    areaEl.setAttribute('d', areaPath);
    const lineEl = document.createElementNS(svgNamespace, 'path');
    lineEl.classList.add('rate-line');
    lineEl.setAttribute('d', linePath);
    svg.append(areaEl, lineEl);
  }

  lastTrendRows.forEach((row, index) => {
    const calls = numeric(row.calls);
    const connected = Math.min(calls, numeric(row.connected));
    const installations = numeric(row.installations);
    const ratePct = rowEffectiveRate(row) * 100;
    const group = document.createElementNS(svgNamespace, 'g');
    group.classList.add('day-group');
    group.setAttribute('tabindex', '0');
    group.setAttribute('role', 'button');
    group.setAttribute('aria-label', `${row.date}，外呼总量 ${number.format(calls)}，接通 ${number.format(connected)}，接通率 ${ratePct.toFixed(1)}%，活跃安装 ${number.format(installations)}，点击查看当天地图`);

    const tooltipLines = [
      row.date,
      `外呼总量：${number.format(calls)}`,
      `接通数：${number.format(connected)}`,
      `有效接通率：${ratePct.toFixed(1)}%`,
      `活跃安装：${number.format(installations)}`,
      '点击查看当天地图分布',
    ];
    const title = document.createElementNS(svgNamespace, 'title');
    title.textContent = tooltipLines.slice(0, 5).join('，');
    group.append(title);

    if (isRateMode) {
      const cx = plotLeft + index * slot + slot / 2;
      const cy = baseline - (ratePct / graphMaximum) * plotHeight;
      const hit = document.createElementNS(svgNamespace, 'rect');
      hit.classList.add('rate-hit');
      hit.setAttribute('x', String(plotLeft + index * slot));
      hit.setAttribute('y', String(plotTop));
      hit.setAttribute('width', String(slot));
      hit.setAttribute('height', String(plotHeight));
      const dot = document.createElementNS(svgNamespace, 'circle');
      dot.classList.add('rate-dot');
      dot.setAttribute('cx', String(cx));
      dot.setAttribute('cy', String(cy));
      dot.setAttribute('r', lastTrendRows.length > 90 ? '2.5' : '4');
      group.append(hit, dot);
    } else if (isInstallMode) {
      const barHeight = installations > 0 ? Math.max(3, Math.round((installations / graphMaximum) * plotHeight)) : 2;
      const barWidth = Math.min(28, slot * .68);
      const x = plotLeft + index * slot + (slot - barWidth) / 2;
      const bar = document.createElementNS(svgNamespace, 'rect');
      bar.classList.add('bar-installations');
      bar.setAttribute('x', String(x));
      bar.setAttribute('y', String(baseline - barHeight));
      bar.setAttribute('width', String(barWidth));
      bar.setAttribute('height', String(barHeight));
      bar.setAttribute('rx', '3');
      group.append(bar);
    } else {
      const barHeight = calls > 0 ? Math.max(3, Math.round((calls / graphMaximum) * plotHeight)) : 2;
      const connectedHeight = connected > 0 ? Math.max(2, Math.round((connected / graphMaximum) * plotHeight)) : 0;
      const barWidth = Math.min(28, slot * .68);
      const x = plotLeft + index * slot + (slot - barWidth) / 2;
      const bar = document.createElementNS(svgNamespace, 'rect');
      bar.classList.add('bar');
      bar.setAttribute('x', String(x));
      bar.setAttribute('y', String(baseline - barHeight));
      bar.setAttribute('width', String(barWidth));
      bar.setAttribute('height', String(barHeight));
      bar.setAttribute('rx', '3');
      const connectedBar = document.createElementNS(svgNamespace, 'rect');
      connectedBar.classList.add('bar-connected');
      connectedBar.setAttribute('x', String(x));
      connectedBar.setAttribute('y', String(baseline - connectedHeight));
      connectedBar.setAttribute('width', String(barWidth));
      connectedBar.setAttribute('height', String(connectedHeight));
      connectedBar.setAttribute('rx', '3');
      group.append(bar, connectedBar);
    }

    bindChartTooltip(group, tooltipLines);
    group.addEventListener('click', () => drillToMapDate(row.date));
    group.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' || event.key === ' ') {
        event.preventDefault();
        drillToMapDate(row.date);
      }
    });
    svg.append(group);

    if (labelIndexes.has(index)) {
      const label = document.createElementNS(svgNamespace, 'text');
      label.classList.add('date-label');
      label.setAttribute('x', String(plotLeft + index * slot + slot / 2));
      label.setAttribute('y', '236');
      label.setAttribute('text-anchor', index === 0 ? 'start' : index === lastTrendRows.length - 1 ? 'end' : 'middle');
      label.textContent = String(row.date).slice(5);
      svg.append(label);
    }
  });
  byId('trend').replaceChildren(svg);
}

const countryNames = { CN: '中国', HK: '中国香港', MO: '中国澳门', TW: '中国台湾', SG: '新加坡', MY: '马来西亚', ZZ: '未知' };
function renderBars(id, rows, formatter = (value) => String(value)) {
  hideChartTooltip();
  const values = rows.map((row) => numeric(row.value));
  const maximum = Math.max(1, ...values);
  const total = values.reduce((sum, value) => sum + value, 0);
  const nodes = rows.length ? rows.map((row) => {
    const rowValue = numeric(row.value);
    const labelText = formatter(row.label);
    const percentage = total ? (rowValue / total) * 100 : 0;
    const node = document.createElement('div');
    node.className = 'bar-row';
    node.tabIndex = 0;
    node.setAttribute('role', 'img');
    const label = document.createElement('span');
    label.textContent = labelText;
    label.title = label.textContent;
    const track = document.createElement('span');
    track.className = 'bar-track';
    track.setAttribute('aria-hidden', 'true');
    const fill = document.createElement('span');
    fill.className = 'bar-fill';
    fill.style.width = `${Math.max(0, Math.min(100, (rowValue / maximum) * 100))}%`;
    track.append(fill);
    const valueGroup = document.createElement('span');
    valueGroup.className = 'bar-value-group';
    const value = document.createElement('strong');
    value.textContent = number.format(rowValue);
    const pct = document.createElement('span');
    pct.className = 'bar-pct';
    pct.textContent = `${percentage.toFixed(0)}%`;
    valueGroup.append(value, pct);
    node.setAttribute('aria-label', `${labelText}，数量 ${number.format(rowValue)}，占比 ${percentage.toFixed(1)}%`);
    bindChartTooltip(node, [
      labelText,
      `数量：${number.format(rowValue)}`,
      `占该分类总量：${percentage.toFixed(1)}%`,
    ]);
    node.append(label, track, valueGroup);
    return node;
  }) : [Object.assign(document.createElement('p'), { className: 'muted', textContent: '暂无数据' })];
  byId(id).replaceChildren(...nodes);
}

const regionSourceLabels = {
  ip: 'IP 库',
  gps: '当日定位',
  gps_recent: '近7天定位',
  subnet_48: '网段学习 /48',
  subnet_40: '网段学习 /40',
};

const RECENT_PAGE_SIZE = 100;
let allRecentRows = [];
let recentPage = 1;
let selectedRecentDeviceKey = null;

function populateRecentVersionFilter(rows) {
  const select = byId('recent-version-filter');
  if (!select) return;
  const previous = select.value || 'all';
  const versions = [...new Set(rows.map((r) => r.app_version).filter(Boolean))].sort((a, b) => (
    b.localeCompare(a, undefined, { numeric: true })
  ));
  const options = [Object.assign(document.createElement('option'), { value: 'all', textContent: '全部版本' })];
  versions.forEach((v) => {
    options.push(Object.assign(document.createElement('option'), { value: v, textContent: `v${v}` }));
  });
  select.replaceChildren(...options);
  select.value = versions.includes(previous) ? previous : 'all';
}

function getFilteredRecentRows() {
  const query = (byId('recent-search')?.value || '').trim().toLowerCase();
  const modeFilter = byId('recent-mode-filter')?.value || 'all';
  const versionFilter = byId('recent-version-filter')?.value || 'all';
  const statusFilter = byId('recent-status-filter')?.value || 'all';
  const sortKey = byId('recent-sort')?.value || 'last_seen';

  const filtered = allRecentRows.filter((row) => {
    if (modeFilter !== 'all' && row.mode !== modeFilter) return false;
    if (versionFilter !== 'all' && row.app_version !== versionFilter) return false;
    if (statusFilter === 'located' && !row.has_location) return false;
    if (statusFilter === 'unlocated' && row.has_location) return false;
    if (statusFilter === 'mismatch' && !row.location_mismatch) return false;
    if (query) {
      const haystack = [
        row.installation,
        row.device_key,
        row.ip_address,
        row.ip_masked,
        row.resolved_region,
        row.ip_region,
        row.ip_isp,
        row.app_version,
      ].filter(Boolean).join(' ').toLowerCase();
      if (!haystack.includes(query)) return false;
    }
    return true;
  });

  if (sortKey === 'calls') {
    filtered.sort((a, b) => numeric(b.call_count) - numeric(a.call_count));
  } else if (sortKey === 'rate') {
    filtered.sort((a, b) => (
      numeric(b.connection_rate) - numeric(a.connection_rate) || numeric(b.call_count) - numeric(a.call_count)
    ));
  }
  return filtered;
}

function renderFilteredRecent() {
  const filtered = getFilteredRecentRows();
  const totalPages = Math.max(1, Math.ceil(filtered.length / RECENT_PAGE_SIZE));
  if (recentPage > totalPages) recentPage = totalPages;
  if (recentPage < 1) recentPage = 1;
  const startIdx = (recentPage - 1) * RECENT_PAGE_SIZE;
  const pageRows = filtered.slice(startIdx, startIdx + RECENT_PAGE_SIZE);

  const countEl = byId('recent-count');
  if (countEl) {
    countEl.textContent = filtered.length === allRecentRows.length
      ? `共 ${number.format(allRecentRows.length)} 台活跃设备`
      : `筛选命中 ${number.format(filtered.length)} / 共 ${number.format(allRecentRows.length)} 台`;
  }

  const nodes = pageRows.map((row) => {
    const tr = document.createElement('tr');
    const rowKey = row.device_key || row.installation;
    tr.dataset.deviceKey = rowKey;
    if (selectedRecentDeviceKey && rowKey === selectedRecentDeviceKey) {
      tr.classList.add('is-selected');
    }
    const displayRegion = row.resolved_region || row.ip_region || '未知';
    const sourceKey = row.region_source || 'ip';
    const callsCount = numeric(row.call_count);
    const callRate = numeric(row.connection_rate);
    const values = [
      dateTime.format(new Date(row.last_seen_at)),
      row.installation,
      row.mode === 'offline' ? '离线' : '在线',
      callsCount > 0 ? `${number.format(callsCount)} · ${(callRate * 100).toFixed(0)}%` : '0',
      row.app_version,
      `API ${row.android_api}`,
      `${countryNames[row.country_code] || row.country_code} / ${row.timezone}`,
      row.ip_address || row.ip_masked || '未知',
      displayRegion,
      row.ip_isp || '未知',
    ];
    values.forEach((value, index) => {
      const td = document.createElement('td');
      td.title = value;
      if (index === 1) {
        const locateBtn = document.createElement('button');
        locateBtn.type = 'button';
        locateBtn.className = 'install-locate-btn';
        const locDot = document.createElement('span');
        locDot.className = `loc-dot${row.has_location ? ' has-loc' : ''}`;
        locDot.setAttribute('aria-hidden', 'true');
        locateBtn.append(locDot, document.createTextNode(value));
        locateBtn.title = row.has_location
          ? `已有定位（最近 ${row.latest_location_date || '有效'}），点击跳转地图`
          : `在地图上查询设备 ${value} 的定位信息`;
        locateBtn.addEventListener('click', () => {
          locateDeviceFromTable(rowKey, row.installation);
        });
        td.append(locateBtn);
      } else if (index === 2) {
        const tag = document.createElement('span');
        tag.className = `mode-tag ${row.mode === 'offline' ? 'offline' : 'online'}`;
        tag.textContent = value;
        td.append(tag);
      } else if (index === 3) {
        const wrap = document.createElement('span');
        wrap.className = 'calls-cell';
        const strong = document.createElement('strong');
        strong.textContent = number.format(callsCount);
        wrap.append(strong);
        if (callsCount > 0) {
          const rateSpan = document.createElement('span');
          rateSpan.className = `calls-rate${callRate >= 0.4 ? ' is-good' : ''}`;
          rateSpan.textContent = `${(callRate * 100).toFixed(0)}%`;
          wrap.append(rateSpan);
          td.title = `外呼 ${number.format(callsCount)} 通 · 接通 ${number.format(row.connected_count || 0)} · 接通率 ${(callRate * 100).toFixed(1)}% · 时长 ${duration(row.total_duration_seconds || 0)}`;
        } else {
          td.title = '所选时段无外呼记录';
        }
        td.append(wrap);
      } else if (index === 7) {
        const cell = document.createElement('span');
        cell.className = 'ip-cell';
        const ipText = document.createElement('span');
        ipText.className = 'ip-text';
        ipText.textContent = value;
        cell.append(ipText);
        if (row.location_mismatch) {
          const badge = document.createElement('span');
          badge.className = 'region-badge proxy';
          badge.textContent = '疑似代理IP';
          cell.append(badge);
          const rawIpRegion = row.ip_region || '未知';
          const locRegion = row.location_region || (sourceKey === 'gps_recent' ? displayRegion : '无');
          td.title = `IP：${value}｜IP 库归属地：${rawIpRegion}｜设备定位：${locRegion}｜与定位归属地冲突，疑似使用代理 IP`;
        }
        td.append(cell);
      } else if (index === 8) {
        const cell = document.createElement('span');
        cell.className = 'region-cell';
        const textSpan = document.createElement('span');
        textSpan.className = 'region-text';
        textSpan.textContent = value;
        cell.append(textSpan);
        if (sourceKey === 'gps' || sourceKey === 'gps_recent') {
          const badge = document.createElement('span');
          badge.className = 'region-badge gps';
          badge.textContent = sourceKey === 'gps' ? '定位' : '近期定位';
          cell.append(badge);
        } else if (sourceKey === 'subnet_48' || sourceKey === 'subnet_40') {
          const badge = document.createElement('span');
          badge.className = 'region-badge subnet';
          badge.textContent = '网段学习';
          cell.append(badge);
        }
        td.append(cell);
        const sourceLabel = regionSourceLabels[sourceKey] || 'IP 库';
        const rawIpRegion = row.ip_region || '未知';
        const locRegion = row.location_region || (sourceKey === 'gps_recent' ? displayRegion : '无');
        const tooltipParts = [
          `最终：${displayRegion}（来源：${sourceLabel}）`,
          `设备定位：${locRegion}`,
          `原始 IP 库：${rawIpRegion}`,
        ];
        if (row.location_mismatch) {
          tooltipParts.push('提醒：IP 归属地与设备定位冲突（疑似代理IP）');
        }
        td.title = tooltipParts.join('｜');
      } else {
        td.textContent = value;
      }
      if ([1, 3, 5, 7].includes(index)) td.classList.add('cell-mono');
      tr.append(td);
    });
    return tr;
  });

  if (!nodes.length) {
    const tr = document.createElement('tr');
    const td = document.createElement('td');
    td.colSpan = 10;
    td.className = 'muted';
    td.textContent = allRecentRows.length ? '没有符合当前筛选条件的设备' : '暂无已启用统计的活跃安装';
    tr.append(td);
    nodes.push(tr);
  }
  byId('recent').replaceChildren(...nodes);

  const pager = byId('recent-pagination');
  if (pager) {
    if (filtered.length > RECENT_PAGE_SIZE) {
      pager.hidden = false;
      const endIdx = Math.min(filtered.length, startIdx + RECENT_PAGE_SIZE);
      byId('recent-page-info').textContent = `第 ${recentPage} / ${totalPages} 页 · 显示第 ${startIdx + 1}–${endIdx} 条（共 ${filtered.length} 条）`;
      byId('recent-prev-page').disabled = recentPage <= 1;
      byId('recent-next-page').disabled = recentPage >= totalPages;
    } else {
      pager.hidden = true;
    }
  }
}

function renderRecent(rows) {
  allRecentRows = Array.isArray(rows) ? rows : [];
  recentPage = 1;
  populateRecentVersionFilter(allRecentRows);
  renderFilteredRecent();
}

function highlightSelectedRecentRow(deviceKey) {
  selectedRecentDeviceKey = deviceKey || null;
  document.querySelectorAll('#recent tr').forEach((tr) => {
    tr.classList.toggle('is-selected', Boolean(selectedRecentDeviceKey && tr.dataset.deviceKey === selectedRecentDeviceKey));
  });
}

function csvEscape(value) {
  const str = String(value ?? '');
  return /[",\r\n]/.test(str) ? `"${str.replace(/"/g, '""')}"` : str;
}

function exportRecentCsv() {
  const rows = getFilteredRecentRows();
  const headers = ['最后活跃', '安装标识', '模式', '时段外呼', '接通率', 'APP版本', 'Android API', '国家', '时区', 'IP地址', '归属地', '运营商', '最近定位日期', '疑似代理IP'];
  const lines = [headers.map(csvEscape).join(',')];
  rows.forEach((row) => {
    const calls = numeric(row.call_count);
    const rate = calls > 0 ? `${(numeric(row.connection_rate) * 100).toFixed(1)}%` : '0%';
    lines.push([
      row.last_seen_at || '',
      row.installation || '',
      row.mode === 'offline' ? '离线' : '在线',
      calls,
      rate,
      row.app_version || '',
      row.android_api || '',
      countryNames[row.country_code] || row.country_code || '',
      row.timezone || '',
      row.ip_address || row.ip_masked || '',
      row.resolved_region || row.ip_region || '未知',
      row.ip_isp || '未知',
      row.latest_location_date || '',
      row.location_mismatch ? '是' : '否',
    ].map(csvEscape).join(','));
  });
  const blob = new Blob([`\uFEFF${lines.join('\r\n')}`], { type: 'text/csv;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `active-devices-${formatIsoDate(new Date())}.csv`;
  document.body.append(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

const mapMetricLabels = {
  devices: '活跃终端数',
  calls: '外呼量',
  connected: '接通量',
  notConnected: '未接通量',
  connectionRate: '接通率',
  totalDurationSeconds: '总通话时长',
  averageDurationSeconds: '平均通话时长',
};
let distributionMap = null;
let distributionLayer = null;
let mapData = null;
let mapRequestController = null;
let mapRequestTimer = null;

const gcjPi = Math.PI;
const gcjEarthRadius = 6378245.0;
const gcjEccentricity = 0.006693421622965943;

function outsideMainlandChina(latitude, longitude) {
  return longitude < 72.004 || longitude > 137.8347 || latitude < 0.8293 || latitude > 55.8271;
}

function transformGcjLatitude(x, y) {
  let result = -100 + 2 * x + 3 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
  result += (20 * Math.sin(6 * x * gcjPi) + 20 * Math.sin(2 * x * gcjPi)) * 2 / 3;
  result += (20 * Math.sin(y * gcjPi) + 40 * Math.sin(y / 3 * gcjPi)) * 2 / 3;
  result += (160 * Math.sin(y / 12 * gcjPi) + 320 * Math.sin(y * gcjPi / 30)) * 2 / 3;
  return result;
}

function transformGcjLongitude(x, y) {
  let result = 300 + x + 2 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
  result += (20 * Math.sin(6 * x * gcjPi) + 20 * Math.sin(2 * x * gcjPi)) * 2 / 3;
  result += (20 * Math.sin(x * gcjPi) + 40 * Math.sin(x / 3 * gcjPi)) * 2 / 3;
  result += (150 * Math.sin(x / 12 * gcjPi) + 300 * Math.sin(x / 30 * gcjPi)) * 2 / 3;
  return result;
}

function wgs84ToGcj02(latitude, longitude) {
  if (outsideMainlandChina(latitude, longitude)) return [latitude, longitude];
  let latitudeDelta = transformGcjLatitude(longitude - 105, latitude - 35);
  let longitudeDelta = transformGcjLongitude(longitude - 105, latitude - 35);
  const radians = latitude / 180 * gcjPi;
  let magic = Math.sin(radians);
  magic = 1 - gcjEccentricity * magic * magic;
  const rootMagic = Math.sqrt(magic);
  latitudeDelta = latitudeDelta * 180 / (
    (gcjEarthRadius * (1 - gcjEccentricity)) / (magic * rootMagic) * gcjPi
  );
  longitudeDelta = longitudeDelta * 180 / (
    gcjEarthRadius / rootMagic * Math.cos(radians) * gcjPi
  );
  return [latitude + latitudeDelta, longitude + longitudeDelta];
}

function gcj02ToWgs84(latitude, longitude) {
  if (outsideMainlandChina(latitude, longitude)) return [latitude, longitude];
  const converted = wgs84ToGcj02(latitude, longitude);
  return [latitude * 2 - converted[0], longitude * 2 - converted[1]];
}

function mapMetricValue(item, metricName = byId('map-metric').value) {
  return numeric(item[metricName]);
}

function formatMapMetric(value, metricName = byId('map-metric').value) {
  if (metricName === 'connectionRate') return `${(value * 100).toFixed(1)}%`;
  if (metricName === 'totalDurationSeconds' || metricName === 'averageDurationSeconds') return duration(value);
  return number.format(Math.round(value));
}

function formatMarkerValue(value, metricName) {
  if (metricName === 'connectionRate') return `${Math.round(value * 100)}%`;
  if (metricName === 'totalDurationSeconds' || metricName === 'averageDurationSeconds') {
    if (value >= 3600) return `${(value / 3600).toFixed(value >= 36_000 ? 0 : 1)}h`;
    return `${Math.round(value / 60)}m`;
  }
  if (value >= 10_000) return `${(value / 10_000).toFixed(value >= 100_000 ? 0 : 1)}万`;
  return number.format(Math.round(value));
}

function aggregateMapItems(items) {
  const first = items[0];
  const aggregate = {
    kind: 'device-group',
    latitude: first.latitude,
    longitude: first.longitude,
    devices: items.length,
    calls: 0,
    connected: 0,
    notConnected: 0,
    unknown: 0,
    totalDurationSeconds: 0,
    members: items,
  };
  items.forEach((item) => {
    aggregate.calls += numeric(item.calls);
    aggregate.connected += numeric(item.connected);
    aggregate.notConnected += numeric(item.notConnected);
    aggregate.unknown += numeric(item.unknown);
    aggregate.totalDurationSeconds += numeric(item.totalDurationSeconds);
  });
  const denominator = aggregate.connected + aggregate.notConnected;
  aggregate.connectionRate = denominator ? aggregate.connected / denominator : 0;
  aggregate.averageDurationSeconds = aggregate.connected
    ? aggregate.totalDurationSeconds / aggregate.connected
    : 0;
  return aggregate;
}

function groupIdenticalDevices(items) {
  const groups = new Map();
  items.forEach((item) => {
    const key = `${Number(item.latitude).toFixed(7)},${Number(item.longitude).toFixed(7)}`;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(item);
  });
  return [...groups.values()].map(aggregateMapItems);
}

function appendPopupMetric(list, label, value) {
  const term = document.createElement('dt');
  const detail = document.createElement('dd');
  term.textContent = label;
  detail.textContent = value;
  list.append(term, detail);
}

function createMapPopup(item) {
  const popup = document.createElement('div');
  popup.className = 'map-popup';
  const title = document.createElement('h4');
  title.textContent = item.kind === 'cluster'
    ? `区域聚合 · ${number.format(item.devices)} 台终端`
    : item.devices > 1
      ? `同一位置 · ${number.format(item.devices)} 台终端`
      : `设备 ${item.members[0].installation}`;
  const details = document.createElement('dl');
  appendPopupMetric(details, '外呼量', number.format(item.calls));
  appendPopupMetric(details, '接通 / 未接', `${number.format(item.connected)} / ${number.format(item.notConnected)}`);
  appendPopupMetric(details, '接通率', `${(numeric(item.connectionRate) * 100).toFixed(1)}%`);
  appendPopupMetric(details, '总通话时长', duration(item.totalDurationSeconds));
  popup.append(title, details);
  if (item.members) {
    if (item.members.length === 1) {
      const device = item.members[0];
      const timeInfo = document.createElement('p');
      timeInfo.style.margin = '7px 0 0';
      timeInfo.style.fontSize = '11px';
      timeInfo.style.color = 'var(--muted)';
      timeInfo.textContent = `首呼定位：${dateTime.format(new Date(device.capturedAt))} · 精度 ${Math.round(numeric(device.accuracyMeters))} 米`;
      popup.append(timeInfo);
      const trackBtn = document.createElement('button');
      trackBtn.type = 'button';
      trackBtn.className = 'track-action-btn';
      trackBtn.textContent = '📍 查看此设备打卡轨迹';
      trackBtn.addEventListener('click', () => {
        if (distributionMap) distributionMap.closePopup();
        setDeviceSearchInput(device.installation);
        showDeviceTrack(device.deviceKey || device.installation, null, getMapDateParams());
      });
      popup.append(trackBtn);
    } else {
      const list = document.createElement('ul');
      list.className = 'map-device-list';
      item.members.forEach((device) => {
        const entry = document.createElement('li');
        const info = document.createElement('div');
        info.textContent = `${device.installation} · ${dateTime.format(new Date(device.capturedAt))} · 精度 ${Math.round(numeric(device.accuracyMeters))} 米 · 外呼 ${number.format(device.calls)}`;
        const itemTrackBtn = document.createElement('button');
        itemTrackBtn.type = 'button';
        itemTrackBtn.className = 'track-action-btn';
        itemTrackBtn.style.marginTop = '4px';
        itemTrackBtn.textContent = `查看设备 ${device.installation} 轨迹`;
        itemTrackBtn.addEventListener('click', () => {
          if (distributionMap) distributionMap.closePopup();
          setDeviceSearchInput(device.installation);
          showDeviceTrack(device.deviceKey || device.installation, null, getMapDateParams());
        });
        entry.append(info, itemTrackBtn);
        list.append(entry);
      });
      popup.append(list);
    }
  }
  return popup;
}

function markerIcon(value, size, grouped = false) {
  const text = formatMarkerValue(value, byId('map-metric').value);
  const marker = document.createElement('span');
  marker.className = `map-value-marker${grouped ? ' device-group' : ''}`;
  marker.textContent = text;
  return globalThis.L.divIcon({
    className: 'map-value-icon',
    html: marker.outerHTML,
    iconSize: [size, size],
    iconAnchor: [size / 2, size / 2],
  });
}

function renderMap() {
  if (!distributionMap || !distributionLayer || !mapData) return;
  distributionLayer.clearLayers();
  const metricName = byId('map-metric').value;
  const sourceItems = mapData.mode === 'devices'
    ? groupIdenticalDevices(mapData.items)
    : mapData.items;
  const maximum = Math.max(1, ...sourceItems.map((item) => mapMetricValue(item, metricName)));
  sourceItems.forEach((item) => {
    const value = mapMetricValue(item, metricName);
    const mapCoordinates = wgs84ToGcj02(Number(item.latitude), Number(item.longitude));
    if (item.kind === 'cluster') {
      const size = 36 + Math.round(Math.sqrt(value / maximum) * 28);
      const marker = globalThis.L.marker(mapCoordinates, {
        icon: markerIcon(value, size),
        keyboard: true,
        title: `${mapMetricLabels[metricName]} ${formatMapMetric(value, metricName)}`,
      }).addTo(distributionLayer);
      marker.bindTooltip(createMapPopup(item), { direction: 'top', offset: [0, -size / 2] });
      marker.on('click', () => {
        distributionMap.setView(marker.getLatLng(), Math.min(13, distributionMap.getZoom() + 2));
      });
      return;
    }
    let marker;
    if (item.devices > 1) {
      const size = 38 + Math.min(18, Math.round(Math.sqrt(item.devices) * 4));
      marker = globalThis.L.marker(mapCoordinates, {
        icon: markerIcon(item.devices, size, true),
        keyboard: true,
        title: `同一位置 ${number.format(item.devices)} 台终端`,
      });
    } else {
      marker = globalThis.L.circleMarker(mapCoordinates, {
        radius: 8,
        color: '#ffffff',
        weight: 2,
        fillColor: '#1689a0',
        fillOpacity: 0.92,
      });
    }
    marker.addTo(distributionLayer).bindPopup(createMapPopup(item), { maxWidth: 360 });
  });
  const deviceCount = mapData.items.reduce((sum, item) => sum + numeric(item.devices), 0);
  const dateParams = getMapDateParams();
  byId('map-summary').textContent = `已定位 ${number.format(deviceCount)} 台终端 · ${number.format(sourceItems.length)} 个地图点（${dateParams.label}）`;
  byId('map-status').textContent = mapData.truncated
    ? `当前区域设备过多，已显示前 ${number.format(mapData.items.length)} 台，请放大查看`
    : `缩放级别 ${mapData.zoom} · ${mapData.mode === 'clusters' ? '区域聚合' : '设备明细'}`;
}

function formatIsoDate(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function getMapDateParams() {
  const mapRangeSelect = byId('map-range');
  const mode = mapRangeSelect ? mapRangeSelect.value : '30';
  const now = new Date();
  const todayStr = formatIsoDate(now);

  if (mode === 'today') {
    return { startDate: todayStr, endDate: todayStr, label: '今天', mode };
  }
  if (mode === 'yesterday') {
    const yesterday = new Date(now);
    yesterday.setDate(yesterday.getDate() - 1);
    const yesterdayStr = formatIsoDate(yesterday);
    return { startDate: yesterdayStr, endDate: yesterdayStr, label: '昨天', mode };
  }
  if (mode === 'single') {
    const singleInput = byId('map-single-date');
    const val = singleInput && singleInput.value ? singleInput.value : todayStr;
    return { startDate: val, endDate: val, label: val, mode };
  }
  if (mode === 'custom') {
    const startInput = byId('map-start-date');
    const endInput = byId('map-end-date');
    const startVal = startInput && startInput.value ? startInput.value : todayStr;
    const endVal = endInput && endInput.value ? endInput.value : todayStr;
    return { startDate: startVal, endDate: endVal, label: `${startVal} 至 ${endVal}`, mode };
  }
  const days = Number(mode) || 30;
  const start = new Date(now);
  start.setDate(start.getDate() - (days - 1));
  return { startDate: formatIsoDate(start), endDate: todayStr, label: `近 ${days} 天`, days, mode };
}

const deviceSearchPattern = /^[0-9a-f]{4,64}$/;
const DEFAULT_MAP_CENTER = [35.0, 106.0];
const DEFAULT_MAP_ZOOM = 4;
const MAP_MIN_ZOOM = 3;
const MAP_MAX_ZOOM = 18;
let activeTrackInstallation = null;
let activeTrackDisplayId = '';
let activeTrackDays = '30';
let activeTrackLabel = '';
let trackLayer = null;
let trackRequestController = null;
let deviceSearchController = null;
let previousMapView = null;

function normalizedMapBounds() {
  const bounds = distributionMap.getBounds();
  const westRaw = bounds.getWest();
  const eastRaw = bounds.getEast();
  if (eastRaw - westRaw >= 360) return [-180, bounds.getSouth(), 180, bounds.getNorth()];
  const normalizeLongitude = (value) => ((value + 180) % 360 + 360) % 360 - 180;
  const west = normalizeLongitude(westRaw);
  const east = normalizeLongitude(eastRaw);
  const south = Math.max(-85.051129, bounds.getSouth());
  const north = Math.min(85.051129, bounds.getNorth());
  const southWest = gcj02ToWgs84(south, west);
  const northEast = gcj02ToWgs84(north, east);
  return [southWest[1], southWest[0], northEast[1], northEast[0]];
}

async function loadMap() {
  if (!distributionMap || activeTrackInstallation) return;
  if (mapRequestController) mapRequestController.abort();
  mapRequestController = typeof AbortController === 'function' ? new AbortController() : null;
  byId('map-error').hidden = true;
  byId('map-status').textContent = '正在读取当前地图范围';
  const bounds = normalizedMapBounds().map((value) => value.toFixed(6)).join(',');
  const dateParams = getMapDateParams();
  const params = new URLSearchParams({
    start_date: dateParams.startDate,
    end_date: dateParams.endDate,
    zoom: String(distributionMap.getZoom()),
    bbox: bounds,
  });
  const options = { credentials: 'same-origin', cache: 'no-store' };
  if (mapRequestController) options.signal = mapRequestController.signal;
  try {
    const response = await fetch(`/admin/api/map?${params}`, options);
    if (response.status === 401) { location.href = '/login'; return; }
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    mapData = await response.json();
    if (!mapData || !Array.isArray(mapData.items)) throw new Error('地图数据格式无效');
    renderMap();
  } catch (error) {
    if (error.name === 'AbortError') return;
    byId('map-error').textContent = `地图数据加载失败：${error.message}`;
    byId('map-error').hidden = false;
    byId('map-status').textContent = '地图数据不可用';
  }
}

function scheduleMapLoad() {
  clearTimeout(mapRequestTimer);
  mapRequestTimer = setTimeout(loadMap, 180);
}

function calculateTrackDisplayCoordinates(points) {
  const coordGroups = new Map();
  points.forEach((pt, idx) => {
    const key = `${Number(pt.latitude).toFixed(4)},${Number(pt.longitude).toFixed(4)}`;
    if (!coordGroups.has(key)) coordGroups.set(key, []);
    coordGroups.get(key).push(idx);
  });

  const displayCoords = new Array(points.length);
  coordGroups.forEach((indices) => {
    if (indices.length === 1) {
      const idx = indices[0];
      displayCoords[idx] = wgs84ToGcj02(Number(points[idx].latitude), Number(points[idx].longitude));
    } else {
      indices.forEach((idx, order) => {
        const base = wgs84ToGcj02(Number(points[idx].latitude), Number(points[idx].longitude));
        const angle = (2 * Math.PI * order) / indices.length;
        const radius = 0.00018;
        const offsetLat = base[0] + radius * Math.cos(angle);
        const offsetLng = base[1] + (radius / Math.cos(base[0] * Math.PI / 180)) * Math.sin(angle);
        displayCoords[idx] = [offsetLat, offsetLng];
      });
    }
  });
  return displayCoords;
}

function setDeviceSearchInput(value) {
  const input = byId('map-device-search');
  const clearBtn = byId('map-device-clear');
  if (input) input.value = value || '';
  if (clearBtn) clearBtn.hidden = !(value && String(value).trim());
}

function hideDeviceSearchResults() {
  const box = byId('map-search-results');
  if (box) {
    box.hidden = true;
    box.replaceChildren();
  }
}

function computeHistoricalWindow(latestLocationDate) {
  const end = new Date(`${latestLocationDate}T00:00:00Z`);
  if (Number.isNaN(end.getTime())) return null;
  const start = new Date(end);
  start.setUTCDate(start.getUTCDate() - 29);
  const floor = new Date();
  floor.setUTCHours(0, 0, 0, 0);
  floor.setUTCDate(floor.getUTCDate() - 395);
  let effectiveStart = start < floor ? floor : start;
  if (effectiveStart > end) effectiveStart = end;
  const startStr = effectiveStart.toISOString().slice(0, 10);
  const endStr = latestLocationDate;
  return { startDate: startStr, endDate: endStr, label: `${startStr} 至 ${endStr}（历史定位）` };
}

function renderDeviceSearchResults(matches, truncated) {
  const box = byId('map-search-results');
  if (!box) return;
  const nodes = [];
  const head = document.createElement('div');
  head.className = 'map-search-results-head';
  head.textContent = truncated
    ? `匹配到超过 ${matches.length} 台设备，已显示最近活跃的前 ${matches.length} 台，请选择或输入更多位编码`
    : `匹配到 ${matches.length} 台设备，点击选择定位`;
  nodes.push(head);
  matches.forEach((item) => {
    const option = document.createElement('button');
    option.type = 'button';
    option.className = 'map-search-option';
    option.setAttribute('role', 'option');
    const top = document.createElement('div');
    top.className = 'map-search-option-top';
    const idEl = document.createElement('span');
    idEl.className = 'map-search-option-id';
    idEl.textContent = item.installation;
    const locEl = document.createElement('span');
    locEl.className = `map-search-option-loc${item.latestLocationDate ? '' : ' is-empty'}`;
    locEl.textContent = item.latestLocationDate
      ? `最近定位 ${item.latestLocationDate}`
      : '暂无定位';
    top.append(idEl, locEl);

    const metaParts = [];
    if (item.mode) metaParts.push(item.mode === 'offline' ? '离线' : '在线');
    if (item.appVersion) metaParts.push(`v${item.appVersion}`);
    if (item.resolvedRegion && item.resolvedRegion !== '未知') metaParts.push(item.resolvedRegion);
    if (item.lastSeenAt) metaParts.push(`活跃 ${dateTime.format(new Date(item.lastSeenAt))}`);
    const metaEl = document.createElement('div');
    metaEl.className = 'map-search-option-meta';
    metaEl.textContent = metaParts.join(' · ') || '已登记安装';
    option.append(top, metaEl);

    option.addEventListener('click', () => {
      hideDeviceSearchResults();
      setDeviceSearchInput(item.installation);
      showDeviceTrack(item.deviceKey || item.installation, null, getMapDateParams());
    });
    nodes.push(option);
  });
  box.replaceChildren(...nodes);
  box.hidden = false;
}

async function searchDeviceOnMap(rawQuery) {
  const query = String(rawQuery || '').trim().toLowerCase();
  hideDeviceSearchResults();
  if (!query) {
    byId('map-error').hidden = true;
    if (activeTrackInstallation) exitDeviceTrack();
    return;
  }
  if (!deviceSearchPattern.test(query)) {
    byId('map-error').textContent = '请输入 4 至 64 位十六进制安装标识编码（仅含 0-9、a-f）';
    byId('map-error').hidden = false;
    return;
  }
  if (deviceSearchController) deviceSearchController.abort();
  deviceSearchController = typeof AbortController === 'function' ? new AbortController() : null;
  byId('map-error').hidden = true;
  byId('map-status').textContent = `正在检索设备 ${query.slice(0, 10)}...`;
  const options = { credentials: 'same-origin', cache: 'no-store' };
  if (deviceSearchController) options.signal = deviceSearchController.signal;
  try {
    const params = new URLSearchParams({ q: query, limit: '10' });
    const response = await fetch(`/admin/api/device/search?${params}`, options);
    if (response.status === 401) { location.href = '/login'; return; }
    const result = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(result.message || `HTTP ${response.status}`);
    const matches = Array.isArray(result.matches) ? result.matches : [];
    if (matches.length === 0) {
      byId('map-error').textContent = `未找到匹配“${query}”的安装设备，请检查编码是否正确或是否超过保留期`;
      byId('map-error').hidden = false;
      byId('map-status').textContent = `未找到设备 ${query.slice(0, 10)}`;
      return;
    }
    if (matches.length === 1) {
      const target = matches[0];
      setDeviceSearchInput(target.installation);
      await showDeviceTrack(target.deviceKey || target.installation, null, getMapDateParams());
      return;
    }
    renderDeviceSearchResults(matches, Boolean(result.truncated));
    byId('map-status').textContent = `匹配到 ${matches.length}${result.truncated ? '+' : ''} 台设备，请在下拉列表中选择`;
  } catch (error) {
    if (error.name === 'AbortError') return;
    byId('map-error').textContent = `设备查询失败：${error.message}`;
    byId('map-error').hidden = false;
    byId('map-status').textContent = '设备查询不可用';
  }
}

function locateDeviceFromTable(deviceKey, displayInstallation) {
  hideDeviceSearchResults();
  setDeviceSearchInput(displayInstallation);
  highlightSelectedRecentRow(deviceKey || displayInstallation);
  const mapSection = byId('map-section');
  if (mapSection && typeof mapSection.scrollIntoView === 'function') {
    mapSection.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
  showDeviceTrack(deviceKey || displayInstallation, null, getMapDateParams());
}

async function showDeviceTrack(installation, overrideDays = null, customDateRange = null) {
  if (trackRequestController) trackRequestController.abort();
  trackRequestController = typeof AbortController === 'function' ? new AbortController() : null;
  if (!activeTrackInstallation && distributionMap && typeof distributionMap.getCenter === 'function') {
    previousMapView = {
      center: distributionMap.getCenter(),
      zoom: distributionMap.getZoom(),
    };
  }
  activeTrackInstallation = installation;
  activeTrackDisplayId = String(installation).slice(0, 10);
  highlightSelectedRecentRow(installation);

  let startDateStr;
  let endDateStr;
  if (overrideDays) {
    activeTrackDays = String(overrideDays);
    const now = new Date();
    endDateStr = formatIsoDate(now);
    const daysNum = Number(activeTrackDays) || 30;
    const start = new Date(now);
    start.setDate(start.getDate() - (daysNum - 1));
    startDateStr = formatIsoDate(start);
    activeTrackLabel = `近 ${activeTrackDays} 天`;
  } else if (customDateRange && customDateRange.startDate && customDateRange.endDate) {
    startDateStr = customDateRange.startDate;
    endDateStr = customDateRange.endDate;
    const mode = customDateRange.mode;
    activeTrackDays = (mode === '7' || mode === '30' || mode === '90') ? mode : '';
    activeTrackLabel = customDateRange.label || `${startDateStr} 至 ${endDateStr}`;
  } else {
    const currentDateParams = getMapDateParams();
    startDateStr = currentDateParams.startDate;
    endDateStr = currentDateParams.endDate;
    activeTrackDays = (currentDateParams.mode === '7' || currentDateParams.mode === '30' || currentDateParams.mode === '90')
      ? currentDateParams.mode
      : '';
    activeTrackLabel = currentDateParams.label || `${startDateStr} 至 ${endDateStr}`;
  }

  const pills = document.querySelectorAll('#track-range-pills .track-pill');
  pills.forEach((btn) => {
    btn.classList.toggle('active', activeTrackDays !== '' && btn.dataset.days === activeTrackDays);
  });

  byId('map-error').hidden = true;
  byId('map-status').textContent = `正在读取设备 ${installation.slice(0, 10)} 定位与轨迹...`;

  const trackPanel = byId('map-track-panel');
  if (trackPanel) {
    trackPanel.hidden = false;
    trackPanel.style.display = 'flex';
  }
  const timelineEl = byId('track-timeline');
  if (timelineEl) timelineEl.replaceChildren();
  const summaryEl = byId('track-summary');
  if (summaryEl) summaryEl.replaceChildren();
  const metaEl = byId('track-device-meta');
  if (metaEl) {
    metaEl.hidden = true;
    metaEl.replaceChildren();
  }

  const params = new URLSearchParams({
    installation,
    start_date: startDateStr,
    end_date: endDateStr,
  });
  const options = { credentials: 'same-origin', cache: 'no-store' };
  if (trackRequestController) options.signal = trackRequestController.signal;
  try {
    const response = await fetch(`/admin/api/device/track?${params}`, options);
    if (response.status === 401) { location.href = '/login'; return; }
    const trackData = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(trackData.message || `HTTP ${response.status}`);
    if (trackData.deviceKey) activeTrackInstallation = trackData.deviceKey;
    renderDeviceTrack(trackData);
  } catch (error) {
    if (error.name === 'AbortError') return;
    byId('map-error').textContent = `轨迹加载失败：${error.message}`;
    byId('map-error').hidden = false;
    byId('map-status').textContent = '轨迹数据不可用';
  }
}

function renderTrackDeviceMeta(device) {
  const metaEl = byId('track-device-meta');
  if (!metaEl) return;
  if (!device || !device.exists) {
    metaEl.hidden = true;
    metaEl.replaceChildren();
    return;
  }
  const chips = [];
  if (device.mode) chips.push(device.mode === 'offline' ? '离线模式' : '在线模式');
  if (device.appVersion) chips.push(`v${device.appVersion}`);
  if (device.androidApi) chips.push(`API ${device.androidApi}`);
  if (device.resolvedRegion && device.resolvedRegion !== '未知') {
    chips.push(device.resolvedRegion);
  } else if (device.countryCode) {
    chips.push(countryNames[device.countryCode] || device.countryCode);
  }
  const displayIp = device.ipAddress || device.ipMasked;
  if (displayIp) chips.push(`IP ${displayIp}`);
  if (device.lastSeenAt) chips.push(`活跃 ${dateTime.format(new Date(device.lastSeenAt))}`);
  if (!chips.length) {
    metaEl.hidden = true;
    metaEl.replaceChildren();
    return;
  }
  metaEl.replaceChildren(...chips.map((text) => {
    const chip = document.createElement('span');
    chip.className = 'track-meta-chip';
    chip.textContent = text;
    return chip;
  }));
  metaEl.hidden = false;
}

function renderDeviceTrack(trackData) {
  if (distributionMap && globalThis.L) {
    if (distributionLayer) distributionLayer.clearLayers();
    if (!trackLayer) {
      trackLayer = globalThis.L.layerGroup().addTo(distributionMap);
    } else {
      trackLayer.clearLayers();
    }
  }

  const trackPanel = byId('map-track-panel');
  if (trackPanel) {
    trackPanel.hidden = false;
    trackPanel.style.display = 'flex';
  }

  byId('track-title').textContent = `设备 ${trackData.installation} 轨迹`;
  activeTrackDisplayId = trackData.installation || activeTrackDisplayId;
  if (trackData.deviceKey) highlightSelectedRecentRow(trackData.deviceKey);
  const rangeSuffix = activeTrackLabel || (activeTrackDays ? `近 ${activeTrackDays} 天` : '');
  byId('track-range-text').textContent = rangeSuffix && !rangeSuffix.includes(trackData.startDate)
    ? `${trackData.startDate} 至 ${trackData.endDate} · ${rangeSuffix}`
    : `${trackData.startDate} 至 ${trackData.endDate}`;

  renderTrackDeviceMeta(trackData.device);

  const summaryEl = byId('track-summary');
  if (summaryEl) {
    const items = [
      ['打卡天数', `${trackData.totalPoints} 天`],
      ['期间外呼', number.format(trackData.metrics.calls)],
      ['接通率', `${(numeric(trackData.metrics.connectionRate) * 100).toFixed(1)}%`],
    ];
    summaryEl.replaceChildren(...items.map(([label, val]) => {
      const card = document.createElement('div');
      card.className = 'track-summary-item';
      const valEl = document.createElement('span');
      valEl.className = 'track-summary-val';
      valEl.textContent = val;
      const lblEl = document.createElement('span');
      lblEl.className = 'track-summary-lbl';
      lblEl.textContent = label;
      card.append(valEl, lblEl);
      return card;
    }));
  }

  const markers = [];
  const timelineEl = byId('track-timeline');
  if (timelineEl) {
    if (trackData.points.length === 0) {
      const emptyBox = document.createElement('div');
      emptyBox.className = 'track-empty-box';
      const emptyP = document.createElement('p');
      emptyP.className = 'track-empty-text';
      const device = trackData.device;
      if (device && device.exists === false) {
        emptyP.textContent = `未找到标识为 ${trackData.installation} 的安装记录。`;
        emptyBox.append(emptyP);
      } else if (device && device.latestLocationDate) {
        emptyP.textContent = `该设备在所选时段无定位打卡记录；历史最近定位为 ${device.latestLocationDate}（共 ${number.format(device.locationCount || 0)} 天记录）。`;
        emptyBox.append(emptyP);
        const histWindow = computeHistoricalWindow(device.latestLocationDate);
        if (histWindow) {
          const histBtn = document.createElement('button');
          histBtn.type = 'button';
          histBtn.className = 'track-history-btn';
          histBtn.textContent = `查看历史定位（截至 ${device.latestLocationDate}）`;
          histBtn.addEventListener('click', () => {
            showDeviceTrack(trackData.deviceKey || activeTrackInstallation || trackData.installation, null, histWindow);
          });
          emptyBox.append(histBtn);
        }
      } else if (device && device.exists) {
        emptyP.textContent = '该设备已活跃上报，但尚未产生定位快照（可能未授予位置权限、使用旧版 APP 或尚未发起外呼）。';
        emptyBox.append(emptyP);
      } else {
        emptyP.textContent = '该设备在所选时间范围内无打卡记录';
        emptyBox.append(emptyP);
      }
      timelineEl.replaceChildren(emptyBox);
    } else {
      const itemNodes = trackData.points.map((pt, index) => {
        const seq = index + 1;
        const isLatest = index === trackData.points.length - 1;
        const itemNode = document.createElement('div');
        itemNode.className = 'track-timeline-item';
        const row = document.createElement('div');
        row.className = 'track-item-row';
        const dayBox = document.createElement('div');
        dayBox.className = 'track-item-day';
        const dot = document.createElement('span');
        dot.className = `track-dot-seq${isLatest ? ' is-latest' : ''}`;
        dot.textContent = String(seq);
        const dateEl = document.createElement('span');
        dateEl.className = 'track-item-date';
        dateEl.textContent = pt.date;
        dayBox.append(dot, dateEl);

        const timeEl = document.createElement('span');
        timeEl.className = 'track-item-time';
        timeEl.textContent = dateTime.format(new Date(pt.capturedAt)).split(' ')[1] || '';
        row.append(dayBox, timeEl);

        const metricsEl = document.createElement('div');
        metricsEl.className = 'track-item-metrics';
        metricsEl.textContent = `外呼 ${number.format(pt.calls)} · 接通率 ${(numeric(pt.connectionRate) * 100).toFixed(0)}% · 精度 ${Math.round(numeric(pt.accuracyMeters))}m`;

        itemNode.append(row, metricsEl);

        itemNode.addEventListener('click', () => {
          timelineEl.querySelectorAll('.track-timeline-item').forEach(el => el.classList.remove('active'));
          itemNode.classList.add('active');
          if (distributionMap && markers[index]) {
            distributionMap.setView(markers[index].getLatLng(), Math.max(distributionMap.getZoom(), 14));
            markers[index].openPopup();
          }
        });

        return itemNode;
      });
      timelineEl.replaceChildren(...itemNodes);
    }
  }

  if (distributionMap && globalThis.L && trackLayer && trackData.points.length > 0) {
    const displayCoords = calculateTrackDisplayCoordinates(trackData.points);

    if (displayCoords.length > 1) {
      globalThis.L.polyline(displayCoords, {
        color: '#087a55',
        weight: 3.5,
        opacity: 0.85,
        dashArray: '6, 6',
        lineJoin: 'round',
      }).addTo(trackLayer);
    }

    trackData.points.forEach((pt, index) => {
      const seq = index + 1;
      const isLatest = index === trackData.points.length - 1;
      const latLng = displayCoords[index];
      const marker = globalThis.L.marker(latLng, {
        icon: globalThis.L.divIcon({
          className: 'map-value-icon',
          html: `<span class="map-track-marker${isLatest ? ' is-latest' : ''}">${seq}</span>`,
          iconSize: [26, 26],
          iconAnchor: [13, 13],
        }),
        title: `第 ${seq} 天 · ${pt.date}`,
      }).addTo(trackLayer);
      markers.push(marker);

      const popup = document.createElement('div');
      popup.className = 'map-popup';
      const h4 = document.createElement('h4');
      h4.textContent = `第 ${seq} 天 · ${pt.date}${isLatest ? '（最新打卡）' : ''}`;
      const dl = document.createElement('dl');
      appendPopupMetric(dl, '外呼量', number.format(pt.calls));
      appendPopupMetric(dl, '接通 / 未接', `${number.format(pt.connected)} / ${number.format(pt.notConnected)}`);
      appendPopupMetric(dl, '接通率', `${(numeric(pt.connectionRate) * 100).toFixed(1)}%`);
      appendPopupMetric(dl, '通话时长', duration(pt.totalDurationSeconds));
      appendPopupMetric(dl, '首呼定位', dateTime.format(new Date(pt.capturedAt)));
      appendPopupMetric(dl, '定位精度', `${Math.round(numeric(pt.accuracyMeters))} 米`);
      popup.append(h4, dl);
      marker.bindPopup(popup, { maxWidth: 300 });
    });

    if (displayCoords.length === 1) {
      distributionMap.setView(displayCoords[0], Math.max(distributionMap.getZoom(), 14));
      markers[0].openPopup();
    } else {
      distributionMap.fitBounds(displayCoords, { padding: [50, 50], maxZoom: 15 });
    }
  }

  if (trackData.points.length > 0) {
    byId('map-status').textContent = `轨迹模式：设备 ${trackData.installation}（共 ${trackData.totalPoints} 个打卡点）`;
  } else if (trackData.device && trackData.device.exists === false) {
    byId('map-status').textContent = `未找到设备 ${trackData.installation}`;
  } else {
    byId('map-status').textContent = `设备 ${trackData.installation} 在所选时段内无打卡记录`;
  }
}

function exitDeviceTrack(options = {}) {
  const { skipLoad = false, skipRestoreView = false } = options;
  if (trackRequestController) trackRequestController.abort();
  activeTrackInstallation = null;
  activeTrackDisplayId = '';
  activeTrackLabel = '';
  highlightSelectedRecentRow(null);
  hideDeviceSearchResults();
  setDeviceSearchInput('');
  byId('map-error').hidden = true;
  const trackPanel = byId('map-track-panel');
  if (trackPanel) {
    trackPanel.hidden = true;
    trackPanel.style.display = 'none';
  }
  const metaEl = byId('track-device-meta');
  if (metaEl) {
    metaEl.hidden = true;
    metaEl.replaceChildren();
  }
  const timelineEl = byId('track-timeline');
  if (timelineEl) timelineEl.replaceChildren();
  const summaryEl = byId('track-summary');
  if (summaryEl) summaryEl.replaceChildren();
  const titleEl = byId('track-title');
  if (titleEl) titleEl.textContent = '设备轨迹';
  const rangeEl = byId('track-range-text');
  if (rangeEl) rangeEl.textContent = '';
  if (trackLayer) trackLayer.clearLayers();
  const savedView = previousMapView;
  previousMapView = null;
  if (distributionMap) {
    distributionMap.closePopup();
    if (!skipRestoreView && savedView && savedView.center && Number.isFinite(savedView.zoom)) {
      distributionMap.setView(savedView.center, savedView.zoom);
    }
    if (!skipLoad) loadMap();
  }
}

function resetMapToNationalView() {
  if (activeTrackInstallation) {
    exitDeviceTrack({ skipLoad: true, skipRestoreView: true });
  }
  if (distributionMap) {
    distributionMap.closePopup();
    distributionMap.setView(DEFAULT_MAP_CENTER, DEFAULT_MAP_ZOOM);
    loadMap();
  }
}

function initTrackPanelEvents() {
  const pills = document.querySelectorAll('#track-range-pills .track-pill');
  pills.forEach((btn) => {
    btn.addEventListener('click', () => {
      if (!activeTrackInstallation) return;
      showDeviceTrack(activeTrackInstallation, btn.dataset.days);
    });
  });
  const copyBtn = byId('track-copy-id');
  if (copyBtn) {
    copyBtn.addEventListener('click', async () => {
      const value = activeTrackDisplayId || (activeTrackInstallation ? activeTrackInstallation.slice(0, 10) : '');
      if (!value) return;
      try {
        if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
          await navigator.clipboard.writeText(value);
        }
        copyBtn.textContent = '已复制';
        setTimeout(() => { copyBtn.textContent = '复制'; }, 1400);
      } catch {
        copyBtn.textContent = value;
        setTimeout(() => { copyBtn.textContent = '复制'; }, 1800);
      }
    });
  }
  const trackPanel = byId('map-track-panel');
  if (trackPanel && globalThis.L && globalThis.L.DomEvent) {
    globalThis.L.DomEvent.disableClickPropagation(trackPanel);
    globalThis.L.DomEvent.disableScrollPropagation(trackPanel);
  }
}

function refreshMapOrTrack() {
  if (activeTrackInstallation) {
    showDeviceTrack(activeTrackInstallation, null, getMapDateParams());
  } else {
    scheduleMapLoad();
  }
}

function initDeviceSearchEvents() {
  const form = byId('map-device-search-form');
  const input = byId('map-device-search');
  const clearBtn = byId('map-device-clear');
  if (form && input) {
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      searchDeviceOnMap(input.value);
    });
    input.addEventListener('input', () => {
      const hasValue = Boolean(input.value.trim());
      if (clearBtn) clearBtn.hidden = !hasValue;
      hideDeviceSearchResults();
      if (!hasValue && activeTrackInstallation) exitDeviceTrack();
    });
    input.addEventListener('keydown', (event) => {
      if (event.key === 'Escape') hideDeviceSearchResults();
    });
  }
  if (clearBtn) {
    clearBtn.addEventListener('click', () => {
      hideDeviceSearchResults();
      setDeviceSearchInput('');
      byId('map-error').hidden = true;
      if (activeTrackInstallation) {
        exitDeviceTrack();
      } else if (input) {
        input.focus();
      }
    });
  }
  document.addEventListener('click', (event) => {
    const formEl = byId('map-device-search-form');
    if (formEl && !formEl.contains(event.target)) hideDeviceSearchResults();
  });
}

function onMapRangeChange() {
  const val = byId('map-range').value;
  const pickerWrap = byId('map-date-picker-wrap');
  const singleBox = byId('map-single-date-box');
  const customBox = byId('map-custom-date-box');
  if (pickerWrap) {
    if (val === 'single') {
      pickerWrap.hidden = false;
      singleBox.hidden = false;
      customBox.hidden = true;
      if (!byId('map-single-date').value) {
        byId('map-single-date').value = formatIsoDate(new Date());
      }
    } else if (val === 'custom') {
      pickerWrap.hidden = false;
      singleBox.hidden = true;
      customBox.hidden = false;
      const now = new Date();
      if (!byId('map-end-date').value) byId('map-end-date').value = formatIsoDate(now);
      if (!byId('map-start-date').value) {
        const past = new Date(now);
        past.setDate(past.getDate() - 7);
        byId('map-start-date').value = formatIsoDate(past);
      }
      return;
    } else {
      pickerWrap.hidden = true;
      singleBox.hidden = true;
      customBox.hidden = true;
    }
  }
  refreshMapOrTrack();
}

function initDistributionMap() {
  if (!globalThis.L) {
    byId('map-error').textContent = '地图组件加载失败，请刷新页面重试';
    byId('map-error').hidden = false;
    byId('map-summary').textContent = '地图不可用';
    return;
  }
  const container = byId('distribution-map');
  const tileUrl = container.dataset.tileUrl.startsWith('__')
    ? 'https://webrd02.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x={x}&y={y}&z={z}'
    : container.dataset.tileUrl;
  const attribution = container.dataset.attribution.startsWith('__')
    ? '高德地图'
    : container.dataset.attribution;
  distributionMap = globalThis.L.map(container, { preferCanvas: true, minZoom: MAP_MIN_ZOOM, maxZoom: MAP_MAX_ZOOM })
    .setView(DEFAULT_MAP_CENTER, DEFAULT_MAP_ZOOM);
  globalThis.L.tileLayer(tileUrl, {
    attribution,
    minZoom: MAP_MIN_ZOOM,
    maxZoom: MAP_MAX_ZOOM,
    maxNativeZoom: MAP_MAX_ZOOM,
  }).addTo(distributionMap);
  distributionLayer = globalThis.L.layerGroup().addTo(distributionMap);
  distributionMap.on('moveend', scheduleMapLoad);
  distributionMap.whenReady(loadMap);
}

let announcementsById = new Map();

function renderAnnouncements(rows) {
  announcementsById = new Map(rows.map((announcement) => [Number(announcement.id), announcement]));
  const activeAnnouncement = rows.find((announcement) => announcement.active);
  byId('announcement-summary').textContent = activeAnnouncement
    ? `当前公告 #${activeAnnouncement.id} · 共 ${number.format(rows.length)} 条记录`
    : `暂无当前公告 · 共 ${number.format(rows.length)} 条记录`;
  const nodes = rows.map((announcement) => {
    const item = document.createElement('article');
    item.className = `announcement-item${announcement.active ? ' current' : ''}`;
    item.setAttribute('role', 'listitem');
    const body = document.createElement('div');
    body.className = 'announcement-item-body';
    const header = document.createElement('div');
    header.className = 'announcement-item-header';
    const status = document.createElement('span');
    status.className = `announcement-status-tag${announcement.active ? ' active' : ''}`;
    status.textContent = announcement.active ? '当前' : '历史';
    const meta = document.createElement('span');
    meta.className = 'announcement-item-meta';
    meta.textContent = `#${announcement.id} · ${dateTime.format(new Date(announcement.publishedAt))} · 修订 ${announcement.revision}`;
    header.append(status, meta);
    const title = document.createElement('h4');
    title.textContent = announcement.title;
    const content = document.createElement('p');
    content.className = 'announcement-content';
    content.textContent = announcement.content;
    content.title = announcement.content;
    body.append(header, title, content);
    const actions = document.createElement('div');
    actions.className = 'announcement-actions';
    const edit = document.createElement('button');
    edit.type = 'button';
    edit.className = 'secondary';
    edit.textContent = '编辑';
    edit.addEventListener('click', () => openAnnouncementEditor(Number(announcement.id)));
    const remove = document.createElement('button');
    remove.type = 'button';
    remove.className = 'danger';
    remove.textContent = '删除';
    remove.addEventListener('click', () => deleteAnnouncement(Number(announcement.id), remove));
    actions.append(edit, remove);
    item.append(body, actions);
    return item;
  });
  if (!nodes.length) {
    const empty = document.createElement('p');
    empty.className = 'empty-state';
    empty.textContent = '尚未发布公告';
    nodes.push(empty);
  }
  byId('announcements').replaceChildren(...nodes);
}

async function loadAnnouncements() {
  const response = await fetch('/admin/api/announcements', { credentials: 'same-origin', cache: 'no-store' });
  if (response.status === 401) { location.href = '/login'; return; }
  if (!response.ok) throw new Error(`公告加载失败（HTTP ${response.status}）`);
  const result = await response.json();
  renderAnnouncements(Array.isArray(result.items) ? result.items : []);
}

let hasLoadedDashboardOnce = false;

async function load() {
  const refresh = byId('refresh');
  const refreshLabel = refresh.textContent;
  const topProgress = byId('top-progress');
  if (!hasLoadedDashboardOnce) {
    byId('loading').hidden = false;
  } else if (topProgress) {
    topProgress.hidden = false;
  }
  byId('error').hidden = true;
  refresh.disabled = true;
  refresh.textContent = '正在刷新';
  try {
    const response = await fetch(`/admin/api/dashboard?days=${byId('range').value}`, {
      credentials: 'same-origin',
      cache: 'no-store',
    });
    if (response.status === 401) { location.href = '/login'; return; }
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const data = await response.json();
    hasLoadedDashboardOnce = true;
    byId('notice').textContent = data.notice;
    byId('updated-at').textContent = `更新于 ${dateTime.format(new Date(data.generatedAt))}`;
    const retentionBadge = byId('retention-badge');
    if (retentionBadge && data.retentionDays) {
      retentionBadge.textContent = `明细保留 ${data.retentionDays} 天`;
      retentionBadge.hidden = false;
    }
    const exceedsRetention = Number(data.rangeDays) > Number(data.retentionDays || 30);
    const retentionWarn = byId('retention-warning');
    if (retentionWarn) {
      retentionWarn.textContent = `明细保留期为 ${data.retentionDays} 天：终端分布与活跃列表仅覆盖近 ${data.retentionDays} 天，外呼汇总与趋势包含全部 ${data.rangeDays} 天。`;
      retentionWarn.hidden = !exceedsRetention;
    }
    const distNote = byId('distribution-retention-note');
    if (distNote) {
      distNote.textContent = `受明细保留期限制，展示近 ${data.retentionDays} 天`;
      distNote.hidden = !exceedsRetention;
    }
    renderMetrics(data);
    renderTrend(data.trend);
    if (data.insights) renderInsights(data);
    renderBars('versions', data.dimensions.versions);
    renderBars('android', data.dimensions.androidVersions, (value) => `Android API ${value}`);
    renderBars('ip-regions', data.dimensions.ipRegions || []);
    renderBars('ip-isps', data.dimensions.ipIsps || []);
    renderBars('modes', data.dimensions.modes, (value) => value === 'offline' ? '离线模式' : '在线模式');
    renderBars('countries', data.dimensions.countries, (value) => countryNames[value] || value);
    renderBars('timezones', data.dimensions.timezones);
    renderRecent(data.recent);
  } catch (error) {
    byId('error').textContent = `统计加载失败：${error.message}`;
    byId('error').hidden = false;
  } finally {
    byId('loading').hidden = true;
    if (topProgress) topProgress.hidden = true;
    refresh.disabled = false;
    refresh.textContent = refreshLabel;
  }
}

const releaseTagPattern = /^v[0-9A-Za-z][0-9A-Za-z._+-]{0,31}$/;
const packageNamePattern = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/;
const apkAssetPattern = /^[0-9A-Za-z][0-9A-Za-z._+-]{0,191}\.apk$/i;

function parseReleaseManifest(value) {
  if (
    !value ||
    value.schemaVersion !== 1 ||
    !Number.isSafeInteger(value.versionCode) ||
    value.versionCode < 1 ||
    typeof value.versionName !== 'string' ||
    !/^[0-9A-Za-z][0-9A-Za-z._+-]{0,31}$/.test(value.versionName) ||
    typeof value.releaseTag !== 'string' ||
    !releaseTagPattern.test(value.releaseTag) ||
    typeof value.packageName !== 'string' ||
    !packageNamePattern.test(value.packageName) ||
    typeof value.apkAsset !== 'string' ||
    !apkAssetPattern.test(value.apkAsset) ||
    typeof value.sha256 !== 'string' ||
    !/^[0-9a-f]{64}$/i.test(value.sha256) ||
    !Number.isSafeInteger(value.sizeBytes) ||
    value.sizeBytes < 1 ||
    value.sizeBytes > 500 * 1024 * 1024
  ) {
    throw new Error('最新版本清单内容无效');
  }
  const path = `/releases/${encodeURIComponent(value.releaseTag)}/${encodeURIComponent(value.apkAsset)}`;
  const downloadUrl = new URL(path, location.origin);
  if (downloadUrl.origin !== location.origin || !downloadUrl.pathname.endsWith('.apk')) {
    throw new Error('安装包下载地址无效');
  }
  return { ...value, downloadUrl: downloadUrl.href };
}

function renderDownloadQr(downloadUrl) {
  if (typeof globalThis.qrcode !== 'function') throw new Error('二维码组件加载失败');
  const code = globalThis.qrcode(0, 'M');
  code.addData(downloadUrl);
  code.make();
  const quietZone = 4;
  const moduleCount = code.getModuleCount();
  const size = moduleCount + quietZone * 2;
  const svgNamespace = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(svgNamespace, 'svg');
  svg.setAttribute('viewBox', `0 0 ${size} ${size}`);
  svg.setAttribute('role', 'img');
  svg.setAttribute('aria-label', '最新 APK 下载二维码');
  svg.setAttribute('shape-rendering', 'crispEdges');
  const title = document.createElementNS(svgNamespace, 'title');
  title.textContent = '最新 APK 下载二维码';
  const background = document.createElementNS(svgNamespace, 'rect');
  background.setAttribute('width', String(size));
  background.setAttribute('height', String(size));
  background.setAttribute('fill', '#fff');
  const modules = document.createElementNS(svgNamespace, 'path');
  const path = [];
  for (let row = 0; row < moduleCount; row += 1) {
    for (let column = 0; column < moduleCount; column += 1) {
      if (code.isDark(row, column)) path.push(`M${column + quietZone} ${row + quietZone}h1v1h-1z`);
    }
  }
  modules.setAttribute('d', path.join(''));
  modules.setAttribute('fill', '#111');
  svg.append(title, background, modules);
  byId('apk-qr').replaceChildren(svg);
}

const apkDialog = byId('apk-dialog');
const apkLoading = byId('apk-loading');
const apkContent = byId('apk-content');
const apkError = byId('apk-error');

async function loadLatestApk() {
  apkLoading.hidden = false;
  apkContent.hidden = true;
  apkError.hidden = true;
  try {
    const response = await fetch('/release.json', {
      cache: 'no-store',
      credentials: 'same-origin',
    });
    if (!response.ok) throw new Error(`读取最新版本失败（HTTP ${response.status}）`);
    const release = parseReleaseManifest(await response.json());
    renderDownloadQr(release.downloadUrl);
    byId('apk-version').textContent = `${release.versionName}（版本号 ${release.versionCode}）`;
    byId('apk-filename').textContent = release.apkAsset;
    byId('apk-size').textContent = `${(release.sizeBytes / 1024 / 1024).toFixed(2)} MB`;
    const download = byId('apk-download');
    download.href = release.downloadUrl;
    download.download = release.apkAsset;
    apkContent.hidden = false;
  } catch (error) {
    byId('apk-error-message').textContent = error.message || '读取最新版本失败';
    apkError.hidden = false;
  } finally {
    apkLoading.hidden = true;
  }
}

byId('apk-open').addEventListener('click', () => {
  apkDialog.showModal();
  loadLatestApk();
});
byId('apk-retry').addEventListener('click', loadLatestApk);
document.querySelectorAll('.apk-close').forEach((button) => {
  button.addEventListener('click', () => apkDialog.close());
});
apkDialog.addEventListener('click', (event) => {
  if (event.target === apkDialog) apkDialog.close();
});

const passwordDialog = byId('password-dialog');
const passwordForm = byId('password-form');
const passwordError = byId('password-error');
const passwordSubmit = byId('password-submit');

function showPasswordError(message) {
  passwordError.textContent = message;
  passwordError.hidden = false;
}

byId('password-open').addEventListener('click', () => {
  passwordForm.reset();
  passwordError.hidden = true;
  passwordDialog.showModal();
  byId('current-password').focus();
});
byId('password-cancel').addEventListener('click', () => passwordDialog.close());
passwordDialog.addEventListener('click', (event) => {
  if (event.target === passwordDialog) passwordDialog.close();
});
passwordForm.addEventListener('submit', async (event) => {
  event.preventDefault();
  passwordError.hidden = true;
  if (byId('new-password').value !== byId('confirm-password').value) {
    showPasswordError('两次输入的新密码不一致');
    return;
  }
  passwordSubmit.disabled = true;
  try {
    const response = await fetch('/admin/api/password', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
      body: new URLSearchParams(new FormData(passwordForm)),
    });
    if (response.status === 401) { location.href = '/login'; return; }
    const result = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(result.message || `HTTP ${response.status}`);
    location.reload();
  } catch (error) {
    showPasswordError(error.message);
  } finally {
    passwordSubmit.disabled = false;
  }
});

const announcementForm = byId('announcement-form');
const announcementContent = byId('announcement-content');
const announcementSubmit = byId('announcement-submit');
const announcementStatus = byId('announcement-status');
const announcementEditDialog = byId('announcement-edit-dialog');
const announcementEditForm = byId('announcement-edit-form');
const announcementEditContent = byId('announcement-edit-content');
const announcementEditError = byId('announcement-edit-error');
const announcementEditSubmit = byId('announcement-edit-submit');
let editingAnnouncementId = null;

function showAnnouncementStatus(message, error = false) {
  announcementStatus.textContent = message;
  announcementStatus.className = error ? 'form-error' : 'form-status';
  announcementStatus.hidden = false;
}

function openAnnouncementEditor(announcementId) {
  const announcement = announcementsById.get(announcementId);
  if (!announcement) return;
  editingAnnouncementId = announcementId;
  announcementEditForm.reset();
  byId('announcement-edit-title').value = announcement.title;
  announcementEditContent.value = announcement.content;
  byId('announcement-edit-count').textContent = `${announcement.content.length} / 2000`;
  byId('announcement-edit-note').textContent = announcement.active
    ? '这是当前公告。保存后，已经阅读过的终端会在下次冷启动时再次弹出。'
    : '这是历史公告。修改内容不会发送给终端。';
  announcementEditError.hidden = true;
  announcementEditDialog.showModal();
  byId('announcement-edit-title').focus();
}

async function deleteAnnouncement(announcementId, button) {
  const announcement = announcementsById.get(announcementId);
  if (!announcement) return;
  const message = announcement.active
    ? '删除当前公告后，终端将不再收到这条公告，历史公告不会自动恢复。确认删除吗？'
    : '确认删除这条历史公告吗？';
  if (!window.confirm(message)) return;
  button.disabled = true;
  button.textContent = '删除中';
  try {
    const csrf = announcementForm.elements.namedItem('csrf').value;
    const response = await fetch(`/admin/api/announcements/${encodeURIComponent(announcementId)}`, {
      method: 'DELETE',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
      body: new URLSearchParams({ csrf }),
    });
    if (response.status === 401) { location.href = '/login'; return; }
    const result = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(result.message || `HTTP ${response.status}`);
    showAnnouncementStatus(`公告 #${announcementId} 已删除`);
    await loadAnnouncements();
  } catch (error) {
    showAnnouncementStatus(`删除失败：${error.message}`, true);
    button.disabled = false;
    button.textContent = '删除';
  }
}

const announcementTitleInput = byId('announcement-title');

function updateAnnouncementPreview() {
  const titleVal = (announcementTitleInput?.value || '').trim();
  const contentVal = announcementContent.value || '';
  const length = contentVal.length;
  byId('announcement-count').textContent = `${length} / 2000`;
  const previewTitle = byId('announcement-preview-title');
  const previewContent = byId('announcement-preview-content');
  const lengthBadge = byId('announcement-length-badge');
  if (previewTitle) {
    previewTitle.textContent = titleVal || '公告标题预览';
  }
  if (previewContent) {
    const hasContent = Boolean(contentVal.trim());
    previewContent.textContent = hasContent ? contentVal : '输入正文后，这里将实时模拟手机端换行与阅读高度。';
    previewContent.classList.toggle('is-placeholder', !hasContent);
  }
  if (lengthBadge) {
    lengthBadge.classList.remove('is-ok', 'is-warn', 'is-long');
    if (length === 0) {
      lengthBadge.textContent = '建议 ≤ 120 字';
    } else if (length <= 120) {
      lengthBadge.textContent = '手机一屏舒适阅读';
      lengthBadge.classList.add('is-ok');
    } else if (length <= 240) {
      lengthBadge.textContent = '长度适中（可能微滚）';
      lengthBadge.classList.add('is-warn');
    } else {
      lengthBadge.textContent = '偏长，手机端需滚动阅读';
      lengthBadge.classList.add('is-long');
    }
  }
}

if (announcementTitleInput) {
  announcementTitleInput.addEventListener('input', updateAnnouncementPreview);
}
announcementContent.addEventListener('input', updateAnnouncementPreview);
announcementForm.addEventListener('submit', async (event) => {
  event.preventDefault();
  announcementStatus.hidden = true;
  if (!window.confirm('发布后，新公告会在所有支持该功能的 APP 下次启动时弹出。确认发布吗？')) return;
  announcementSubmit.disabled = true;
  announcementSubmit.textContent = '正在发布';
  try {
    const response = await fetch('/admin/api/announcements', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
      body: new URLSearchParams(new FormData(announcementForm)),
    });
    if (response.status === 401) { location.href = '/login'; return; }
    const result = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(result.message || `HTTP ${response.status}`);
    announcementForm.reset();
    updateAnnouncementPreview();
    showAnnouncementStatus(`公告 #${result.id} 已发布`);
    await loadAnnouncements();
  } catch (error) {
    showAnnouncementStatus(`发布失败：${error.message}`, true);
  } finally {
    announcementSubmit.disabled = false;
    announcementSubmit.textContent = '发布新公告';
  }
});

announcementEditContent.addEventListener('input', () => {
  byId('announcement-edit-count').textContent = `${announcementEditContent.value.length} / 2000`;
});
byId('announcement-edit-cancel').addEventListener('click', () => announcementEditDialog.close());
announcementEditDialog.addEventListener('click', (event) => {
  if (event.target === announcementEditDialog) announcementEditDialog.close();
});
announcementEditForm.addEventListener('submit', async (event) => {
  event.preventDefault();
  const announcement = announcementsById.get(editingAnnouncementId);
  if (!announcement) {
    announcementEditDialog.close();
    showAnnouncementStatus('该公告已不存在，请刷新后重试', true);
    return;
  }
  if (
    announcement.active &&
    !window.confirm('保存当前公告后，已经阅读过的终端会在下次冷启动时再次弹出。确认保存吗？')
  ) return;
  announcementEditError.hidden = true;
  announcementEditSubmit.disabled = true;
  announcementEditSubmit.textContent = '保存中';
  try {
    const response = await fetch(`/admin/api/announcements/${encodeURIComponent(editingAnnouncementId)}`, {
      method: 'PUT',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
      body: new URLSearchParams(new FormData(announcementEditForm)),
    });
    if (response.status === 401) { location.href = '/login'; return; }
    const result = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(result.message || `HTTP ${response.status}`);
    announcementEditDialog.close();
    showAnnouncementStatus(`公告 #${result.id} 已更新`);
    await loadAnnouncements();
  } catch (error) {
    announcementEditError.textContent = `保存失败：${error.message}`;
    announcementEditError.hidden = false;
  } finally {
    announcementEditSubmit.disabled = false;
    announcementEditSubmit.textContent = '保存修改';
  }
});

let lastInsightsData = null;
let activeQualityDim = 'api';
let activeRetentionAlertTab = 'dormant';

function createMiniKpi(label, value, note, options = {}) {
  const node = document.createElement(options.onClick ? 'button' : 'div');
  if (options.onClick) node.type = 'button';
  node.className = `mini-kpi${options.tone ? ` is-${options.tone}` : ''}${options.onClick ? ' is-clickable' : ''}`;
  const l = document.createElement('span');
  l.className = 'mini-kpi-label';
  l.textContent = label;
  const v = document.createElement('strong');
  v.className = 'mini-kpi-value';
  v.textContent = value;
  const n = document.createElement('small');
  n.className = 'mini-kpi-note';
  n.textContent = note;
  n.title = options.noteTitle || note;
  node.append(l, v, n);
  if (options.onClick) node.addEventListener('click', options.onClick);
  return node;
}

function createInsightDeviceButton(deviceKey, installation) {
  const btn = document.createElement('button');
  btn.type = 'button';
  btn.className = 'install-locate-btn cell-mono';
  btn.textContent = installation;
  btn.title = `在地图上查看设备 ${installation} 的定位与轨迹`;
  btn.addEventListener('click', () => {
    if (typeof locateDeviceFromTable === 'function') {
      locateDeviceFromTable(deviceKey || installation, installation);
    }
  });
  return btn;
}

function renderQualityUnknownBars(quality) {
  const container = byId('quality-unknown-bars');
  if (!container) return;
  const rows = activeQualityDim === 'version' ? (quality.unknownByVersion || []) : (quality.unknownByApi || []);
  if (!rows.length) {
    container.replaceChildren(Object.assign(document.createElement('p'), { className: 'muted', textContent: '当前时段暂无外呼数据' }));
    return;
  }
  const maxRate = Math.max(0.05, ...rows.map((r) => numeric(r.unknownRate)));
  const nodes = rows.map((row) => {
    const rate = numeric(row.unknownRate);
    const pct = rate * 100;
    const el = document.createElement('div');
    el.className = 'bar-row';
    el.tabIndex = 0;
    const label = document.createElement('span');
    label.textContent = row.label;
    label.title = row.label;
    const track = document.createElement('span');
    track.className = 'bar-track';
    const fill = document.createElement('span');
    fill.className = `bar-fill${rate >= 0.2 ? ' is-danger' : rate >= 0.1 ? ' is-warn' : ''}`;
    fill.style.width = `${Math.max(0, Math.min(100, (rate / maxRate) * 100))}%`;
    track.append(fill);
    const valueGroup = document.createElement('span');
    valueGroup.className = 'bar-value-group';
    const strong = document.createElement('strong');
    strong.textContent = `${pct.toFixed(1)}%`;
    const sub = document.createElement('span');
    sub.className = 'bar-pct';
    sub.textContent = `${number.format(row.unknown)}/${number.format(row.calls)}`;
    valueGroup.append(strong, sub);
    bindChartTooltip(el, [
      row.label,
      `未知结果占比：${pct.toFixed(1)}%`,
      `未知 ${number.format(row.unknown)} 通 / 总外呼 ${number.format(row.calls)} 通`,
      `涉及活跃设备：${number.format(row.devices)} 台`,
    ]);
    el.append(label, track, valueGroup);
    return el;
  });
  container.replaceChildren(...nodes);
}

function renderQualityPanel(quality) {
  const kpiWrap = byId('quality-kpis');
  if (!kpiWrap) return;
  const unkRate = numeric(quality.overallUnknownRate);
  const proxyCount = numeric(quality.proxyCount);
  const crossCityCount = numeric(quality.crossCityCount);
  const outdatedCount = numeric(quality.outdatedCount);

  const outdatedSummary = (quality.outdatedVersions || [])
    .map((v) => `v${v.version}(${v.count})`)
    .join(' · ');
  const outdatedNoteEl = byId('quality-outdated-note');
  if (outdatedNoteEl) {
    outdatedNoteEl.textContent = outdatedSummary ? `旧版本：${outdatedSummary}` : '全部已升至最新版';
  }

  kpiWrap.replaceChildren(
    createMiniKpi(
      '未知结果占比',
      `${(unkRate * 100).toFixed(1)}%`,
      `未知 ${number.format(quality.unknownCount)} / ${number.format(quality.callCount)} 通`,
      { tone: unkRate >= 0.2 ? 'danger' : unkRate >= 0.1 ? 'warn' : '' },
    ),
    createMiniKpi(
      '疑似代理 IP',
      `${number.format(proxyCount)} 台`,
      proxyCount > 0 ? '点击筛选下方活跃设备' : 'IP 与定位均一致',
      {
        tone: proxyCount > 0 ? 'danger' : '',
        onClick: proxyCount > 0
          ? () => {
            const filter = byId('recent-status-filter');
            if (filter) {
              filter.value = 'mismatch';
              recentPage = 1;
              renderFilteredRecent();
            }
            const sec = byId('recent-section');
            if (sec && typeof sec.scrollIntoView === 'function') {
              sec.scrollIntoView({ behavior: 'smooth', block: 'start' });
            }
          }
          : null,
      },
    ),
    createMiniKpi(
      '近 7 天跨城异动',
      `${number.format(crossCityCount)} 台`,
      crossCityCount > 0 ? '定位城市出现跨城变化' : '近期定位城市稳定',
      { tone: crossCityCount > 0 ? 'warn' : '' },
    ),
    createMiniKpi(
      '滞后旧版本',
      `${number.format(outdatedCount)} 台`,
      outdatedSummary || '全部活跃设备为最新版',
      { tone: outdatedCount > 0 ? 'warn' : '' },
    ),
  );

  renderQualityUnknownBars(quality);

  const anomalies = quality.anomalies || [];
  const countEl = byId('quality-anomaly-count');
  if (countEl) countEl.textContent = anomalies.length ? `命中 ${anomalies.length} 台` : '状态正常';
  const listEl = byId('quality-anomalies');
  if (!listEl) return;
  if (!anomalies.length) {
    listEl.replaceChildren(Object.assign(document.createElement('p'), {
      className: 'insight-empty',
      textContent: '当前时段未发现显著异常设备',
    }));
    return;
  }
  const rows = anomalies.map((item) => {
    const row = document.createElement('div');
    row.className = 'insight-row';
    const main = document.createElement('div');
    main.className = 'insight-row-main';
    const top = document.createElement('div');
    top.className = 'insight-row-top';
    top.append(createInsightDeviceButton(item.deviceKey, item.installation));
    (item.tags || []).forEach((tag) => {
      const badge = document.createElement('span');
      badge.className = `region-badge ${tag === '疑似代理IP' || tag === '未知率偏高' ? 'proxy' : 'subnet'}`;
      badge.textContent = tag;
      top.append(badge);
    });
    const detail = document.createElement('span');
    detail.className = 'insight-row-detail';
    detail.textContent = item.detail;
    detail.title = item.detail;
    main.append(top, detail);
    const meta = document.createElement('span');
    meta.className = 'insight-row-meta';
    meta.textContent = `v${item.appVersion} · ${number.format(item.callCount)}通`;
    row.append(main, meta);
    return row;
  });
  listEl.replaceChildren(...rows);
}

function renderRhythmPanel(rhythm) {
  const highlight = byId('rhythm-highlight');
  if (highlight) {
    if (rhythm.medianFirstCallTime) {
      highlight.textContent = `中位首呼 ${rhythm.medianFirstCallTime}`;
      highlight.hidden = false;
    } else {
      highlight.hidden = true;
    }
  }
  const fcMeta = byId('rhythm-first-call-meta');
  if (fcMeta) {
    fcMeta.textContent = rhythm.firstCallSamples
      ? `样本 ${number.format(rhythm.firstCallSamples)} 次首呼${rhythm.medianFirstCallTime ? ` · 中位数 ${rhythm.medianFirstCallTime}` : ''}`
      : '暂无首呼时间样本';
  }
  const fcBars = (rhythm.firstCallBuckets || []).map((b) => ({ label: b.label, value: b.count }));
  renderBars('rhythm-first-call-bars', fcBars);

  const wdMeta = byId('rhythm-weekday-meta');
  if (wdMeta) {
    const parts = [];
    if (rhythm.peakCallsWeekday) parts.push(`外呼峰值：${rhythm.peakCallsWeekday}`);
    if (rhythm.bestRateWeekday) parts.push(`最佳接通：${rhythm.bestRateWeekday} (${(numeric(rhythm.bestRateValue) * 100).toFixed(1)}%)`);
    wdMeta.textContent = parts.join(' · ') || '暂无外呼数据';
  }

  const wdContainer = byId('rhythm-weekdays');
  if (!wdContainer) return;
  const weekdays = rhythm.weekdays || [];
  const maxAvg = Math.max(1, ...weekdays.map((w) => numeric(w.avgCalls)));
  const wdNodes = weekdays.map((w) => {
    const isPeak = Boolean(rhythm.peakCallsWeekday && w.label === rhythm.peakCallsWeekday);
    const isBest = Boolean(rhythm.bestRateWeekday && w.label === rhythm.bestRateWeekday);
    const row = document.createElement('div');
    row.className = `weekday-row${isPeak ? ' is-peak-calls' : ''}${isBest ? ' is-best-rate' : ''}`;
    row.tabIndex = 0;
    const name = document.createElement('span');
    name.className = 'weekday-name';
    name.textContent = w.label;
    const track = document.createElement('span');
    track.className = 'bar-track';
    const fill = document.createElement('span');
    fill.className = 'bar-fill';
    fill.style.width = `${Math.max(0, Math.min(100, (numeric(w.avgCalls) / maxAvg) * 100))}%`;
    track.append(fill);
    const calls = document.createElement('span');
    calls.className = 'weekday-calls';
    calls.textContent = `${number.format(Math.round(numeric(w.avgCalls)))} /日`;
    const rate = document.createElement('span');
    rate.className = 'weekday-rate';
    rate.textContent = `${(numeric(w.connectionRate) * 100).toFixed(1)}%`;
    bindChartTooltip(row, [
      `${w.label}（时段内共 ${w.dayCount} 天）`,
      `日均外呼：${numeric(w.avgCalls).toFixed(1)} 通（累计 ${number.format(w.totalCalls)} 通）`,
      `有效接通率：${(numeric(w.connectionRate) * 100).toFixed(1)}%（接通 ${number.format(w.connected)} / 未接 ${number.format(w.notConnected)}）`,
      `平均通话时长：${duration(w.avgDurationSeconds)}`,
    ]);
    row.append(name, track, calls, rate);
    return row;
  });
  wdContainer.replaceChildren(...wdNodes);
}

function renderRetentionAlertList(retention) {
  const titleEl = byId('retention-alert-title');
  const countEl = byId('retention-alert-count');
  const listEl = byId('retention-alert-list');
  if (!listEl) return;

  if (activeRetentionAlertTab === 'zero') {
    const items = retention.todayZeroCalls || [];
    if (titleEl) titleEl.textContent = '今日已上线但 0 外呼设备';
    if (countEl) countEl.textContent = `共 ${number.format(retention.todayZeroCallCount || 0)} 台`;
    if (!items.length) {
      listEl.replaceChildren(Object.assign(document.createElement('p'), {
        className: 'insight-empty',
        textContent: '今日活跃设备均已产生外呼记录',
      }));
      return;
    }
    listEl.replaceChildren(...items.map((item) => {
      const row = document.createElement('div');
      row.className = 'insight-row';
      const main = document.createElement('div');
      main.className = 'insight-row-main';
      const top = document.createElement('div');
      top.className = 'insight-row-top';
      top.append(createInsightDeviceButton(item.deviceKey, item.installation));
      if (item.appVersion) {
        const vb = document.createElement('span');
        vb.className = 'region-badge';
        vb.textContent = `v${item.appVersion}`;
        top.append(vb);
      }
      const detail = document.createElement('span');
      detail.className = 'insight-row-detail';
      detail.textContent = item.resolvedRegion || '未知';
      main.append(top, detail);
      const meta = document.createElement('span');
      meta.className = 'insight-row-meta';
      meta.textContent = item.lastSeenAt ? dateTime.format(new Date(item.lastSeenAt)) : '今日活跃';
      row.append(main, meta);
      return row;
    }));
    return;
  }

  const items = retention.dormantDevices || [];
  if (titleEl) titleEl.textContent = '沉默流失预警（曾活跃 ≥2 天且连续 ≥3 天未上线）';
  if (countEl) countEl.textContent = `共 ${number.format(retention.dormantCount || 0)} 台`;
  if (!items.length) {
    listEl.replaceChildren(Object.assign(document.createElement('p'), {
      className: 'insight-empty',
      textContent: '暂无连续 3 天以上未上线的老活跃设备',
    }));
    return;
  }
  listEl.replaceChildren(...items.map((item) => {
    const row = document.createElement('div');
    row.className = 'insight-row';
    const main = document.createElement('div');
    main.className = 'insight-row-main';
    const top = document.createElement('div');
    top.className = 'insight-row-top';
    top.append(createInsightDeviceButton(item.deviceKey, item.installation));
    const dormBadge = document.createElement('span');
    dormBadge.className = 'region-badge proxy';
    dormBadge.textContent = `沉默 ${item.dormantDays} 天`;
    top.append(dormBadge);
    const detail = document.createElement('span');
    detail.className = 'insight-row-detail';
    detail.textContent = `${item.resolvedRegion || '未知'} · 最后活跃 ${item.lastActiveDate} · 曾活跃 ${item.activeDays} 天`;
    main.append(top, detail);
    const meta = document.createElement('span');
    meta.className = 'insight-row-meta';
    meta.textContent = `累计 ${number.format(item.totalCalls)} 通`;
    row.append(main, meta);
    return row;
  }));
}

function renderRetentionPanel(retention, rangeDays) {
  const kpiWrap = byId('retention-kpis');
  if (kpiWrap) {
    const convRate = numeric(retention.newConversionRate);
    const d1Rate = numeric(retention.day1Rate);
    const d7Rate = numeric(retention.day7Rate);
    kpiWrap.replaceChildren(
      createMiniKpi(
        `近 ${rangeDays} 天新增安装`,
        `${number.format(retention.newRange)} 台`,
        `今日新增 ${number.format(retention.newToday)} 台`,
      ),
      createMiniKpi(
        '新装外呼转化率',
        retention.newRange > 0 ? `${(convRate * 100).toFixed(1)}%` : '--',
        `${number.format(retention.newWithCalls)} / ${number.format(retention.newRange)} 台已产生外呼`,
      ),
      createMiniKpi(
        '次日留存率',
        retention.day1Eligible > 0 ? `${(d1Rate * 100).toFixed(1)}%` : '--',
        `次日回访 ${number.format(retention.day1Retained)} / ${number.format(retention.day1Eligible)} 台`,
      ),
      createMiniKpi(
        '7 日留存率',
        retention.day7Eligible > 0 ? `${(d7Rate * 100).toFixed(1)}%` : '--',
        `7 日内回访 ${number.format(retention.day7Retained)} / ${number.format(retention.day7Eligible)} 台`,
      ),
    );
  }

  const chart = byId('retention-cohort-chart');
  if (chart) {
    const cohort = retention.dailyCohort || [];
    const maxTotal = Math.max(1, ...cohort.map((c) => numeric(c.newDevices) + numeric(c.returningDevices)));
    const cols = cohort.map((c) => {
      const nNew = numeric(c.newDevices);
      const nRet = numeric(c.returningDevices);
      const total = nNew + nRet;
      const col = document.createElement('div');
      col.className = 'cohort-col';
      col.tabIndex = 0;
      const stack = document.createElement('div');
      stack.className = 'cohort-stack';
      if (nRet > 0) {
        const retBar = document.createElement('span');
        retBar.className = 'cohort-bar-return';
        retBar.style.height = `${Math.max(4, Math.round((nRet / maxTotal) * 100))}%`;
        stack.append(retBar);
      }
      if (nNew > 0) {
        const newBar = document.createElement('span');
        newBar.className = 'cohort-bar-new';
        newBar.style.height = `${Math.max(4, Math.round((nNew / maxTotal) * 100))}%`;
        stack.append(newBar);
      }
      const dateLbl = document.createElement('span');
      dateLbl.className = 'cohort-date';
      dateLbl.textContent = String(c.date).slice(5);
      bindChartTooltip(col, [
        c.date,
        `活跃总计：${number.format(total)} 台`,
        `新增设备：${number.format(nNew)} 台`,
        `回访老设备：${number.format(nRet)} 台`,
      ]);
      col.append(stack, dateLbl);
      return col;
    });
    chart.replaceChildren(...cols);
  }

  const tabs = document.querySelectorAll('#retention-alert-tabs .segmented-tab');
  tabs.forEach((btn) => {
    if (btn.dataset.tab === 'dormant') {
      btn.textContent = `沉默流失 (${number.format(retention.dormantCount || 0)})`;
    } else if (btn.dataset.tab === 'zero') {
      btn.textContent = `今日 0 外呼 (${number.format(retention.todayZeroCallCount || 0)})`;
    }
  });
  renderRetentionAlertList(retention);
}

function renderInsights(data) {
  const insights = data.insights;
  if (!insights) return;
  lastInsightsData = insights;
  const summaryEl = byId('insights-summary');
  if (summaryEl) {
    const q = insights.quality || {};
    const r = insights.retention || {};
    summaryEl.textContent = `异常设备 ${(q.anomalies || []).length} 台 · 沉默流失 ${number.format(r.dormantCount || 0)} 台 · 今日新增 ${number.format(r.newToday || 0)} 台`;
  }
  if (insights.quality) renderQualityPanel(insights.quality);
  if (insights.rhythm) renderRhythmPanel(insights.rhythm);
  if (insights.retention) renderRetentionPanel(insights.retention, data.rangeDays);
}

function initInsightEvents() {
  const qTabs = document.querySelectorAll('#quality-dim-tabs .segmented-tab');
  qTabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      const nextDim = tab.dataset.dim || 'api';
      if (nextDim === activeQualityDim) return;
      activeQualityDim = nextDim;
      qTabs.forEach((btn) => {
        const active = btn === tab;
        btn.classList.toggle('active', active);
        btn.setAttribute('aria-selected', String(active));
      });
      if (lastInsightsData?.quality) renderQualityUnknownBars(lastInsightsData.quality);
    });
  });

  const rTabs = document.querySelectorAll('#retention-alert-tabs .segmented-tab');
  rTabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      const nextTab = tab.dataset.tab || 'dormant';
      if (nextTab === activeRetentionAlertTab) return;
      activeRetentionAlertTab = nextTab;
      rTabs.forEach((btn) => {
        const active = btn === tab;
        btn.classList.toggle('active', active);
        btn.setAttribute('aria-selected', String(active));
      });
      if (lastInsightsData?.retention) renderRetentionAlertList(lastInsightsData.retention);
    });
  });
}

function initTrendModeEvents() {
  const tabs = document.querySelectorAll('#trend-mode-tabs .segmented-tab');
  tabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      const nextMode = tab.dataset.mode || 'calls';
      if (nextMode === activeTrendMode) return;
      activeTrendMode = nextMode;
      tabs.forEach((btn) => {
        const isActive = btn === tab;
        btn.classList.toggle('active', isActive);
        btn.setAttribute('aria-selected', String(isActive));
      });
      renderTrend(lastTrendRows);
    });
  });
}

function initRecentTableEvents() {
  const onFilterChange = () => {
    recentPage = 1;
    renderFilteredRecent();
  };
  ['recent-search', 'recent-mode-filter', 'recent-version-filter', 'recent-status-filter', 'recent-sort'].forEach((id) => {
    const el = byId(id);
    if (!el) return;
    el.addEventListener(id === 'recent-search' ? 'input' : 'change', onFilterChange);
  });
  const prevBtn = byId('recent-prev-page');
  const nextBtn = byId('recent-next-page');
  if (prevBtn) {
    prevBtn.addEventListener('click', () => {
      if (recentPage > 1) {
        recentPage -= 1;
        renderFilteredRecent();
      }
    });
  }
  if (nextBtn) {
    nextBtn.addEventListener('click', () => {
      recentPage += 1;
      renderFilteredRecent();
    });
  }
  const exportBtn = byId('recent-export-csv');
  if (exportBtn) {
    exportBtn.addEventListener('click', exportRecentCsv);
  }
}

function initScrollSpy() {
  const navLinks = [...document.querySelectorAll('.section-nav a[data-section]')];
  if (!navLinks.length) return;
  const setActive = (sectionId) => {
    navLinks.forEach((link) => {
      link.classList.toggle('is-active', link.dataset.section === sectionId);
    });
  };
  navLinks.forEach((link) => {
    link.addEventListener('click', () => setActive(link.dataset.section));
  });
  if (typeof IntersectionObserver !== 'function') return;
  const sections = navLinks
    .map((link) => byId(link.dataset.section))
    .filter(Boolean);
  if (!sections.length) return;
  const observer = new IntersectionObserver(
    (entries) => {
      const visible = entries
        .filter((entry) => entry.isIntersecting)
        .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top);
      if (visible.length) setActive(visible[0].target.id);
    },
    { rootMargin: '-20% 0px -65% 0px', threshold: 0 },
  );
  sections.forEach((section) => observer.observe(section));
}

byId('range').addEventListener('change', () => {
  load();
});
byId('refresh').addEventListener('click', () => {
  load();
  if (activeTrackInstallation) {
    showDeviceTrack(activeTrackInstallation, null, getMapDateParams());
  } else {
    loadMap();
  }
});
byId('map-metric').addEventListener('change', renderMap);
if (byId('map-range')) byId('map-range').addEventListener('change', onMapRangeChange);
if (byId('map-single-date')) byId('map-single-date').addEventListener('change', refreshMapOrTrack);
if (byId('map-date-apply')) byId('map-date-apply').addEventListener('click', refreshMapOrTrack);
if (byId('map-reset-view')) byId('map-reset-view').addEventListener('click', resetMapToNationalView);
if (byId('track-exit-btn')) byId('track-exit-btn').addEventListener('click', () => exitDeviceTrack());
initTrendModeEvents();
initInsightEvents();
initRecentTableEvents();
initScrollSpy();
initDeviceSearchEvents();
initTrackPanelEvents();
initDistributionMap();
updateAnnouncementPreview();
load();
loadAnnouncements().catch((error) => {
  announcementStatus.textContent = error.message;
  announcementStatus.className = 'form-error';
  announcementStatus.hidden = false;
});
