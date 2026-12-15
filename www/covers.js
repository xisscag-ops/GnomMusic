// Сначала локальные файлы. Сеть используется только при включённой настройке.
function createCoverQueue({ enabled, current, library, changed, status }) {
  const native = window.Capacitor?.Plugins?.CoverArt;
  const http = window.Capacitor?.Plugins?.CapacitorHttp;
  const pending = new Set();
  const running = new Set();
  const site = /(?:https?:\/\/)?(?:www\.)?(?:[\p{L}\d-]+\.)+(?:ru|su|com|net|org|me|cc|uz|kz|ua|рф|pro|fm|to|club|info|xyz|biz|io|online|site)(?![\p{L}\d])(?:\/[^\s)\]]*)?|(?:^|[^\p{L}\d])muzmo(?:[.\s_-]+ru)?(?![\p{L}\d])/iu;
  const sites = new RegExp(site.source, 'giu');
  const keyOf = t => JSON.stringify([t.id, t.title]) + (site.test(t.title) ? ':clean' : '');
  const active = () => enabled() && !document.hidden;
  let catalog, length = -1, generation = 0, restoring = false;
  let found = 0, timer = null, lastStart = 0, offline = false;
  let appleAfter = 0;

  function normalize(value) {
    return String(value || '').toLowerCase().replace(/ё/g, 'е')
      .replace(/\.(mp3|wav|flac|m4a|ogg|aac|opus)$/i, '')
      .replace(/[\[(][^\])]*(?:official|audio|video|lyrics|клип|текст|kbps|кбит|\.ru|\.com)[^\])]*[\])]/gi, ' ')
      .replace(sites, ' ')
      .replace(/\b(?:128|192|256|320)\s*(?:kbps|kbit|kb\/s)\b|@\w+/gi, ' ')
      .replace(/[^\p{L}\p{N}]+/gu, ' ').trim().slice(0, 140);
  }

  function bestImage(rows, query) {
    const words = new Set(query.split(' '));
    let bestScore = 0, url = '';
    for (const row of rows) {
      if (site.test([row.title, row.trackName, row.artist?.name, row.artistName, row.album?.title, row.collectionName].join(' '))) continue;
      const title = normalize(row.title_short || row.title || row.trackName);
      if (!title) continue;
      const titleWords = title.split(' ');
      const candidate = new Set([...titleWords, ...normalize(row.artist?.name || row.artistName).split(' ')]);
      const overlap = [...words].filter(w => candidate.has(w)).length / words.size;
      const titleMatch = titleWords.filter(w => words.has(w)).length / titleWords.length;
      const score = overlap + titleMatch;
      if (titleMatch < 0.6 || overlap < 0.5 || score <= bestScore) continue;
      const src = row.album?.cover_big || row.album?.cover_medium ||
        row.artworkUrl100?.replace('100x100bb', '500x500bb');
      if (!/^https:\/\/[\w.-]+\.(dzcdn\.net|mzstatic\.com)\/[^"\\\s]+$/i.test(src || '')) continue;
      url = src;
      bestScore = score;
    }
    return url;
  }

  async function search(url) {
    if (http?.get) {
      const res = await http.get({ url, responseType: 'json', connectTimeout: 3500, readTimeout: 5000 });
      if (res.status !== 200) throw new Error('HTTP ' + res.status);
      return typeof res.data === 'string' ? JSON.parse(res.data) : res.data;
    }
    const res = await fetch(url, { credentials: 'omit', referrerPolicy: 'no-referrer', signal: AbortSignal.timeout(7000) });
    if (!res.ok) throw new Error('Search unavailable');
    return res.json();
  }

  async function load(track, key, valid, refresh = false) {
    if (!refresh && native && !site.test(track.title)) {
      const file = await native.loadCover({ key, path: track.nativePath || '', contentUri: track.contentUri || '' });
      if (file.path) return window.Capacitor.convertFileSrc(file.path);
    }
    const query = normalize(track.title.replace(/^\d{1,2}[._ -]+(?=\D)/, ''));
    if (!query || !navigator.onLine) return '';
    const term = encodeURIComponent(query);
    const urls = [
      'https://api.deezer.com/search?q=' + term + '&limit=8',
      'https://itunes.apple.com/search?entity=song&limit=8&term=' + term,
    ];
    for (const url of urls) {
      if (!valid()) return '';
      try {
        if (url.includes('itunes.apple.com')) {
          // Ограничиваем частоту обращений к запасному каталогу.
          const wait = Math.max(0, appleAfter - Date.now());
          appleAfter = Date.now() + wait + 3200;
          if (wait) await new Promise(resolve => setTimeout(resolve, wait));
          if (!valid()) return '';
        }
        const data = await search(url);
        const rows = data?.data || data?.results;
        if (!Array.isArray(rows)) throw new Error('Invalid catalog response');
        offline = false;
        const src = bestImage(rows, query);
        if (!src || !valid()) continue;
        if (native) {
          const saved = await native.loadCover({ key, url: src, refresh });
          if (saved.path) return window.Capacitor.convertFileSrc(saved.path) + (refresh ? '?v=' + Date.now() : '');
        } else {
          const image = new Image();
          image.referrerPolicy = 'no-referrer';
          image.src = src;
          await image.decode();
          return src;
        }
      } catch (_) {
        offline = true;
      }
    }
    return '';
  }

  function report() {
    status.hidden = !enabled() || !length;
    if (status.hidden) return;
    const count = 'Обложки: ' + found + ' из ' + length;
    status.textContent = restoring ? 'Читаем сохранённые обложки…'
      : !navigator.onLine ? count + ' · Нет сети'
      : offline ? count + ' · Каталог недоступен'
      : pending.size || running.size ? count + ' · Идёт поиск' : count;
  }

  function pump() {
    clearTimeout(timer);
    report();
    if (!active() || restoring || !pending.size || running.size >= 2) return;
    const selected = current();
    const priority = pending.has(selected);
    const wait = lastStart + (priority ? 100 : offline ? 3500 : 550) - Date.now();
    if (wait > 0) {
      timer = setTimeout(pump, wait);
      return;
    }
    const track = priority ? selected : pending.values().next().value;
    pending.delete(track);
    running.add(track);
    lastStart = Date.now();
    const version = generation;
    const key = keyOf(track);
    const valid = () => active() && version === generation && keyOf(track) === key;
    load(track, key, valid).then(src => {
      if (src && generation === version && keyOf(track) === key) {
        track.savedArt = 'url("' + src + '")';
        found++;
        changed(track);
      }
    }).catch(() => { offline = true; }).finally(() => {
      running.delete(track);
      if (version === generation && !active() && !track.savedArt) pending.add(track);
      pump();
    });
    pump();
  }

  async function rebuild() {
    const version = ++generation;
    catalog = library();
    length = catalog.length;
    pending.clear();
    found = 0;
    restoring = true;
    report();
    const missing = [];
    for (const track of catalog) {
      if (track.savedArt || track.art) found++;
      else missing.push(track);
    }
    if (native) {
      for (let i = 0; i < missing.length; i += 300) {
        const batch = missing.slice(i, i + 300);
        const saved = await native.savedCovers({ keys: batch.map(keyOf) }).catch(() => ({}));
        if (version !== generation) return;
        for (const [index, path] of Object.entries(saved)) {
          batch[index].savedArt = 'url("' + window.Capacitor.convertFileSrc(path) + '")';
          found++;
        }
      }
    }
    for (const track of missing) if (!track.savedArt) pending.add(track);
    restoring = false;
    changed();
    pump();
  }

  function sync(force = false) {
    if (!active()) {
      clearTimeout(timer);
      report();
      return;
    }
    if (force || library() !== catalog || length !== library().length) rebuild();
    else pump();
  }

  // A manual retry bypasses both local sources. Only replace after a successful download.
  async function refresh(track) {
    if (!active() || !navigator.onLine) return 'Нет подключения к интернету';
    if (running.has(track) || restoring) return 'Поиск уже идёт';
    const key = keyOf(track);
    const valid = () => active() && keyOf(track) === key && library().includes(track);
    pending.delete(track);
    running.add(track);
    report();
    try {
      const src = await load(track, key, valid, true);
      if (!valid()) return '';
      if (!src) return offline ? 'Каталог недоступен' : 'Обложка не найдена';
      if (!track.savedArt) found++;
      track.savedArt = 'url("' + src + '")';
      changed(track);
      return 'Обложка обновлена';
    } finally {
      running.delete(track);
      pump();
    }
  }

  function forget(track) {
    generation++;
    length = -1;
    pending.clear();
    track.savedArt = '';
    native?.removeCover({ key: keyOf(track) }).catch(() => {});
  }

  window.addEventListener('online', () => sync(true));
  function displayTitle(title) {
    if (!site.test(title)) return title;
    return title.replace(/\.(mp3|wav|flac|m4a|ogg|aac|opus)$/i, '').replace(sites, ' ').replace(/\(\s*\)|\[\s*\]/g, ' ')
      .replace(/^[\s_–|\-]+|[\s_–|\-]+$/g, '').replace(/\s+/g, ' ') || title;
  }
  return { sync, forget, refresh, displayTitle };
}
