// Clean, consolidated client script for all pages

// -------- Shared state --------
let trips = [];
let persons = [];
let selectedPersonIds = new Set();
let homeMap;
let homeLayers = new Map(); // tripId -> { markers: [], polyline, visible }

document.addEventListener('DOMContentLoaded', () => {
  if (document.getElementById('home-map')) initHomePage();
  if (document.getElementById('manage-list')) initManagePage();
  if (document.getElementById('add-trip-form')) initAddTripPage();
  if (document.getElementById('trip-map')) initTripDetailsPage();
  if (document.getElementById('places-list')) initEditTripPage();
  if (document.getElementById('people-admin')) initPeoplePage();
});

// -------- API helpers --------
// tiny HTTP helper to DRY up fetch calls
async function http(url, opts = {}) {
  const { method = 'GET', json, form, headers = {}, expect = 'json' } = opts;
  const init = { method, headers: { ...headers } };
  if (json !== undefined) {
    init.headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(json);
  } else if (form !== undefined) {
    init.headers['Content-Type'] = 'application/x-www-form-urlencoded';
    init.body = new URLSearchParams(form).toString();
  }
  const res = await fetch(url, init);
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return expect === 'text' ? res.text() : res.json();
}

async function refreshTrips() { trips = await http('/api/trips'); return trips; }
async function refreshPersons() { persons = await http('/api/persons'); return persons; }
async function createTrip(name, color) { return await http('/api/trips', { method: 'POST', form: { name, color } }); }
async function addPlace(tripId, name, lat, lng) { await http(`/api/trips/${tripId}/places`, { method: 'POST', form: { name, lat, lng } }); }
async function updateTrip(tripId, fields) { await http(`/api/trips/${tripId}/update`, { method: 'POST', form: fields }); }
async function deleteTrip(tripId) { await http(`/api/trips/${tripId}`, { method: 'DELETE' }); }

// Persons API helpers
async function createPersonAPI(name, color) { return await http('/api/persons', { method: 'POST', form: { name, color } }); }
async function updatePersonAPI(id, name, color) {
  const form = {}; if (name != null) form.name = name; if (color != null) form.color = color;
  return await http(`/api/persons/${id}/update`, { method: 'POST', form });
}
async function deletePersonAPI(id) { await http(`/api/persons/${id}`, { method: 'DELETE' }); }

// -------- Home page --------
async function initHomePage() {
  // Requires Leaflet CSS and JS to be included by the page
  homeMap = L.map('home-map').setView([20, 0], 2);
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '&copy; OpenStreetMap contributors' }).addTo(homeMap);
  await Promise.all([refreshTrips(), refreshPersons()]);
  renderPeopleFilters();
  renderHome();
}

function renderHome() {
  // Clear layers
  for (const v of homeLayers.values()) {
    v.markers.forEach(m => { try { homeMap.removeLayer(m); } catch { /* ignore */ } });
    if (v.polyline) { try { homeMap.removeLayer(v.polyline); } catch { /* ignore */ } }
  }
  homeLayers.clear();

  const ul = document.getElementById('home-trip-list'); if (ul) ul.innerHTML = '';
  const detail = document.getElementById('trip-detail'); if (detail) detail.innerHTML = '';

  const filteredTrips = filterTripsByPeople(trips);
  for (const trip of filteredTrips) {
    const markers = [];
    for (const p of trip.places) {
      const marker = L.marker([p.lat, p.lng]).bindPopup(`<b>${escapeHtml(trip.name)}</b><br>${escapeHtml(p.name)}${p.note?'<br>'+escapeHtml(p.note):''}`);
      marker.addTo(homeMap);
      markers.push(marker);
    }
    let polyline = null;
    const color = tripColor(trip);
    if (trip.places.length >= 2) polyline = L.polyline(trip.places.map(p => [p.lat, p.lng]), { color, weight: 3 }).addTo(homeMap);
    homeLayers.set(trip.id, { markers, polyline, visible: true });

    if (ul) {
      const li = document.createElement('li');
      const cb = document.createElement('input'); cb.type = 'checkbox'; cb.checked = true; cb.addEventListener('change', () => toggleHomeTrip(trip.id, cb.checked));
      const sw = document.createElement('span'); sw.className = 'swatch'; sw.style.background = color;
      const name = document.createElement('a'); name.className = 'trip-name'; name.textContent = trip.name; name.href = `/trip.html?id=${trip.id}`;
      li.append(cb, sw, name);
      ul.appendChild(li);
    }
  }

  const pts = []; for (const t of filteredTrips) for (const p of t.places) pts.push([p.lat, p.lng]);
  if (pts.length) homeMap.fitBounds(L.latLngBounds(pts).pad(0.25));
}

// Toggle a trip's visibility on the Home map
function toggleHomeTrip(tripId, show) {
  const layer = homeLayers.get(tripId);
  if (!layer) return;
  for (const m of layer.markers) {
    try { show ? m.addTo(homeMap) : homeMap.removeLayer(m); } catch {}
  }
  if (layer.polyline) {
    try { show ? layer.polyline.addTo(homeMap) : homeMap.removeLayer(layer.polyline); } catch {}
  }
  layer.visible = !!show;
}

function filterTripsByPeople(allTrips) {
  if (!selectedPersonIds || selectedPersonIds.size === 0) return allTrips;
  return allTrips.filter(t => Array.isArray(t.personIds) && t.personIds.some(id => selectedPersonIds.has(id)));
}

function tripColor(trip) {
  // If trip has assigned persons, blend their colors; otherwise use trip.color
  if (Array.isArray(trip.personIds) && trip.personIds.length > 0) {
    const cols = trip.personIds.map(pid => (persons.find(p => p.id === pid) || {}).color).filter(Boolean);
    if (cols.length > 0) return blendHexColors(cols);
  }
  return trip.color || '#2563eb';
}

function renderPeopleFilters() {
  const host = document.getElementById('home-people');
  if (!host) return;
  host.innerHTML = '';

  const box = document.createElement('div'); box.className = 'multiselect';
  const btn = document.createElement('button'); btn.type = 'button'; btn.className = 'select-btn';
  const labelSpan = document.createElement('span');
  const caret = document.createElement('span'); caret.textContent = '▾'; caret.style.opacity = '0.7';
  btn.append(labelSpan, caret);
  const menu = document.createElement('div'); menu.className = 'select-menu'; menu.id = 'people-dropdown';

  function updateButtonLabel() {
    if (selectedPersonIds.size === 0) { labelSpan.textContent = 'All people'; return; }
    const names = persons.filter(p => selectedPersonIds.has(p.id)).map(p => p.name);
    if (names.length <= 2) labelSpan.textContent = names.join(', ');
    else labelSpan.textContent = `${names.length} selected`;
  }

  function buildMenu() {
    menu.innerHTML = '';
    const allRow = document.createElement('div'); allRow.className = 'select-item';
    const allCb = document.createElement('input'); allCb.type = 'checkbox'; allCb.id = 'person-all'; allCb.checked = selectedPersonIds.size === 0;
    const allSw = document.createElement('span'); allSw.className = 'swatch'; allSw.style.background = '#9ca3af';
    const allLabel = document.createElement('label'); allLabel.htmlFor = 'person-all'; allLabel.textContent = 'All';
    allCb.addEventListener('change', () => {
      if (allCb.checked) { selectedPersonIds.clear(); renderHome(); updateButtonLabel(); buildMenu(); }
    });
    allRow.append(allCb, allSw, allLabel); menu.appendChild(allRow);

    for (const p of persons) {
      const row = document.createElement('div'); row.className = 'select-item';
      const cb = document.createElement('input'); cb.type = 'checkbox'; cb.id = `person-${p.id}`; cb.checked = selectedPersonIds.has(p.id);
      const sw = document.createElement('span'); sw.className = 'swatch'; sw.style.background = p.color;
      const lbl = document.createElement('label'); lbl.htmlFor = cb.id; lbl.textContent = p.name;
      cb.addEventListener('change', () => {
        if (cb.checked) selectedPersonIds.add(p.id); else selectedPersonIds.delete(p.id);
        renderHome(); updateButtonLabel();
        const all = menu.querySelector('#person-all'); if (all) all.checked = selectedPersonIds.size === 0;
      });
      row.append(cb, sw, lbl); menu.appendChild(row);
    }
  }

  updateButtonLabel();
  buildMenu();
  btn.addEventListener('click', (e) => { e.stopPropagation(); menu.classList.toggle('open'); });
  document.addEventListener('click', (e) => { if (menu.classList.contains('open')) menu.classList.remove('open'); }, { once: false });

  box.append(btn, menu);
  host.appendChild(box);
}

