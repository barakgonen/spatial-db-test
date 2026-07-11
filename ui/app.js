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
    stompClient.subscribe('/topic/camera-fov-analysis', onCameraFovAnalysis);
  };
  stompClient.activate();

  setInterval(() => {
    document.getElementById('db-rate').textContent = msgCounters.db;
    document.getElementById('memory-rate').textContent = msgCounters.memory;
    msgCounters.db = 0;
    msgCounters.memory = 0;
  }, 1000);

  // --- Write/query operations per sec, per architecture: polls each backend's own
  // /actuator/prometheus (already CORS-open) and diffs the store.write.operations /
  // store.query.operations counters between polls to get a live rate, mirroring what the
  // "Write/Query Operations" Grafana panels show, without needing to leave the app. ---
  function sumPrometheusCounter(text, metricName) {
    let sum = 0;
    let found = false;
    for (const line of text.split('\n')) {
      if (line.startsWith(metricName + '{') || line.startsWith(metricName + ' ')) {
        const match = line.match(/\s([0-9.eE+-]+)\s*$/);
        if (match) {
          sum += parseFloat(match[1]);
          found = true;
        }
      }
    }
    return found ? sum : null;
  }

  const opsRateState = { db: { write: null, query: null, t: null }, memory: { write: null, query: null, t: null } };

  async function pollOpsRate(arch, baseUrl) {
    try {
      const text = await (await fetch(baseUrl + '/actuator/prometheus')).text();
      const write = sumPrometheusCounter(text, 'store_write_operations_total');
      const query = sumPrometheusCounter(text, 'store_query_operations_total');
      const now = Date.now();
      const prev = opsRateState[arch];
      if (prev.t != null && write != null && query != null) {
        const dtSec = (now - prev.t) / 1000;
        if (dtSec > 0) {
          document.getElementById(arch + '-write-rate').textContent = Math.max(0, (write - prev.write) / dtSec).toFixed(1);
          document.getElementById(arch + '-query-rate').textContent = Math.max(0, (query - prev.query) / dtSec).toFixed(1);
        }
      }
      opsRateState[arch] = { write, query, t: now };
    } catch (e) {
      // service not reachable this round; leave last known values on screen
    }
  }

  setInterval(() => {
    pollOpsRate('db', CONFIG.dbServiceUrl);
    pollOpsRate('memory', CONFIG.memoryServiceUrl);
  }, 3000);

  // --- Benchmark control: one vessel-count + rate workload per radar zone, so different
  // radars can be exercised at different reporting rates within the same run. Every defined
  // radar zone is included by default; the trash icon excludes a zone from THIS benchmark
  // without deleting the zone itself, and the "+ Add to benchmark" control re-includes it. ---
  const benchmarkZoneInputs = new Map(); // zoneName -> {vesselCount, rate}, preserved across row re-renders
  const excludedBenchmarkZones = new Set(); // zoneName -> excluded from the benchmark workload (zone still exists)

  function renderBenchmarkZoneRows() {
    const container = document.getElementById('benchmark-zone-rows');
    const hint = document.getElementById('benchmark-no-zones-hint');
    const startBtn = document.getElementById('start-btn');
    const addRow = document.getElementById('benchmark-add-zone-row');
    const addSelect = document.getElementById('benchmark-add-zone-select');

    const allZoneNames = Array.from(radarZones.keys());
    Array.from(excludedBenchmarkZones).forEach((n) => {
      if (!radarZones.has(n)) excludedBenchmarkZones.delete(n);
    });
    const includedNames = allZoneNames.filter((n) => !excludedBenchmarkZones.has(n));
    const excludedNames = allZoneNames.filter((n) => excludedBenchmarkZones.has(n));

    container.querySelectorAll('.benchmark-zone-row').forEach((row) => {
      benchmarkZoneInputs.set(row.dataset.zoneName, {
        vesselCount: row.querySelector('.bz-vessel-count').value,
        rate: row.querySelector('.bz-rate').value,
      });
    });

    container.innerHTML = '';
    includedNames.forEach((name) => {
      const saved = benchmarkZoneInputs.get(name) || { vesselCount: 20, rate: 1 };
      const row = document.createElement('div');
      row.className = 'benchmark-zone-row entity-card';
      row.dataset.zoneName = name;
      row.innerHTML = `
        <div class="entity-card-header">
          <button type="button" class="entity-collapse-toggle" aria-label="Toggle details">&#9662;</button>
          <strong>${name}</strong>
          <button type="button" class="remove-entity-btn" title="Remove from this benchmark" aria-label="Remove from benchmark">&#128465;</button>
        </div>
        <div class="entity-card-body">
          <label>Vessels <input type="number" class="bz-vessel-count" value="${saved.vesselCount}" min="1" /></label>
          <label>Rate (updates/sec/vessel) <input type="number" step="0.1" class="bz-rate" value="${saved.rate}" min="0.1" /></label>
        </div>
      `;
      container.appendChild(row);
    });

    hint.style.display = allZoneNames.length ? 'none' : 'block';
    startBtn.disabled = includedNames.length === 0;

    if (excludedNames.length > 0) {
      addRow.hidden = false;
      addSelect.innerHTML = excludedNames.map((n) => `<option value="${n}">${n}</option>`).join('');
    } else {
      addRow.hidden = true;
    }
  }
  // Note: radarZones (declared further down, in the Radar Zones section) is only read
  // inside this function, which is first invoked later (from event handlers/promise
  // callbacks) - by then the whole script has finished its synchronous top-level init.

  document.getElementById('benchmark-zone-rows').addEventListener('click', (e) => {
    const row = e.target.closest('.benchmark-zone-row');
    if (!row) return;
    if (e.target.classList.contains('entity-collapse-toggle')) {
      const body = row.querySelector('.entity-card-body');
      body.classList.toggle('collapsed');
      e.target.innerHTML = body.classList.contains('collapsed') ? '&#9656;' : '&#9662;';
      return;
    }
    if (e.target.classList.contains('remove-entity-btn')) {
      excludedBenchmarkZones.add(row.dataset.zoneName);
      renderBenchmarkZoneRows();
    }
  });

  document.getElementById('benchmark-add-zone-btn').addEventListener('click', () => {
    const select = document.getElementById('benchmark-add-zone-select');
    if (!select.value) return;
    excludedBenchmarkZones.delete(select.value);
    renderBenchmarkZoneRows();
  });

  function updateBenchmarkStatusDisplay(status) {
    document.getElementById('benchmark-status').textContent = JSON.stringify(status, null, 2);
    const wrap = document.getElementById('benchmark-progress-wrap');
    const fill = document.getElementById('benchmark-progress-fill');
    const label = document.getElementById('benchmark-progress-label');
    if (status && status.running) {
      wrap.hidden = false;
      const pct = Math.max(0, Math.min(100, Math.round(status.progressPercent)));
      fill.style.width = pct + '%';
      label.textContent = `${pct}% (${status.elapsedSec}s / ${status.config.totalDurationSec}s)`;
    } else {
      wrap.hidden = true;
      fill.style.width = '0%';
    }
  }

  const form = document.getElementById('benchmark-form');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(form).entries());
    const radarZoneWorkloads = Array.from(document.querySelectorAll('#benchmark-zone-rows .benchmark-zone-row')).map((row) => ({
      zoneName: row.dataset.zoneName,
      vesselCount: Number(row.querySelector('.bz-vessel-count').value),
      updateRatePerSecPerVessel: Number(row.querySelector('.bz-rate').value),
    }));
    if (radarZoneWorkloads.length === 0) {
      alert('Define at least one radar zone first.');
      return;
    }
    const body = {
      name: data.name,
      radarZoneWorkloads,
      burstDurationSec: Number(data.burstDurationSec),
      burstIntervalSec: Number(data.burstIntervalSec),
      totalDurationSec: Number(data.totalDurationSec),
    };
    const res = await fetch(CONFIG.replayGeneratorUrl + '/benchmarks/start', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (!res.ok) {
      alert('Failed to start simulation: ' + (await res.text()));
      return;
    }
    updateBenchmarkStatusDisplay(await res.json());
  });

  // Export/import the simulation settings form: name, burst timing, and each included zone's
  // vessel count + rate. Each workload embeds its zone's full geometry (not just the name) so
  // that importing into an environment where that radar zone doesn't exist yet can create it -
  // same "load it if missing" behavior as camera import. A simulation is built of radars AND
  // cameras, so both are captured here, not just the radar-zone workload/burst settings.
  document.getElementById('sim-export-btn').addEventListener('click', async () => {
    const rows = Array.from(document.querySelectorAll('#benchmark-zone-rows .benchmark-zone-row'));
    const workloads = rows.map((row) => {
      const zoneName = row.dataset.zoneName;
      const zoneEntry = radarZones.get(zoneName);
      return {
        zone: zoneEntry ? zoneEntry.config : { name: zoneName },
        vesselCount: Number(row.querySelector('.bz-vessel-count').value),
        updateRatePerSecPerVessel: Number(row.querySelector('.bz-rate').value),
      };
    });

    let cameraConfigs = [];
    try {
      const res = await fetch(CONFIG.queryManagerUrl + '/camera-fov-subscription');
      if (res.ok) cameraConfigs = await res.json();
    } catch (err) {
      // query-manager not reachable; still export whatever radar/benchmark settings we have
    }

    if (workloads.length === 0 && cameraConfigs.length === 0) {
      alert('No radar zones included in the simulation and no cameras defined - nothing to export.');
      return;
    }

    const data = Object.fromEntries(new FormData(form).entries());
    const exportObj = {
      name: data.name,
      burstDurationSec: Number(data.burstDurationSec),
      burstIntervalSec: Number(data.burstIntervalSec),
      totalDurationSec: Number(data.totalDurationSec),
      workloads,
      cameras: cameraConfigs,
    };
    const blob = new Blob([JSON.stringify(exportObj, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'simulation-settings.json';
    a.click();
    URL.revokeObjectURL(url);
  });

  const simImportBtn = document.getElementById('sim-import-btn');
  const simImportFile = document.getElementById('sim-import-file');
  simImportBtn.addEventListener('click', () => simImportFile.click());
  simImportFile.addEventListener('change', async () => {
    const file = simImportFile.files[0];
    simImportFile.value = ''; // allow re-selecting the same file later
    if (!file) return;

    let imported;
    try {
      imported = JSON.parse(await file.text());
      if (!imported || !Array.isArray(imported.workloads)) throw new Error('expected an object with a "workloads" array');
    } catch (err) {
      alert('Failed to read simulation settings file: ' + err);
      return;
    }

    const failures = [];
    for (const w of imported.workloads) {
      const zoneName = w.zone && w.zone.name;
      if (!zoneName) {
        failures.push('a workload entry is missing zone.name');
        continue;
      }
      if (!radarZones.has(zoneName)) {
        try {
          const res = await fetch(CONFIG.replayGeneratorUrl + '/radar-zones', {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(w.zone),
          });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const saved = await res.json();
          const entry = drawRadarZone(saved);
          ensureZoneCard(saved.name, entry.color, saved);
        } catch (err) {
          failures.push(`${zoneName}: failed to create missing radar zone - ${err.message || err}`);
          continue;
        }
      }
      excludedBenchmarkZones.delete(zoneName);
    }

    renderBenchmarkZoneRows();

    // Apply vessel count/rate after the render, so it isn't clobbered by renderBenchmarkZoneRows'
    // own "preserve on-screen values" pass (which reads whatever was already in the DOM first).
    imported.workloads.forEach((w) => {
      const zoneName = w.zone && w.zone.name;
      if (!zoneName || !radarZones.has(zoneName)) return;
      const row = document.querySelector(`.benchmark-zone-row[data-zone-name="${CSS.escape(zoneName)}"]`);
      if (!row) return;
      row.querySelector('.bz-vessel-count').value = w.vesselCount;
      row.querySelector('.bz-rate').value = w.updateRatePerSecPerVessel;
    });

    if (imported.name != null) form.name.value = imported.name;
    if (imported.burstDurationSec != null) form.burstDurationSec.value = imported.burstDurationSec;
    if (imported.burstIntervalSec != null) form.burstIntervalSec.value = imported.burstIntervalSec;
    if (imported.totalDurationSec != null) form.totalDurationSec.value = imported.totalDurationSec;

    const importedCameras = Array.isArray(imported.cameras) ? imported.cameras : [];
    for (const camera of importedCameras) {
      if (!camera || !camera.name) {
        failures.push('a camera entry is missing name');
        continue;
      }
      try {
        const res = await fetch(CONFIG.queryManagerUrl + '/camera-fov-subscription', {
          method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(camera),
        });
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        removedCameraNames.delete(camera.name);
        const entry = drawCameraFov(camera);
        ensureCameraCard(camera.name, entry.color, camera.dynamic);
        updateQueryLogCameraOptions();
      } catch (err) {
        failures.push(`camera ${camera.name}: ${err.message || err}`);
      }
    }

    const totalItems = imported.workloads.length + importedCameras.length;
    if (failures.length > 0) {
      alert(`Imported ${totalItems - failures.length}/${totalItems} item(s) (radar zones + cameras). Failures:\n` + failures.join('\n'));
    } else {
      alert(`Imported simulation settings: ${imported.workloads.length} radar zone(s), ${importedCameras.length} camera(s).`);
    }
  });

  document.getElementById('stop-btn').addEventListener('click', async () => {
    const res = await fetch(CONFIG.replayGeneratorUrl + '/benchmarks/stop', { method: 'POST' });
    if (!res.ok) {
      alert('Failed to stop simulation: ' + (await res.text()));
      return;
    }
    updateBenchmarkStatusDisplay(await res.json());
  });

  setInterval(async () => {
    try {
      const res = await fetch(CONFIG.replayGeneratorUrl + '/benchmarks/status');
      if (!res.ok) return;
      updateBenchmarkStatusDisplay(await res.json());
    } catch (e) {
      // replay-generator not reachable yet; ignore
    }
  }, 2000);

  // --- Camera FOV: multiple named cameras, each an angular field of view (bearing+range cone
  // instead of a bounding box). Same per-name multi-subscription pattern as Radar Zones.
  function destinationPoint(lat, lon, bearingDeg, distanceKm) {
    const R = 6371;
    const brng = (bearingDeg * Math.PI) / 180;
    const lat1 = (lat * Math.PI) / 180;
    const lon1 = (lon * Math.PI) / 180;
    const angDist = distanceKm / R;
    const lat2 = Math.asin(Math.sin(lat1) * Math.cos(angDist) + Math.cos(lat1) * Math.sin(angDist) * Math.cos(brng));
    const lon2 = lon1 + Math.atan2(
      Math.sin(brng) * Math.sin(angDist) * Math.cos(lat1),
      Math.cos(angDist) - Math.sin(lat1) * Math.sin(lat2)
    );
    return [(lat2 * 180) / Math.PI, (((lon2 * 180) / Math.PI + 540) % 360) - 180];
  }

  const CAMERA_COLORS = ['#ffd60a', '#06d6a0', '#118ab2', '#ef476f', '#8338ec', '#fb5607'];
  const cameras = new Map(); // name -> { config, marker, polygon, color }
  let nextCameraColorIndex = 0;
  // Names the user explicitly removed - a late/in-flight analysis message for one of these
  // must not resurrect its card. Cleared when the name is (re-)added.
  const removedCameraNames = new Set();

  // Draws the marker+cone for a given course, without touching entry.config - used both by
  // drawCameraFov (the definitional draw) and by the live rotation redraw for dynamic cameras,
  // which must NOT overwrite the camera's stored starting courseDeg with the current live one.
  function drawCameraFovShape(entry, courseDeg) {
    if (entry.marker) map.removeLayer(entry.marker);
    if (entry.polygon) map.removeLayer(entry.polygon);
    const { cameraLat, cameraLon, halfAngleDeg, maxRangeKm, name } = entry.config;

    entry.marker = L.circleMarker([cameraLat, cameraLon], {
      radius: 7, color: '#1a1a2e', weight: 2, fillColor: entry.color, fillOpacity: 1,
    }).addTo(map).bindTooltip(name);

    const steps = 24;
    const arcPoints = [];
    for (let i = 0; i <= steps; i++) {
      const bearing = courseDeg - halfAngleDeg + (2 * halfAngleDeg * i) / steps;
      arcPoints.push(destinationPoint(cameraLat, cameraLon, bearing, maxRangeKm));
    }
    const polygonPoints = [[cameraLat, cameraLon], ...arcPoints, [cameraLat, cameraLon]];
    entry.polygon = L.polygon(polygonPoints, {
      color: entry.color, weight: 2, fillColor: entry.color, fillOpacity: 0.15,
    }).addTo(map);
  }

  function drawCameraFov(config, color) {
    let entry = cameras.get(config.name);
    if (!entry) {
      entry = { color: color || CAMERA_COLORS[nextCameraColorIndex++ % CAMERA_COLORS.length] };
    }
    entry.config = config;
    drawCameraFovShape(entry, config.courseDeg);
    cameras.set(config.name, entry);
    return entry;
  }

  // Rotates a dynamic camera's cone to its current live course, without changing the stored
  // starting courseDeg (that stays whatever was configured when the camera was created).
  function redrawCameraCone(name, courseDeg) {
    const entry = cameras.get(name);
    if (!entry) return;
    drawCameraFovShape(entry, courseDeg);
  }

  function removeCameraVisual(name) {
    const entry = cameras.get(name);
    if (!entry) return;
    if (entry.marker) map.removeLayer(entry.marker);
    if (entry.polygon) map.removeLayer(entry.polygon);
    cameras.delete(name);
  }

  function cameraCardId(name) {
    return 'camera-fov-card-' + name.replace(/[^a-zA-Z0-9_-]/g, '_');
  }

  function ensureCameraCard(name, color, dynamic) {
    const id = cameraCardId(name);
    let card = document.getElementById(id);
    if (!card) {
      card = document.createElement('div');
      card.className = 'entity-card';
      card.id = id;
      card.dataset.cameraName = name;
      card.innerHTML = `
        <div class="entity-card-header">
          <button type="button" class="entity-collapse-toggle" aria-label="Toggle details">&#9656;</button>
          <strong><span class="entity-swatch" style="background:${color || '#999'}"></span>${name} <span class="dynamic-badge" title="Rotates 1&deg;/sec clockwise" hidden>&#128260; dynamic</span> <span class="cf-event-badge" title="Latest query number">-</span></strong>
          <button type="button" class="remove-entity-btn" title="Remove camera" aria-label="Remove camera">&#128465;</button>
        </div>
        <div class="entity-card-body collapsed">
          <div class="cf-course-row" hidden>current course: <span class="cf-current-course">-</span></div>
          <div class="cf-query-meta">query <strong>#<span class="cf-event-id">-</span></strong> &middot; received <span class="cf-received-at">-</span></div>
          <table>
            <thead><tr><th></th><th>DB</th><th>Memory</th></tr></thead>
            <tbody>
              <tr><td>query time (ms)</td><td class="cf-db-time">-</td><td class="cf-mem-time">-</td></tr>
              <tr><td>target count</td><td class="cf-db-count">-</td><td class="cf-mem-count">-</td></tr>
            </tbody>
          </table>
          <div>start delta: <span class="cf-start-delta">-</span> ms | common: <span class="cf-common">-</span></div>
          <div class="cf-diff-row">
            <div class="cf-diff-col">
              <strong>Only in DB (<span class="cf-only-db-count">0</span>)</strong>
              <div class="cf-only-db-list">-</div>
            </div>
            <div class="cf-diff-col">
              <strong>Only in Memory (<span class="cf-only-mem-count">0</span>)</strong>
              <div class="cf-only-mem-list">-</div>
            </div>
          </div>
          <div class="entity-verdict">waiting for first comparison...</div>
        </div>
      `;
      document.getElementById('camera-fov-list').appendChild(card);
    }
    if (dynamic != null) {
      card.querySelector('.dynamic-badge').hidden = !dynamic;
      card.querySelector('.cf-course-row').hidden = !dynamic;
    }
    return card;
  }

  document.getElementById('camera-fov-list').addEventListener('click', async (e) => {
    const card = e.target.closest('.entity-card');
    if (!card) return;
    if (e.target.classList.contains('entity-collapse-toggle')) {
      const body = card.querySelector('.entity-card-body');
      body.classList.toggle('collapsed');
      e.target.innerHTML = body.classList.contains('collapsed') ? '&#9656;' : '&#9662;';
      return;
    }
    if (!e.target.classList.contains('remove-entity-btn')) return;
    const name = card.dataset.cameraName;
    removedCameraNames.add(name);
    let res;
    try {
      res = await fetch(CONFIG.queryManagerUrl + '/camera-fov-subscription/' + encodeURIComponent(name), { method: 'DELETE' });
    } catch (err) {
      removedCameraNames.delete(name);
      alert('Failed to remove camera: ' + err);
      return;
    }
    if (!res.ok) {
      removedCameraNames.delete(name);
      alert('Failed to remove camera: ' + res.status);
      return;
    }
    removeCameraVisual(name);
    card.remove();
  });

  let placingCamera = false;
  const placeCameraBtn = document.getElementById('place-camera-btn');
  placeCameraBtn.addEventListener('click', () => {
    placingCamera = !placingCamera;
    placeCameraBtn.classList.toggle('active', placingCamera);
    placeCameraBtn.textContent = placingCamera ? 'Click the map now...' : 'Click map to place camera';
  });

  const cameraForm = document.getElementById('camera-fov-form');
  const cameraAddToggleBtn = document.getElementById('camera-add-toggle-btn');
  const cameraCancelBtn = document.getElementById('camera-cancel-btn');
  cameraAddToggleBtn.addEventListener('click', () => {
    cameraForm.hidden = false;
    cameraAddToggleBtn.hidden = true;
  });
  cameraCancelBtn.addEventListener('click', () => {
    cameraForm.hidden = true;
    cameraAddToggleBtn.hidden = false;
    cameraForm.reset();
  });

  document.getElementById('camera-export-btn').addEventListener('click', async () => {
    try {
      const res = await fetch(CONFIG.queryManagerUrl + '/camera-fov-subscription');
      if (!res.ok) {
        alert('Failed to export cameras: ' + res.status);
        return;
      }
      const cameraConfigs = await res.json();
      if (cameraConfigs.length === 0) {
        alert('No cameras defined - nothing to export.');
        return;
      }
      const blob = new Blob([JSON.stringify(cameraConfigs, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'cameras.json';
      a.click();
      URL.revokeObjectURL(url);
    } catch (err) {
      alert('Failed to export cameras: ' + err);
    }
  });

  const cameraImportBtn = document.getElementById('camera-import-btn');
  const cameraImportFile = document.getElementById('camera-import-file');
  cameraImportBtn.addEventListener('click', () => cameraImportFile.click());
  cameraImportFile.addEventListener('change', async () => {
    const file = cameraImportFile.files[0];
    cameraImportFile.value = ''; // allow re-selecting the same file later
    if (!file) return;

    let cameraConfigs;
    try {
      cameraConfigs = JSON.parse(await file.text());
      if (!Array.isArray(cameraConfigs)) throw new Error('expected a JSON array of cameras');
    } catch (err) {
      alert('Failed to read cameras file: ' + err);
      return;
    }

    const results = await Promise.allSettled(cameraConfigs.map(async (camera) => {
      const res = await fetch(CONFIG.queryManagerUrl + '/camera-fov-subscription', {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(camera),
      });
      if (!res.ok) throw new Error(`${camera.name || '(unnamed)'}: HTTP ${res.status}`);
      return camera;
    }));
    const succeeded = results.filter((r) => r.status === 'fulfilled').map((r) => r.value);
    const failed = results.filter((r) => r.status === 'rejected').map((r) => r.reason.message || String(r.reason));

    succeeded.forEach((camera) => {
      removedCameraNames.delete(camera.name);
      const entry = drawCameraFov(camera);
      ensureCameraCard(camera.name, entry.color, camera.dynamic);
      updateQueryLogCameraOptions();
    });

    if (failed.length > 0) {
      alert(`Imported ${succeeded.length}/${cameraConfigs.length} camera(s). Failures:\n` + failed.join('\n'));
    } else {
      alert(`Imported ${succeeded.length} camera(s).`);
    }
  });

  map.on('click', (e) => {
    if (placingCamera) {
      cameraForm.cameraLat.value = e.latlng.lat.toFixed(4);
      cameraForm.cameraLon.value = e.latlng.lng.toFixed(4);
      placingCamera = false;
      placeCameraBtn.classList.remove('active');
      placeCameraBtn.textContent = 'Click map to place camera';
    } else if (placingRadar) {
      const radarForm = document.getElementById('radar-zone-form');
      radarForm.centerLat.value = e.latlng.lat.toFixed(4);
      radarForm.centerLon.value = e.latlng.lng.toFixed(4);
      placingRadar = false;
      placeRadarBtn.classList.remove('active');
      placeRadarBtn.textContent = 'Click map to place radar';
    }
  });

  cameraForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(cameraForm).entries());
    const config = {
      name: data.name,
      cameraLat: Number(data.cameraLat),
      cameraLon: Number(data.cameraLon),
      courseDeg: Number(data.courseDeg),
      halfAngleDeg: Number(data.halfAngleDeg),
      maxRangeKm: Number(data.maxRangeKm),
      intervalMillis: Number(data.intervalMillis),
      dynamic: cameraForm.dynamic.checked,
    };
    try {
      const res = await fetch(CONFIG.queryManagerUrl + '/camera-fov-subscription', {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(config),
      });
      if (!res.ok) {
        alert('Failed to add camera: ' + res.status);
        return;
      }
      removedCameraNames.delete(config.name);
      const entry = drawCameraFov(config);
      ensureCameraCard(config.name, entry.color, config.dynamic);
      updateQueryLogCameraOptions();
      cameraForm.hidden = true;
      cameraAddToggleBtn.hidden = false;
      // Reset so leftover state (esp. the Dynamic checkbox) doesn't silently carry over to
      // the next camera added in this session - a checkbox left checked is easy to miss.
      cameraForm.reset();
    } catch (err) {
      alert('Failed to add camera: ' + err);
    }
  });

  // Entity-diff lists can be long (dozens of shipIds) - cap what's rendered so a card can't
  // grow unboundedly; the count shown separately is always the true, uncapped total.
  const ENTITY_DIFF_DISPLAY_CAP = 20;
  function formatEntityDiffList(ids) {
    if (ids.length === 0) return 'none';
    const shown = ids.slice(0, ENTITY_DIFF_DISPLAY_CAP).join(', ');
    return ids.length > ENTITY_DIFF_DISPLAY_CAP ? `${shown}, +${ids.length - ENTITY_DIFF_DISPLAY_CAP} more` : shown;
  }

  // --- Query Log: every completed camera FOV comparison round, across all cameras, kept
  // client-side (capped) so it can be browsed live, filtered per camera, and exported as CSV.
  const queryLog = [];
  const QUERY_LOG_MAX = 1000;
  let queryLogCameraFilter = ''; // '' = all cameras
  const queryLogKnownCameras = new Set();

  function csvEscape(value) {
    const str = String(value);
    return /[",\r\n]/.test(str) ? '"' + str.replace(/"/g, '""') + '"' : str;
  }

  function queryLogFiltered() {
    return queryLogCameraFilter ? queryLog.filter((e) => e.cameraName === queryLogCameraFilter) : queryLog;
  }

  function updateQueryLogCameraOptions() {
    const select = document.getElementById('query-log-camera-filter');
    const names = new Set([...cameras.keys(), ...queryLogKnownCameras]);
    if (names.size === select.options.length - 1
        && [...names].every((n) => select.querySelector(`option[value="${CSS.escape(n)}"]`))) {
      return; // no change - avoid rebuilding (and losing focus/selection) on every single entry
    }
    const current = select.value;
    select.innerHTML = '<option value="">All cameras</option>'
      + [...names].sort().map((n) => `<option value="${n}">${n}</option>`).join('');
    select.value = names.has(current) ? current : '';
    queryLogCameraFilter = select.value;
  }

  function updateQueryLogSuccessRate() {
    const relevant = queryLogFiltered();
    const el = document.getElementById('query-log-success-rate');
    if (relevant.length === 0) {
      el.textContent = 'Success rate: no data yet';
      return;
    }
    const matched = relevant.filter((e) => e.matched).length;
    const pct = ((matched / relevant.length) * 100).toFixed(1);
    const label = queryLogCameraFilter ? ` for ${queryLogCameraFilter}` : ' across all cameras';
    el.textContent = `Success rate${label}: ${pct}% (${matched}/${relevant.length} matched)`;
  }

  function buildQueryLogRow(entry) {
    const row = document.createElement('tr');
    if (!entry.matched) row.className = 'ql-mismatch';
    const onlyDbText = entry.onlyInDb.length ? entry.onlyInDb.join(', ') : '-';
    const onlyMemText = entry.onlyInMemory.length ? entry.onlyInMemory.join(', ') : '-';
    row.innerHTML = `
      <td>${entry.receivedAtLocal}</td>
      <td>${entry.cameraName}</td>
      <td>${entry.eventId}</td>
      <td>${entry.dbQueryTimeMs}</td>
      <td>${entry.memoryQueryTimeMs}</td>
      <td>${entry.dbTargetCount}</td>
      <td>${entry.memTargetCount}</td>
      <td>${entry.commonCount}</td>
      <td class="ql-only" title="${onlyDbText.replace(/"/g, '&quot;')}">${onlyDbText}</td>
      <td class="ql-only" title="${onlyMemText.replace(/"/g, '&quot;')}">${onlyMemText}</td>
      <td>${entry.matched ? '&#10003;' : '&#10007;'}</td>
    `;
    return row;
  }

  function renderQueryLogTable() {
    const tbody = document.getElementById('query-log-tbody');
    tbody.innerHTML = '';
    const frag = document.createDocumentFragment();
    queryLogFiltered().forEach((entry) => frag.appendChild(buildQueryLogRow(entry)));
    tbody.appendChild(frag);
    updateQueryLogSuccessRate();
  }

  document.getElementById('query-log-camera-filter').addEventListener('change', (e) => {
    queryLogCameraFilter = e.target.value;
    renderQueryLogTable();
  });

  function recordQueryLogEntry(a, receivedAt) {
    const entry = {
      receivedAtIso: receivedAt.toISOString(),
      receivedAtLocal: receivedAt.toLocaleTimeString(),
      cameraName: a.cameraName,
      eventId: a.eventId,
      dbQueryTimeMs: a.dbQueryTimeMs,
      memoryQueryTimeMs: a.memoryQueryTimeMs,
      dbTargetCount: a.db.targetCount,
      memTargetCount: a.memory.targetCount,
      startTimeDeltaMs: a.startTimeDeltaMs,
      commonCount: a.commonCount,
      onlyInDb: a.onlyInDb,
      onlyInMemory: a.onlyInMemory,
      matched: a.matched,
    };
    queryLog.unshift(entry);
    if (queryLog.length > QUERY_LOG_MAX) queryLog.length = QUERY_LOG_MAX;

    if (!queryLogKnownCameras.has(entry.cameraName)) {
      queryLogKnownCameras.add(entry.cameraName);
      updateQueryLogCameraOptions();
    }

    if (!queryLogCameraFilter || queryLogCameraFilter === entry.cameraName) {
      const tbody = document.getElementById('query-log-tbody');
      tbody.insertBefore(buildQueryLogRow(entry), tbody.firstChild);
      const maxRows = queryLogCameraFilter ? Infinity : QUERY_LOG_MAX; // filtered view is already <= QUERY_LOG_MAX
      while (tbody.children.length > maxRows) {
        tbody.removeChild(tbody.lastChild);
      }
    }
    updateQueryLogSuccessRate();
  }

  document.getElementById('query-log-export-btn').addEventListener('click', () => {
    const relevant = queryLogFiltered();
    if (relevant.length === 0) {
      alert('No query log entries yet - nothing to export.');
      return;
    }
    const header = ['receivedAt', 'camera', 'eventId', 'dbQueryTimeMs', 'memoryQueryTimeMs',
      'dbTargetCount', 'memTargetCount', 'startTimeDeltaMs', 'commonCount', 'onlyInDb', 'onlyInMemory', 'matched'];
    const rows = relevant.map((e) => [
      e.receivedAtIso, e.cameraName, e.eventId, e.dbQueryTimeMs, e.memoryQueryTimeMs,
      e.dbTargetCount, e.memTargetCount, e.startTimeDeltaMs, e.commonCount,
      e.onlyInDb.join(';'), e.onlyInMemory.join(';'), e.matched,
    ]);
    const csv = [header, ...rows].map((row) => row.map(csvEscape).join(',')).join('\r\n');
    const blob = new Blob([csv], { type: 'text/csv' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = queryLogCameraFilter ? `query-log-${queryLogCameraFilter}.csv` : 'query-log.csv';
    a.click();
    URL.revokeObjectURL(url);
  });

  document.getElementById('query-log-clear-btn').addEventListener('click', () => {
    queryLog.length = 0;
    document.getElementById('query-log-tbody').innerHTML = '';
    updateQueryLogSuccessRate();
  });

  function onCameraFovAnalysis(msg) {
    const a = JSON.parse(msg.body);
    if (removedCameraNames.has(a.cameraName)) return; // stray message for a camera we just removed
    const existing = cameras.get(a.cameraName);
    // Dynamic status comes from local state now - CameraFovResultMessage is flat (no nested
    // config) since db-service/memory-service only ever see what a query-manager event carried.
    const dynamic = !!(existing && existing.config && existing.config.dynamic);
    const card = ensureCameraCard(a.cameraName, existing && existing.color, dynamic);

    const receivedAt = new Date();
    card.querySelector('.cf-event-badge').textContent = '#' + a.eventId;
    card.querySelector('.cf-event-id').textContent = a.eventId;
    card.querySelector('.cf-received-at').textContent = receivedAt.toLocaleTimeString();

    if (dynamic) {
      const liveCourse = a.db ? a.db.effectiveCourseDeg : (a.memory ? a.memory.effectiveCourseDeg : null);
      if (liveCourse != null) {
        redrawCameraCone(a.cameraName, liveCourse);
        card.querySelector('.cf-current-course').textContent = liveCourse.toFixed(1) + '°';
      }
    }

    if (!a.db || !a.memory) {
      card.querySelector('.entity-verdict').textContent = 'waiting for both sides to report in...';
      card.querySelector('.entity-verdict').style.color = '#555';
      return;
    }

    card.querySelector('.cf-db-time').textContent = a.dbQueryTimeMs;
    card.querySelector('.cf-mem-time').textContent = a.memoryQueryTimeMs;
    card.querySelector('.cf-db-count').textContent = a.db.targetCount;
    card.querySelector('.cf-mem-count').textContent = a.memory.targetCount;
    card.querySelector('.cf-start-delta').textContent = a.startTimeDeltaMs;
    card.querySelector('.cf-common').textContent = a.commonCount;
    card.querySelector('.cf-only-db-count').textContent = a.onlyInDb.length;
    card.querySelector('.cf-only-mem-count').textContent = a.onlyInMemory.length;
    card.querySelector('.cf-only-db-list').textContent = formatEntityDiffList(a.onlyInDb);
    card.querySelector('.cf-only-mem-list').textContent = formatEntityDiffList(a.onlyInMemory);
    recordQueryLogEntry(a, receivedAt);

    const faster = a.dbQueryTimeMs < a.memoryQueryTimeMs ? 'DB' : 'Memory';
    // Floor at 0.5ms: both sides often round to 0ms for fast in-memory-scale queries,
    // and dividing by a near-zero value produces meaningless "50000x faster" ratios.
    const dbT = Math.max(a.dbQueryTimeMs, 0.5);
    const memT = Math.max(a.memoryQueryTimeMs, 0.5);
    const ratio = a.dbQueryTimeMs < a.memoryQueryTimeMs ? memT / dbT : dbT / memT;
    const verdictEl = card.querySelector('.entity-verdict');
    verdictEl.textContent = `${faster} is ${ratio.toFixed(2)}x faster - `
      + (a.matched ? 'target sets match' : `MISMATCH: ${a.onlyInDb.length} only in db, ${a.onlyInMemory.length} only in memory`);
    verdictEl.style.color = a.matched ? (faster === 'DB' ? '#1f77b4' : '#d62728') : '#e63946';
  }

  // Pick up any cameras already defined (e.g. from before a page reload).
  fetch(CONFIG.queryManagerUrl + '/camera-fov-subscription')
    .then((res) => res.json())
    .then((configs) => {
      configs.forEach((config) => {
        const entry = drawCameraFov(config);
        ensureCameraCard(config.name, entry.color, config.dynamic);
        updateQueryLogCameraOptions();
      });
    })
    .catch(() => { /* db-service not reachable yet; ignore */ });

  // --- Radar Zones: multiple named coverage circles, owned by replay-generator. Purely a
  // traffic-generation confinement (vessels spawn/roam inside the circle) - radar zones do not
  // query either backend. That comparison lives entirely in Camera FOV.
  const RADAR_COLORS = ['#e63946', '#2a9d8f', '#457b9d', '#f4a261', '#9b5de5', '#00b4d8'];
  const radarZones = new Map(); // name -> { config, circleMax, color }
  let nextRadarColorIndex = 0;

  function drawRadarZone(config, color) {
    let entry = radarZones.get(config.name);
    if (entry) {
      if (entry.circleMax) map.removeLayer(entry.circleMax);
    } else {
      entry = { color: color || RADAR_COLORS[nextRadarColorIndex++ % RADAR_COLORS.length] };
    }
    entry.config = config;
    entry.circleMax = L.circle([config.centerLat, config.centerLon], {
      radius: config.maxRangeKm * 1000, color: entry.color, weight: 2, fillOpacity: 0.08,
    }).addTo(map).bindTooltip(config.name);
    radarZones.set(config.name, entry);
    return entry;
  }

  function removeRadarZoneVisual(name) {
    const entry = radarZones.get(name);
    if (!entry) return;
    if (entry.circleMax) map.removeLayer(entry.circleMax);
    radarZones.delete(name);
  }

  function zoneCardId(name) {
    return 'radar-zone-card-' + name.replace(/[^a-zA-Z0-9_-]/g, '_');
  }

  function ensureZoneCard(name, color, config) {
    const id = zoneCardId(name);
    let card = document.getElementById(id);
    if (!card) {
      card = document.createElement('div');
      card.className = 'entity-card';
      card.id = id;
      card.dataset.zoneName = name;
      card.innerHTML = `
        <div class="entity-card-header">
          <button type="button" class="entity-collapse-toggle" aria-label="Toggle details">&#9656;</button>
          <strong><span class="entity-swatch" style="background:${color || '#999'}"></span>${name}</strong>
          <button type="button" class="remove-entity-btn" title="Remove radar zone" aria-label="Remove radar zone">&#128465;</button>
        </div>
        <div class="entity-card-body collapsed">
          <div class="rz-summary">-</div>
        </div>
      `;
      document.getElementById('radar-zone-list').appendChild(card);
    }
    if (config) {
      card.querySelector('.rz-summary').textContent =
        `Center: (${config.centerLat.toFixed(4)}, ${config.centerLon.toFixed(4)})  |  Max range: ${config.maxRangeKm} km`;
    }
    return card;
  }

  document.getElementById('radar-zone-list').addEventListener('click', async (e) => {
    const card = e.target.closest('.entity-card');
    if (!card) return;
    if (e.target.classList.contains('entity-collapse-toggle')) {
      const body = card.querySelector('.entity-card-body');
      body.classList.toggle('collapsed');
      e.target.innerHTML = body.classList.contains('collapsed') ? '&#9656;' : '&#9662;';
      return;
    }
    if (!e.target.classList.contains('remove-entity-btn')) return;
    const name = card.dataset.zoneName;
    let res;
    try {
      res = await fetch(CONFIG.replayGeneratorUrl + '/radar-zones/' + encodeURIComponent(name), { method: 'DELETE' });
    } catch (err) {
      alert('Failed to remove radar zone: ' + err);
      return;
    }
    if (!res.ok) {
      alert('Failed to remove radar zone: ' + res.status);
      return;
    }
    removeRadarZoneVisual(name);
    card.remove();
    benchmarkZoneInputs.delete(name);
    excludedBenchmarkZones.delete(name);
    renderBenchmarkZoneRows();
  });

  let placingRadar = false;
  const placeRadarBtn = document.getElementById('place-radar-btn');
  placeRadarBtn.addEventListener('click', () => {
    placingRadar = !placingRadar;
    placeRadarBtn.classList.toggle('active', placingRadar);
    placeRadarBtn.textContent = placingRadar ? 'Click the map now...' : 'Click map to place radar';
  });

  const radarForm = document.getElementById('radar-zone-form');
  const radarAddToggleBtn = document.getElementById('radar-add-toggle-btn');
  const radarCancelBtn = document.getElementById('radar-cancel-btn');
  radarAddToggleBtn.addEventListener('click', () => {
    radarForm.hidden = false;
    radarAddToggleBtn.hidden = true;
  });
  radarCancelBtn.addEventListener('click', () => {
    radarForm.hidden = true;
    radarAddToggleBtn.hidden = false;
    radarForm.reset();
  });

  document.getElementById('radar-export-btn').addEventListener('click', async () => {
    try {
      const res = await fetch(CONFIG.replayGeneratorUrl + '/radar-zones');
      if (!res.ok) {
        alert('Failed to export radar zones: ' + res.status);
        return;
      }
      const zones = await res.json();
      if (zones.length === 0) {
        alert('No radar zones defined - nothing to export.');
        return;
      }
      const blob = new Blob([JSON.stringify(zones, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'radar-zones.json';
      a.click();
      URL.revokeObjectURL(url);
    } catch (err) {
      alert('Failed to export radar zones: ' + err);
    }
  });

  const radarImportBtn = document.getElementById('radar-import-btn');
  const radarImportFile = document.getElementById('radar-import-file');
  radarImportBtn.addEventListener('click', () => radarImportFile.click());
  radarImportFile.addEventListener('change', async () => {
    const file = radarImportFile.files[0];
    radarImportFile.value = ''; // allow re-selecting the same file later
    if (!file) return;

    let zones;
    try {
      zones = JSON.parse(await file.text());
      if (!Array.isArray(zones)) throw new Error('expected a JSON array of radar zones');
    } catch (err) {
      alert('Failed to read radar zones file: ' + err);
      return;
    }

    const results = await Promise.allSettled(zones.map(async (zone) => {
      const res = await fetch(CONFIG.replayGeneratorUrl + '/radar-zones', {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(zone),
      });
      if (!res.ok) throw new Error(`${zone.name || '(unnamed)'}: HTTP ${res.status}`);
      return res.json();
    }));
    const succeeded = results.filter((r) => r.status === 'fulfilled').map((r) => r.value);
    const failed = results.filter((r) => r.status === 'rejected').map((r) => r.reason.message || String(r.reason));

    succeeded.forEach((saved) => {
      const entry = drawRadarZone(saved);
      ensureZoneCard(saved.name, entry.color, saved);
    });
    renderBenchmarkZoneRows();

    if (failed.length > 0) {
      alert(`Imported ${succeeded.length}/${zones.length} radar zone(s). Failures:\n` + failed.join('\n'));
    } else {
      alert(`Imported ${succeeded.length} radar zone(s).`);
    }
  });

  radarForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(radarForm).entries());
    const config = {
      name: data.name,
      centerLat: Number(data.centerLat),
      centerLon: Number(data.centerLon),
      maxRangeKm: Number(data.maxRangeKm),
    };
    try {
      const res = await fetch(CONFIG.replayGeneratorUrl + '/radar-zones', {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(config),
      });
      if (!res.ok) {
        alert('Failed to add radar zone: ' + res.status);
        return;
      }
      const entry = drawRadarZone(config);
      ensureZoneCard(config.name, entry.color, config);
      renderBenchmarkZoneRows();
      radarForm.hidden = true;
      radarAddToggleBtn.hidden = false;
    } catch (err) {
      alert('Failed to add radar zone: ' + err);
    }
  });

  // Pick up any zones already defined (e.g. from before a page reload).
  fetch(CONFIG.replayGeneratorUrl + '/radar-zones')
    .then((res) => res.json())
    .then((configs) => {
      configs.forEach((config) => {
        const entry = drawRadarZone(config);
        ensureZoneCard(config.name, entry.color, config);
      });
      renderBenchmarkZoneRows();
    })
    .catch(() => { /* replay-generator not reachable yet; ignore */ });
})();
