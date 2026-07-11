(function () {
  const map = L.map('map').setView([38.5, 15], 6);
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    attribution: '&copy; OpenStreetMap contributors',
  }).addTo(map);

  const layers = {
    db: L.layerGroup().addTo(map),
    memory: L.layerGroup().addTo(map),
  };
  const compareLayer = L.layerGroup().addTo(map);
  const markers = { db: new Map(), memory: new Map() };
  const comparisons = new Map(); // shipId -> { line, decorator, lagMs }
  const counts = { db: 0, memory: 0 };
  const msgCounters = { db: 0, memory: 0 };

  let selectedArch = null;
  let selectedShipId = null;

  document.getElementById('show-db').addEventListener('change', (e) => {
    if (e.target.checked) map.addLayer(layers.db);
    else map.removeLayer(layers.db);
  });
  document.getElementById('show-memory').addEventListener('change', (e) => {
    if (e.target.checked) map.addLayer(layers.memory);
    else map.removeLayer(layers.memory);
  });
  document.getElementById('show-compare').addEventListener('change', (e) => {
    if (e.target.checked) map.addLayer(compareLayer);
    else map.removeLayer(compareLayer);
  });

  function serviceUrlFor(arch) {
    return arch === 'db' ? CONFIG.dbServiceUrl : CONFIG.memoryServiceUrl;
  }

  function upsertMarker(arch, track) {
    const layer = layers[arch];
    const map_ = markers[arch];
    let marker = map_.get(track.shipId);
    if (!marker) {
      marker = L.circleMarker([track.latitude, track.longitude], {
        radius: 5,
        color: arch === 'db' ? '#1f77b4' : '#d62728',
        fillOpacity: 0.8,
      });
      marker.on('click', () => {
        selectedArch = arch;
        selectedShipId = marker._track.shipId;
        showDetails(marker._track);
      });
      marker.addTo(layer);
      map_.set(track.shipId, marker);
      counts[arch] = map_.size;
      document.getElementById(arch + '-count').textContent = counts[arch];
    } else {
      marker.setLatLng([track.latitude, track.longitude]);
    }
    marker._track = track;

    // Keep the detail panel live if this update is for the currently selected vessel.
    if (arch === selectedArch && track.shipId === selectedShipId) {
      showDetails(track);
    }

    updateComparison(track.shipId);
  }

  function showDetails(track) {
    document.getElementById('selected-details').textContent = JSON.stringify(track, null, 2);
  }

  // --- DB vs Memory comparison: connect same-shipId markers, highlight the more up-to-date side ---
  function lagColorFor(lagMs) {
    if (lagMs > 3000) return '#e63946';
    if (lagMs > 1000) return '#f4a261';
    return '#2a9d8f';
  }

  function updateComparison(shipId) {
    const dbMarker = markers.db.get(shipId);
    const memMarker = markers.memory.get(shipId);
    let comp = comparisons.get(shipId);

    if (!dbMarker || !memMarker) {
      if (comp) {
        compareLayer.removeLayer(comp.line);
        if (comp.decorator) compareLayer.removeLayer(comp.decorator);
        comparisons.delete(shipId);
        refreshLagStats();
      }
      return;
    }

    const dbTime = Date.parse(dbMarker._track.lastUpdate);
    const memTime = Date.parse(memMarker._track.lastUpdate);
    const lagMs = Math.abs(dbTime - memTime);
    // Order points [laggard, leader] so an arrowhead at the line's end points at the more up-to-date side.
    const dbAhead = dbTime >= memTime;
    const from = dbAhead ? memMarker.getLatLng() : dbMarker.getLatLng();
    const to = dbAhead ? dbMarker.getLatLng() : memMarker.getLatLng();
    const color = lagColorFor(lagMs);

    if (!comp) {
      const line = L.polyline([from, to], { color, weight: 2, opacity: 0.8, dashArray: '4,5' }).addTo(compareLayer);
      comp = { line };
      comparisons.set(shipId, comp);
    } else {
      comp.line.setLatLngs([from, to]);
      comp.line.setStyle({ color });
    }
    comp.line.bindTooltip(`${shipId}: ${lagMs} ms lag (${dbAhead ? 'db' : 'memory'} ahead)`);
    comp.lagMs = lagMs;

    if (comp.decorator) compareLayer.removeLayer(comp.decorator);
    if (window.L.polylineDecorator) {
      comp.decorator = L.polylineDecorator(comp.line, {
        patterns: [
          {
            offset: '100%',
            repeat: 0,
            symbol: L.Symbol.arrowHead({ pixelSize: 10, polygon: true, pathOptions: { color, fillOpacity: 1 } }),
          },
        ],
      }).addTo(compareLayer);
    }

    refreshLagStats();
  }

  function refreshLagStats() {
    const lags = Array.from(comparisons.values()).map((c) => c.lagMs).filter((v) => v != null);
    document.getElementById('compare-count').textContent = lags.length;
    document.getElementById('avg-lag').textContent = lags.length
      ? Math.round(lags.reduce((a, b) => a + b, 0) / lags.length)
      : 0;
    document.getElementById('max-lag').textContent = lags.length ? Math.round(Math.max(...lags)) : 0;
  }

  // --- WebSocket live updates ---
  const socket = new SockJS(CONFIG.websocketGatewayUrl + '/ws');
  const stompClient = new StompJs.Client({
    webSocketFactory: () => socket,
    reconnectDelay: 3000,
  });
  stompClient.onConnect = () => {
    stompClient.subscribe('/topic/tracks/db', (msg) => {
      msgCounters.db++;
      upsertMarker('db', JSON.parse(msg.body));
    });
    stompClient.subscribe('/topic/tracks/memory', (msg) => {
      msgCounters.memory++;
      upsertMarker('memory', JSON.parse(msg.body));
    });
    stompClient.subscribe('/topic/sector-analysis', onSectorAnalysis);
  };
  stompClient.activate();

  setInterval(() => {
    document.getElementById('db-rate').textContent = msgCounters.db;
    document.getElementById('memory-rate').textContent = msgCounters.memory;
    msgCounters.db = 0;
    msgCounters.memory = 0;
  }, 1000);

  // --- Geospatial search over the current viewport ---
  document.getElementById('search-area-btn').addEventListener('click', async () => {
    const arch = document.getElementById('search-arch').value;
    const bounds = map.getBounds();
    const url = new URL(serviceUrlFor(arch) + '/tracks/in-area');
    url.searchParams.set('minLat', bounds.getSouth());
    url.searchParams.set('minLon', bounds.getWest());
    url.searchParams.set('maxLat', bounds.getNorth());
    url.searchParams.set('maxLon', bounds.getEast());
    try {
      const res = await fetch(url);
      const tracks = await res.json();
      document.getElementById('search-results').textContent = tracks.length + ' vessel(s) in view';
      tracks.forEach((t) => upsertMarker(arch, t));
    } catch (e) {
      document.getElementById('search-results').textContent = 'Search failed: ' + e;
    }
  });

  // --- Benchmark control ---
  const form = document.getElementById('benchmark-form');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(form).entries());
    const body = {
      name: data.name,
      vesselCount: Number(data.vesselCount),
      updateRatePerSecPerVessel: Number(data.updateRatePerSecPerVessel),
      burstDurationSec: Number(data.burstDurationSec),
      burstIntervalSec: Number(data.burstIntervalSec),
      totalDurationSec: Number(data.totalDurationSec),
    };
    const res = await fetch(CONFIG.replayGeneratorUrl + '/benchmarks/start', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    document.getElementById('benchmark-status').textContent = await res.text();
  });

  document.getElementById('stop-btn').addEventListener('click', async () => {
    const res = await fetch(CONFIG.replayGeneratorUrl + '/benchmarks/stop', { method: 'POST' });
    document.getElementById('benchmark-status').textContent = await res.text();
  });

  setInterval(async () => {
    try {
      const res = await fetch(CONFIG.replayGeneratorUrl + '/benchmarks/status');
      document.getElementById('benchmark-status').textContent = await res.text();
    } catch (e) {
      // replay-generator not reachable yet; ignore
    }
  }, 2000);

  // --- Sector Subscription: db-service and memory-service each query their own storage on a
  // timer and publish to Kafka; query-results-manager correlates the two streams and publishes
  // a live comparison, delivered here the same way live tracks are (topic -> gateway -> WS).
  let sectorRectangle = null;

  function drawSector(minLat, minLon, maxLat, maxLon) {
    const bounds = [[minLat, minLon], [maxLat, maxLon]];
    if (!sectorRectangle) {
      sectorRectangle = L.rectangle(bounds, { color: '#e8b93f', weight: 2, fillOpacity: 0.05, dashArray: '6,4' }).addTo(map);
    } else {
      sectorRectangle.setBounds(bounds);
    }
  }

  document.getElementById('use-view-btn').addEventListener('click', () => {
    const b = map.getBounds();
    const form = document.getElementById('sector-subscription-form');
    form.minLat.value = b.getSouth().toFixed(4);
    form.minLon.value = b.getWest().toFixed(4);
    form.maxLat.value = b.getNorth().toFixed(4);
    form.maxLon.value = b.getEast().toFixed(4);
    drawSector(b.getSouth(), b.getWest(), b.getNorth(), b.getEast());
  });

  const subscriptionForm = document.getElementById('sector-subscription-form');
  subscriptionForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(subscriptionForm).entries());
    const body = {
      name: data.name,
      minLat: Number(data.minLat),
      minLon: Number(data.minLon),
      maxLat: Number(data.maxLat),
      maxLon: Number(data.maxLon),
      intervalMillis: Number(data.intervalMillis),
    };
    drawSector(body.minLat, body.minLon, body.maxLat, body.maxLon);
    const verdictEl = document.getElementById('sector-subscription-verdict');
    try {
      const [dbRes, memRes] = await Promise.all([
        fetch(CONFIG.dbServiceUrl + '/sector-subscription', {
          method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
        }),
        fetch(CONFIG.memoryServiceUrl + '/sector-subscription', {
          method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
        }),
      ]);
      if (!dbRes.ok || !memRes.ok) {
        verdictEl.textContent = `Failed to start: db=${dbRes.status} memory=${memRes.status}`;
        verdictEl.style.color = '#e63946';
      } else {
        verdictEl.textContent = 'started - waiting for first comparison...';
        verdictEl.style.color = '#555';
      }
    } catch (err) {
      verdictEl.textContent = 'Failed to start: ' + err;
      verdictEl.style.color = '#e63946';
    }
  });

  document.getElementById('sub-stop-btn').addEventListener('click', async () => {
    await Promise.all([
      fetch(CONFIG.dbServiceUrl + '/sector-subscription', { method: 'DELETE' }),
      fetch(CONFIG.memoryServiceUrl + '/sector-subscription', { method: 'DELETE' }),
    ]);
    document.getElementById('sector-subscription-verdict').textContent = 'stopped';
    document.getElementById('sector-subscription-verdict').style.color = '#555';
  });

  function setCell(id, value) {
    document.getElementById(id).textContent = value;
  }

  function onSectorAnalysis(msg) {
    const a = JSON.parse(msg.body);
    const verdictEl = document.getElementById('sector-subscription-verdict');

    if (!a.db || !a.memory) {
      verdictEl.textContent = 'waiting for both sides to report in...';
      verdictEl.style.color = '#555';
      return;
    }

    setCell('ss-db-time', a.dbQueryTimeMs);
    setCell('ss-mem-time', a.memoryQueryTimeMs);
    setCell('ss-db-count', a.db.targetCount);
    setCell('ss-mem-count', a.memory.targetCount);
    setCell('ss-start-delta', a.startTimeDeltaMs);
    setCell('ss-common', a.commonCount);
    setCell('ss-only-db', a.onlyInDb.length);
    setCell('ss-only-mem', a.onlyInMemory.length);

    const faster = a.dbQueryTimeMs < a.memoryQueryTimeMs ? 'DB' : 'Memory';
    const dbT = a.dbQueryTimeMs || 0.001;
    const memT = a.memoryQueryTimeMs || 0.001;
    const ratio = a.dbQueryTimeMs < a.memoryQueryTimeMs ? memT / dbT : dbT / memT;
    verdictEl.textContent = `${faster} is ${ratio.toFixed(2)}x faster on this sector - `
      + (a.matched ? 'target sets match' : `MISMATCH: ${a.onlyInDb.length} only in db, ${a.onlyInMemory.length} only in memory`);
    verdictEl.style.color = a.matched ? (faster === 'DB' ? '#1f77b4' : '#d62728') : '#e63946';
  }
})();