// -------- People admin page --------
async function initPeoplePage() {
  await refreshPersons();
  const list = document.getElementById('people-admin-list');
  const nameIn = document.getElementById('person-name');
  const colorIn = document.getElementById('person-color');
  const addBtn = document.getElementById('add-person');

  function render() {
    list.innerHTML = '';
    for (const p of persons) {
      const row = document.createElement('div'); row.className = 'person-row';
      const sw = document.createElement('span'); sw.className = 'swatch'; sw.style.background = p.color;
      const name = document.createElement('input'); name.type = 'text'; name.value = p.name;
      const color = document.createElement('input'); color.type = 'color'; color.value = p.color;
      const save = document.createElement('button'); save.textContent = 'Save';
      const del = document.createElement('button'); del.textContent = 'Delete'; del.style.background = '#b91c1c';
      save.addEventListener('click', async () => {
        await updatePersonAPI(p.id, name.value.trim(), color.value);
        await refreshPersons(); render();
      });
      del.addEventListener('click', async () => {
        if (!confirm(`Delete ${p.name}?`)) return;
        await deletePersonAPI(p.id);
        await refreshPersons(); render();
      });
      row.append(sw, name, color, save, del);
      list.appendChild(row);
    }
  }

  if (addBtn) {
    addBtn.addEventListener('click', async () => {
      const name = (nameIn.value || '').trim();
      const color = colorIn.value;
      if (!name) { alert('Enter a name'); return; }
      await createPersonAPI(name, color);
      nameIn.value = '';
      await refreshPersons(); render();
    });
  }

  render();
}

// -------- Manage page (list only) --------
async function initManagePage() {
  await refreshTrips();
  const ul = document.getElementById('manage-list');
  for (const trip of trips) {
    const li = document.createElement('li');
    const sw = document.createElement('span'); sw.className = 'swatch'; sw.style.background = trip.color;
    const name = document.createElement('a'); name.className = 'trip-name'; name.textContent = trip.name; name.href = `/trip.html?id=${trip.id}`;
    const edit = document.createElement('a'); edit.textContent = 'Edit'; edit.className = 'nav-btn'; edit.href = `/edit-trip.html?id=${trip.id}`;
    const del = document.createElement('button'); del.textContent = 'Delete'; del.style.background = '#b91c1c'; del.addEventListener('click', async () => { if (confirm('Delete this trip?')) { await deleteTrip(trip.id); location.reload(); } });
    li.append(sw, name, edit, del);
    ul.appendChild(li);
  }
  const clearBtn = document.getElementById('clear-photos-btn');
  if (clearBtn) {
    clearBtn.addEventListener('click', async () => {
      if (!confirm('This will delete ALL photos and image files. Continue?')) return;
      const res = await fetch('/api/photos', { method: 'DELETE' });
      try { const data = await res.json(); alert(`Removed ${data.removed || 0} photos`); } catch { alert('Photos cleared'); }
      location.reload();
    });
  }
}

// -------- Add Trip page --------
async function initAddTripPage() {
  await refreshPersons();
  const qInput = document.getElementById('geocode-q');
  const resList = document.getElementById('geocode-results');
  const selectedList = document.getElementById('selected-places');
  const photoInput = document.getElementById('add-photo-input');
  const stagingRootAdd = document.getElementById('add-upload-staging');
  const bulkSelAdd = document.getElementById('add-bulk-place');
  const assignBtnAdd = document.getElementById('add-assign-selected');
  const selected = [];
  let stagedAdd = []; let lastClickedAdd = -1;

  async function geocode() {
    const q = qInput.value.trim();
    resList.innerHTML = '';
    if (!q) return;
    const url = `https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&q=${encodeURIComponent(q)}`;
    const res = await fetch(url, { headers: { 'Accept-Language': 'en' } });
    const data = await res.json();
    for (const item of data) {
      const li = document.createElement('li');
      const btn = document.createElement('button'); btn.textContent = item.display_name; btn.style.width = '100%'; btn.addEventListener('click', () => {
        selected.push({ name: item.display_name, lat: parseFloat(item.lat), lng: parseFloat(item.lon) });
        renderSelected();
      });
      li.appendChild(btn);
      resList.appendChild(li);
    }
  }
  document.getElementById('geocode-btn').addEventListener('click', geocode);
  qInput.addEventListener('keydown', (e) => { if (e.key === 'Enter') geocode(); });

  function renderSelected() {
    selectedList.innerHTML = '';
    // rebuild bulk select from selected destinations
    if (bulkSelAdd) {
      bulkSelAdd.innerHTML = '';
      const none = document.createElement('option'); none.value = ''; none.textContent = '— No Place —'; bulkSelAdd.appendChild(none);
      selected.forEach((p, idx) => { const opt = document.createElement('option'); opt.value = String(idx); opt.textContent = p.name; bulkSelAdd.appendChild(opt); });
    }
    selected.forEach((p, idx) => {
      const li = document.createElement('li'); li.textContent = p.name + ` (${p.lat.toFixed(4)}, ${p.lng.toFixed(4)}) `;
      const rm = document.createElement('button'); rm.textContent = 'Remove'; rm.addEventListener('click', () => { selected.splice(idx, 1); renderSelected(); });
      li.appendChild(rm); selectedList.appendChild(li);
    });
  }

  // Persons checkbox list
  const pplHost = document.getElementById('add-trip-people-list');
  if (pplHost) {
    pplHost.innerHTML = '';
    for (const p of persons) {
      const row = document.createElement('label'); row.style.display = 'flex'; row.style.alignItems = 'center'; row.style.gap = '8px';
      const cb = document.createElement('input'); cb.type = 'checkbox'; cb.dataset.pid = String(p.id);
      const sw = document.createElement('span'); sw.className = 'swatch'; sw.style.background = p.color;
      const name = document.createElement('span'); name.textContent = p.name;
      row.append(cb, sw, name); pplHost.appendChild(row);
    }
    const addBtn = document.getElementById('add-person-inline');
    if (addBtn) {
      addBtn.addEventListener('click', async () => {
        const nameEl = document.getElementById('add-person-name');
        const colorEl = document.getElementById('add-person-color');
        const name = nameEl.value.trim(); const color = colorEl.value;
        if (!name) { alert('Enter a name'); return; }
        await createPersonAPI(name, color);
        nameEl.value = '';
        await refreshPersons();
        // re-render people list
        pplHost.innerHTML = '';
        for (const p of persons) {
          const row = document.createElement('label'); row.style.display = 'flex'; row.style.alignItems = 'center'; row.style.gap = '8px';
          const cb = document.createElement('input'); cb.type = 'checkbox'; cb.dataset.pid = String(p.id);
          const sw = document.createElement('span'); sw.className = 'swatch'; sw.style.background = p.color;
          const nameSpan = document.createElement('span'); nameSpan.textContent = p.name;
          row.append(cb, sw, nameSpan); pplHost.appendChild(row);
        }
      });
    }
  }

  async function handleFilesAdd(files) {
    const arr = Array.from(files || []);
    if (!arr.length) return;
    stagedAdd = arr.map(f => ({ file: f, name: f.name, dataUrl: null, previewUrl: null, exifLat: null, exifLng: null, selectedIndex: null, selected: false, status: 'Staged' }));
    renderStagingAdd();
    for (let i = 0; i < stagedAdd.length; i++) {
      const item = stagedAdd[i];
      try {
        const original = await fileToDataUrl(item.file);
        item.dataUrl = original;
        item.previewUrl = await ensurePreviewDataUrl(item.file, original);
      } catch {}
  try { const exif = await exifr.parse(item.file, { gps: true, tiff: true, exif: true }); if (exif && exif.latitude != null && exif.longitude != null) { item.exifLat = exif.latitude; item.exifLng = exif.longitude; item.status = 'EXIF GPS'; } else { item.status = 'No EXIF'; } if (exif && (exif.DateTimeOriginal || exif.CreateDate)) { const d = exif.DateTimeOriginal || exif.CreateDate; if (d && d.getTime) item.takenAt = d.getTime(); } } catch { item.status = 'No EXIF'; }
      renderStagingAdd();
    }
  }
  if (photoInput) { photoInput.addEventListener('change', async (e) => { await handleFilesAdd(e.target.files || []); }); }
  if (stagingRootAdd) setupDragAndDrop(stagingRootAdd, handleFilesAdd);
  const upBtnAdd = document.getElementById('upload-photo-btn-add');
  if (upBtnAdd) upBtnAdd.addEventListener('click', () => photoInput && photoInput.click());
  if (assignBtnAdd && bulkSelAdd) assignBtnAdd.addEventListener('click', () => {
    const idx = bulkSelAdd.value === '' ? null : Number(bulkSelAdd.value);
    stagedAdd.filter(it => it.selected).forEach(it => { it.selectedIndex = idx; });
    renderStagingAdd();
  });

  function renderStagingAdd() {
    if (!stagingRootAdd) return;
    stagingRootAdd.innerHTML = '';
    if (!stagedAdd.length) { stagingRootAdd.innerHTML = '<div class="hint">No files staged.</div>'; return; }
    const table = document.createElement('table'); table.className = 'staging-list';
    const thead = document.createElement('thead'); thead.innerHTML = '<tr><th style="width:28px"></th><th style="width:68px">Preview</th><th>Name</th><th>EXIF</th><th>Destination</th><th>Status</th></tr>';
    const tbody = document.createElement('tbody'); table.appendChild(thead); table.appendChild(tbody);
    stagedAdd.forEach((item, idx) => {
      const tr = document.createElement('tr'); tr.className = 'staging-row' + (item.selected ? ' selected' : '');
      const tdSel = document.createElement('td'); const cb = document.createElement('input'); cb.type = 'checkbox'; cb.checked = !!item.selected; cb.addEventListener('click', (e) => { e.stopPropagation(); toggleSelectionAdd(idx, cb.checked, e.shiftKey); }); tdSel.appendChild(cb);
  const tdPrev = document.createElement('td'); const img = document.createElement('img'); img.className = 'thumb'; if (item.previewUrl || item.dataUrl) img.src = item.previewUrl || item.dataUrl; tdPrev.appendChild(img);
      const tdName = document.createElement('td'); tdName.textContent = item.name || item.file?.name || '';
      const tdExif = document.createElement('td'); tdExif.textContent = (item.exifLat != null && item.exifLng != null) ? `${item.exifLat.toFixed(4)}, ${item.exifLng.toFixed(4)}` : '—';
      const tdPlace = document.createElement('td'); const sel = document.createElement('select');
      sel.innerHTML = ''; const none = document.createElement('option'); none.value=''; none.textContent='— No Place —'; sel.appendChild(none);
      selected.forEach((p, i) => { const opt = document.createElement('option'); opt.value=String(i); opt.textContent=p.name; sel.appendChild(opt); });
      sel.value = item.selectedIndex == null ? '' : String(item.selectedIndex);
      sel.addEventListener('change', () => { item.selectedIndex = sel.value === '' ? null : Number(sel.value); });
      sel.addEventListener('mousedown', (e) => e.stopPropagation()); sel.addEventListener('click', (e) => e.stopPropagation()); tdPlace.addEventListener('click', (e) => e.stopPropagation());
      tdPlace.appendChild(sel);
      const tdStatus = document.createElement('td'); tdStatus.textContent = item.status || '';
      tr.addEventListener('click', (e) => { if (e.target && (e.target.closest('select') || e.target.closest('input'))) return; const targetChecked = !(!!item.selected); toggleSelectionAdd(idx, targetChecked, e.shiftKey); });
      tr.append(tdSel, tdPrev, tdName, tdExif, tdPlace, tdStatus); tbody.appendChild(tr);
    });
    stagingRootAdd.appendChild(table);
  }
  function toggleSelectionAdd(idx, checked, shift) { if (shift && lastClickedAdd >= 0) { const [s,e] = [Math.min(lastClickedAdd, idx), Math.max(lastClickedAdd, idx)]; for (let i=s;i<=e;i++) stagedAdd[i].selected = checked; } else { stagedAdd[idx].selected = checked; lastClickedAdd = idx; } renderStagingAdd(); }

  document.getElementById('create-trip-btn').addEventListener('click', async () => {
    const name = document.getElementById('trip-name').value.trim();
    if (!name) { alert('Please enter a trip name'); return; }
    const color = document.getElementById('trip-color').value;
    const budget = document.getElementById('trip-budget').value;
    const spent = document.getElementById('trip-spent').value;
    const startDate = document.getElementById('trip-start').value;
    const endDate = document.getElementById('trip-end').value;
    const rating = document.getElementById('trip-rating').value;
    const description = document.getElementById('trip-desc').value;

    try {
      const trip = await createTrip(name, color);
      // Update optional fields; ignore failures so flow continues
      try { await updateTrip(trip.id, { budget, spent, startDate, endDate, rating, description }); } catch {}
      // Add selected places (best-effort: continue on error)
      const tasks = selected.map(p => addPlace(trip.id, p.name, Number(p.lat), Number(p.lng)).catch(e => console.error('addPlace failed', e)));
      await Promise.all(tasks);
      // Assign selected people to trip (best-effort)
      if (pplHost) {
        const ids = Array.from(pplHost.querySelectorAll('input[type=checkbox]')).filter(cb => cb.checked).map(cb => cb.dataset.pid).join(',');
        if (ids) {
          try { await fetch(`/api/trips/${trip.id}/persons`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ personIds: ids }).toString() }); } catch {}
        }
      }
      // Upload staged photos (optional) using bulk rules
      if (stagedAdd.length) {
        await refreshTrips();
        const t2 = trips.find(t => t.id === trip.id) || { places: [] };
        const mapIdxToPlace = new Map();
        selected.forEach((p, idx) => {
          const match = (t2.places || []).find(pl => pl.name === p.name || (Math.abs(pl.lat - p.lat) < 1e-6 && Math.abs(pl.lng - p.lng) < 1e-6));
          if (match) mapIdxToPlace.set(idx, { id: match.id, lat: match.lat, lng: match.lng }); else mapIdxToPlace.set(idx, { id: null, lat: p.lat, lng: p.lng });
        });
        for (const item of stagedAdd) {
          try {
            if (!item.dataUrl && item.file) { try { item.dataUrl = await fileToDataUrl(item.file); } catch {} }
            let lat = item.exifLat, lng = item.exifLng; let placeId = null;
            if ((lat == null || lng == null) && item.selectedIndex != null) {
              const mp = mapIdxToPlace.get(item.selectedIndex); if (mp) { lat = mp.lat; lng = mp.lng; placeId = mp.id; }
            }
            if (!item.dataUrl || lat == null || lng == null) continue;
            const payload = { name: item.name || item.file?.name || 'photo', dataUrl: item.dataUrl, lat, lng }; if (placeId != null) payload.placeId = placeId; if (item.takenAt) payload.takenAt = item.takenAt;
            const res = await fetch(`/api/trips/${trip.id}/photos`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) });
            if (!res.ok) {
              let msg = '';
              try { const data = await res.json(); msg = data?.error || ''; } catch { try { msg = await res.text(); } catch {} }
              console.error('AddTrip upload failed', { status: res.status, msg });
            }
          } catch (e) { console.error('AddTrip upload error', e); }
        }
      }
    } catch (e) {
      console.error('Create Trip failed', e);
      alert('Failed to create trip. Please try again.');
    } finally {
      // Always return to Home page to avoid the user getting stuck on Add page
      window.location.href = '/index.html';
    }
  });
}

