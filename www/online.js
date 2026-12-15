// Public metadata only. Audio is fetched separately via the Audius download endpoint.
const MusicCatalog = (() => {
  const clean = value => String(value || '').replace(/\s+/g, ' ').trim().slice(0, 250);
  const normalize = value => clean(value).normalize('NFKC').toLowerCase().replace(/ё/g, 'е')
    .replace(/\.(mp3|wav|flac|m4a|ogg|aac|opus)$/i, '').replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
  const label = (artist, song) => {
    const name = clean(artist), title = clean(song);
    if (!title) return '';
    if (!name || normalize(title).startsWith(normalize(name) + ' ') && /^.+?\s[-–—]\s/.test(title)) return title;
    return clean(name + ' - ' + title);
  };

  async function request(url, text = false) {
    const http = window.Capacitor?.Plugins?.CapacitorHttp;
    let status, data;
    try {
      if (http?.get) {
        ({ status, data } = await http.get({ url, responseType: 'text', connectTimeout: 8000, readTimeout: 15000 }));
      } else {
        const res = await fetch(url, { credentials: 'omit', signal: AbortSignal.timeout(20000) });
        status = res.status;
        data = await res.text();
      }
    } catch (_) {
      throw new Error('Нет ответа от сервиса. Проверьте подключение.');
    }
    if (status === 451 && url.startsWith('https://api.audius.co/')) throw new Error('Audius недоступен в этом регионе.');
    if (status === 451) throw new Error('Сервис недоступен в этом регионе. Вставьте список песен текстом.');
    if ((status === 401 || status === 403) && !url.startsWith('https://api.audius.co/')) throw new Error('Сервис ограничил доступ. Проверьте публичность плейлиста или вставьте список текстом.');
    if (status === 429) throw new Error('Слишком много запросов. Повторите позже.');
    if (status !== 200) throw new Error('Сервис не открыл данные (HTTP ' + status + ').');
    if (text || typeof data !== 'string') return data;
    try { return JSON.parse(data); } catch (_) { throw new Error('Сервис вернул неожиданный ответ.'); }
  }

  async function search(query) {
    const term = clean(query).replace(/\s+[-–—]\s+/g, ' ');
    if (!normalize(term)) return [];
    const result = await request('https://api.audius.co/v1/tracks/search?limit=40&is_downloadable=true&query=' + encodeURIComponent(term));
    if (!Array.isArray(result?.data)) throw new Error('Поиск Audius сейчас недоступен.');
    return result.data.filter(t => t?.title && t.user?.name && /^[a-zA-Z0-9]{3,30}$/.test(t.id) &&
      t.is_downloadable === true && !t.is_download_gated && !t.download_conditions && !t.is_unlisted &&
      t.download?.url && /\.(mp3|wav|flac|m4a|aac|ogg)$/i.test(t.orig_filename || ''))
      .map(t => ({
        id: t.id, title: label(t.user.name, t.title), duration: Number(t.duration) || 0,
        format: t.orig_filename.split('.').pop().toUpperCase()
      }));
  }

  function playlist(name, titles, note = '') {
    const rows = [], seen = new Set();
    for (const raw of titles) {
      const title = clean(raw);
      const key = normalize(title);
      if (!key || seen.has(key)) continue;
      seen.add(key);
      rows.push({ title });
    }
    if (!rows.length) throw new Error('Нет доступных песен. Проверьте публичность ссылки или вставьте список текстом.');
    if (rows.length > 2000) throw new Error('Разделите список на части до 2000 песен.');
    return { name: clean(name).slice(0, 40) || 'Мой импорт', rows, note };
  }

  function fromText(source, name) {
    const lines = source.split(/\r?\n/).map(x => x.trim());
    const m3u = lines.some(x => /^#EXTINF:/i.test(x));
    const titles = [];
    for (const line of lines) {
      if (m3u) {
        if (/^#EXTINF:[^,]*,/i.test(line)) titles.push(line.slice(line.indexOf(',') + 1));
      } else if (line && !line.startsWith('#') && !/^https?:\/\//i.test(line)) {
        const entry = /\.(?:mp3|wav|flac|m4a|ogg|aac|opus)$/i.test(line)
          ? line.split(/[\\/]/).pop().replace(/\.[^.]+$/, '') : line;
        const value = entry.replace(/^\d+[.)]\s+/, '').replace(/\s+\d{1,2}:\d{2}$/, '');
        if (/^(?:track name|artist|исполнитель)\t/i.test(value)) continue;
        titles.push(value.replace(/\t+/, ' - '));
      }
    }
    return playlist(name, titles);
  }

  async function readList(input, name, live = () => true) {
    const source = input.trim();
    if (!/^https?:\/\//i.test(source)) return fromText(source, name);
    let url;
    try { url = new URL(source); } catch (_) { throw new Error('Проверьте ссылку на плейлист.'); }
    const host = url.hostname, path = url.pathname;
    if (/^music\.yandex\.(ru|com|kz|by|uz|com\.tr)$/.test(host)) {
      const modern = path.match(/^\/playlists\/([A-Za-z0-9._-]{3,100})\/?$/);
      const classic = path.match(/^\/users\/([^/]+)\/playlists\/(\d+)\/?$/);
      if (!modern && !classic) throw new Error('Скопируйте ссылку именно на плейлист Яндекс Музыки.');
      const route = modern ? 'playlist/' + modern[1]
        : 'users/' + encodeURIComponent(decodeURIComponent(classic[1])) + '/playlists/' + classic[2];
      const result = (await request('https://api.music.yandex.net/' + route))?.result;
      const list = result?.playlist || result;
      const entries = Array.isArray(list?.tracks) ? list.tracks : [];
      if (entries.length > 2000) throw new Error('Разделите список на части до 2000 песен.');
      const tracks = entries.map(row => row?.track || row);
      const idOf = track => String(track?.id ?? track ?? '').split(':')[0];
      const ids = [...new Set(tracks.filter(t => !t?.title).map(idOf).filter(id => /^\d{1,20}$/.test(id)))];
      const resolved = new Map();
      for (let i = 0; live() && i < ids.length; i += 100) {
        try {
          const info = await request('https://api.music.yandex.net/tracks?track-ids=' + ids.slice(i, i + 100).join(','));
          if (!Array.isArray(info?.result)) break;
          for (const track of info.result) resolved.set(idOf(track), track);
        } catch (error) {
          if (!resolved.size && !tracks.some(t => t?.title)) throw error;
          break;
        }
      }
      const names = tracks.map(item => {
        const track = item?.title ? item : resolved.get(idOf(item));
        return label(track?.artists?.map(a => a.name).join(', '), track?.title);
      }).filter(Boolean);
      return playlist(list?.title, names, names.length < (list?.trackCount || entries.length) ? 'Часть записей недоступна.' : '');
    }
    if (/^(www\.)?deezer\.com$/.test(host)) {
      const id = path.match(/^\/(?:[a-z]{2}\/)?playlist\/(\d+)\/?$/)?.[1];
      if (!id) throw new Error('Нужна полная ссылка deezer.com/playlist/…');
      const api = 'https://api.deezer.com/playlist/' + id;
      const first = await request(api);
      const rows = [...(first?.tracks?.data || [])];
      while (live() && rows.length && rows.length < first.nb_tracks && rows.length < 2000) {
        const page = await request(api + '/tracks?limit=100&index=' + rows.length);
        if (!page?.data?.length) break;
        rows.push(...page.data);
      }
      return playlist(first.title, rows.map(t => label(t.artist?.name, t.title)), rows.length < first.nb_tracks ? 'Показана доступная часть списка.' : '');
    }
    if (host === 'open.spotify.com') {
      const id = path.match(/^\/(?:intl-[a-z]+\/)?(?:embed\/)?playlist\/([A-Za-z0-9]{22})\/?$/)?.[1];
      if (!id) throw new Error('Нужна полная ссылка open.spotify.com/playlist/…');
      const html = await request('https://open.spotify.com/embed/playlist/' + id, true);
      const json = html.match(/<script[^>]+id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/)?.[1];
      const list = json && JSON.parse(json)?.props?.pageProps?.state?.data?.entity;
      return playlist(list?.title, (list?.trackList || []).map(t => label(t.subtitle, t.title)), 'Spotify показывает только доступные в виджете песни.');
    }
    throw new Error('Поддерживаются ссылки Яндекс Музыки, Deezer и Spotify. Для других сервисов вставьте названия построчно.');
  }
  return { search, normalize, readList };
})();

function createOnlineMusic({ library, storeList, addSong, open, close, showList }) {
  const byId = id => document.getElementById(id);
  const api = window.Capacitor?.Plugins?.MusicDownloads;
  const modal = byId('modalOnline'), query = byId('onlineQuery'), source = byId('onlineSource');
  const results = byId('onlineResults'), status = byId('onlineFeedback'), name = byId('onlineName');
  const actions = byId('onlineActions'), stop = byId('onlineCancel'), back = byId('backToImport');
  const songMode = byId('songMode'), listMode = byId('listMode');
  const searchForm = byId('internetSearch'), listForm = byId('internetImport');
  const { normalize } = MusicCatalog;
  let draft = null, target = null, fileName = '', operation = null, serial = 0;
  let downloadId = '', progressText = '';

  function busy(value) {
    stop.hidden = !value;
    modal.querySelectorAll('button:not(.modal-close):not(#onlineCancel), input, textarea').forEach(el => {
      if (value && !el.disabled) { el.disabled = true; el.dataset.busy = '1'; }
      if (!value && el.dataset.busy) { el.disabled = false; delete el.dataset.busy; }
    });
  }

  function cancel() {
    serial++;
    if (downloadId) api?.cancel().catch(() => {});
    downloadId = '';
    operation = null;
    busy(false);
  }

  async function run(task) {
    if (operation) return;
    const token = ++serial;
    const live = () => token === serial;
    operation = token;
    busy(true);
    try {
      await task(live);
    } catch (e) {
      if (live()) status.textContent = e.message || 'Ошибка загрузки. Попробуйте ещё раз.';
    } finally {
      if (live()) {
        downloadId = '';
        operation = null;
        busy(false);
      }
    }
  }

  api?.addListener?.('progress', info => {
    if (info.id !== downloadId || !operation) return;
    const size = info.total > 0 ? Math.floor(info.bytes * 100 / info.total) + '%' : (info.bytes / 1048576).toFixed(1) + ' МБ';
    status.textContent = progressText + ' · ' + size;
  });

  function mode(which) {
    const list = which !== 'song';
    songMode.setAttribute('aria-pressed', String(!list));
    listMode.setAttribute('aria-pressed', String(list));
    searchForm.hidden = list;
    listForm.hidden = which !== 'list';
    actions.hidden = which !== 'review';
    name.hidden = actions.hidden;
    back.hidden = !target;
    results.replaceChildren();
    status.textContent = '';
  }

  function reset(which) {
    cancel();
    draft = target = null;
    mode(which);
  }

  function start(which, value = '') {
    close();
    reset(which);
    query.value = value;
    open(modal);
  }

  function row(title, detail, action, callback) {
    const item = document.createElement('div'), label = document.createElement('span');
    const info = document.createElement('small'), button = document.createElement('button');
    item.className = 'online-row';
    label.textContent = title;
    info.textContent = detail;
    label.append(info);
    button.type = 'button';
    button.className = 'ghost-btn';
    button.textContent = action;
    button.disabled = !callback;
    button.setAttribute('aria-label', action + ' · ' + title);
    if (callback) button.addEventListener('click', () => callback(button));
    item.append(label, button);
    results.append(item);
    return { button, info };
  }

  function matchLocal() {
    const index = new Map(library().map(t => [normalize(t.title), t.id]));
    for (const entry of draft.rows) {
      if (!entry.trackId) entry.trackId = index.get(normalize(entry.title));
    }
  }

  function save() {
    draft.name = name.value.trim().slice(0, 40) || draft.name;
    draft.playlist = storeList(draft);
    return draft.playlist;
  }

  function review(message = '') {
    target = null;
    mode('review');
    matchLocal();
    name.value = draft.name;
    const missing = draft.rows.filter(entry => !entry.trackId).length;
    byId('onlineBatch').hidden = !missing;
    byId('onlineSave').textContent = draft.playlist ? 'К плейлисту' : 'Сохранить';
    status.textContent = [message, draft.note, 'На телефоне ' + (draft.rows.length - missing) + ' из ' + draft.rows.length + '.',
      missing ? 'Поиск отправит названия в Audius. Скачиваются только точные совпадения.' : ''].filter(Boolean).join(' ');
    draft.rows.forEach((entry, i) => {
      const loaded = Boolean(entry.trackId);
      row((i + 1) + '. ' + entry.title, loaded ? 'В медиатеке' : entry.note || 'Нет на телефоне',
        loaded ? '✓' : 'Найти', loaded ? null : () => {
          draft.name = name.value.trim() || draft.name;
          target = entry;
          mode('song');
          query.value = entry.title;
          find();
        });
    });
    results.scrollTop = 0;
  }

  async function download(song, live, prefix) {
    if (!api?.download) throw new Error('Для скачивания откройте Android-приложение.');
    downloadId = song.id;
    progressText = prefix + song.title;
    status.textContent = progressText;
    const file = await api.download({ id: song.id });
    // The native side may have committed the file just before a cancellation.
    const track = addSong(file, song);
    if (live()) downloadId = '';
    return track;
  }

  function find() {
    const term = query.value.trim();
    if (!term) return;
    query.blur();
    results.replaceChildren();
    status.textContent = 'Ищем на Audius…';
    run(async live => {
      const songs = await MusicCatalog.search(term);
      if (!live()) return;
      status.textContent = songs.length ? 'Доступно для скачивания · ' + songs.length : 'Открытых загрузок не найдено. Попробуйте другое название.';
      for (const song of songs) {
        const known = library().find(t => t.nativePath?.includes('/imported_tracks/audius-' + song.id + '.'));
        const length = Math.floor(song.duration / 60) + ':' + String(song.duration % 60).padStart(2, '0');
        row(song.title, 'Audius · ' + song.format + ' · ' + length, known ? target ? 'Добавить' : 'В медиатеке' : 'Скачать',
          known && !target ? null : button => run(async active => {
            const track = known || await download(song, active, '');
            if (!active()) return;
            if (target) {
              target.trackId = track.id;
              save();
              review('Добавлено в плейлист.');
            } else {
              button.textContent = 'В медиатеке';
              delete button.dataset.busy;
              button.disabled = true;
              status.textContent = 'Сохранено в «downloads» · ' + track.title;
            }
          }));
      }
    });
  }

  async function batch(live) {
    if (!api?.download) throw new Error('Для скачивания откройте Android-приложение.');
    matchLocal();
    save();
    const pending = draft.rows.filter(t => !t.trackId);
    let count = 0, errors = 0;
    for (const [index, entry] of pending.entries()) {
      if (!live()) return;
      const prefix = (index + 1) + ' / ' + pending.length + ' · ';
      status.textContent = prefix + entry.title;
      try {
        const songs = await MusicCatalog.search(entry.title);
        if (!live()) return;
        const matches = songs.filter(t => normalize(t.title) === normalize(entry.title));
        if (matches.length === 1) {
          const track = await download(matches[0], live, prefix);
          if (!live()) return;
          entry.trackId = track.id;
          save();
          count++;
        } else entry.note = matches.length ? 'Несколько версий' : 'Нет точного совпадения';
        errors = 0;
      } catch (e) {
        if (!live()) return;
        entry.note = e.message;
        downloadId = '';
        if (++errors >= 3 || /слишком много запросов|недостаточно места/i.test(e.message)) {
          review('Загрузка остановлена. ' + entry.note);
          return;
        }
      }
      if (index + 1 < pending.length) await new Promise(resolve => setTimeout(resolve, 600));
    }
    if (live()) review('Скачано: ' + count + '.');
  }

  searchForm.onsubmit = e => { e.preventDefault(); find(); };
  listForm.onsubmit = e => {
    e.preventDefault();
    source.blur();
    status.textContent = 'Получаем список…';
    run(async live => {
      const result = await MusicCatalog.readList(source.value, fileName, live);
      if (!live()) return;
      draft = result;
      review();
    });
  };
  songMode.onclick = () => reset('song');
  listMode.onclick = () => reset('list');
  back.onclick = () => review();
  stop.onclick = () => {
    cancel();
    if (draft && !target) review('Остановлено.');
    else status.textContent = 'Остановлено.';
  };
  byId('onlineSave').onclick = () => {
    const pl = save();
    close();
    showList(pl);
  };
  byId('onlineBatch').onclick = () => run(batch);
  const picker = byId('onlineFile');
  byId('onlineChoose').onclick = () => picker.click();
  source.oninput = () => { fileName = ''; };
  picker.onchange = async () => {
    const file = picker.files[0];
    if (!file) return;
    picker.value = '';
    if (file.size > 500000) { status.textContent = 'Файл больше 500 КБ.'; return; }
    try {
      source.value = await file.text();
      fileName = file.name.replace(/\.[^.]+$/, '');
      listForm.requestSubmit();
    } catch (_) { status.textContent = 'Не удалось прочитать файл.'; }
  };
  return {
    cancel, start,
    resume(pl) {
      start('list');
      draft = { name: pl.name, rows: pl.onlineTracks.filter(t => !t.trackId || pl.trackIds.includes(t.trackId)).map(t => ({...t})), playlist: pl };
      review();
    }
  };
}
