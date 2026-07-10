(function () {
  const map = L.map('map').setView([38.5, 15], 6);
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    attribution: '&copy; OpenStreetMap contributors',
  }).addTo(map);

  const layers = {
    db: L.layerGroup().addTo(map),
    memory: L.layerGroup(),
  };
  const markers = { db: new Map(), memory: new Map() };
  const counts = { db: 0, memory: 0 };
  const msgCounters = { db: 0, memory: 0 };

  let activeArch = 'db';

  document.querySelectorAll('input[name="arch"]').forEach((radio) => {
    radio.addEventListener('change', (e) => {
      if (!e.target.checked) return;
      map.removeLayer(layers[activeArch]);
      activeArch = e.target.value;
      map.addLayer(layers[activeArch]);
    });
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
      marker.on('click', () => showDetails(track));
      marker.addTo(layer);
      map_.set(track.shipId, marker);
      counts[arch] = map_.size;
      document.getElementById(arch + '-count').textContent = counts[arch];
    } else {
      marker.setLatLng([track.latitude, track.longitude]);
    }
    marker._track = track;
  }

  function showDetails(track) {
    document.getElementById('selected-details').textContent = JSON.stringify(track, null, 2);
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
    const bounds = map.getBounds();
    const url = new URL(serviceUrlFor(activeArch) + '/tracks/in-area');
    url.searchParams.set('minLat', bounds.getSouth());
    url.searchParams.set('minLon', bounds.getWest());
    url.searchParams.set('maxLat', bounds.getNorth());
    url.searchParams.set('maxLon', bounds.getEast());
    try {
      const res = await fetch(url);
      const tracks = await res.json();
      document.getElementById('search-results').textContent = tracks.length + ' vessel(s) in view';
      tracks.forEach((t) => upsertMarker(activeArch, t));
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
})();