// -------- Trip details page --------
async function initTripDetailsPage() {
  await Promise.all([refreshTrips(), refreshPersons()]);
  const params = new URLSearchParams(location.search);
  const id = parseInt(params.get('id') || '0', 10);
  const trip = trips.find(t => t.id === id);
  if (!trip) { const t = document.getElementById('trip-title'); if (t) t.textContent = 'Trip not found'; return; }

  document.getElementById('trip-title').textContent = trip.name;
  document.getElementById('trip-budget').textContent = currency(trip.budget);
  document.getElementById('trip-spent').textContent = currency(trip.spent);
  document.getElementById('trip-dates').textContent = [trip.startDate, trip.endDate].filter(Boolean).join(' – ');
  const r = Math.max(0, Math.min(5, Number(trip.rating) || 0));
  document.getElementById('trip-rating').textContent = '★'.repeat(r) + '☆'.repeat(5 - r);
  document.getElementById('trip-desc').textContent = trip.description || '';

  const map = L.map('trip-map').setView([20, 0], 2);
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '&copy; OpenStreetMap contributors' }).addTo(map);
  for (const p of trip.places) {
    const marker = L.marker([p.lat, p.lng]);
    marker.addTo(map);
    marker.on('click', () => showPhotosForPlace(trip, p));
  }
  if (trip.places.length >= 2) L.polyline(trip.places.map(p => [p.lat, p.lng]), { color: trip.color, weight: 3 }).addTo(map);
  if (trip.places.length) map.fitBounds(L.latLngBounds(trip.places.map(p => [p.lat, p.lng])).pad(0.25));

  // Photos controls (sort/group)
  const photoControlsHost = document.getElementById('photo-controls');
  let sortSelect, groupCb, downloadSelBtn, downloadAllBtn;
  // simple per-trip preference storage
  const prefsKey = (id) => `trip:${id}:photoPrefs`;
  const loadPrefs = () => {
    try { const raw = localStorage.getItem(prefsKey(trip.id)); return raw ? JSON.parse(raw) : {}; } catch { return {}; }
  };
  const savePrefs = (prefs) => {
    try { localStorage.setItem(prefsKey(trip.id), JSON.stringify(prefs || {})); } catch {}
  };
  const prefs = loadPrefs();
  if (photoControlsHost) {
    sortSelect = document.createElement('select'); sortSelect.id = 'photo-sort-select';
    const opts = [
      ['date-newest', 'Date (newest)'],
      ['date-oldest', 'Date (oldest)'],
      ['added-newest', 'Added (newest)'],
      ['added-oldest', 'Added (oldest)'],
      ['name-az', 'Name (A→Z)'],
      ['name-za', 'Name (Z→A)'],
    ];
    for (const [v, t] of opts) { const o = document.createElement('option'); o.value=v; o.textContent=t; sortSelect.appendChild(o); }
    groupCb = document.createElement('input'); groupCb.type = 'checkbox'; groupCb.id = 'photo-group-by-place';
    const lbl = document.createElement('label'); lbl.textContent = 'Group by location'; lbl.htmlFor = groupCb.id; lbl.style.marginLeft='8px';
    downloadSelBtn = document.createElement('button'); downloadSelBtn.textContent = 'Download selected (0)'; downloadSelBtn.style.marginLeft = '12px'; downloadSelBtn.disabled = true;
    downloadAllBtn = document.createElement('button'); downloadAllBtn.textContent = 'Download all'; downloadAllBtn.style.marginLeft = '8px';
    photoControlsHost.append('Sort: ', sortSelect, ' ', groupCb, lbl, downloadSelBtn, downloadAllBtn);
  }

  function getDefaultSort() {
    const list = (trip.photos || []);
    return list.some(p => typeof p.takenAt === 'number') ? 'date-newest' : 'added-newest';
  }
  if (sortSelect) sortSelect.value = prefs.sort || getDefaultSort();
  if (groupCb) groupCb.checked = !!prefs.groupByPlace;

  const selectedIds = new Set(); let lastSelectedIndex = null;
  function updateDownloadBtn() { if (downloadSelBtn) { const n = selectedIds.size; downloadSelBtn.textContent = `Download selected (${n})`; downloadSelBtn.disabled = n === 0; } }
  function renderPhotos() {
    const opts = { sort: sortSelect ? sortSelect.value : 'added-newest', groupByPlace: groupCb ? groupCb.checked : false, selectedIds, lastSelectedIndexRef: { v: lastSelectedIndex }, onIndexSelected: (i) => { lastSelectedIndex = i; } };
    renderGalleryAdvanced(trip, (trip.photos || []), opts);
    updateDownloadBtn();
  }
  if (sortSelect) sortSelect.addEventListener('change', () => { savePrefs({ sort: sortSelect.value, groupByPlace: groupCb ? !!groupCb.checked : false }); renderPhotos(); });
  if (groupCb) groupCb.addEventListener('change', () => { savePrefs({ sort: sortSelect ? sortSelect.value : getDefaultSort(), groupByPlace: !!groupCb.checked }); renderPhotos(); });
  if (downloadSelBtn) downloadSelBtn.addEventListener('click', () => {
    if (selectedIds.size === 0) return;
    const ids = Array.from(selectedIds).join(',');
    const a = document.createElement('a'); a.href = `/api/trips/${trip.id}/photos/download?ids=${encodeURIComponent(ids)}`; a.target = '_blank'; a.rel = 'noopener'; document.body.appendChild(a); a.click(); a.remove();
  });
  if (downloadAllBtn) downloadAllBtn.addEventListener('click', () => {
    const a = document.createElement('a'); a.href = `/api/trips/${trip.id}/photos/download`; a.target = '_blank'; a.rel = 'noopener'; document.body.appendChild(a); a.click(); a.remove();
  });

  renderPhotos();

  const editLink = document.getElementById('edit-trip-link'); if (editLink) editLink.href = `/edit-trip.html?id=${trip.id}`;

  // Render people badges
  const ppl = document.getElementById('trip-people');
  if (ppl) {
    ppl.innerHTML = '';
    for (const pid of (trip.personIds || [])) {
      const person = persons.find(p => p.id === pid);
      if (!person) continue;
      const badge = document.createElement('span');
      badge.textContent = person.name;
      badge.style.background = person.color;
      badge.style.color = '#fff';
      badge.style.padding = '2px 8px';
      badge.style.borderRadius = '12px';
      ppl.appendChild(badge);
    }
  }

  // Populate upload place select
  const input = document.getElementById('trip-photo-input');
  const upBtnTrip = document.getElementById('upload-photo-btn-trip');
  const bulkSel = document.getElementById('trip-bulk-place');
  const assignBtn = document.getElementById('trip-assign-selected');
  const confirmBtn = document.getElementById('trip-upload-confirm');
  const stagingRoot = document.getElementById('trip-upload-staging');
  let staged = []; // [{file,name,dataUrl,previewUrl,exifLat,exifLng,placeId,selected,status}]
  let lastClickedIndex = -1;

  if (bulkSel) buildPlaceOptions(bulkSel, trip.places, true);
  if (upBtnTrip && input) upBtnTrip.addEventListener('click', () => input.click());

  function renderStaging() {
    if (!stagingRoot) return;
    stagingRoot.innerHTML = '';
    if (!staged.length) { stagingRoot.innerHTML = '<div class="hint">No files staged.</div>'; return; }
    const table = document.createElement('table'); table.className = 'staging-list';
    const thead = document.createElement('thead'); thead.innerHTML = '<tr><th style="width:28px"></th><th style="width:68px">Preview</th><th>Name</th><th>EXIF</th><th>Place</th><th>Status</th></tr>';
    const tbody = document.createElement('tbody');
    table.appendChild(thead); table.appendChild(tbody);
    staged.forEach((item, idx) => {
      const tr = document.createElement('tr'); tr.className = 'staging-row' + (item.selected ? ' selected' : '');
      // selection cell
      const tdSel = document.createElement('td');
      const cb = document.createElement('input'); cb.type = 'checkbox'; cb.checked = !!item.selected;
      cb.addEventListener('click', (e) => {
        e.stopPropagation();
        toggleSelection(idx, cb.checked, e.shiftKey);
      });
      tdSel.appendChild(cb);
  // preview
  const tdPrev = document.createElement('td');
  const img = document.createElement('img');
  img.className = 'thumb';
  if (item.previewUrl || item.dataUrl) img.src = item.previewUrl || item.dataUrl;
  tdPrev.appendChild(img);
      // name
      const tdName = document.createElement('td'); tdName.textContent = item.name || item.file?.name || '';
      // exif status
      const tdExif = document.createElement('td'); tdExif.textContent = (item.exifLat != null && item.exifLng != null) ? `${item.exifLat.toFixed(4)}, ${item.exifLng.toFixed(4)}` : '—';
      // place select
  const tdPlace = document.createElement('td');
  const sel = document.createElement('select');
  buildPlaceOptions(sel, trip.places, true);
  sel.value = item.placeId == null ? '' : String(item.placeId);
  sel.addEventListener('change', () => { item.placeId = sel.value ? Number(sel.value) : null; });
  // Prevent row click from toggling selection when interacting with the select
  sel.addEventListener('mousedown', (e) => e.stopPropagation());
  sel.addEventListener('click', (e) => e.stopPropagation());
  tdPlace.addEventListener('click', (e) => e.stopPropagation());
  tdPlace.appendChild(sel);
      // status
      const tdStatus = document.createElement('td'); tdStatus.textContent = item.status || '';

      tr.addEventListener('click', (e) => {
        // Ignore clicks originating from controls inside the row
        if (e.target && (e.target.closest('select') || e.target.closest('input'))) return;
        // row click toggles selection (support shift range)
        const targetChecked = !(!!item.selected);
        toggleSelection(idx, targetChecked, e.shiftKey);
      });

      tr.append(tdSel, tdPrev, tdName, tdExif, tdPlace, tdStatus);
      tbody.appendChild(tr);
    });
    stagingRoot.appendChild(table);
  }

  function toggleSelection(idx, checked, shift) {
    if (shift && lastClickedIndex >= 0) {
      const [start, end] = [Math.min(lastClickedIndex, idx), Math.max(lastClickedIndex, idx)];
      for (let i = start; i <= end; i++) staged[i].selected = checked;
    } else {
      staged[idx].selected = checked;
      lastClickedIndex = idx;
    }
    renderStaging();
  }

  if (assignBtn && bulkSel) assignBtn.addEventListener('click', () => {
    const val = bulkSel.value ? Number(bulkSel.value) : null;
    staged.filter(it => it.selected).forEach(it => { it.placeId = val; });
    renderStaging();
  });

  if (confirmBtn) confirmBtn.addEventListener('click', async () => {
    for (const item of staged) item.status = 'Uploading…';
    renderStaging();
    for (const item of staged) {
      try {
        // ensure dataUrl exists
        if (!item.dataUrl && item.file) { try { item.dataUrl = await fileToDataUrl(item.file); } catch {} }
        const hasExif = item.exifLat != null && item.exifLng != null;
        let lat = hasExif ? item.exifLat : null;
        let lng = hasExif ? item.exifLng : null;
        if (lat == null || lng == null) {
          const place = item.placeId ? trip.places.find(p => p.id === item.placeId) : null;
          if (place) { lat = place.lat; lng = place.lng; }
        }
        if (!item.dataUrl) { item.status = 'No data'; renderStaging(); continue; }
        if (lat == null || lng == null) { item.status = 'Missing coordinates'; renderStaging(); continue; }
  const payload = { name: item.name || item.file?.name || 'photo', dataUrl: item.dataUrl, lat, lng };
        if (item.placeId != null) payload.placeId = item.placeId;
  if (item.takenAt) payload.takenAt = item.takenAt;
  const result = await postJsonWithProgressDetailed(`/api/trips/${trip.id}/photos`, payload, (p) => { item.status = `Uploading ${p}%`; renderStaging(); });
  item.status = result.ok ? 'Uploaded' : `Failed (HTTP ${result.status || 'ERR'}${result.errorMessage ? ': ' + result.errorMessage : ''})`;
      } catch (e) {
        console.error('Bulk upload failed', e);
        item.status = 'Failed';
      }
      renderStaging();
    }
  // Refresh gallery and tree after batch
  await refreshTrips();
  const t2 = trips.find(t => t.id === id);
  if (t2) { trip.photos = t2.photos; }
  // re-render with current controls
  if (typeof renderPhotos === 'function') renderPhotos();
  renderTripTree(t2);
  });

  async function handleFilesTrip(files) {
    const arr = Array.from(files || []);
    if (!arr.length) return;
    staged = arr.map(f => ({ file: f, name: f.name, dataUrl: null, previewUrl: null, exifLat: null, exifLng: null, placeId: null, selected: false, status: 'Staged' }));
    renderStaging();
    for (let i = 0; i < staged.length; i++) {
      const item = staged[i];
      try {
        const original = await fileToDataUrl(item.file);
        item.dataUrl = original;
        item.previewUrl = await ensurePreviewDataUrl(item.file, original);
      } catch {}
  try { const exif = await exifr.parse(item.file, { gps: true, tiff: true, exif: true }); if (exif && exif.latitude != null && exif.longitude != null) { item.exifLat = exif.latitude; item.exifLng = exif.longitude; item.status = 'EXIF GPS'; } else { item.status = 'No EXIF'; } if (exif && (exif.DateTimeOriginal || exif.CreateDate)) { const d = exif.DateTimeOriginal || exif.CreateDate; if (d && d.getTime) item.takenAt = d.getTime(); } } catch { item.status = 'No EXIF'; }
      renderStaging();
    }
  }

  if (input) input.addEventListener('change', async (e) => { await handleFilesTrip(e.target.files || []); });
  if (stagingRoot) setupDragAndDrop(stagingRoot, handleFilesTrip);

  // Render tree
  renderTripTree(trip);
}

function showPhotosForTrip(trip) { renderGallery(trip.photos || []); }
function showPhotosForPlace(trip, place) {
  const nearby = (trip.photos || []).filter(ph => distanceApprox(place.lat, place.lng, ph.lat, ph.lng) < 0.0015);
  renderGallery(nearby);
}
function renderGallery(list) {
  const g = document.getElementById('photo-gallery'); if (!g) return; g.innerHTML = ''; g.classList.add('gallery');
  ensureViewer();
  const photos = Array.from(list || []);
  photos.forEach((ph, i) => {
    const src = ph.thumbUrl || ph.url;
    const img = document.createElement('img'); img.src = src; img.alt = ph.name || 'photo'; img.loading = 'lazy';
    img.addEventListener('click', () => openViewer(photos, i));
    g.appendChild(img);
  });
}

// Advanced gallery with sort and optional grouping by place (nearest if missing)
function renderGalleryAdvanced(trip, list, options) {
  const g = document.getElementById('photo-gallery'); if (!g) return; g.innerHTML = ''; g.classList.add('gallery');
  ensureViewer();
  const photos = Array.from(list || []);
  const sort = options?.sort || 'added-newest';
  const group = !!options?.groupByPlace;
  const selectedIds = options?.selectedIds || new Set();
  const lastSelectedIndexRef = options?.lastSelectedIndexRef || { v: null };
  const onIndexSelected = typeof options?.onIndexSelected === 'function' ? options.onIndexSelected : () => {};
  // Sort
  const byTaken = (a,b) => ((b.takenAt||-Infinity) - (a.takenAt||-Infinity));
  const byTakenAsc = (a,b) => ((a.takenAt??Infinity) - (b.takenAt??Infinity));
  const byAdded = (a,b) => b.id - a.id;
  const byAddedAsc = (a,b) => a.id - b.id;
  const byName = (a,b) => (a.name||'').localeCompare(b.name||'');
  switch (sort) {
    case 'date-oldest': photos.sort(byTakenAsc); break;
    case 'date-newest': photos.sort(byTaken); break;
    case 'added-oldest': photos.sort(byAddedAsc); break;
    case 'name-az': photos.sort(byName); break;
    case 'name-za': photos.sort((a,b)=>-byName(a,b)); break;
    default: photos.sort(byAdded);
  }
  if (!group) {
    const pageSize = 60;
    let idx = 0;
    const renderChunk = () => {
      const end = Math.min(idx + pageSize, photos.length);
      for (; idx < end; idx++) {
        const ph = photos[idx]; const src = ph.thumbUrl || ph.url;
        const wrap = document.createElement('div'); wrap.className = 'photo-tile';
        const img = document.createElement('img'); img.src = src; img.alt = ph.name || 'photo'; img.loading = 'lazy';
        const sel = document.createElement('div'); sel.className = 'photo-select'; sel.textContent = selectedIds.has(ph.id) ? '✓' : '';
        const dl = document.createElement('a'); dl.className = 'photo-dl'; dl.href = ph.url; dl.title = 'Download'; dl.textContent = '⤓'; dl.setAttribute('download', '');
        if (selectedIds.has(ph.id)) wrap.classList.add('selected');
        wrap.append(sel, dl);
        wrap.addEventListener('click', (e) => {
          e.preventDefault();
          e.stopPropagation();
          const was = selectedIds.has(ph.id);
          if (e.shiftKey && lastSelectedIndexRef.v != null) {
            const a = Math.min(lastSelectedIndexRef.v, idx); const b = Math.max(lastSelectedIndexRef.v, idx);
            for (let j=a; j<=b; j++) { const p2 = photos[j]; if (!selectedIds.has(p2.id)) selectedIds.add(p2.id); }
            // Re-render just the selection UI in this chunk
            document.querySelectorAll('.photo-tile').forEach((tile, tIndex) => {
              const p = photos[tIndex]; if (!p) return; const mark = tile.querySelector('.photo-select');
              if (selectedIds.has(p.id)) { tile.classList.add('selected'); if (mark) mark.textContent='✓'; } else { tile.classList.remove('selected'); if (mark) mark.textContent=''; }
            });
          } else {
            if (was) { selectedIds.delete(ph.id); wrap.classList.remove('selected'); sel.textContent=''; }
            else { selectedIds.add(ph.id); wrap.classList.add('selected'); sel.textContent='✓'; }
            lastSelectedIndexRef.v = idx; onIndexSelected(idx);
          }
          if (typeof updateDownloadBtn==='function') updateDownloadBtn();
        });
        wrap.addEventListener('dblclick', (e) => { e.preventDefault(); e.stopPropagation(); openViewer(photos, idx); });
        wrap.appendChild(img); g.appendChild(wrap);
      }
    };
    renderChunk();
    if (photos.length > idx) {
      const more = document.createElement('button'); more.textContent = `Load more (${photos.length - idx} more)`; more.style.display='block'; more.style.margin='12px auto';
      more.addEventListener('click', () => { renderChunk(); if (photos.length <= idx) more.remove(); else more.textContent = `Load more (${photos.length - idx} more)`; });
      g.appendChild(more);
    }
    return;
  }
  // Group by nearest place
  const groups = new Map();
  for (const ph of photos) {
    let pid = ph.placeId;
    if (pid == null) pid = nearestPlaceId(trip.places || [], ph.lat, ph.lng);
    const key = pid == null ? 'none' : String(pid);
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(ph);
  }
  // Render groups in trip.places order first, then any 'none'
  const order = [...(trip.places||[]).map(p=>String(p.id)), 'none'];
  for (const key of order) {
    if (!groups.has(key)) continue;
    const title = key==='none' ? 'Unassigned' : ((trip.places||[]).find(p=>String(p.id)===key)?.name || 'Place');
    const count = groups.get(key)?.length || 0;
    const h = document.createElement('h4'); h.textContent = `${title} (${count})`; h.style.marginTop = '12px'; h.style.marginBottom = '6px';
    g.appendChild(h);
    const box = document.createElement('div'); box.className = 'gallery';
    const arr = groups.get(key);
    arr.forEach((ph, idx) => {
      const src = ph.thumbUrl || ph.url;
      const wrap = document.createElement('div'); wrap.className='photo-tile';
      const img = document.createElement('img'); img.src = src; img.alt = ph.name || 'photo'; img.loading = 'lazy';
      const sel = document.createElement('div'); sel.className = 'photo-select'; sel.textContent = selectedIds.has(ph.id) ? '✓' : '';
      const dl = document.createElement('a'); dl.className = 'photo-dl'; dl.href = ph.url; dl.title = 'Download'; dl.textContent = '⤓'; dl.setAttribute('download', '');
      if (selectedIds.has(ph.id)) wrap.classList.add('selected');
      wrap.append(sel, dl);
      // Build a flat index into overall photos for navigation by sorted order
      const globalIndex = photos.findIndex(p => p.id === ph.id);
      wrap.addEventListener('click', (e) => {
        e.preventDefault(); e.stopPropagation();
        const idxG = globalIndex >= 0 ? globalIndex : 0;
        if (e.shiftKey && lastSelectedIndexRef.v != null) {
          const a = Math.min(lastSelectedIndexRef.v, idxG); const b = Math.max(lastSelectedIndexRef.v, idxG);
          for (let j=a; j<=b; j++) { const p2 = photos[j]; if (!selectedIds.has(p2.id)) selectedIds.add(p2.id); }
          // Update selection visuals in this box only
          box.querySelectorAll('.photo-tile').forEach((tile) => {
            const id = Number((tile.querySelector('img')?.altId) || NaN);
            // skipping altId since not set; just refresh by checking all photos
          });
        } else {
          if (selectedIds.has(ph.id)) { selectedIds.delete(ph.id); wrap.classList.remove('selected'); sel.textContent=''; }
          else { selectedIds.add(ph.id); wrap.classList.add('selected'); sel.textContent='✓'; }
          lastSelectedIndexRef.v = idxG; onIndexSelected(idxG);
        }
        if (typeof updateDownloadBtn==='function') updateDownloadBtn();
      });
      wrap.addEventListener('dblclick', (e) => { e.preventDefault(); e.stopPropagation(); openViewer(photos, globalIndex >= 0 ? globalIndex : 0); });
      wrap.appendChild(img); box.appendChild(wrap);
    });
    g.appendChild(box);
  }
}

function nearestPlaceId(places, lat, lng) {
  if (!Array.isArray(places) || places.length === 0) return null;
  let best = null, bestD = Infinity;
  for (const p of places) {
    const d = distanceApprox(lat, lng, p.lat, p.lng);
    if (d < bestD) { bestD = d; best = p.id; }
  }
  return best;
}

function renderTripTree(trip) {
  const root = document.getElementById('trip-tree');
  if (!root) return;
  root.innerHTML = '';
  if (!trip) return;
  const ul = document.createElement('ul');
  // Places with photos nested
  const photosByPlace = new Map();
  (trip.photos || []).forEach(ph => {
    const k = ph.placeId == null ? 'none' : String(ph.placeId);
    if (!photosByPlace.has(k)) photosByPlace.set(k, []);
    photosByPlace.get(k).push(ph);
  });
  for (const p of (trip.places || [])) {
    const li = document.createElement('li');
    li.innerHTML = `<strong>${escapeHtml(p.name)}</strong> <span style="color:#666">(${p.lat.toFixed(4)}, ${p.lng.toFixed(4)})</span>`;
    const thumbBox = document.createElement('div'); thumbBox.className = 'tree-thumbs';
    ensureViewer();
    for (const ph of (photosByPlace.get(String(p.id)) || [])) {
      const img = document.createElement('img'); img.src = ph.thumbUrl || ph.url; img.alt = ph.name || 'photo'; img.loading='lazy';
      const globalIndex = (trip.photos || []).findIndex(pp => pp.id === ph.id);
      img.addEventListener('click', () => openViewer((trip.photos||[]), globalIndex >= 0 ? globalIndex : 0));
      thumbBox.appendChild(img);
    }
    li.appendChild(thumbBox); ul.appendChild(li);
  }
  // Unassigned photos
  const un = photosByPlace.get('none') || [];
  if (un.length) {
    const li = document.createElement('li'); li.innerHTML = '<strong>Unassigned photos</strong>';
    const thumbBox = document.createElement('div'); thumbBox.className = 'tree-thumbs';
    ensureViewer();
  for (const ph of un) { const src = ph.thumbUrl || ph.url; const img = document.createElement('img'); img.src = src; img.alt = ph.name || 'photo'; img.loading = 'lazy'; const gi=(trip.photos||[]).findIndex(pp=>pp.id===ph.id); img.addEventListener('click', () => openViewer((trip.photos||[]), gi>=0?gi:0)); thumbBox.appendChild(img); }
    li.appendChild(thumbBox); ul.appendChild(li);
  }
  root.appendChild(ul);
}

// --- Fullscreen Viewer ---
let __viewerEl=null, __viewerImg=null, __viewerTitle=null, __viewerPrev=null, __viewerNext=null, __viewerClose=null, __viewerDownload=null, __viewerKeyHandler=null, __viewerList=[], __viewerIndex=0;
function ensureViewer() {
  if (__viewerEl) return;
  const el = document.createElement('div'); el.className='lightbox';
  const img = document.createElement('img');
  const topBar = document.createElement('div'); topBar.className='lb-topbar';
  const title = document.createElement('div'); title.className='lb-title';
  const download = document.createElement('a'); download.className='lb-download'; download.textContent='⤓'; download.title='Download'; download.setAttribute('download', ''); download.href='#';
  const close = document.createElement('div'); close.className='lb-close'; close.textContent='✕';
  topBar.append(title, download, close);
  const prev = document.createElement('div'); prev.className='lb-prev'; prev.textContent='‹';
  const next = document.createElement('div'); next.className='lb-next'; next.textContent='›';
  el.append(img, topBar, prev, next);
  el.addEventListener('click', (e) => { if (e.target === el || e.target === close) closeViewer(); });
  prev.addEventListener('click', (e) => { e.stopPropagation(); viewerPrev(); });
  next.addEventListener('click', (e) => { e.stopPropagation(); viewerNext(); });
  close.addEventListener('click', (e) => { e.stopPropagation(); closeViewer(); });
  document.body.appendChild(el);
  __viewerEl=el; __viewerImg=img; __viewerTitle=title; __viewerPrev=prev; __viewerNext=next; __viewerClose=close; __viewerDownload=download;
}
function openViewer(list, index) {
  ensureViewer();
  __viewerList = Array.isArray(list) ? list : [];
  __viewerIndex = Math.max(0, Math.min(index|0, __viewerList.length-1));
  showViewerIndex(__viewerIndex);
  __viewerEl.classList.add('open');
  if (!__viewerKeyHandler) {
    __viewerKeyHandler = (e) => { if (e.key==='Escape') closeViewer(); if (e.key==='ArrowLeft') viewerPrev(); if (e.key==='ArrowRight') viewerNext(); };
    document.addEventListener('keydown', __viewerKeyHandler);
  }
}
function showViewerIndex(i) {
  const ph = __viewerList[i]; if (!ph) return;
  __viewerImg.src = ph.url; __viewerImg.alt = ph.name || 'photo';
  __viewerTitle.textContent = ph.name || '';
  __viewerDownload.href = ph.url;
}
function closeViewer() { if (!__viewerEl) return; __viewerEl.classList.remove('open'); }
function viewerPrev() { if (__viewerList.length===0) return; __viewerIndex = (__viewerIndex-1+__viewerList.length)%__viewerList.length; showViewerIndex(__viewerIndex); }
function viewerNext() { if (__viewerList.length===0) return; __viewerIndex = (__viewerIndex+1)%__viewerList.length; showViewerIndex(__viewerIndex); }

// -------- Utils --------
function currency(x) { try { return (x || 0).toLocaleString(undefined, { style: 'currency', currency: 'USD' }); } catch { return String(x || 0); } }
function distanceApprox(lat1, lng1, lat2, lng2) { const dx = lat1 - lat2, dy = lng1 - lng2; return Math.sqrt(dx * dx + dy * dy); }
function escapeHtml(s) { return (s || '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }

// Blend multiple hex colors by averaging RGB components
function blendHexColors(colors) {
  const toRgb = (hex) => {
    let h = (hex || '').replace('#','').trim();
    if (h.length === 3) h = h.split('').map(c => c + c).join('');
    if (!/^[0-9a-fA-F]{6}$/.test(h)) throw new Error('bad hex');
    const num = parseInt(h, 16);
    return [(num >> 16) & 255, (num >> 8) & 255, num & 255];
  };
  let r = 0, g = 0, b = 0, n = 0;
  for (const hex of colors) {
    try { const [rr, gg, bb] = toRgb(hex); r += rr; g += gg; b += bb; n++; } catch {}
  }
  if (n === 0) return '#888888';
  r = Math.round(r / n); g = Math.round(g / n); b = Math.round(b / n);
  return '#' + [r, g, b].map(v => v.toString(16).padStart(2, '0')).join('');
}

// Read a File object as a data URL (base64)
function fileToDataUrl(file) {
  return new Promise((resolve, reject) => {
    try {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result);
      reader.onerror = () => reject(reader.error || new Error('Failed to read file'));
      reader.readAsDataURL(file);
    } catch (e) {
      reject(e);
    }
  });
}

// -------- Edit Trip page --------
async function initEditTripPage() {
  await Promise.all([refreshTrips(), refreshPersons()]);
  const params = new URLSearchParams(location.search);
  const id = parseInt(params.get('id') || '0', 10);
  const trip = trips.find(t => t.id === id);
  if (!trip) { document.getElementById('edit-title').textContent = 'Trip not found'; return; }
  document.getElementById('edit-title').textContent = `Edit Trip: ${trip.name}`;
  const viewLink = document.getElementById('view-trip-link'); if (viewLink) viewLink.href = `/trip.html?id=${trip.id}`;

  const placesList = document.getElementById('places-list');
  const photoPlaceSel = null; // legacy select removed; using bulk uploader instead

  function renderPlaces() {
  placesList.innerHTML = '';
    for (const p of trip.places) {
  // options for legacy select removed
      // Row
      const row = document.createElement('div'); row.className = 'place-row'; row.draggable = true; row.dataset.pid = String(p.id);
      const drag = document.createElement('span'); drag.textContent = '↕'; drag.className = 'draggable';
      const name = document.createElement('input'); name.type = 'text'; name.value = p.name;
      const note = document.createElement('input'); note.type = 'text'; note.placeholder = 'Note'; note.value = p.note || '';
      const save = document.createElement('button'); save.textContent = 'Save'; save.addEventListener('click', async () => {
        const params = new URLSearchParams({ name: name.value, note: note.value });
        await fetch(`/api/trips/${trip.id}/places/${p.id}/update`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: params.toString() });
        await refresh();
      });
      const del = document.createElement('button'); del.textContent = 'Delete'; del.style.background = '#b91c1c'; del.addEventListener('click', async () => {
        if (confirm('Delete this place?')) {
          await fetch(`/api/trips/${trip.id}/places/${p.id}`, { method: 'DELETE' });
          await refresh();
        }
      });
      row.append(drag, name, note, save, del);
      placesList.appendChild(row);
    }
    enableDnD();
  }

  async function refresh() {
    await Promise.all([refreshTrips(), refreshPersons()]);
    const t2 = trips.find(t => t.id === id);
    Object.assign(trip, t2);
    renderPlaces();
    renderPhotosManage();
    renderPeopleManage();
  }

  function enableDnD() {
    let dragged = null;
    placesList.querySelectorAll('.place-row').forEach(el => {
      el.addEventListener('dragstart', e => { dragged = el; el.classList.add('dragging'); });
      el.addEventListener('dragend', e => { if (dragged) dragged.classList.remove('dragging'); dragged = null; });
      el.addEventListener('dragover', e => { e.preventDefault(); const target = el; if (!dragged || dragged === target) return; const rect = target.getBoundingClientRect(); const before = (e.clientY - rect.top) < rect.height / 2; placesList.insertBefore(dragged, before ? target : target.nextSibling); });
    });
  }

  // Geocoding to add new place
  async function geocode() {
    const q = document.getElementById('geocode-q').value.trim();
    const resList = document.getElementById('geocode-results'); resList.innerHTML = '';
    if (!q) return;
    const url = `https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&q=${encodeURIComponent(q)}`;
    const res = await fetch(url, { headers: { 'Accept-Language': 'en' } });
    const data = await res.json();
    for (const item of data) {
      const li = document.createElement('li');
      const btn = document.createElement('button'); btn.textContent = item.display_name; btn.style.width = '100%'; btn.addEventListener('click', async () => {
        await fetch(`/api/trips/${trip.id}/places`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ name: item.display_name, lat: item.lat, lng: item.lon }).toString() });
        await refresh();
        resList.innerHTML = '';
      });
      li.appendChild(btn);
      resList.appendChild(li);
    }
  }
  document.getElementById('geocode-btn').addEventListener('click', geocode);
  document.getElementById('geocode-q').addEventListener('keydown', e => { if (e.key === 'Enter') geocode(); });

  // Save order
  document.getElementById('save-order-btn').addEventListener('click', async () => {
    const ids = Array.from(placesList.querySelectorAll('.place-row')).map(r => r.dataset.pid).join(',');
    await fetch(`/api/trips/${trip.id}/places/reorder`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ order: ids }).toString() });
    await refresh();
    alert('Order saved');
  });

  // Bulk Photos upload (same UX as trip page)
  const upBtnEdit = document.getElementById('upload-photo-btn-edit');
  const inputEdit = document.getElementById('edit-photo-input');
  const bulkSelEdit = document.getElementById('edit-bulk-place');
  const assignBtnEdit = document.getElementById('edit-assign-selected');
  const confirmBtnEdit = document.getElementById('edit-upload-confirm');
  const stagingRootEdit = document.getElementById('edit-upload-staging');
  let stagedEdit = [];
  let lastClickedEdit = -1;

  function buildBulkSelectEdit() { buildPlaceOptions(bulkSelEdit, trip.places, true); }
  buildBulkSelectEdit();
  if (upBtnEdit && inputEdit) upBtnEdit.addEventListener('click', () => inputEdit.click());
  async function handleFilesEdit(files) {
    const arr = Array.from(files || []);
    if (!arr.length) return;
    stagedEdit = arr.map(f => ({ file: f, name: f.name, dataUrl: null, previewUrl: null, exifLat: null, exifLng: null, placeId: null, selected: false, status: 'Staged' }));
    renderStagingEdit();
    for (let i = 0; i < stagedEdit.length; i++) {
      const item = stagedEdit[i];
      try {
        const original = await fileToDataUrl(item.file);
        item.dataUrl = original;
        item.previewUrl = await ensurePreviewDataUrl(item.file, original);
      } catch {}
      try { const exif = await exifr.parse(item.file, { gps: true }); if (exif && exif.latitude != null && exif.longitude != null) { item.exifLat = exif.latitude; item.exifLng = exif.longitude; item.status = 'EXIF GPS'; } else { item.status = 'No EXIF'; } } catch { item.status = 'No EXIF'; }
      renderStagingEdit();
    }
  }
  if (inputEdit) inputEdit.addEventListener('change', async (e) => { await handleFilesEdit(e.target.files || []); });
  if (stagingRootEdit) setupDragAndDrop(stagingRootEdit, handleFilesEdit);

  function renderStagingEdit() {
    if (!stagingRootEdit) return;
    stagingRootEdit.innerHTML = '';
    if (!stagedEdit.length) { stagingRootEdit.innerHTML = '<div class="hint">No files staged.</div>'; return; }
    const table = document.createElement('table'); table.className = 'staging-list';
    const thead = document.createElement('thead'); thead.innerHTML = '<tr><th style="width:28px"></th><th style="width:68px">Preview</th><th>Name</th><th>EXIF</th><th>Place</th><th>Status</th></tr>';
    const tbody = document.createElement('tbody');
    table.appendChild(thead); table.appendChild(tbody);
    stagedEdit.forEach((item, idx) => {
      const tr = document.createElement('tr'); tr.className = 'staging-row' + (item.selected ? ' selected' : '');
      const tdSel = document.createElement('td'); const cb = document.createElement('input'); cb.type = 'checkbox'; cb.checked = !!item.selected;
      cb.addEventListener('click', (e) => { e.stopPropagation(); toggleSelectionEdit(idx, cb.checked, e.shiftKey); }); tdSel.appendChild(cb);
  const tdPrev = document.createElement('td'); const img = document.createElement('img'); img.className = 'thumb'; if (item.previewUrl || item.dataUrl) img.src = item.previewUrl || item.dataUrl; tdPrev.appendChild(img);
      const tdName = document.createElement('td'); tdName.textContent = item.name || item.file?.name || '';
      const tdExif = document.createElement('td'); tdExif.textContent = (item.exifLat != null && item.exifLng != null) ? `${item.exifLat.toFixed(4)}, ${item.exifLng.toFixed(4)}` : '—';
      const tdPlace = document.createElement('td'); const sel = document.createElement('select'); buildPlaceOptions(sel, trip.places, true);
      sel.value = item.placeId == null ? '' : String(item.placeId);
      sel.addEventListener('change', () => { item.placeId = sel.value ? Number(sel.value) : null; });
      sel.addEventListener('mousedown', (e) => e.stopPropagation()); sel.addEventListener('click', (e) => e.stopPropagation()); tdPlace.addEventListener('click', (e) => e.stopPropagation());
      tdPlace.appendChild(sel);
  const tdStatus = document.createElement('td'); tdStatus.textContent = item.status || '';
      tr.addEventListener('click', (e) => { if (e.target && (e.target.closest('select') || e.target.closest('input'))) return; const targetChecked = !(!!item.selected); toggleSelectionEdit(idx, targetChecked, e.shiftKey); });
      tr.append(tdSel, tdPrev, tdName, tdExif, tdPlace, tdStatus); tbody.appendChild(tr);
    });
    stagingRootEdit.appendChild(table);
  }
  function toggleSelectionEdit(idx, checked, shift) { if (shift && lastClickedEdit >= 0) { const [s, e] = [Math.min(lastClickedEdit, idx), Math.max(lastClickedEdit, idx)]; for (let i = s; i <= e; i++) stagedEdit[i].selected = checked; } else { stagedEdit[idx].selected = checked; lastClickedEdit = idx; } renderStagingEdit(); }
  if (assignBtnEdit && bulkSelEdit) assignBtnEdit.addEventListener('click', () => { const val = bulkSelEdit.value ? Number(bulkSelEdit.value) : null; stagedEdit.filter(it => it.selected).forEach(it => { it.placeId = val; }); renderStagingEdit(); });
  if (confirmBtnEdit) confirmBtnEdit.addEventListener('click', async () => {
    for (const item of stagedEdit) item.status = 'Uploading…'; renderStagingEdit();
    for (const item of stagedEdit) {
      try {
        if (!item.dataUrl && item.file) { try { item.dataUrl = await fileToDataUrl(item.file); } catch {} }
        let lat = item.exifLat, lng = item.exifLng;
        if (lat == null || lng == null) { const place = item.placeId ? trip.places.find(p => p.id === item.placeId) : null; if (place) { lat = place.lat; lng = place.lng; } }
        if (!item.dataUrl) { item.status = 'No data'; renderStagingEdit(); continue; }
        if (lat == null || lng == null) { item.status = 'Missing coordinates'; renderStagingEdit(); continue; }
  const payload = { name: item.name || item.file?.name || 'photo', dataUrl: item.dataUrl, lat, lng }; if (item.placeId != null) payload.placeId = item.placeId; if (item.takenAt) payload.takenAt = item.takenAt;
  const result = await postJsonWithProgressDetailed(`/api/trips/${trip.id}/photos`, payload, (p) => { item.status = `Uploading ${p}%`; renderStagingEdit(); });
  item.status = result.ok ? 'Uploaded' : `Failed (HTTP ${result.status || 'ERR'}${result.errorMessage ? ': ' + result.errorMessage : ''})`;
      } catch (e) { console.error('Edit bulk upload failed', e); item.status = 'Failed'; }
      renderStagingEdit();
    }
    await refresh();
  });

  renderPlaces();
  renderPhotosManage();
  renderPeopleManage();

  function renderPeopleManage() {
    const host = document.getElementById('people-list'); if (!host) return;
    host.innerHTML = '';
    const box = document.createElement('div'); box.style.display = 'flex'; box.style.flexDirection = 'column'; box.style.gap = '6px';
    const selected = new Set(trip.personIds || []);
    for (const p of persons) {
      const row = document.createElement('label'); row.style.display = 'flex'; row.style.alignItems = 'center'; row.style.gap = '8px';
      const cb = document.createElement('input'); cb.type = 'checkbox'; cb.checked = selected.has(p.id);
      const sw = document.createElement('span'); sw.className = 'swatch'; sw.style.background = p.color;
      const name = document.createElement('span'); name.textContent = p.name;
      row.append(cb, sw, name);
      box.appendChild(row);
      cb.addEventListener('change', () => { if (cb.checked) selected.add(p.id); else selected.delete(p.id); });
    }
    host.appendChild(box);
    const saveBtn = document.getElementById('save-trip-persons-btn');
    if (saveBtn) {
      saveBtn.onclick = async () => {
        const ids = Array.from(box.querySelectorAll('input[type=checkbox]')).map((cb, i) => persons[i]?.id).filter((id, idx) => box.querySelectorAll('input[type=checkbox]')[idx].checked).join(',');
        const params = new URLSearchParams({ personIds: ids });
        await fetch(`/api/trips/${trip.id}/persons`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: params.toString() });
        await refresh();
      };
    }
    const addBtn = document.getElementById('add-person-btn');
    if (addBtn) {
      addBtn.onclick = async () => {
        const name = document.getElementById('new-person-name').value.trim();
        const color = document.getElementById('new-person-color').value;
        if (!name) { alert('Enter a name'); return; }
        const params = new URLSearchParams({ name, color });
        await fetch('/api/persons', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: params.toString() });
        document.getElementById('new-person-name').value = '';
        await refresh();
      };
    }
  }

  function renderPhotosManage() {
    const container = document.getElementById('photo-manage-list');
    if (!container) return;
    container.innerHTML = '';
    if (!trip.photos || trip.photos.length === 0) {
      const p = document.createElement('p'); p.textContent = 'No photos yet.'; container.appendChild(p); return;
    }
    for (const ph of trip.photos) {
      const row = document.createElement('div'); row.className = 'place-row';
  const thumb = document.createElement('img'); thumb.src = ph.thumbUrl || ph.url; thumb.alt = ph.name || 'photo'; thumb.loading='lazy'; thumb.style.width = '72px'; thumb.style.height = '72px'; thumb.style.objectFit = 'cover'; thumb.style.borderRadius = '4px';
      const name = document.createElement('div'); name.textContent = ph.name || 'photo'; name.style.minWidth = '120px'; name.style.flex = '1'; name.style.marginLeft = '8px';
      const sel = document.createElement('select');
      buildPlaceOptions(sel, trip.places, true);
      sel.value = ph.placeId == null ? '' : String(ph.placeId);
      const save = document.createElement('button'); save.textContent = 'Save'; save.addEventListener('click', async () => {
        const params = new URLSearchParams();
        const val = sel.value;
        if (val) params.set('placeId', val); else params.set('placeId', '');
        await fetch(`/api/trips/${trip.id}/photos/${ph.id}/update`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: params.toString() });
        await refresh();
      });
      const del = document.createElement('button'); del.textContent = 'Delete'; del.style.background = '#b91c1c'; del.addEventListener('click', async () => {
        if (!confirm('Delete this photo? This will remove the file from disk.')) return;
        await fetch(`/api/trips/${trip.id}/photos/${ph.id}`, { method: 'DELETE' });
        await refresh();
      });
      row.append(thumb, name, sel, save, del);
      container.appendChild(row);
    }
  }
}

// -------- Small DOM helpers --------
function buildPlaceOptions(selectEl, places, includeNone = true) {
  if (!selectEl) return;
  selectEl.innerHTML = '';
  if (includeNone) {
    const none = document.createElement('option');
    none.value = '';
    none.textContent = '— No Place —';
    selectEl.appendChild(none);
  }
  for (const p of (places || [])) {
    const opt = document.createElement('option');
    opt.value = String(p.id);
    opt.textContent = p.name;
    selectEl.appendChild(opt);
  }
}

// Prefer a real decoded preview where possible; for HEIC/unsupported, draw a placeholder
async function ensurePreviewDataUrl(file, originalDataUrl) {
  const name = file?.name || '';
  const lower = name.toLowerCase();
  const looksHeic = lower.endsWith('.heic') || lower.endsWith('.heif');

  // Try to load the original as an Image; some browsers won't display HEIC
  function tryLoad(url) {
    return new Promise((resolve, reject) => {
      const img = new Image();
      img.onload = () => resolve(url);
      img.onerror = reject;
      // Avoid taint issues for local data URLs
      img.src = url;
    });
  }

  if (originalDataUrl) {
    try {
      await tryLoad(originalDataUrl);
      return originalDataUrl;
    } catch {}
  }

  // If it looks like HEIC or failed to load, return a generated placeholder
  const label = looksHeic ? 'HEIC' : 'IMG';
  return drawPlaceholderPreview(label);
}

function drawPlaceholderPreview(label) {
  const size = 64;
  const c = document.createElement('canvas');
  c.width = size; c.height = size;
  const g = c.getContext('2d');
  g.fillStyle = '#e5e7eb';
  g.fillRect(0, 0, size, size);
  g.fillStyle = '#9ca3af';
  g.fillRect(8, 8, size - 16, size - 16);
  g.fillStyle = '#374151';
  g.font = 'bold 14px sans-serif';
  g.textAlign = 'center'; g.textBaseline = 'middle';
  g.fillText(label, size / 2, size / 2);
  return c.toDataURL('image/png');
}

// POST JSON with upload progress callback; returns true if 2xx
function postJsonWithProgress(url, payload, onProgress) {
  return new Promise((resolve) => {
    try {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', url);
      xhr.setRequestHeader('Content-Type', 'application/json');
      xhr.upload.onprogress = (e) => {
        if (!e.lengthComputable) return;
        const pct = Math.min(100, Math.max(0, Math.round((e.loaded / e.total) * 100)));
        try { onProgress && onProgress(pct); } catch {}
      };
      xhr.onreadystatechange = () => {
        if (xhr.readyState === 4) {
          resolve(xhr.status >= 200 && xhr.status < 300);
        }
      };
      xhr.onerror = () => resolve(false);
      xhr.send(JSON.stringify(payload));
    } catch {
      resolve(false);
    }
  });
}

// Detailed variant that returns status and server error text if available
function postJsonWithProgressDetailed(url, payload, onProgress) {
  return new Promise((resolve) => {
    try {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', url);
      xhr.setRequestHeader('Content-Type', 'application/json');
      xhr.upload.onprogress = (e) => {
        if (!e.lengthComputable) return;
        const pct = Math.min(100, Math.max(0, Math.round((e.loaded / e.total) * 100)));
        try { onProgress && onProgress(pct); } catch {}
      };
      xhr.onreadystatechange = () => {
        if (xhr.readyState === 4) {
          const ok = xhr.status >= 200 && xhr.status < 300;
          let errorMessage = '';
          if (!ok) {
            try {
              const ct = xhr.getResponseHeader('Content-Type') || '';
              if (ct.includes('application/json')) {
                const obj = JSON.parse(xhr.responseText);
                if (obj && obj.error) errorMessage = String(obj.error);
              } else if (xhr.responseText) {
                errorMessage = xhr.responseText.slice(0, 200);
              }
            } catch {}
            console.error('Upload failed', { url, status: xhr.status, response: xhr.responseText });
          }
          resolve({ ok, status: xhr.status, body: xhr.responseText, errorMessage });
        }
      };
      xhr.onerror = () => resolve({ ok: false, status: 0, body: '', errorMessage: 'Network error' });
      xhr.send(JSON.stringify(payload));
    } catch (e) {
      resolve({ ok: false, status: 0, body: '', errorMessage: e?.message || 'Client error' });
    }
  });
}

// Basic drag-and-drop utility for staging areas
function setupDragAndDrop(targetEl, onFiles) {
  if (!targetEl) return;
  const enter = (e) => { e.preventDefault(); e.stopPropagation(); targetEl.classList.add('dragover'); };
  const over = (e) => { e.preventDefault(); e.stopPropagation(); };
  const leave = (e) => { e.preventDefault(); e.stopPropagation(); targetEl.classList.remove('dragover'); };
  const drop = (e) => {
    e.preventDefault(); e.stopPropagation(); targetEl.classList.remove('dragover');
    const files = e.dataTransfer?.files;
    if (files && files.length) onFiles(files);
  };
  targetEl.addEventListener('dragenter', enter);
  targetEl.addEventListener('dragover', over);
  targetEl.addEventListener('dragleave', leave);
  targetEl.addEventListener('drop', drop);
}
