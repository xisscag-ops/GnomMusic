/* ==========================================================================
   Music Gnom v4 — Clean Library, Spinning Vinyl, Rename Track, Short=1/Large=Spin Swipe,
   likes/downloads Presets + Marquee Names, White Volume Glow, System Volume & MP3 Auto-Import
   ========================================================================== */

(() => {
  'use strict';

  const LIBRARY_STORAGE_KEY = 'music_gnom_library_v1';
  const SETTINGS_STORAGE_KEY = 'music_gnom_settings_v2';
  const RENAMED_TRACKS_KEY = 'music_gnom_renamed_tracks_v1';
  const PLAYLISTS_STORAGE_KEY = 'music_gnom_playlists_v1';
  const BLOB_DB_NAME = 'music_gnom_blobs_v1';
  const BLOB_STORE_NAME = 'audio_blobs';
  const LIKES_PLAYLIST_ID = 'p_likes';
  const DOWNLOADS_PLAYLIST_ID = 'p_downloads';

  // --- Обложки для предустановленных плейлистов (под обе темы) ---
  function makePlaylistArt(c1, c2, c3, accent, svgInner) {
    const svg = `
      <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200">
        <defs>
          <linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stop-color="${c1}"/>
            <stop offset="55%" stop-color="${c2}"/>
            <stop offset="100%" stop-color="${c3}"/>
          </linearGradient>
        </defs>
        <rect width="200" height="200" fill="url(#g)"/>
        ${svgInner}
      </svg>`;
    return `url('data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg.trim())}')`;
  }

  const HEART_ART_GREEN = makePlaylistArt(
    '#347971',
    '#16403e',
    '#0a1a22',
    '#7cfcdc',
    `<path d="M100 144 C100 144 48 112 48 77 C48 60 61 48 76 48 C86 48 95 54 100 63 C105 54 114 48 124 48 C139 48 152 60 152 77 C152 112 100 144 100 144 Z" fill="#7cfcdc"/>`
  );

  const DOWNLOADS_ART_GREEN = makePlaylistArt(
    '#34767f',
    '#183d49',
    '#06151b',
    '#7cfcdc',
    `<circle cx="100" cy="100" r="66" fill="#0e2429" stroke="#358977" stroke-width="5"/>
     <circle cx="100" cy="100" r="48" fill="none" stroke="#296356" stroke-width="2"/>
     <circle cx="100" cy="100" r="22" fill="#358977" stroke="#7cfcdc" stroke-width="2.5"/>
     <circle cx="100" cy="100" r="6.5" fill="#0e2429"/>`
  );

  const CUSTOM_PLAYLIST_ART_GREEN = makePlaylistArt(
    '#358977',
    '#1c4d48',
    '#0d232b',
    '#7cfcdc',
    `<circle cx="100" cy="100" r="46" fill="none" stroke="#7cfcdc" stroke-width="6"/>
     <circle cx="100" cy="100" r="15" fill="#7cfcdc"/>`
  );

  const HEART_ART_TAUPE = makePlaylistArt(
    '#6e6661',
    '#3d3835',
    '#1c1a19',
    '#ceb49a',
    `<path d="M100 144 C100 144 48 112 48 77 C48 60 61 48 76 48 C86 48 95 54 100 63 C105 54 114 48 124 48 C139 48 152 60 152 77 C152 112 100 144 100 144 Z" fill="#ceb49a"/>`
  );

  const DOWNLOADS_ART_TAUPE = makePlaylistArt(
    '#625b57',
    '#363230',
    '#181615',
    '#e3cfbc',
    `<circle cx="100" cy="100" r="66" fill="#1d1b1a" stroke="#7c736d" stroke-width="5"/>
     <circle cx="100" cy="100" r="48" fill="none" stroke="#3c3734" stroke-width="2"/>
     <circle cx="100" cy="100" r="22" fill="#837b78" stroke="#ceb49a" stroke-width="2.5"/>
     <circle cx="100" cy="100" r="6.5" fill="#1d1b1a"/>`
  );

  const CUSTOM_PLAYLIST_ART_TAUPE = makePlaylistArt(
    '#756d69',
    '#3f3a37',
    '#1d1b1a',
    '#ceb49a',
    `<circle cx="100" cy="100" r="46" fill="none" stroke="#ceb49a" stroke-width="6"/>
     <circle cx="100" cy="100" r="15" fill="#ceb49a"/>`
  );

  const HEART_ART_SAND = makePlaylistArt(
    '#877566',
    '#4d4239',
    '#211c18',
    '#e8ccaa',
    `<path d="M100 144 C100 144 48 112 48 77 C48 60 61 48 76 48 C86 48 95 54 100 63 C105 54 114 48 124 48 C139 48 152 60 152 77 C152 112 100 144 100 144 Z" fill="#e8ccaa"/>`
  );

  const DOWNLOADS_ART_SAND = makePlaylistArt(
    '#78685a',
    '#433a32',
    '#1c1815',
    '#f2dec4',
    `<circle cx="100" cy="100" r="66" fill="#201c19" stroke="#8e7d6e" stroke-width="5"/>
     <circle cx="100" cy="100" r="48" fill="none" stroke="#443b34" stroke-width="2"/>
     <circle cx="100" cy="100" r="22" fill="#a89480" stroke="#e8ccaa" stroke-width="2.5"/>
     <circle cx="100" cy="100" r="6.5" fill="#201c19"/>`
  );

  const CUSTOM_PLAYLIST_ART_SAND = makePlaylistArt(
    '#988678',
    '#52473d',
    '#201c19',
    '#e8ccaa',
    `<circle cx="100" cy="100" r="46" fill="none" stroke="#e8ccaa" stroke-width="6"/>
     <circle cx="100" cy="100" r="15" fill="#e8ccaa"/>`
  );

  const HEART_ART_LAVENDER = makePlaylistArt(
    '#5e6282',
    '#34364c',
    '#181924',
    '#c2afed',
    `<path d="M100 144 C100 144 48 112 48 77 C48 60 61 48 76 48 C86 48 95 54 100 63 C105 54 114 48 124 48 C139 48 152 60 152 77 C152 112 100 144 100 144 Z" fill="#c2afed"/>`
  );

  const DOWNLOADS_ART_LAVENDER = makePlaylistArt(
    '#525673',
    '#2d2f44',
    '#151621',
    '#ddd0fa',
    `<circle cx="100" cy="100" r="66" fill="#191a24" stroke="#6c7091" stroke-width="5"/>
     <circle cx="100" cy="100" r="48" fill="none" stroke="#34374f" stroke-width="2"/>
     <circle cx="100" cy="100" r="22" fill="#7d80a6" stroke="#c2afed" stroke-width="2.5"/>
     <circle cx="100" cy="100" r="6.5" fill="#191a24"/>`
  );

  const CUSTOM_PLAYLIST_ART_LAVENDER = makePlaylistArt(
    '#696d8a',
    '#3a3d56',
    '#181924',
    '#c2afed',
    `<circle cx="100" cy="100" r="46" fill="none" stroke="#c2afed" stroke-width="6"/>
     <circle cx="100" cy="100" r="15" fill="#c2afed"/>`
  );

  const MINI_VINYL_SVG = `
    <svg class="playlist-track-mini-vinyl" viewBox="0 0 60 60" fill="none" aria-hidden="true">
      <circle cx="30" cy="30" r="27" fill="var(--mini-vinyl-bg)" stroke="var(--panel-mid)" stroke-width="2.5" />
      <circle cx="30" cy="30" r="19" stroke="var(--panel-mid)" stroke-width="1.2" opacity="0.55" />
      <circle cx="30" cy="30" r="10" fill="var(--panel-green)" stroke="var(--accent-neon)" stroke-width="1.5" />
      <circle cx="30" cy="30" r="3" fill="var(--mini-vinyl-bg)" />
    </svg>`;

  // Встроенных треков нет — библиотека полностью чистая, только реальные треки пользователя
  let tracks = [];

  // Предустановленные плейлисты: только «likes» и «downloads»
  let playlists = [
    { id: LIKES_PLAYLIST_ID, name: 'likes', customArt: null, art: HEART_ART_GREEN, trackIds: [], pendingTrackKeys: [] },
    { id: DOWNLOADS_PLAYLIST_ID, name: 'downloads', customArt: null, art: DOWNLOADS_ART_GREEN, trackIds: [], pendingTrackKeys: [] },
  ];

  // --- Нативные мосты Capacitor (Android APK) ---
  function getNativeVolumePlugin() {
    return (window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.SystemVolume) || null;
  }

  function getNativeScannerPlugin() {
    return (window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.LocalMediaScanner) || null;
  }

  function getNativeBackgroundMediaPlugin() {
    return (window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.BackgroundMedia) || null;
  }

  function getNativeLibraryStoragePlugin() {
    return (window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.LibraryStorage) || null;
  }

  function convertNativeFilePath(filePath) {
    if (!filePath) return null;
    if (window.Capacitor && typeof window.Capacitor.convertFileSrc === 'function') {
      return window.Capacitor.convertFileSrc(filePath);
    }
    return filePath;
  }

  // --- Состояние приложения ---
  const state = {
    feedTracks: [],
    activeIndex: 0,
    isPlaying: false,
    currentTime: 0,
    volume: 100,
    usingSystemVolume: false,
    repeat: false,
    shuffle: false,
    playedTrackIds: new Set(),
    shuffleHistory: [],
    importedMp3Keys: new Set(),
    deletedMp3Keys: new Set(),
    renamedTitles: {}, // { [importKey || id]: 'Новое название' }
    theme: 'green',
    appearance: 'glass',
    autoImportMp3: false,
    noCovers: false,
    autoPlayOnScroll: true,
    softSnap: true,
    volumeKeyControls: true,
    selectedPlaylistId: null,
    openedPlaylistId: null,
    editingPlaylistId: null,
    editSelectedTrackIds: new Set(),
    addMode: false,
    eqBands: [0, 0, 0, 0, 0],
    playbackRate: 1.0,
    libraryUpdatedAt: 0,
    pendingBlobTracks: [],
    savedActiveTrackKey: null,
  };

  const VALID_THEMES = ['green', 'taupe', 'sand', 'lavender'];
  const THEME_LABELS = {
    green: 'Зелёный',
    taupe: 'Камень',
    sand: 'Песок',
    lavender: 'Лаванда',
  };
  const THEME_META_COLORS = {
    green: '#06161e',
    taupe: '#1c1819',
    sand: '#241411',
    lavender: '#141028',
  };

  function getDefaultArtForPlaylist(plId) {
    const t = state.theme;
    if (plId === LIKES_PLAYLIST_ID) {
      if (t === 'taupe') return HEART_ART_TAUPE;
      if (t === 'sand') return HEART_ART_SAND;
      if (t === 'lavender') return HEART_ART_LAVENDER;
      return HEART_ART_GREEN;
    }
    if (plId === DOWNLOADS_PLAYLIST_ID) {
      if (t === 'taupe') return DOWNLOADS_ART_TAUPE;
      if (t === 'sand') return DOWNLOADS_ART_SAND;
      if (t === 'lavender') return DOWNLOADS_ART_LAVENDER;
      return DOWNLOADS_ART_GREEN;
    }
    if (t === 'taupe') return CUSTOM_PLAYLIST_ART_TAUPE;
    if (t === 'sand') return CUSTOM_PLAYLIST_ART_SAND;
    if (t === 'lavender') return CUSTOM_PLAYLIST_ART_LAVENDER;
    return CUSTOM_PLAYLIST_ART_GREEN;
  }

  function refreshPlaylistDefaultArts() {
    playlists.forEach((pl) => {
      if (!pl.customArt) {
        pl.art = getDefaultArtForPlaylist(pl.id);
      }
    });
  }

  // ==========================================================================
  // IndexedDB для хранения вручную загруженных аудиофайлов (переживают обновления!)
  // ==========================================================================
  let blobDbPromise = null;

  function openAudioBlobDb() {
    if (blobDbPromise) return blobDbPromise;
    blobDbPromise = new Promise((resolve) => {
      if (typeof indexedDB === 'undefined') {
        resolve(null);
        return;
      }
      try {
        const req = indexedDB.open(BLOB_DB_NAME, 1);
        req.onupgradeneeded = () => {
          const db = req.result;
          if (!db.objectStoreNames.contains(BLOB_STORE_NAME)) {
            db.createObjectStore(BLOB_STORE_NAME);
          }
        };
        req.onsuccess = () => resolve(req.result);
        req.onerror = () => resolve(null);
      } catch (_) {
        resolve(null);
      }
    });
    return blobDbPromise;
  }

  async function saveAudioBlobToIdb(key, blob) {
    if (!key || !blob) return false;
    try {
      const db = await openAudioBlobDb();
      if (!db) return false;
      return await new Promise((resolve) => {
        const tx = db.transaction(BLOB_STORE_NAME, 'readwrite');
        tx.objectStore(BLOB_STORE_NAME).put(blob, key);
        tx.oncomplete = () => resolve(true);
        tx.onerror = () => resolve(false);
      });
    } catch (_) {
      return false;
    }
  }

  async function loadAudioBlobFromIdb(key) {
    if (!key) return null;
    try {
      const db = await openAudioBlobDb();
      if (!db) return null;
      return await new Promise((resolve) => {
        const tx = db.transaction(BLOB_STORE_NAME, 'readonly');
        const req = tx.objectStore(BLOB_STORE_NAME).get(key);
        req.onsuccess = () => resolve(req.result || null);
        req.onerror = () => resolve(null);
      });
    } catch (_) {
      return null;
    }
  }

  async function deleteAudioBlobFromIdb(key) {
    if (!key) return;
    try {
      const db = await openAudioBlobDb();
      if (!db) return;
      const tx = db.transaction(BLOB_STORE_NAME, 'readwrite');
      tx.objectStore(BLOB_STORE_NAME).delete(key);
    } catch (_) {}
  }

  // ==========================================================================
  // Надёжное 3-уровневое сохранение: localStorage + IndexedDB + Native LibraryStorage
  // ==========================================================================
  let nativeSaveTimer = null;

  function collectPlaylistTrackKeys(pl, byId, loadedKeys) {
    const orderedKeys = [];
    const seen = new Set();

    // 1. Все уже загруженные треки плейлиста
    if (Array.isArray(pl.trackIds)) {
      pl.trackIds.forEach((id) => {
        const t = byId.get(id);
        if (!t) return;
        const key = t.importKey || t.id;
        if (key && !seen.has(key)) {
          seen.add(key);
          orderedKeys.push(key);
        }
      });
    }

    // 2. Сохраняем ещё не гидратированные ключи (чтобы НИКОГДА не стереть треки до завершения скана!)
    if (Array.isArray(pl.pendingTrackKeys)) {
      pl.pendingTrackKeys.forEach((key) => {
        if (!key || seen.has(key) || state.deletedMp3Keys.has(key)) return;
        const alreadyLoaded = loadedKeys.has(key);
        if (!alreadyLoaded) {
          seen.add(key);
          orderedKeys.push(key);
        }
      });
    }

    return orderedKeys;
  }

  function buildLibrarySnapshot() {
    const activeTrack = state.feedTracks[state.activeIndex] || null;
    const activeTrackKey = activeTrack ? (activeTrack.importKey || activeTrack.id) : state.savedActiveTrackKey;

    const savedTracks = tracks
      .filter((t) => Boolean(t && (t.nativePath || t.contentUri || t.isBlobStored)))
      .map((t) => ({
        id: t.id,
        importKey: t.importKey || t.id,
        nativePath: t.nativePath || null,
        contentUri: t.contentUri || null,
        title: t.title || 'Без названия',
        duration: Number.isFinite(t.duration) && t.duration > 0 ? t.duration : 0,
        isBlobStored: Boolean(t.isBlobStored),
      }));

    // Добавляем ещё не загруженные blob-треки, чтобы не потерять их при раннем сохранении
    if (Array.isArray(state.pendingBlobTracks) && state.pendingBlobTracks.length > 0) {
      const existingKeys = new Set(savedTracks.map((t) => t.importKey));
      state.pendingBlobTracks.forEach((bt) => {
        if (bt && bt.importKey && !existingKeys.has(bt.importKey) && !state.deletedMp3Keys.has(bt.importKey)) {
          savedTracks.push(bt);
          existingKeys.add(bt.importKey);
        }
      });
    }

    const byId = new Map(tracks.map(t => [t.id, t]));
    const loadedKeys = new Set(tracks.map(t => t.importKey || t.id));
    const savedPlaylists = playlists.map((pl) => ({
      id: pl.id,
      name: pl.name,
      customArt: pl.customArt || null,
      trackKeys: collectPlaylistTrackKeys(pl, byId, loadedKeys),
      onlineTracks: pl.onlineTracks,
    }));

    return {
      version: 1,
      updatedAt: Date.now(),
      tracks: savedTracks,
      playlists: savedPlaylists,
      deletedMp3Keys: Array.from(state.deletedMp3Keys),
      renamedTitles: state.renamedTitles,
      selectedPlaylistId: state.selectedPlaylistId,
      activeTrackKey: activeTrackKey || null,
      settings: {
        theme: state.theme,
        appearance: state.appearance,
        autoImportMp3: state.autoImportMp3,
        noCovers: state.noCovers,
        autoPlayOnScroll: state.autoPlayOnScroll,
        softSnap: state.softSnap,
        volumeKeyControls: state.volumeKeyControls,
        shuffle: state.shuffle,
        playbackRate: state.playbackRate,
        eqBands: state.eqBands.slice(),
      },
    };
  }

  function flushNativeLibrarySave(rawJson = null, addedIds = []) {
    if (nativeSaveTimer !== null) {
      clearTimeout(nativeSaveTimer);
      nativeSaveTimer = null;
    }
    const nativeStorage = getNativeLibraryStoragePlugin();
    if (!nativeStorage || typeof nativeStorage.saveState !== 'function') return;
    try {
      const json = rawJson || JSON.stringify(buildLibrarySnapshot());
      nativeStorage.saveState({ json, addedIds }).catch(() => {});
    } catch (_) {}
  }

  function updateBackupStatusTextUI() {
    if (typeof el === 'undefined' || !el || !el.backupStatusText) return;
    const tCount = tracks.length;
    const pCount = playlists.length;
    el.backupStatusText.textContent = `Автосохранение: ${pluralTracks(tCount)}, плейлистов: ${pCount}`;
  }

  function saveLibraryState(immediateNative = false, addedIds = []) {
    try {
      const snap = buildLibrarySnapshot();
      state.libraryUpdatedAt = snap.updatedAt;
      const json = JSON.stringify(snap);
      // Large libraries can exceed the WebView quota. Always flush the native copy.
      try {
        localStorage.setItem(SETTINGS_STORAGE_KEY, JSON.stringify(snap.settings));
        localStorage.setItem(LIBRARY_STORAGE_KEY, json);
        localStorage.setItem(RENAMED_TRACKS_KEY, JSON.stringify(snap.renamedTitles));
        localStorage.setItem(PLAYLISTS_STORAGE_KEY, JSON.stringify(snap.playlists));
      } catch (_) {}

      if (immediateNative) {
        flushNativeLibrarySave(json, addedIds);
      } else {
        if (nativeSaveTimer !== null) clearTimeout(nativeSaveTimer);
        nativeSaveTimer = setTimeout(() => {
          nativeSaveTimer = null;
          flushNativeLibrarySave(json);
        }, 250);
      }
      updateBackupStatusTextUI();
    } catch (_) {}
  }

  function saveSettings() {
    saveLibraryState(false);
  }

  function saveRenamedTitles() {
    saveLibraryState(false);
  }

  function savePlaylistsToStorage() {
    saveLibraryState(false);
  }

  function hydratePendingPlaylistTracks(track) {
    if (!track) return;
    const key = track.importKey || track.id;
    playlists.forEach((pl) => {
      if (Array.isArray(pl.pendingTrackKeys) && pl.pendingTrackKeys.includes(key)) {
        if (!pl.trackIds.includes(track.id)) {
          pl.trackIds.push(track.id);
        }
      }
    });
  }

  function applySettingsObject(saved) {
    if (!saved || typeof saved !== 'object') return;
    state.appearance = saved.appearance === 'plain' ? 'plain' : 'glass';
    if (VALID_THEMES.includes(saved.theme)) state.theme = saved.theme;
    if (typeof saved.autoImportMp3 === 'boolean') state.autoImportMp3 = saved.autoImportMp3;
    if (typeof saved.noCovers === 'boolean') state.noCovers = saved.noCovers;
    if (typeof saved.autoPlayOnScroll === 'boolean') state.autoPlayOnScroll = saved.autoPlayOnScroll;
    if (typeof saved.softSnap === 'boolean') state.softSnap = saved.softSnap;
    if (typeof saved.volumeKeyControls === 'boolean') state.volumeKeyControls = saved.volumeKeyControls;
    if (typeof saved.shuffle === 'boolean') state.shuffle = saved.shuffle;
    if (typeof saved.playbackRate === 'number' && Number.isFinite(saved.playbackRate)) {
      state.playbackRate = Math.max(0.5, Math.min(1.5, Math.round(saved.playbackRate * 1000) / 1000));
    }
    if (Array.isArray(saved.eqBands) && saved.eqBands.length === 5) {
      state.eqBands = saved.eqBands.map((v) => {
        const n = Number(v);
        return Number.isFinite(n) ? Math.max(-12, Math.min(12, Math.round(n))) : 0;
      });
    }
  }

  function applyLibrarySnapshot(snap) {
    if (!snap || typeof snap !== 'object') return false;

    if (snap.settings) applySettingsObject(snap.settings);
    if (snap.renamedTitles && typeof snap.renamedTitles === 'object') {
      state.renamedTitles = { ...state.renamedTitles, ...snap.renamedTitles };
    }
    if (Array.isArray(snap.deletedMp3Keys)) {
      state.deletedMp3Keys = new Set(snap.deletedMp3Keys.filter(Boolean));
    }
    if (typeof snap.updatedAt === 'number') {
      state.libraryUpdatedAt = snap.updatedAt;
    }
    if (typeof snap.selectedPlaylistId === 'string' || snap.selectedPlaylistId === null) {
      state.selectedPlaylistId = snap.selectedPlaylistId;
    }
    if (typeof snap.activeTrackKey === 'string') {
      state.savedActiveTrackKey = snap.activeTrackKey;
    }

    // 1. Восстанавливаем плейлисты (сохраняя порядок, кастомные обложки и ключи треков)
    if (Array.isArray(snap.playlists) && snap.playlists.length > 0) {
      playlists = snap.playlists.map((item) => ({
        id: item.id || `p_${Date.now()}_${Math.random().toString(36).slice(2, 5)}`,
        name: item.name || 'Плейлист',
        customArt: item.customArt || null,
        art: item.customArt ? `url('${item.customArt}')` : getDefaultArtForPlaylist(item.id),
        trackIds: [],
        pendingTrackKeys: Array.isArray(item.trackKeys) ? item.trackKeys.filter(Boolean) : [],
        onlineTracks: Array.isArray(item.onlineTracks) ? item.onlineTracks.slice(0, 2000)
          .filter(row => typeof row?.title === 'string').map(row => ({
            title: row.title.slice(0, 250), trackId: typeof row.trackId === 'string' ? row.trackId : undefined,
          })) : undefined,
      }));
    } else {
      refreshPlaylistDefaultArts();
    }

    // 2. Восстанавливаем треки в точном сохранённом порядке
    tracks = [];
    state.importedMp3Keys.clear();
    state.pendingBlobTracks = [];

    if (Array.isArray(snap.tracks)) {
      snap.tracks.forEach((item) => {
        if (!item) return;
        const key = item.importKey || item.nativePath || item.id;
        if (!key || state.deletedMp3Keys.has(key) || state.importedMp3Keys.has(key)) return;

        if (item.nativePath) {
          const playableSrc = convertNativeFilePath(item.nativePath);
          if (!playableSrc) return;
          const restoredTrack = {
            id: item.id || `mp3_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
            importKey: key,
            nativePath: item.nativePath,
            contentUri: item.contentUri || null,
            title: state.renamedTitles[key] || item.title || 'MP3 трек',
            duration: Number.isFinite(item.duration) && item.duration > 0 ? item.duration : 0,
            art: null,
            src: playableSrc,
            isBlobStored: false,
          };
          state.importedMp3Keys.add(key);
          tracks.push(restoredTrack);
        } else if (item.isBlobStored) {
          state.pendingBlobTracks.push({
            id: item.id || `local_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
            importKey: key,
            title: state.renamedTitles[key] || item.title || 'Трек',
            duration: Number.isFinite(item.duration) && item.duration > 0 ? item.duration : 0,
            isBlobStored: true,
          });
        }
      });
    }

    // 3. Гидратируем плейлисты с сохранением точного порядка треков внутри каждого плейлиста
    const trackByKey = new Map();
    tracks.forEach((t) => trackByKey.set(t.importKey || t.id, t));
    playlists.forEach((pl) => {
      pl.trackIds = [];
      if (Array.isArray(pl.pendingTrackKeys)) {
        pl.pendingTrackKeys.forEach((key) => {
          const t = trackByKey.get(key);
          if (t && !pl.trackIds.includes(t.id)) {
            pl.trackIds.push(t.id);
          }
        });
      }
    });

    return true;
  }

  function loadInitialStorageSync() {
    // 1. Сначала пробуем единый новый снимок библиотеки
    try {
      const rawLib = localStorage.getItem(LIBRARY_STORAGE_KEY);
      if (rawLib) {
        const parsed = JSON.parse(rawLib);
        if (parsed && typeof parsed === 'object') {
          applyLibrarySnapshot(parsed);
          return;
        }
      }
    } catch (_) {}

    // 2. Миграция со старых версий (v1..v16), чтобы при первом обновлении ничего не пропало
    try {
      const rawSettings = localStorage.getItem(SETTINGS_STORAGE_KEY);
      if (rawSettings) applySettingsObject(JSON.parse(rawSettings));
    } catch (_) {}

    try {
      const rawRenames = localStorage.getItem(RENAMED_TRACKS_KEY);
      if (rawRenames) {
        const parsed = JSON.parse(rawRenames);
        if (parsed && typeof parsed === 'object') state.renamedTitles = parsed;
      }
    } catch (_) {}

    try {
      const rawPls = localStorage.getItem(PLAYLISTS_STORAGE_KEY);
      if (rawPls) {
        const parsed = JSON.parse(rawPls);
        if (Array.isArray(parsed) && parsed.length > 0) {
          playlists = parsed.map((item) => ({
            id: item.id,
            name: item.name || 'Плейлист',
            customArt: item.customArt || null,
            art: item.customArt ? `url('${item.customArt}')` : getDefaultArtForPlaylist(item.id),
            trackIds: [],
            pendingTrackKeys: Array.isArray(item.trackKeys) ? item.trackKeys : [],
          }));
        }
      }
    } catch (_) {}

    refreshPlaylistDefaultArts();
  }

  loadInitialStorageSync();

  // --- DOM элементы ---
  const el = {
    app: document.getElementById('app'),
    feedViewport: document.getElementById('feedViewport'),
    feedScroller: document.getElementById('feedScroller'),
    feedList: document.getElementById('feedList'),
    feedEmpty: document.getElementById('feedEmpty'),
    btnEmptyUpload: document.getElementById('btnEmptyUpload'),
    btnEmptyScan: document.getElementById('btnEmptyScan'),
    feedLoader: document.getElementById('feedLoader'),
    feedLoaderText: document.getElementById('feedLoaderText'),
    btnFeedResetPlaylist: document.getElementById('btnFeedResetPlaylist'),
    feedCardTemplate: document.getElementById('feedCardTemplate'),
    controlsDock: document.getElementById('controlsDock'),
    timeCurrent: document.getElementById('timeCurrent'),
    timeDuration: document.getElementById('timeDuration'),
    progressTrack: document.getElementById('progressTrack'),
    progressFill: document.getElementById('progressFill'),
    progressThumb: document.getElementById('progressThumb'),
    btnRepeat: document.getElementById('btnRepeat'),
    btnPrev: document.getElementById('btnPrev'),
    btnPlayPause: document.getElementById('btnPlayPause'),
    btnNext: document.getElementById('btnNext'),
    btnShuffle: document.getElementById('btnShuffle'),
    playlistsDock: document.getElementById('playlistsDock'),
    playlistsStrip: document.getElementById('playlistsStrip'),
    btnAddToPlaylist: document.getElementById('btnAddToPlaylist'),
    volumeValue: document.getElementById('volumeValue'),
    volumeTrack: document.getElementById('volumeTrack'),
    volumeTicks: document.getElementById('volumeTicks'),
    volumeThumb: document.getElementById('volumeThumb'),
    btnSearch: document.getElementById('btnSearch'),
    modalSearch: document.getElementById('modalSearch'),
    searchTracksInput: document.getElementById('searchTracksInput'),
    btnClearSearch: document.getElementById('btnClearSearch'),
    searchResultsMeta: document.getElementById('searchResultsMeta'),
    searchResultsList: document.getElementById('searchResultsList'),
    btnEq: document.getElementById('btnEq'),
    btnCreatePlaylist: document.getElementById('btnCreatePlaylist'),
    btnSettings: document.getElementById('btnSettings'),
    modalPlaylist: document.getElementById('modalPlaylist'),
    playlistModalCover: document.getElementById('playlistModalCover'),
    playlistModalTitle: document.getElementById('playlistModalTitle'),
    playlistModalSub: document.getElementById('playlistModalSub'),
    btnPlayOpenedPlaylist: document.getElementById('btnPlayOpenedPlaylist'),
    btnExitPlaylistMode: document.getElementById('btnExitPlaylistMode'),
    btnDeleteOpenedPlaylist: document.getElementById('btnDeleteOpenedPlaylist'),
    playlistTracksList: document.getElementById('playlistTracksList'),
    modalRenameTrack: document.getElementById('modalRenameTrack'),
    renameTrackForm: document.getElementById('renameTrackForm'),
    renameTrackInput: document.getElementById('renameTrackInput'),
    modalEq: document.getElementById('modalEq'),
    modalAdd: document.getElementById('modalAdd'),
    modalSettings: document.getElementById('modalSettings'),
    eqSliders: document.getElementById('eqSliders'),
    eqPresets: document.getElementById('eqPresets'),
    createPlaylistForm: document.getElementById('createPlaylistForm'),
    newPlaylistName: document.getElementById('newPlaylistName'),
    playlistNameCount: document.getElementById('playlistNameCount'),
    createPlaylistBtn: document.getElementById('createPlaylistBtn'),
    chooseNewCover: document.getElementById('chooseNewCover'),
    newCoverInput: document.getElementById('newCoverInput'),
    newCoverPreview: document.getElementById('newCoverPreview'),
    clearNewCover: document.getElementById('clearNewCover'),
    includeTrackRow: document.getElementById('includeTrackRow'),
    includeTrack: document.getElementById('includeTrack'),
    includeTrackTitle: document.getElementById('includeTrackTitle'),
    audioFileInput: document.getElementById('audioFileInput'),
    toggleAutoImportMp3: document.getElementById('toggleAutoImportMp3'),
    autoImportStatus: document.getElementById('autoImportStatus'),
    btnScanMp3Now: document.getElementById('btnScanMp3Now'),
    btnPullAllPhoneMp3: document.getElementById('btnPullAllPhoneMp3'),
    mp3QuickInput: document.getElementById('mp3QuickInput'),
    toggleOnlineCovers: document.getElementById('toggleOnlineCovers'),
    toggleNoCovers: document.getElementById('toggleNoCovers'),
    toggleAutoPlay: document.getElementById('toggleAutoPlay'),
    toggleSoftSnap: document.getElementById('toggleSoftSnap'),
    toggleVolumeKeyControls: document.getElementById('toggleVolumeKeyControls'),
    modalPlaylistEdit: document.getElementById('modalPlaylistEdit'),
    playlistEditCover: document.getElementById('playlistEditCover'),
    playlistEditTitle: document.getElementById('playlistEditTitle'),
    playlistEditPos: document.getElementById('playlistEditPos'),
    playlistCoverInput: document.getElementById('playlistCoverInput'),
    btnResetPlaylistCover: document.getElementById('btnResetPlaylistCover'),
    btnMovePlaylistLeft: document.getElementById('btnMovePlaylistLeft'),
    btnMovePlaylistRight: document.getElementById('btnMovePlaylistRight'),
    btnEditSelectAll: document.getElementById('btnEditSelectAll'),
    playlistEditTracksList: document.getElementById('playlistEditTracksList'),
    btnRemoveSelectedTracks: document.getElementById('btnRemoveSelectedTracks'),
    themeSwitcher: document.getElementById('themeSwitcher'),
    btnPickAudioFiles: document.getElementById('btnPickAudioFiles'),
    btnShareTrackTelegram: document.getElementById('btnShareTrackTelegram'),
    backupStatusText: document.getElementById('backupStatusText'),
    btnExportTelegram: document.getElementById('btnExportTelegram'),
    btnExportBackup: document.getElementById('btnExportBackup'),
    btnImportBackup: document.getElementById('btnImportBackup'),
    backupImportInput: document.getElementById('backupImportInput'),
    btnResetPlaylistFilter: document.getElementById('btnResetPlaylistFilter'),
    toast: document.getElementById('toast'),
  };

  // --- Утилиты ---
  function formatTime(sec) {
    if (!sec || !Number.isFinite(sec) || sec <= 0) return '0:00';
    const safe = Math.max(0, Math.floor(sec));
    const m = Math.floor(safe / 60);
    const s = safe % 60;
    return `${m}:${String(s).padStart(2, '0')}`;
  }

  function formatDurationLabel(sec) {
    if (!sec || !Number.isFinite(sec) || sec <= 0) return '--:--';
    return formatTime(sec);
  }

  function pluralTracks(n) {
    const mod10 = n % 10;
    const mod100 = n % 100;
    if (mod10 === 1 && mod100 !== 11) return `${n} трек`;
    if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return `${n} трека`;
    return `${n} треков`;
  }

  function isMp3File(file) {
    if (!file) return false;
    const name = (file.name || '').toLowerCase();
    const type = (file.type || '').toLowerCase();
    return name.endsWith('.mp3') || type === 'audio/mpeg' || type === 'audio/mp3';
  }

  let toastTimer = null;
  function showToast(msg) {
    el.toast.textContent = msg;
    el.toast.classList.add('is-visible');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.toast.classList.remove('is-visible'), 2200);
  }

  function getPlaylistTracks(pl) {
    if (!pl) return [];
    const byId = new Map(tracks.map(t => [t.id, t]));
    return pl.trackIds
      .map(id => byId.get(id))
      .filter(Boolean);
  }

  function getCurrentTrack() {
    if (!state.feedTracks.length) return null;
    const safeIdx = Math.max(0, Math.min(state.feedTracks.length - 1, state.activeIndex));
    state.activeIndex = safeIdx;
    return state.feedTracks[safeIdx];
  }

  function markTrackAsPlayed(track) {
    if (track && track.id) {
      state.playedTrackIds.add(track.id);
    }
  }

  // ==========================================================================
  // Auto-Import MP3 into «downloads» (Android MediaStore + Browser Uploads)
  // ==========================================================================
  function ensureLikesPlaylist() {
    let likesPl = playlists.find((p) => p.id === LIKES_PLAYLIST_ID);
    if (!likesPl) {
      likesPl = playlists.find((p) => {
        const n = (p.name || '').trim().toLowerCase();
        return n === 'likes' || n === 'лайки';
      });
    }
    if (!likesPl) {
      likesPl = {
        id: LIKES_PLAYLIST_ID,
        name: 'likes',
        customArt: null,
        art: getDefaultArtForPlaylist(LIKES_PLAYLIST_ID),
        trackIds: [],
      };
      playlists.unshift(likesPl);
    }
    return likesPl;
  }

  function ensureDownloadsPlaylist() {
    let dl = playlists.find((p) => p.id === DOWNLOADS_PLAYLIST_ID);
    if (!dl) {
      dl = {
        id: DOWNLOADS_PLAYLIST_ID,
        name: 'downloads',
        art: getDefaultArtForPlaylist(DOWNLOADS_PLAYLIST_ID),
        trackIds: [],
      };
      // Ставим сразу после likes, если likes существует
      const likesIdx = playlists.findIndex((p) => p.id === LIKES_PLAYLIST_ID);
      if (likesIdx >= 0) {
        playlists.splice(likesIdx + 1, 0, dl);
      } else {
        playlists.unshift(dl);
      }
    }
    return dl;
  }

  function updateAutoImportStatusUI(customNote = null) {
    const dl = playlists.find((p) => p.id === DOWNLOADS_PLAYLIST_ID);
    const count = dl ? getPlaylistTracks(dl).length : 0;
    const hasNative = Boolean(getNativeScannerPlugin());

    el.autoImportStatus.textContent = customNote ||
      (state.autoImportMp3 ? 'Активно' : 'Выключено') + ' · ' + pluralTracks(count);

    el.btnScanMp3Now.textContent = hasNative ? 'Сканировать MP3' : 'Выбрать MP3';
  }

  function extractFilenameFromPath(filePath) {
    if (!filePath) return '';
    const parts = String(filePath).split(/[\\/]/);
    return (parts[parts.length - 1] || '').replace(/\.[^/.]+$/, '');
  }

  function addNativeMp3EntriesToDownloads(entries, { silent = false, keepSelection = false } = {}) {
    if (!Array.isArray(entries) || entries.length === 0) {
      updateAutoImportStatusUI();
      return 0;
    }

    const dl = ensureDownloadsPlaylist();
    const addedIds = [];
    let addedCount = 0;
    const hadNoTracks = tracks.length === 0;

    entries.forEach((item) => {
      const key = item.path || `media_${item.id}` || item.displayName;
      if (!key || state.importedMp3Keys.has(key) || state.deletedMp3Keys.has(key)) return;

      const playableSrc = convertNativeFilePath(item.path);
      if (!playableSrc) return;

      const rawTitle = (item.title || '').trim();
      const rawArtist = (item.artist || '').trim();
      const fallbackName = (item.displayName || '').replace(/\.[^/.]+$/, '').trim() || extractFilenameFromPath(item.path) || 'MP3 трек';

      let displayTitle = fallbackName;
      const validArtist = rawArtist && rawArtist.toLowerCase() !== '<unknown>' && rawArtist.toLowerCase() !== 'unknown';
      const validTitle = rawTitle && rawTitle.toLowerCase() !== '<unknown>';
      if (validTitle && validArtist) {
        displayTitle = `${rawArtist} - ${rawTitle}`;
      } else if (validTitle) {
        displayTitle = rawTitle;
      }

      // Применяем ранее сохранённое переименование пользователя, если есть
      if (state.renamedTitles[key]) {
        displayTitle = state.renamedTitles[key];
      }

      const rawDurMs = Number(item.durationMs) || 0;
      const durationSec = rawDurMs > 0 ? Math.max(1, Math.round(rawDurMs / 1000)) : 0;

      const newTrack = {
        id: `mp3_${item.id || Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        importKey: key,
        nativePath: item.path || null,
        contentUri: item.contentUri || null,
        title: displayTitle,
        duration: durationSec,
        art: null, // Нет обложки -> показывается вращающаяся пластинка!
        src: playableSrc,
      };

      state.importedMp3Keys.add(key);
      tracks.unshift(newTrack);
      hydratePendingPlaylistTracks(newTrack);
      if (!dl.trackIds.includes(newTrack.id)) {
        dl.trackIds.unshift(newTrack.id);
      }
      addedIds.push(newTrack.id);
      addedCount += 1;
    });

    if (addedCount > 0) {
      if (hadNoTracks || state.selectedPlaylistId === null || state.selectedPlaylistId === DOWNLOADS_PLAYLIST_ID) {
        const keepCurrentId = getCurrentTrack() ? getCurrentTrack().id : null;
        rebuildFeed({
          playlistId: state.selectedPlaylistId,
          startIndex: 0,
          preserveTime: Boolean(keepCurrentId && (state.isPlaying || keepSelection)),
          keepTrackId: state.isPlaying || keepSelection ? keepCurrentId : null,
        });
      } else {
        coverQueue.sync();
        renderPlaylists();
      }

      // Если сейчас открыто окно плейлиста downloads — сразу обновим список
      if (!el.modalPlaylist.hidden && state.openedPlaylistId === DOWNLOADS_PLAYLIST_ID) {
        openPlaylistModal(dl);
      }

      saveLibraryState(true, addedIds);

      if (!silent) {
        showToast(`В «downloads» добавлено MP3: ${addedCount}`);
      }
    }

    updateAutoImportStatusUI();
    return addedCount;
  }

  let nativeScannerListenerAttached = false;

  async function syncNativeMp3Scanner({ requestPermission = false, silent = false } = {}) {
    const scanner = getNativeScannerPlugin();
    if (!scanner) {
      updateAutoImportStatusUI();
      return;
    }

    try {
      if (!nativeScannerListenerAttached && typeof scanner.addListener === 'function') {
        nativeScannerListenerAttached = true;
        scanner.addListener('newMp3Found', (payload) => {
          if (!state.autoImportMp3) return;
          if (payload && Array.isArray(payload.tracks)) {
            addNativeMp3EntriesToDownloads(payload.tracks, { silent: false });
          }
        });
      }

      if (state.autoImportMp3) {
        ensureDownloadsPlaylist();
        renderPlaylists();

        const method = requestPermission && typeof scanner.requestPermissionsAndScan === 'function'
          ? scanner.requestPermissionsAndScan()
          : scanner.scanMp3();

        const res = await method;
        if (res && res.granted === false) {
          updateAutoImportStatusUI('Нужен доступ к аудиофайлам телефона');
          if (!silent) showToast('Разрешите доступ к аудио для поиска MP3');
          return;
        }

        if (typeof scanner.startWatching === 'function') {
          scanner.startWatching().catch(() => {});
        }

        const list = (res && Array.isArray(res.tracks)) ? res.tracks : [];
        const added = addNativeMp3EntriesToDownloads(list, { silent });
        if (!silent && added === 0) {
          showToast(list.length > 0 ? `Все MP3 (${list.length}) уже в «downloads»` : 'MP3-файлы на телефоне не найдены');
        }
      } else if (typeof scanner.stopWatching === 'function') {
        scanner.stopWatching().catch(() => {});
        updateAutoImportStatusUI();
      }
    } catch (_) {
      updateAutoImportStatusUI('Ошибка сканирования MP3');
    }
  }

  function handleUploadedAudioFiles(fileList, { forceDownloadsForMp3 = false } = {}) {
    const files = Array.from(fileList || []);
    if (!files.length) return;

    let addedTotal = 0;
    let addedToDownloads = 0;
    let dl = null;

    files.forEach((file) => {
      const mp3 = isMp3File(file);
      const fileKey = `file_${file.name}_${file.size}_${file.lastModified}`;
      if (state.importedMp3Keys.has(fileKey)) return;

      const url = URL.createObjectURL(file);
      const cleanName = file.name.replace(/\.[^/.]+$/, '');
      const displayTitle = state.renamedTitles[fileKey] || cleanName;
      const tempAudio = new Audio(url);
      const shouldAddToDownloads = mp3 && (state.autoImportMp3 || forceDownloadsForMp3);

      const newTrack = {
        id: `local_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        importKey: fileKey,
        nativePath: null,
        contentUri: null,
        title: displayTitle,
        duration: 0,
        art: null, // Нет обложки -> вращающаяся пластинка!
        src: url,
        isBlobStored: true,
      };

      // Сохраняем сам аудиофайл в IndexedDB, чтобы не слетал после перезапуска или обновления
      saveAudioBlobToIdb(fileKey, file).then((ok) => {
        if (!ok) {
          newTrack.isBlobStored = false;
        }
        saveLibraryState(false);
      });

      tempAudio.addEventListener('loadedmetadata', () => {
        if (!Number.isNaN(tempAudio.duration) && tempAudio.duration > 0) {
          newTrack.duration = tempAudio.duration;
          renderStationaryProgress();
          if (!el.modalPlaylist.hidden && state.openedPlaylistId) {
            const openPl = playlists.find((p) => p.id === state.openedPlaylistId);
            if (openPl && openPl.trackIds.includes(newTrack.id)) {
              openPlaylistModal(openPl);
            }
          }
        }
      });

      state.importedMp3Keys.add(fileKey);
      tracks.unshift(newTrack);
      hydratePendingPlaylistTracks(newTrack);
      addedTotal += 1;

      if (shouldAddToDownloads) {
        if (!dl) dl = ensureDownloadsPlaylist();
        if (!dl.trackIds.includes(newTrack.id)) {
          dl.trackIds.unshift(newTrack.id);
        }
        addedToDownloads += 1;
      }
    });

    if (addedTotal === 0) {
      showToast('Эти файлы уже добавлены');
      return;
    }

    state.isPlaying = true;
    if (forceDownloadsForMp3 && dl) {
      rebuildFeed({ playlistId: DOWNLOADS_PLAYLIST_ID, startIndex: 0, preserveTime: false });
    } else {
      rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
    }
    saveLibraryState(false);
    startAudioPlayback();
    renderStationaryControls();
    updateAutoImportStatusUI();
    closeAllModals();

    if (addedToDownloads > 0) {
      showPlaylistButtonStatus('added', 'downloads');
      showToast(`В «downloads» добавлено MP3: ${addedToDownloads}`);
    } else {
      showToast(`Загружено треков: ${addedTotal}`);
    }
  }

  // ==========================================================================
  // Audio Engine: Native Android MediaPlayer (0% WebView CPU) + Lazy Web Audio Fallback
  // ==========================================================================
  const EQ_FREQS = [60, 230, 910, 3600, 14000];
  const EQ_LABELS = ['60', '230', '910', '3.6k', '14k'];
  const EQ_PRESET_MAP = {
    flat: [0, 0, 0, 0, 0],
    bass: [9, 5, -1, -2, 2],
    punk: [6, 3, -3, 5, 7],
    vocal: [-4, 1, 7, 5, 1],
  };

  let audioCtx = null;
  let eqOutput = null;
  let eqSliderTimer = null;
  let webEqTarget = null;
  let eqNodes = [];
  const htmlAudio = new Audio();
  let mediaSourceNode = null;
  let isUsingNativePlayback = false;
  let webDuckFactor = 1.0;
  let htmlFadeGain = 1.0;
  let htmlFadeTimer = null;
  let nativePlayWatchdog = null;

  const HTML_FADE_SEC = 1.0;
  const HTML_FADE_MIN = 0.05;

  function smoothstep01(t) {
    const c = Math.max(0, Math.min(1, t));
    return c * c * (3 - 2 * c);
  }

  function stopHtmlFadeTimer() {
    if (htmlFadeTimer !== null) {
      clearTimeout(htmlFadeTimer);
      htmlFadeTimer = null;
    }
  }

  function scheduleHtmlAudioFade() {
    stopHtmlFadeTimer();
    if (isUsingNativePlayback || !state.isPlaying || htmlAudio.paused) return;

    const pos = htmlAudio.currentTime || 0;
    const dur = (!Number.isNaN(htmlAudio.duration) && htmlAudio.duration > 0) ? htmlAudio.duration : 0;

    let gain = 1.0;
    if (dur <= 0 || dur > 2.4) {
      if (pos < HTML_FADE_SEC) {
        gain = Math.min(gain, HTML_FADE_MIN + (1 - HTML_FADE_MIN) * smoothstep01(pos / HTML_FADE_SEC));
      }
      if (dur > 2.4) {
        const rem = Math.max(0, dur - pos);
        if (rem <= HTML_FADE_SEC) {
          gain = Math.min(gain, HTML_FADE_MIN + (1 - HTML_FADE_MIN) * smoothstep01(rem / HTML_FADE_SEC));
        }
      }
    }

    htmlFadeGain = gain;
    applyInternalAudioGain();

    const inFadeIn = (dur <= 0 || dur > 2.4) && pos < HTML_FADE_SEC + 0.06;
    const inFadeOut = dur > 2.4 && (dur - pos) <= HTML_FADE_SEC + 0.16;

    if (inFadeIn || inFadeOut) {
      htmlFadeTimer = setTimeout(scheduleHtmlAudioFade, 36);
    } else if (dur > 2.4) {
      const waitMs = Math.max(40, Math.round(((dur - HTML_FADE_SEC - 0.14) - pos) * 1000));
      htmlFadeTimer = setTimeout(scheduleHtmlAudioFade, waitMs);
    }
  }

  function clearNativePlayWatchdog() {
    if (nativePlayWatchdog !== null) {
      clearTimeout(nativePlayWatchdog);
      nativePlayWatchdog = null;
    }
  }

  function canUseNativePlayerForTrack(track) {
    const bgPlugin = getNativeBackgroundMediaPlugin();
    return Boolean(track && track.nativePath && bgPlugin && typeof bgPlugin.playNative === 'function');
  }

  function hasNonFlatEq() {
    return state.eqBands.some((db) => db !== 0);
  }

  function applyInternalAudioGain() {
    const baseGain = state.usingSystemVolume ? 1.0 : state.volume / 100;
    const gainValue = Math.max(0, Math.min(1, baseGain * webDuckFactor * htmlFadeGain));
    htmlAudio.volume = gainValue;
  }

  // Ленивая инициализация Web Audio API: создаётся ТОЛЬКО если пользователь крутит эквалайзер
  // в веб/blob-режиме (не тратит CPU впустую при плоском EQ и при нативном воспроизведении!)
  function ensureWebAudioEqIfNeeded() {
    if (isUsingNativePlayback || (!audioCtx && !hasNonFlatEq())) return;
    if (audioCtx) {
      if (audioCtx.state === 'suspended') audioCtx.resume().catch(() => {});
      return;
    }
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (!Ctx) return;
    audioCtx = new Ctx();
    // The element already handles user volume, focus and fades at track boundaries.
    eqOutput = audioCtx.createGain();

    eqNodes = EQ_FREQS.map((freq, idx) => {
      const filter = audioCtx.createBiquadFilter();
      filter.type = idx === 0 ? 'lowshelf' : idx === EQ_FREQS.length - 1 ? 'highshelf' : 'peaking';
      filter.frequency.value = freq;
      filter.Q.value = 1.1;
      filter.gain.value = 0;
      return filter;
    });

    for (let i = 0; i < eqNodes.length - 1; i++) {
      eqNodes[i].connect(eqNodes[i + 1]);
    }
    eqNodes[eqNodes.length - 1].connect(eqOutput);
    eqOutput.connect(audioCtx.destination);

    try {
      mediaSourceNode = audioCtx.createMediaElementSource(htmlAudio);
      mediaSourceNode.connect(eqNodes[0]);
    } catch (_) {
      // Fallback
    }
  }

  function applyWebEq(playing) {
    if (!audioCtx || !eqOutput) return;
    if (playing && webEqTarget?.every((v, i) => v === state.eqBands[i])) return;
    webEqTarget = state.eqBands.slice();
    const now = audioCtx.currentTime;
    const gain = eqOutput.gain;
    if (playing && typeof gain.cancelAndHoldAtTime === 'function') {
      gain.cancelAndHoldAtTime(now);
    } else {
      const currentGain = gain.value;
      gain.cancelScheduledValues(now);
      gain.setValueAtTime(currentGain, now);
    }
    const peak = Math.max(0, ...webEqTarget);
    const target = peak ? Math.pow(10, -(peak + 1) / 20) : 1;
    // Match native smoothstep without stacking dips when retargeted.
    const ramp = (param, start, from, to, duration) => {
      for (let i = 1; i <= 20; i++) {
        const t = i / 20;
        param.linearRampToValueAtTime(from + (to - from) * smoothstep01(t), start + duration * t);
      }
    };
    const switchTime = now + .30;
    const floor = Math.min(gain.value, target * .62);
    if (playing) {
      ramp(gain, now, gain.value, floor, .30);
      gain.setValueAtTime(floor, switchTime + .06);
      ramp(gain, switchTime + .06, floor, target, .42);
    } else gain.setValueAtTime(target, now);
    eqNodes.forEach((node, idx) => {
      const band = node.gain;
      const before = band.value;
      band.cancelScheduledValues(now);
      if (playing) {
        band.setValueAtTime(before, now);
        band.setValueAtTime(before, switchTime);
        ramp(band, switchTime, before, webEqTarget[idx], .06);
      } else band.setValueAtTime(webEqTarget[idx], now);
    });
  }

  function syncEqToActiveEngine(persist = false) {
    clearTimeout(eqSliderTimer);
    const bgPlugin = getNativeBackgroundMediaPlugin();
    if (bgPlugin && typeof bgPlugin.setEqualizer === 'function') {
      bgPlugin.setEqualizer({ bands: state.eqBands.slice() }).catch(() => {});
    }
    if (!isUsingNativePlayback) {
      if (!htmlAudio.paused) ensureWebAudioEqIfNeeded();
      applyWebEq(!htmlAudio.paused);
    }
    if (persist) saveSettings();
  }

  // ==========================================================================
  // Подавление повторной анимации иглы при входе / возврате в приложение
  // ==========================================================================
  let tonearmSuppressTimer = null;
  let suppressTonearmUntil = 0;

  function suppressTonearmAnim(durationMs = 220) {
    suppressTonearmUntil = Math.max(suppressTonearmUntil, performance.now() + durationMs);
    if (el.app) {
      el.app.classList.add('no-tonearm-anim');
    }
    if (tonearmSuppressTimer !== null) {
      clearTimeout(tonearmSuppressTimer);
      tonearmSuppressTimer = null;
    }
    tonearmSuppressTimer = setTimeout(() => {
      tonearmSuppressTimer = null;
      requestAnimationFrame(() => {
        requestAnimationFrame(() => {
          if (!document.hidden && el.app && performance.now() >= suppressTonearmUntil) {
            el.app.classList.remove('no-tonearm-anim');
          }
        });
      });
    }, durationMs);
  }

  // ==========================================================================
  // Темп песни (0.50x .. 1.50x, -50% .. +50%) + синхронизация винила и шкалы
  // ==========================================================================
  const SPEED_MIN = 0.5;
  const SPEED_MAX = 1.5;
  const SPEED_THUMB_R = 9;
  let lastNativeSpeedSent = -1;
  let isSpeedInteracting = false;

  // Высокая точность (0.01% = 0.0001) — устраняет «съедание» мелких поворотов пластинки и скачки!
  function clampSpeed(rate) {
    if (!Number.isFinite(rate)) return 1.0;
    const clamped = Math.max(SPEED_MIN, Math.min(SPEED_MAX, rate));
    return Math.round(clamped * 10000) / 10000;
  }

  function formatSpeedPercent(rate) {
    const delta = Math.round((rate - 1.0) * 100);
    if (delta === 0) return '0%';
    return delta > 0 ? `+${delta}%` : `${delta}%`;
  }

  // Плавная инерция скорости (аналогично ползунку громкости): UI и звук следуют без ступенек
  const speedMotion = {
    target: clampSpeed(state.playbackRate),
    visual: clampSpeed(state.playbackRate),
    rafId: null,
    lastFrameTime: 0,
    nativeSyncTimer: null,
  };

  function applyHtmlPlaybackRate(rate = speedMotion.visual) {
    const safeRate = clampSpeed(rate);
    try {
      htmlAudio.preservesPitch = false;
      htmlAudio.mozPreservesPitch = false;
      htmlAudio.webkitPreservesPitch = false;
      htmlAudio.playbackRate = safeRate;
    } catch (_) {}
  }

  function flushNativePlaybackSpeed(rate = speedMotion.target) {
    if (speedMotion.nativeSyncTimer !== null) {
      clearTimeout(speedMotion.nativeSyncTimer);
      speedMotion.nativeSyncTimer = null;
    }
    const bgPlugin = getNativeBackgroundMediaPlugin();
    if (!bgPlugin || typeof bgPlugin.setSpeed !== 'function') return;
    const safeRate = Math.round(clampSpeed(rate) * 1000) / 1000;
    if (Math.abs(safeRate - lastNativeSpeedSent) < 0.0008) return;
    lastNativeSpeedSent = safeRate;
    bgPlugin.setSpeed({ playbackRate: safeRate }).catch(() => {});
  }

  function scheduleNativePlaybackSpeed(rate) {
    const safeRate = Math.round(clampSpeed(rate) * 1000) / 1000;
    if (Math.abs(safeRate - lastNativeSpeedSent) < 0.0008) return;
    if (speedMotion.nativeSyncTimer === null) {
      flushNativePlaybackSpeed(safeRate);
      speedMotion.nativeSyncTimer = setTimeout(() => {
        speedMotion.nativeSyncTimer = null;
        flushNativePlaybackSpeed(speedMotion.target);
      }, 32);
    }
  }

  function updateSlotSpeedUI(slot, displayRate = speedMotion.visual) {
    if (!slot || !slot.speedReadout || !slot.speedThumb || !slot.speedFill) return;
    const rate = clampSpeed(displayRate);
    if (slot.displayRate === rate) return;
    slot.displayRate = slot.visible ? rate : null;
    const deltaPct = Math.round((rate - 1.0) * 100);
    const label = formatSpeedPercent(rate);

    if (slot.speedLabelValue !== label) {
      slot.speedReadout.textContent = label;
      slot.speedLabelValue = label;
    }
    slot.speedReadout.classList.toggle('is-modified', deltaPct !== 0);

    // 0 = верх (+50%), 0.5 = центр (0%), 1 = низ (-50%)
    const ratio = (SPEED_MAX - rate) / (SPEED_MAX - SPEED_MIN);
    slot.speedThumb.style.top = `calc(${SPEED_THUMB_R}px + (100% - ${SPEED_THUMB_R * 2}px) * ${ratio})`;

    if (rate > 1.0005) {
      const hPct = ((rate - 1.0) / (SPEED_MAX - 1.0)) * 50;
      slot.speedFill.style.top = `${(50 - hPct).toFixed(2)}%`;
      slot.speedFill.style.height = `${hPct.toFixed(2)}%`;
    } else if (rate < 0.9995) {
      const hPct = ((1.0 - rate) / (1.0 - SPEED_MIN)) * 50;
      slot.speedFill.style.top = '50%';
      slot.speedFill.style.height = `${hPct.toFixed(2)}%`;
    } else {
      slot.speedFill.style.top = '50%';
      slot.speedFill.style.height = '0%';
    }

    if (slot.speedTrackWrap) {
      slot.speedTrackWrap.setAttribute('aria-valuenow', String(deltaPct));
    }

    // Плавно меняем скорость вращения CSS-пластинки без сброса угла
    if (slot.vinylDisc && typeof slot.vinylDisc.getAnimations === 'function') {
      try {
        const anims = slot.vinylDisc.getAnimations();
        for (let j = 0; j < anims.length; j++) {
          if (anims[j].updatePlaybackRate) anims[j].updatePlaybackRate(rate);
          else anims[j].playbackRate = rate;
        }
      } catch (_) {}
    }
  }

  function renderAllSpeedUIs(displayRate = speedMotion.visual) {
    for (let i = 0; i < feedPool.length; i++) {
      updateSlotSpeedUI(feedPool[i], displayRate);
    }
    renderStationaryProgress(displayRate);
  }

  function stepSpeedGlide(now) {
    if (!speedMotion.lastFrameTime) {
      speedMotion.lastFrameTime = now;
    }
    const dt = Math.min(34, Math.max(1, now - speedMotion.lastFrameTime));
    speedMotion.lastFrameTime = now;

    const tauMs = isSpeedInteracting ? 68 : 105;
    const alpha = 1 - Math.exp(-dt / tauMs);
    speedMotion.visual += (speedMotion.target - speedMotion.visual) * alpha;

    if (Math.abs(speedMotion.target - speedMotion.visual) < 0.0006) {
      speedMotion.visual = speedMotion.target;
    }

    applyHtmlPlaybackRate(speedMotion.visual);
    renderAllSpeedUIs(speedMotion.visual);

    if (Math.abs(speedMotion.target - speedMotion.visual) >= 0.0006) {
      speedMotion.rafId = requestAnimationFrame(stepSpeedGlide);
    } else {
      speedMotion.rafId = null;
      speedMotion.lastFrameTime = 0;
    }
  }

  function startSpeedGlideIfNeeded() {
    if (speedMotion.rafId === null) {
      speedMotion.lastFrameTime = performance.now();
      speedMotion.rafId = requestAnimationFrame(stepSpeedGlide);
    }
  }

  function setActiveSpeedThumbGlow(active) {
    isSpeedInteracting = active;
    for (let i = 0; i < feedPool.length; i++) {
      const s = feedPool[i];
      if (s && s.speedThumb) {
        s.speedThumb.classList.toggle('is-active', active && s.isActive);
      }
    }
  }

  function applyPlaybackSpeed(newRate, { persist = false, immediateNative = false, instantUi = false } = {}) {
    const safeRate = clampSpeed(newRate);
    const changed = Math.abs(safeRate - state.playbackRate) > 0.0001;
    state.playbackRate = safeRate;
    speedMotion.target = safeRate;

    if (instantUi) {
      if (speedMotion.rafId !== null) {
        cancelAnimationFrame(speedMotion.rafId);
        speedMotion.rafId = null;
        speedMotion.lastFrameTime = 0;
      }
      speedMotion.visual = safeRate;
      applyHtmlPlaybackRate(safeRate);
      renderAllSpeedUIs(safeRate);
    } else {
      startSpeedGlideIfNeeded();
    }

    if (immediateNative) {
      flushNativePlaybackSpeed(safeRate);
    } else {
      scheduleNativePlaybackSpeed(safeRate);
    }

    if (persist && changed) {
      saveLibraryState(false);
    }
  }

  // ==========================================================================
  // Background Playback, Audio Focus Auto-Pause & Hardware Volume Keys Bridge
  // ==========================================================================
  function buildNativeQueueJson() {
    const items = [];
    for (let i = 0; i < state.feedTracks.length; i++) {
      const t = state.feedTracks[i];
      if (!t || (!t.nativePath && !t.contentUri)) continue;
      items.push({
        id: t.id,
        path: t.nativePath || '',
        contentUri: t.contentUri || '',
        title: t.title || 'Music Gnom',
        durationMs: t.duration > 0 ? Math.round(t.duration * 1000) : 0,
      });
    }
    return JSON.stringify(items);
  }

  function syncNativeQueue(selectTrack = false) {
    const bgPlugin = getNativeBackgroundMediaPlugin();
    if (!bgPlugin || typeof bgPlugin.syncQueue !== 'function') return;
    if (!state.feedTracks.length && !selectTrack) return;
    const track = getCurrentTrack();
    bgPlugin.syncQueue({
      queueJson: buildNativeQueueJson(),
      selectTrack,
      selectedId: track ? track.id : '',
      activeIndex: state.activeIndex,
      repeat: state.repeat,
      shuffle: state.shuffle,
      volumeKeyControls: state.volumeKeyControls,
    }).catch(() => {});
  }

  // Синхронизирует ленту UI с треком, на который сервис переключился автономно в фоне
  function applyNativeTrackSelection(trackId, queueIdsJson, isPlaying, positionMs, durationMs) {
    if (queueIdsJson && queueIdsJson !== '[]') {
      try {
        const ids = JSON.parse(queueIdsJson);
        if (Array.isArray(ids) && ids.length > 1) {
          const currentIds = state.feedTracks.map((t) => t.id);
          const sameOrder = ids.length === currentIds.length && ids.every((id, i) => id === currentIds[i]);
          if (!sameOrder) {
            const byId = new Map(state.feedTracks.map((t) => [t.id, t]));
            const reordered = ids.map((id) => byId.get(id)).filter(Boolean);
            const included = new Set(reordered);
            // Добавляем любые не-нативные треки, если такие есть
            state.feedTracks.forEach((t) => {
              if (!included.has(t)) reordered.push(t);
            });
            if (reordered.length === state.feedTracks.length) {
              const targetIdx = Math.max(0, reordered.findIndex((t) => t.id === trackId));
              reorderFeedDomSilently(reordered, targetIdx);
            }
          }
        }
      } catch (_) {}
    }

    if (trackId) {
      const idx = state.feedTracks.findIndex((t) => t.id === trackId);
      if (idx >= 0) {
        const changed = idx !== state.activeIndex;
        state.activeIndex = idx;
        const t = state.feedTracks[idx];
        if (t) {
          markTrackAsPlayed(t);
          if (typeof durationMs === 'number' && durationMs > 0) {
            t.duration = durationMs / 1000;
          }
        }
        if (changed) {
          cancelGlide();
          feedVirtualIndex = idx;
          feedScrollY = feedVirtualIndex * feedLayout.stride;
          renderFeedViewport(false);
          renderPlaylists();
        }
      }
    }

    if (typeof positionMs === 'number' && positionMs >= 0) {
      state.currentTime = positionMs / 1000;
    }
    if (typeof isPlaying === 'boolean') {
      state.isPlaying = isPlaying;
    }
    renderStationaryControls();
  }

  async function syncUiFromNativeService(suppressTonearm = true) {
    const bgPlugin = getNativeBackgroundMediaPlugin();
    if (!bgPlugin || typeof bgPlugin.getState !== 'function') return;
    try {
      const res = await bgPlugin.getState();
      if (!res || !res.isUsingNative) return;
      if (suppressTonearm) {
        suppressTonearmAnim(260);
      }
      isUsingNativePlayback = true;
      if (typeof res.playbackRate === 'number' && Number.isFinite(res.playbackRate)) {
        const synced = clampSpeed(res.playbackRate);
        state.playbackRate = synced;
        speedMotion.target = synced;
        speedMotion.visual = synced;
        lastNativeSpeedSent = Math.round(synced * 1000) / 1000;
        renderAllSpeedUIs(synced);
      }
      applyNativeTrackSelection(
        res.trackId,
        res.queueIdsJson,
        Boolean(res.isPlaying),
        typeof res.positionMs === 'number' ? res.positionMs : undefined,
        typeof res.durationMs === 'number' ? res.durationMs : undefined
      );
    } catch (_) {}
  }

  function syncBackgroundMediaState() {
    const track = getCurrentTrack();
    const title = track ? track.title : 'Music Gnom';
    const durationMs = track && track.duration > 0 ? Math.round(track.duration * 1000) : 0;
    const positionMs = Math.max(0, Math.round((state.currentTime || 0) * 1000));

    if ('mediaSession' in navigator) {
      try {
        navigator.mediaSession.metadata = new MediaMetadata({
          title,
          artist: 'Music Gnom',
        });
        navigator.mediaSession.playbackState = state.isPlaying ? 'playing' : 'paused';
      } catch (_) {}
    }

    const bgPlugin = getNativeBackgroundMediaPlugin();
    if (bgPlugin && typeof bgPlugin.updateState === 'function') {
      bgPlugin.updateState({
        isPlaying: state.isPlaying,
        isNative: isUsingNativePlayback,
        title,
        artist: 'Music Gnom',
        durationMs,
        positionMs,
        repeat: state.repeat,
        shuffle: state.shuffle,
        volumeKeyControls: state.volumeKeyControls,
        playbackRate: state.playbackRate,
      }).catch(() => {});
    }
  }

  function handleRemoteMediaCommand(action) {
    if (action === 'play') {
      if (!state.isPlaying && getCurrentTrack()) {
        state.isPlaying = true;
        startAudioPlayback();
        renderStationaryControls();
      }
    } else if (action === 'pause') {
      if (state.isPlaying) {
        state.isPlaying = false;
        pauseAudioPlayback();
        renderStationaryControls();
      }
    } else if (action === 'togglePlayPause') {
      togglePlayPause();
    } else if (action === 'next') {
      goToNextTrack(true);
    } else if (action === 'prev') {
      goToPrevTrack();
    } else if (action === 'ended') {
      if (state.repeat) {
        state.currentTime = 0;
        startAudioPlayback();
      } else {
        goToNextTrack(true);
      }
    } else if (action === 'duck') {
      webDuckFactor = 0.25;
      applyInternalAudioGain();
    } else if (action === 'unduck') {
      webDuckFactor = 1.0;
      applyInternalAudioGain();
    } else if (action === 'nativeError') {
      clearNativePlayWatchdog();
      // Резервный откат на HTML5 Audio, если нативный MediaPlayer не смог открыть файл
      if (isUsingNativePlayback && state.isPlaying) {
        isUsingNativePlayback = false;
        startHtmlAudioFallback();
      }
    }
  }

  function initBackgroundMediaBridge() {
    if ('mediaSession' in navigator) {
      try {
        navigator.mediaSession.setActionHandler('play', () => handleRemoteMediaCommand('play'));
        navigator.mediaSession.setActionHandler('pause', () => handleRemoteMediaCommand('pause'));
        navigator.mediaSession.setActionHandler('previoustrack', () => handleRemoteMediaCommand('prev'));
        navigator.mediaSession.setActionHandler('nexttrack', () => handleRemoteMediaCommand('next'));
      } catch (_) {}
    }

    const bgPlugin = getNativeBackgroundMediaPlugin();
    if (bgPlugin && typeof bgPlugin.addListener === 'function') {
      bgPlugin.addListener('remoteCommand', (data) => {
        if (data && data.action) {
          handleRemoteMediaCommand(data.action);
        }
      });

      bgPlugin.addListener('playbackProgress', (data) => {
        if (!isUsingNativePlayback || !data) return;
        clearNativePlayWatchdog();
        const track = getCurrentTrack();
        if (typeof data.positionMs === 'number') {
          state.currentTime = Math.max(0, data.positionMs / 1000);
        }
        if (track && typeof data.durationMs === 'number' && data.durationMs > 0) {
          track.duration = data.durationMs / 1000;
        }
        if (!document.hidden && !motion.dragging && !motion.gliding) {
          renderStationaryProgress();
        }
      });

      bgPlugin.addListener('playbackState', (data) => {
        if (!isUsingNativePlayback || !data) return;
        const playing = Boolean(data.isPlaying);
        if (playing) clearNativePlayWatchdog();
        if (typeof data.positionMs === 'number') {
          state.currentTime = Math.max(0, data.positionMs / 1000);
        }
        const track = getCurrentTrack();
        if (track && typeof data.durationMs === 'number' && data.durationMs > 0) {
          track.duration = data.durationMs / 1000;
        }
        if (state.isPlaying !== playing) {
          if (playing && performance.now() < suppressTonearmUntil) {
            suppressTonearmAnim(180);
          }
          state.isPlaying = playing;
          renderStationaryControls();
        } else if (!document.hidden) {
          renderStationaryProgress();
        }
      });

      bgPlugin.addListener('trackChanged', (data) => {
        if (!data) return;
        isUsingNativePlayback = true;
        clearNativePlayWatchdog();
        applyNativeTrackSelection(
          data.trackId,
          data.queueIdsJson,
          Boolean(data.isPlaying),
          0,
          undefined
        );
      });
    }
  }

  function startHtmlAudioFallback() {
    const track = getCurrentTrack();
    if (!track || !track.src) return;
    isUsingNativePlayback = false;
    ensureWebAudioEqIfNeeded();
    applyWebEq(false);
    if (htmlAudio.src !== track.src) {
      htmlAudio.src = track.src;
    }
    const startPos = track.duration > 0 ? Math.min(state.currentTime, track.duration) : 0;
    if (track.duration > 0) {
      htmlAudio.currentTime = startPos;
    }
    // Плавное начало (1 сек fade-in)
    htmlFadeGain = (startPos < HTML_FADE_SEC && (track.duration <= 0 || track.duration > 2.4)) ? HTML_FADE_MIN : 1.0;
    applyInternalAudioGain();
    applyHtmlPlaybackRate();
    htmlAudio.play().then(() => {
      scheduleHtmlAudioFade();
    }).catch(() => {});
    syncVinylSpinState();
    syncBackgroundMediaState();
  }

  function startAudioPlayback() {
    const track = getCurrentTrack();
    if (!track || (!track.src && !track.nativePath)) {
      state.isPlaying = false;
      pauseAudioPlayback();
      renderStationaryControls();
      return;
    }

    markTrackAsPlayed(track);

    // На Android воспроизводим локальные MP3 через нативный MediaPlayer внутри Foreground Service
    // (0% нагрузки WebView в фоне, идеальная работа при выключенном экране!)
    if (canUseNativePlayerForTrack(track)) {
      htmlAudio.pause();
      if (audioCtx && audioCtx.state === 'running') {
        audioCtx.suspend().catch(() => {});
      }
      isUsingNativePlayback = true;
      clearNativePlayWatchdog();
      const targetTrackId = track.id;
      nativePlayWatchdog = setTimeout(() => {
        nativePlayWatchdog = null;
        if (isUsingNativePlayback && state.isPlaying && getCurrentTrack() && getCurrentTrack().id === targetTrackId) {
          // Если нативный сервис не ответил за 1.5с (например, не добавлен <service> в AndroidManifest.xml),
          // автоматически переключаемся на HTML5 Audio, чтобы звук всегда играл
          startHtmlAudioFallback();
        }
      }, 1500);

      const bgPlugin = getNativeBackgroundMediaPlugin();
      bgPlugin.playNative({
        trackId: track.id || '',
        path: track.nativePath || '',
        contentUri: track.contentUri || '',
        title: track.title || 'Music Gnom',
        artist: 'Music Gnom',
        durationMs: track.duration > 0 ? Math.round(track.duration * 1000) : 0,
        positionMs: Math.max(0, Math.round((state.currentTime || 0) * 1000)),
        queueJson: buildNativeQueueJson(),
        activeIndex: state.activeIndex,
        repeat: state.repeat,
        shuffle: state.shuffle,
        volumeKeyControls: state.volumeKeyControls,
        playbackRate: state.playbackRate,
        eqBands: state.eqBands.slice(),
      }).catch(() => {
        clearNativePlayWatchdog();
        startHtmlAudioFallback();
      });
      syncVinylSpinState();
      return;
    }

    // Резервный режим для браузера и ручных blob:-загрузок
    startHtmlAudioFallback();
  }

  function pauseAudioPlayback() {
    clearNativePlayWatchdog();
    stopHtmlFadeTimer();
    if (isUsingNativePlayback) {
      const bgPlugin = getNativeBackgroundMediaPlugin();
      if (bgPlugin && typeof bgPlugin.pauseNative === 'function') {
        bgPlugin.pauseNative().catch(() => {});
      }
    }
    htmlAudio.pause();
    if (audioCtx && audioCtx.state === 'running') {
      audioCtx.suspend().catch(() => {});
    }
    syncVinylSpinState();
    if (!isUsingNativePlayback) {
      syncBackgroundMediaState();
    }
  }

  // Событийное обновление прогресса для HTML5 Audio (вместо постоянного setInterval!)
  let lastHtmlTimeUpdate = 0;
  htmlAudio.addEventListener('timeupdate', () => {
    if (isUsingNativePlayback || !state.isPlaying) return;
    const now = performance.now();
    if (now - lastHtmlTimeUpdate < 240) return;
    lastHtmlTimeUpdate = now;

    const track = getCurrentTrack();
    if (!track) return;
    if (!Number.isNaN(htmlAudio.duration) && htmlAudio.duration > 0) {
      state.currentTime = htmlAudio.currentTime;
      track.duration = htmlAudio.duration;
    }
    if (!document.hidden) {
      renderStationaryProgress();
    }
  });

  htmlAudio.addEventListener('loadedmetadata', () => {
    if (isUsingNativePlayback) return;
    const track = getCurrentTrack();
    if (track && !Number.isNaN(htmlAudio.duration) && htmlAudio.duration > 0) {
      track.duration = htmlAudio.duration;
      renderStationaryProgress();
    }
  });

  htmlAudio.addEventListener('ended', () => {
    if (isUsingNativePlayback) return;
    if (state.repeat) {
      state.currentTime = 0;
      startAudioPlayback();
    } else {
      goToNextTrack(true);
    }
  });

  // ==========================================================================
  // Virtualized 5-Card GPU Feed + Progressive 3x1 -> Multi-Track / Large Drag Swipe
  // ==========================================================================
  const POOL_SIZE = 5;

  const feedLayout = {
    vpH: 420,
    cardH: 320,
    gap: 8,
    stride: 328,
    topPad: 100,
  };

  let feedScrollY = 0;
  let feedVirtualIndex = 0;
  let feedPool = [];
  let lastVisualActiveIndex = -1;

  function wrapTrackIndex(vIdx, total) {
    if (total <= 0) return 0;
    return ((vIdx % total) + total) % total;
  }

  function isFeedCircular() {
    return state.feedTracks.length >= 2;
  }

  function nearestVirtualIndexForReal(realIdx, fromVIdx = feedVirtualIndex) {
    const total = state.feedTracks.length;
    if (total <= 1) return 0;
    const curReal = wrapTrackIndex(fromVIdx, total);
    let diff = realIdx - curReal;
    if (diff > total / 2) diff -= total;
    if (diff < -total / 2) diff += total;
    return fromVIdx + diff;
  }
  let lastLoaderVisible = false;
  let lastLoaderText = '';
  let lastLoaderResetHidden = true;

  const motion = {
    rafId: null,
    dragRafId: null,
    gliding: false,
    wasGlidingOnDown: false,
    pendingDrag: false,
    dragging: false,
    pointerId: null,
    startedOnButton: false,
    startX: 0,
    startY: 0,
    lastY: 0,
    dragBaseY: 0,
    dragBaseScrollTop: 0,
    startCardIndex: 0,
    maxMove: 0,
    samples: [],
    suppressClickUntil: 0,
    wheelSettleTimer: null,
  };

  function setSwipingBodyState(active) {
    document.body.classList.toggle('is-swiping', active);
  }

  function cancelGlide() {
    if (motion.rafId !== null) {
      cancelAnimationFrame(motion.rafId);
      motion.rafId = null;
    }
    if (motion.dragRafId !== null) {
      cancelAnimationFrame(motion.dragRafId);
      motion.dragRafId = null;
    }
    motion.gliding = false;
    if (!motion.dragging) {
      setSwipingBodyState(false);
    }
  }

  function getMaxScrollTop() {
    const total = state.feedTracks.length;
    if (total <= 0) return 0;
    const baseMax = Math.max(0, (total - 1) * feedLayout.stride);
    // В режиме плейлиста даём небольшой запас снизу, чтобы можно было увидеть кнопку «Все треки»
    return state.selectedPlaylistId ? baseMax + 64 : baseMax;
  }

  function resetSlotDeleteConfirm(slot) {
    if (!slot) return;
    if (slot.confirmTimer !== null) {
      clearTimeout(slot.confirmTimer);
      slot.confirmTimer = null;
    }
    if (slot.isConfirming) {
      slot.isConfirming = false;
      slot.deleteBtn.classList.remove('is-confirming');
      slot.deleteLabel.textContent = '';
    }
  }

  const doubleTapState = {
    time: 0,
    x: 0,
    y: 0,
    trackId: null,
  };

  const titleDoubleTapState = {
    time: 0,
    x: 0,
    y: 0,
    trackId: null,
  };

  function resetSlotVinylPress(slot) {
    if (!slot || !slot.vinylPressLayer) return;
    if (slot.vinylBounceTimer !== null) {
      clearTimeout(slot.vinylBounceTimer);
      slot.vinylBounceTimer = null;
    }
    if (slot.vinylBounceRaf !== null) {
      cancelAnimationFrame(slot.vinylBounceRaf);
      slot.vinylBounceRaf = null;
    }
    slot.vinylPressLayer.classList.remove('is-vinyl-pressed', 'is-vinyl-bouncing');
  }

  function triggerVinylPressBounce(slot) {
    if (!slot || !slot.vinylPressLayer) return;
    resetSlotVinylPress(slot);
    slot.vinylBounceRaf = requestAnimationFrame(() => {
      slot.vinylBounceRaf = null;
      slot.vinylPressLayer.classList.add('is-vinyl-bouncing');
      slot.vinylBounceTimer = setTimeout(() => {
        slot.vinylBounceTimer = null;
        slot.vinylPressLayer.classList.remove('is-vinyl-bouncing');
      }, 440);
    });
  }

  function resetSlotLikeHeart(slot) {
    if (!slot || !slot.likeHeart) return;
    if (slot.likeHeartTimer !== null) {
      clearTimeout(slot.likeHeartTimer);
      slot.likeHeartTimer = null;
    }
    if (slot.likeHeartRaf !== null) {
      cancelAnimationFrame(slot.likeHeartRaf);
      slot.likeHeartRaf = null;
    }
    slot.likeHeart.classList.remove('is-popping');
  }

  function triggerLikeHeartBurst(slot, clientX, clientY) {
    if (!slot || !slot.likeHeart) return;
    resetSlotLikeHeart(slot);

    // Ставим сердечко в точку двойного тапа (с мягким отступом от краёв обложки)
    if (typeof clientX === 'number' && typeof clientY === 'number' && slot.cover) {
      const rect = slot.cover.getBoundingClientRect();
      if (rect.width > 0 && rect.height > 0) {
        const relX = Math.max(46, Math.min(rect.width - 46, clientX - rect.left));
        const relY = Math.max(46, Math.min(rect.height - 62, clientY - rect.top));
        slot.likeHeart.style.left = `${relX.toFixed(0)}px`;
        slot.likeHeart.style.top = `${relY.toFixed(0)}px`;
      }
    } else {
      slot.likeHeart.style.left = '50%';
      slot.likeHeart.style.top = '46%';
    }

    // Запуск анимации через rAF — без принудительного reflow!
    slot.likeHeartRaf = requestAnimationFrame(() => {
      slot.likeHeartRaf = null;
      slot.likeHeart.classList.add('is-popping');
      slot.likeHeartTimer = setTimeout(() => {
        slot.likeHeartTimer = null;
        slot.likeHeart.classList.remove('is-popping');
      }, 650);
    });
  }

  function likeTrackByDoubleTap(slot, clientX, clientY) {
    if (!slot || !slot.trackId) return;
    const track = state.feedTracks[slot.trackIndex] || tracks.find((t) => t.id === slot.trackId);
    if (!track) return;

    const likesPl = ensureLikesPlaylist();
    triggerLikeHeartBurst(slot, clientX, clientY);

    if (navigator.vibrate) {
      try { navigator.vibrate(18); } catch (_) {}
    }

    if (!likesPl.trackIds.includes(track.id)) {
      likesPl.trackIds.push(track.id);
      savePlaylistsToStorage();
      renderPlaylists();
      showPlaylistButtonStatus('added', likesPl.name);
      if (!el.modalPlaylist.hidden && state.openedPlaylistId === likesPl.id) {
        openPlaylistModal(likesPl);
      }
    } else {
      showToast(`Уже в «${likesPl.name}»`);
    }
  }

  function initFeedPool() {
    if (feedPool.length === POOL_SIZE) return;
    const fragment = document.createDocumentFragment();

    for (let i = 0; i < POOL_SIZE; i++) {
      const frag = el.feedCardTemplate.content.cloneNode(true);
      const card = frag.querySelector('.feed-card');
      const cover = card.querySelector('.track-cover');
      const art = card.querySelector('.cover-art');
      const caption = card.querySelector('.cover-caption');
      const vinylDiscWrap = card.querySelector('.vinyl-disc-wrap');
      const vinylPressLayer = card.querySelector('.vinyl-press-layer');
      const vinylDisc = card.querySelector('.vinyl-disc');
      const speedControl = card.querySelector('.speed-control');
      const speedReadout = card.querySelector('.speed-readout');
      const speedTrackWrap = card.querySelector('.speed-track-wrap');
      const speedFill = card.querySelector('.speed-fill');
      const speedThumb = card.querySelector('.speed-thumb');
      const deleteBtn = card.querySelector('.track-delete-btn');
      const deleteLabel = card.querySelector('.track-delete-label');
      const likeHeart = card.querySelector('.like-burst-heart');

      card.style.display = 'none';

      const slot = {
        el: card,
        cover,
        art,
        caption,
        vinylDiscWrap,
        vinylPressLayer,
        vinylBounceTimer: null,
        vinylBounceRaf: null,
        vinylDisc,
        vinylDragAngle: 0,
        speedControl,
        speedReadout,
        speedTrackWrap,
        speedFill,
        speedThumb,
        speedLabelValue: '',
        deleteBtn,
        deleteLabel,
        likeHeart,
        likeHeartTimer: null,
        likeHeartRaf: null,
        visible: false,
        virtualIndex: 0,
        trackIndex: -1,
        trackId: null,
        titleValue: '',
        artValue: undefined,
        isVinyl: null,
        isActive: false,
        isPlaying: false,
        isConfirming: false,
        confirmTimer: null,
      };

      deleteBtn.addEventListener('pointerdown', (e) => e.stopPropagation());
      deleteBtn.addEventListener('click', (e) => {
        e.stopPropagation();
        if (!slot.trackId) return;
        if (slot.isConfirming) {
          const idToDelete = slot.trackId;
          resetSlotDeleteConfirm(slot);
          deleteTrackCompletely(idToDelete);
        } else {
          slot.isConfirming = true;
          slot.deleteBtn.classList.add('is-confirming');
          slot.deleteLabel.textContent = 'Удалить?';
          if (slot.confirmTimer !== null) clearTimeout(slot.confirmTimer);
          slot.confirmTimer = setTimeout(() => resetSlotDeleteConfirm(slot), 3000);
        }
      });

      // Двойной тап по названию трека открывает переименование
      caption.addEventListener('click', (e) => {
        if (performance.now() < motion.suppressClickUntil) return;
        if (!slot.isActive || !slot.trackId) return;
        e.stopPropagation();

        const now = performance.now();
        const dt = now - titleDoubleTapState.time;
        const dist = Math.hypot(e.clientX - titleDoubleTapState.x, e.clientY - titleDoubleTapState.y);

        if (dt > 0 && dt <= 360 && titleDoubleTapState.trackId === slot.trackId && dist <= 56) {
          titleDoubleTapState.time = 0;
          titleDoubleTapState.trackId = null;
          const t = tracks.find((item) => item.id === slot.trackId);
          if (t) openRenameTrackModal(t);
        } else {
          titleDoubleTapState.time = now;
          titleDoubleTapState.x = e.clientX;
          titleDoubleTapState.y = e.clientY;
          titleDoubleTapState.trackId = slot.trackId;
        }
      });

      // Шкала темпа: тап по проценту сбрасывает темп обратно к 0% (1.0x)
      if (speedControl) {
        speedControl.addEventListener('pointerdown', (e) => e.stopPropagation());
        speedControl.addEventListener('click', (e) => e.stopPropagation());
      }

      if (speedReadout) {
        speedReadout.addEventListener('click', (e) => {
          e.stopPropagation();
          if (Math.abs(state.playbackRate - 1.0) > 0.001) {
            applyPlaybackSpeed(1.0, { persist: true, immediateNative: true });
            if (navigator.vibrate) {
              try { navigator.vibrate(12); } catch (_) {}
            }
            showToast('Темп сброшен: 0%');
          }
        });
      }

      if (speedTrackWrap) {
        let speedDragging = false;
        const speedFromPointer = (clientY) => {
          const rect = speedTrackWrap.getBoundingClientRect();
          const usable = Math.max(1, rect.height - SPEED_THUMB_R * 2);
          const offsetY = clientY - (rect.top + SPEED_THUMB_R);
          const ratio = Math.min(1, Math.max(0, offsetY / usable));
          let rawRate = SPEED_MAX - ratio * (SPEED_MAX - SPEED_MIN);
          // Лёгкое «прилипание» к 0%, чтобы удобно возвращаться к нормальному темпу
          if (Math.abs(rawRate - 1.0) <= 0.015) rawRate = 1.0;
          applyPlaybackSpeed(rawRate, { persist: false, immediateNative: false });
        };

        speedTrackWrap.addEventListener('pointerdown', (e) => {
          e.stopPropagation();
          speedDragging = true;
          setActiveSpeedThumbGlow(true);
          try { speedTrackWrap.setPointerCapture(e.pointerId); } catch (_) {}
          speedFromPointer(e.clientY);
        });
        speedTrackWrap.addEventListener('pointermove', (e) => {
          if (!speedDragging) return;
          e.stopPropagation();
          speedFromPointer(e.clientY);
        });
        const finishSpeedDrag = () => {
          if (!speedDragging) return;
          speedDragging = false;
          setActiveSpeedThumbGlow(false);
          flushNativePlaybackSpeed(state.playbackRate);
          saveLibraryState(false);
        };
        speedTrackWrap.addEventListener('pointerup', finishSpeedDrag);
        speedTrackWrap.addEventListener('pointercancel', finishSpeedDrag);
      }

      updateSlotSpeedUI(slot);

      card.addEventListener('click', (e) => {
        if (performance.now() < motion.suppressClickUntil) return;
        if (e.target.closest('.track-delete-btn, .speed-control')) return;

        if (!slot.isActive && slot.trackIndex >= 0) {
          doubleTapState.time = 0;
          glideToTrackIndex(slot.virtualIndex, 0, true, true);
          return;
        }

        if (slot.isActive && slot.trackId) {
          const now = performance.now();
          const dt = now - doubleTapState.time;
          const dist = Math.hypot(e.clientX - doubleTapState.x, e.clientY - doubleTapState.y);

          if (dt > 0 && dt <= 320 && doubleTapState.trackId === slot.trackId && dist <= 56) {
            doubleTapState.time = 0;
            doubleTapState.trackId = null;
            likeTrackByDoubleTap(slot, e.clientX, e.clientY);
          } else {
            doubleTapState.time = now;
            doubleTapState.x = e.clientX;
            doubleTapState.y = e.clientY;
            doubleTapState.trackId = slot.trackId;
          }
        }
      });

      feedPool.push(slot);
      fragment.appendChild(card);
    }

    el.feedList.insertBefore(fragment, el.feedLoader);
  }

  // Согласие на сетевой поиск относится только к этому устройству.
  const coverPreference = 'music_gnom_online_covers';
  let onlineCovers = false;
  try { onlineCovers = localStorage.getItem(coverPreference) === 'on'; } catch (_) {}
  // Update thumbnails in place without rebuilding lists or losing the scroll position.
  const listCovers = new Map();
  const visibleCovers = new Set();
  const coverObserver = typeof IntersectionObserver === 'undefined' ? null : new IntersectionObserver(entries => {
    for (const entry of entries) {
      const track = entry.target.coverTrack;
      if (listCovers.get(track) !== entry.target) continue;
      if (entry.isIntersecting) visibleCovers.add(track);
      else visibleCovers.delete(track);
    }
    if (visibleCovers.size) coverQueue.sync();
  });

  function clearListCovers() {
    coverObserver?.disconnect();
    visibleCovers.clear();
    listCovers.clear();
  }

  function paintThumbnail(track, thumb) {
    const art = trackArtwork(track);
    if (!art) {
      thumb.innerHTML = MINI_VINYL_SVG;
      return;
    }
    const image = document.createElement('span');
    image.className = 'playlist-track-thumb-art';
    image.style.backgroundImage = art;
    thumb.replaceChildren(image);
  }

  function createThumbnail(track) {
    const thumb = document.createElement('span');
    thumb.className = 'playlist-track-thumb';
    paintThumbnail(track, thumb);
    thumb.coverTrack = track;
    listCovers.set(track, thumb);
    coverObserver?.observe(thumb);
    return thumb;
  }

  const coverQueue = createCoverQueue({
    enabled: () => onlineCovers && !state.noCovers,
    current: getCurrentTrack,
    nearby: () => {
      const feed = state.feedTracks;
      const at = delta => feed[wrapTrackIndex(state.activeIndex + delta, feed.length)];
      return feed.length
        ? [at(1), at(-1), ...visibleCovers, at(2), at(-2)]
        : [...visibleCovers];
    },
    library: () => tracks,
    status: document.getElementById('coverStatus'),
    changed: (track) => {
      const thumb = listCovers.get(track);
      if (thumb) paintThumbnail(track, thumb);
      if (document.hidden) return;
      for (const slot of feedPool) {
        if (slot.visible && slot.trackId === track.id) bindSlotToTrack(slot, track, slot.trackIndex);
      }
    },
  });

  function trackArtwork(track) {
    return track.art || (onlineCovers && !state.noCovers && track.savedArt) || '';
  }

  function bindSlotToTrack(slot, track, index) {
    const trackChanged = slot.trackId !== track.id;
    slot.trackIndex = index;
    slot.trackId = track.id;

    if (trackChanged) {
      slot.deckMotion?.cancel();
      resetSlotDeleteConfirm(slot);
      resetSlotLikeHeart(slot);
      resetSlotVinylPress(slot);
    }

    if (slot.titleValue !== track.title) {
      slot.caption.textContent = coverQueue.displayTitle(track.title);
      slot.titleValue = track.title;
    }

    const nextArt = trackArtwork(track);
    const wantVinyl = !nextArt;
    if (slot.isVinyl !== wantVinyl) {
      // Only measure the stationary current card when its artwork arrives.
      const animate = !trackChanged && slot.isActive && !wantVinyl && !state.noCovers &&
        !motion.dragging && !motion.gliding && !document.hidden &&
        !window.matchMedia('(prefers-reduced-motion: reduce)').matches;
      const deck = animate && slot.cover.querySelector('.turntable');
      const from = deck && deck.getBoundingClientRect();
      slot.cover.classList.toggle('is-vinyl', wantVinyl);
      slot.isVinyl = wantVinyl;
      slot.deckMotion?.cancel();
      if (from?.width && deck.animate) {
        const to = deck.getBoundingClientRect();
        if (to.width) slot.deckMotion = deck.animate([
          { transformOrigin: '0 0', transform: 'translate(' + (from.x - to.x) + 'px,' +
            (from.y - to.y) + 'px) scale(' + from.width / to.width + ')' },
          { transformOrigin: '0 0', transform: 'none' },
        ], { duration: 480, easing: 'cubic-bezier(.22,.72,.26,1)' });
      }
    }

    if (slot.artValue !== nextArt) {
      slot.art.style.backgroundImage = nextArt;
      slot.artValue = nextArt;
    }
  }

  // Главный рендер ленты: обновляет ТОЛЬКО 5 видимых слотов через чистый GPU translate3d!
  // 0 обращений к scrollTop/scrollHeight, 0 querySelector, 0 перестроений layout!
  function renderFeedViewport(forceRebind = false) {
    initFeedPool();
    const total = state.feedTracks.length;

    if (total === 0) {
      el.feedEmpty.hidden = false;
      if (lastLoaderVisible) {
        el.feedLoader.hidden = true;
        lastLoaderVisible = false;
      }
      for (let i = 0; i < POOL_SIZE; i++) {
        const s = feedPool[i];
        if (s.visible) {
          s.el.style.display = 'none';
          s.visible = false;
        }
        s.trackIndex = -1;
        s.trackId = null;
      }
      lastVisualActiveIndex = -1;
      return 0;
    }

    if (!el.feedEmpty.hidden) {
      el.feedEmpty.hidden = true;
    }

    const stride = Math.max(1, feedLayout.stride);
    const circular = total >= 2;
    const centerVIdx = circular ? Math.round(feedScrollY / stride) : 0;
    lastVisualActiveIndex = centerVIdx;

    const minVis = circular ? centerVIdx - 2 : 0;
    const maxVis = circular ? centerVIdx + 2 : 0;

    // Помечаем, какие из 5 слотов заняты в текущем окне
    let usedMask = 0;

    for (let vIdx = minVis; vIdx <= maxVis; vIdx++) {
      const slotIdx = ((vIdx % POOL_SIZE) + POOL_SIZE) % POOL_SIZE;
      usedMask |= (1 << slotIdx);
      const slot = feedPool[slotIdx];
      const realIdx = circular ? wrapTrackIndex(vIdx, total) : 0;
      const track = state.feedTracks[realIdx];

      slot.virtualIndex = vIdx;
      if (forceRebind || slot.trackIndex !== realIdx || slot.trackId !== track.id || slot.titleValue !== track.title) {
        bindSlotToTrack(slot, track, realIdx);
      }

      if (!slot.visible) {
        slot.el.style.display = '';
        slot.visible = true;
        slot.displayRate = null;
      }

      const y = feedLayout.topPad + vIdx * stride - feedScrollY;
      slot.el.style.transform = `translate3d(0, ${y.toFixed(1)}px, 0)`;

      const isAct = vIdx === centerVIdx;
      const isPlay = isAct && state.isPlaying;

      if (slot.isActive !== isAct) {
        slot.el.classList.toggle('is-active', isAct);
        slot.isActive = isAct;
        if (!isAct && slot.isConfirming) {
          resetSlotDeleteConfirm(slot);
        }
      }

      if (slot.isPlaying !== isPlay) {
        slot.el.classList.toggle('is-playing', isPlay);
        slot.isPlaying = isPlay;
      }
    }

    // Скрываем неиспользуемые слоты (если трек всего 1)
    for (let i = 0; i < POOL_SIZE; i++) {
      if ((usedMask & (1 << i)) === 0) {
        const slot = feedPool[i];
        if (slot.visible) {
          slot.el.style.display = 'none';
          slot.visible = false;
        }
        slot.trackIndex = -1;
        slot.trackId = null;
      }
    }

    // При кольцевой ленте (>= 2 треков) тупика снизу нет — скрываем нижнюю плашку
    if (circular) {
      if (lastLoaderVisible) {
        el.feedLoader.hidden = true;
        lastLoaderVisible = false;
      }
    } else {
      const loaderY = feedLayout.topPad + total * stride - feedScrollY;
      const loaderInView = loaderY < feedLayout.vpH + 40 && loaderY > -90;
      if (loaderInView) {
        if (!lastLoaderVisible) {
          el.feedLoader.hidden = false;
          lastLoaderVisible = true;
        }
        el.feedLoader.style.transform = `translate3d(0, ${loaderY.toFixed(1)}px, 0)`;
      } else if (lastLoaderVisible) {
        el.feedLoader.hidden = true;
        lastLoaderVisible = false;
      }
    }

    return centerVIdx;
  }

  function scheduleDragRender() {
    if (motion.dragRafId !== null) return;
    motion.dragRafId = requestAnimationFrame(() => {
      motion.dragRafId = null;
      renderFeedViewport(false);
    });
  }

  function measureFeedLayout(preserveActiveAlignment = false) {
    const vpH = el.feedViewport.clientHeight;
    if (vpH <= 0) return;

    const appStyle = getComputedStyle(el.app);
    const gap = parseFloat(appStyle.gap) || 8;
    const toolsEl = document.querySelector('.tools-capsule');
    const topRowH = toolsEl ? toolsEl.offsetHeight : 92;

    const topPad = Math.min(topRowH + gap, Math.max(0, vpH - 170));
    const cardH = Math.max(170, vpH - topPad);

    feedLayout.vpH = vpH;
    feedLayout.cardH = cardH;
    feedLayout.gap = gap;
    feedLayout.stride = cardH + gap;
    feedLayout.topPad = topPad;

    el.feedViewport.style.setProperty('--feed-card-h', `${cardH}px`);
    el.feedViewport.style.setProperty('--feed-top-pad', `${topPad}px`);

    if (preserveActiveAlignment && !motion.dragging && !motion.gliding) {
      feedScrollY = feedVirtualIndex * feedLayout.stride;
    }
    renderFeedViewport(false);
  }

  function syncVinylSpinState() {
    for (let i = 0; i < feedPool.length; i++) {
      const slot = feedPool[i];
      if (!slot.visible) continue;
      const shouldSpin = state.isPlaying && slot.isActive;
      if (slot.isPlaying !== shouldSpin) {
        slot.el.classList.toggle('is-playing', shouldSpin);
        slot.isPlaying = shouldSpin;
      }
      updateSlotSpeedUI(slot);
    }
  }

  function updateFeedFooterUI() {
    const isEmpty = state.feedTracks.length === 0;
    el.feedEmpty.hidden = !isEmpty;

    if (isEmpty) {
      el.feedLoader.hidden = true;
      lastLoaderVisible = false;
      return;
    }

    let nextText = '';
    let nextResetHidden = true;

    if (state.selectedPlaylistId) {
      const pl = playlists.find((p) => p.id === state.selectedPlaylistId);
      nextText = pl ? `Плейлист «${pl.name}»` : 'Конец плейлиста';
      nextResetHidden = false;
    } else {
      nextText = `Всего: ${pluralTracks(state.feedTracks.length)}`;
      nextResetHidden = true;
    }

    if (nextText !== lastLoaderText) {
      el.feedLoaderText.textContent = nextText;
      lastLoaderText = nextText;
    }
    if (nextResetHidden !== lastLoaderResetHidden) {
      el.btnFeedResetPlaylist.hidden = nextResetHidden;
      lastLoaderResetHidden = nextResetHidden;
    }
  }

  // Переименование активного трека
  let renamingTrackId = null;
  const refreshTrackCover = document.getElementById('refreshTrackCover');
  refreshTrackCover.addEventListener('click', async () => {
    const track = tracks.find(t => t.id === renamingTrackId);
    if (!track || !onlineCovers || state.noCovers) return;
    closeAllModals();
    showToast('Ищем обложку…');
    try {
      const message = await coverQueue.refresh(track);
      if (message) showToast(message);
    } catch (_) {
      showToast('Не удалось обновить обложку');
    }
  });
  function openRenameTrackModal(track) {
    if (!track) return;
    renamingTrackId = track.id;
    refreshTrackCover.hidden = !onlineCovers || state.noCovers;
    el.renameTrackInput.value = track.title;
    openModal(el.modalRenameTrack);
    setTimeout(() => {
      if (renamingTrackId !== track.id || !refreshTrackCover.hidden) return;
      el.renameTrackInput.focus();
      el.renameTrackInput.select();
    }, 40);
  }

  el.renameTrackForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const newTitle = el.renameTrackInput.value.trim();
    if (!newTitle || !renamingTrackId) return;

    const track = tracks.find((t) => t.id === renamingTrackId);
    if (!track) {
      closeAllModals();
      return;
    }

    coverQueue.forget(track);
    track.title = newTitle;
    coverQueue.sync();
    const persistKey = track.importKey || track.id;
    state.renamedTitles[persistKey] = newTitle;
    saveRenamedTitles();

    renderFeedViewport(true);
    syncNativeQueue();

    renamingTrackId = null;
    closeAllModals();
    showToast('Трек переименован');
  });

  // Полное удаление трека из приложения
  function deleteTrackCompletely(trackId) {
    const trackToRemove = tracks.find((t) => t.id === trackId);
    if (!trackToRemove) return;

    const wasCurrent = getCurrentTrack() && getCurrentTrack().id === trackId;
    const wasPlaying = state.isPlaying;
    const deletedFeedIdx = state.feedTracks.findIndex((t) => t.id === trackId);

    if (trackToRemove.importKey) {
      state.deletedMp3Keys.add(trackToRemove.importKey);
      state.importedMp3Keys.delete(trackToRemove.importKey);
      if (trackToRemove.isBlobStored) {
        deleteAudioBlobFromIdb(trackToRemove.importKey);
      }
      if (trackToRemove.nativePath && trackToRemove.nativePath.includes('/imported_tracks/')) {
        const nativeStorage = getNativeLibraryStoragePlugin();
        if (nativeStorage && typeof nativeStorage.deleteImportedFile === 'function') {
          nativeStorage.deleteImportedFile({ path: trackToRemove.nativePath }).catch(() => {});
        }
      }
      playlists.forEach((pl) => {
        if (Array.isArray(pl.pendingTrackKeys)) {
          pl.pendingTrackKeys = pl.pendingTrackKeys.filter((k) => k !== trackToRemove.importKey);
        }
      });
    }

    if (trackToRemove.src && trackToRemove.src.startsWith('blob:')) {
      try {
        URL.revokeObjectURL(trackToRemove.src);
      } catch (_) {}
    }

    const catalogIdx = tracks.findIndex((t) => t.id === trackId);
    if (catalogIdx >= 0) {
      coverQueue.forget(trackToRemove);
      tracks.splice(catalogIdx, 1);
    }

    playlists.forEach((pl) => {
      const idx = pl.trackIds.indexOf(trackId);
      if (idx >= 0) pl.trackIds.splice(idx, 1);
    });

    state.playedTrackIds.delete(trackId);
    state.shuffleHistory = state.shuffleHistory.filter((id) => id !== trackId);

    if (deletedFeedIdx >= 0) {
      state.feedTracks.splice(deletedFeedIdx, 1);
    }

    updateAutoImportStatusUI();

    if (state.selectedPlaylistId && state.feedTracks.length === 0) {
      showToast('Трек удалён. Плейлист опустел');
      rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
      if (wasPlaying && getCurrentTrack()) startAudioPlayback();
      return;
    }

    if (state.feedTracks.length === 0) {
      pauseAudioPlayback();
      syncNativeQueue(true);
      state.isPlaying = false;
      state.currentTime = 0;
      state.activeIndex = 0;
      feedVirtualIndex = 0;
      feedScrollY = 0;
      updateFeedFooterUI();
      renderFeedViewport(true);
      saveLibraryState(false);
      renderStationaryControls();
      renderPlaylists();
      showToast(`Удалён: ${trackToRemove.title}`);
      return;
    }

    if (deletedFeedIdx >= 0 && deletedFeedIdx < state.activeIndex) {
      state.activeIndex = Math.max(0, state.activeIndex - 1);
    } else if (state.activeIndex >= state.feedTracks.length) {
      state.activeIndex = state.feedTracks.length - 1;
    }

    cancelGlide();
    feedVirtualIndex = state.activeIndex;
    feedScrollY = feedVirtualIndex * feedLayout.stride;
    updateFeedFooterUI();
    renderFeedViewport(true);
    syncNativeQueue();

    if (wasCurrent) {
      state.currentTime = 0;
      const nextTrack = getCurrentTrack();
      if (nextTrack) markTrackAsPlayed(nextTrack);
      if (wasPlaying) {
        startAudioPlayback();
      } else {
        pauseAudioPlayback();
      }
    }

    saveLibraryState(false);
    renderStationaryControls();
    renderPlaylists();
    showToast(`Удалён: ${trackToRemove.title}`);
  }

  function commitActiveTrackIndex(newVirtualIndex, shouldStartPlayback = false) {
    const total = state.feedTracks.length;
    if (!total) return;
    const circular = total >= 2;
    const safeVIdx = circular ? newVirtualIndex : 0;
    const safeIdx = circular ? wrapTrackIndex(safeVIdx, total) : 0;
    const changed = safeIdx !== state.activeIndex;

    feedVirtualIndex = safeVIdx;
    state.activeIndex = safeIdx;

    const activeTrack = getCurrentTrack();
    if (activeTrack) markTrackAsPlayed(activeTrack);

    if (changed) {
      state.currentTime = 0;
      if (activeTrack) {
        state.savedActiveTrackKey = activeTrack.importKey || activeTrack.id;
        saveLibraryState(false);
      }
      if (shouldStartPlayback || state.autoPlayOnScroll || state.isPlaying) {
        state.isPlaying = true;
        startAudioPlayback();
      } else {
        syncNativeQueue(true);
      }
      renderStationaryControls();
      renderPlaylists();
    } else if (shouldStartPlayback && !state.isPlaying) {
      state.isPlaying = true;
      startAudioPlayback();
      renderStationaryControls();
    } else {
      renderFeedViewport(false);
    }
  }

  function glideToTrackIndex(targetVirtualIndex, releaseVelPxMs = 0, shouldPlay = false, isSingleStepSnap = false) {
    const total = state.feedTracks.length;
    if (!total) return;
    cancelGlide();

    const circular = total >= 2;
    const safeVIdx = circular ? targetVirtualIndex : 0;
    const stride = Math.max(1, feedLayout.stride);

    const startTop = feedScrollY;
    const targetTop = safeVIdx * stride;
    const delta = targetTop - startTop;

    if (document.hidden || Math.abs(delta) < 1.0) {
      feedScrollY = targetTop;
      feedVirtualIndex = safeVIdx;
      renderFeedViewport(false);
      commitActiveTrackIndex(safeVIdx, shouldPlay);
      return;
    }

    const trackSpan = Math.abs(delta) / stride;
    const speed = Math.abs(releaseVelPxMs);

    let duration;
    let m0;
    // Ease buttons from rest and carry the release velocity into a swipe.
    // A slope in [0, 3] keeps the Hermite curve monotonic.
    const moving = speed > .08 && releaseVelPxMs * delta > 0;
    const distance = Math.sqrt(trackSpan);
    if (isSingleStepSnap || !moving) {
      duration = Math.max(190, Math.min(460, 160 + distance * 225 - Math.min(80, speed * 24)));
    } else {
      const minMs = Math.min(720, 210 + distance * 140);
      const maxMs = Math.min(1260, 255 + distance * 260);
      duration = Math.max(minMs, Math.min(maxMs, 2.15 * Math.abs(delta) / speed));
    }
    m0 = moving ? Math.min(3, releaseVelPxMs * duration / delta) : 0;
    let lastFrame = performance.now(), elapsed = 0;
    motion.gliding = true;
    setSwipingBodyState(true);

    function tick(now) {
      elapsed += Math.max(0, Math.min(40, now - lastFrame));
      lastFrame = now;
      const u = Math.min(1, elapsed / duration);
      const u2 = u * u;
      const u3 = u2 * u;
      const p = (u3 - 2 * u2 + u) * m0 + (-2 * u3 + 3 * u2);
      feedScrollY = startTop + delta * p;

      renderFeedViewport(false);

      if (u < 1) {
        motion.rafId = requestAnimationFrame(tick);
      } else {
        motion.rafId = null;
        motion.gliding = false;
        setSwipingBodyState(false);
        feedScrollY = targetTop;
        feedVirtualIndex = safeVIdx;
        commitActiveTrackIndex(safeVIdx, shouldPlay);
      }
    }

    motion.rafId = requestAnimationFrame(tick);
  }

  function startFreeMomentumGlide(initialVelPxMs) {
    const total = state.feedTracks.length;
    if (!total) return;
    cancelGlide();

    const circular = total >= 2;
    let v = initialVelPxMs;
    let lastT = performance.now();
    const maxTop = getMaxScrollTop();
    motion.gliding = true;
    setSwipingBodyState(true);

    function tick(now) {
      const dt = Math.min(34, Math.max(1, now - lastT));
      lastT = now;

      const friction = Math.exp(-0.0024 * dt);
      const nextTop = feedScrollY + v * (1 - friction) / 0.0024;
      const nextPos = circular ? nextTop : Math.max(0, Math.min(maxTop, nextTop));
      feedScrollY = nextPos;
      const visualVIdx = renderFeedViewport(false);

      v *= friction;

      const hitEdge = !circular && ((nextPos === 0 && v < 0) || (nextPos === maxTop && v > 0));
      if (Math.abs(v) > 0.04 && !hitEdge) {
        motion.rafId = requestAnimationFrame(tick);
      } else {
        motion.rafId = null;
        motion.gliding = false;
        setSwipingBodyState(false);
        commitActiveTrackIndex(visualVIdx, false);
      }
    }

    motion.rafId = requestAnimationFrame(tick);
  }

  function rebuildFeed({ playlistId = null, startIndex = 0, preserveTime = false, keepTrackId = null } = {}) {
    cancelGlide();
    state.selectedPlaylistId = playlistId;
    state.playedTrackIds.clear();
    state.shuffleHistory = [];

    let sourceList = tracks;
    if (playlistId) {
      const pl = playlists.find((p) => p.id === playlistId);
      const plTracks = getPlaylistTracks(pl);
      if (plTracks.length) {
        sourceList = plTracks;
      } else {
        state.selectedPlaylistId = null;
        sourceList = tracks;
      }
    }

    state.feedTracks = sourceList.slice();

    if (state.feedTracks.length > 0) {
      if (keepTrackId) {
        const keptIdx = state.feedTracks.findIndex((t) => t.id === keepTrackId);
        state.activeIndex = keptIdx >= 0 ? keptIdx : Math.max(0, Math.min(state.feedTracks.length - 1, startIndex));
      } else {
        state.activeIndex = Math.max(0, Math.min(state.feedTracks.length - 1, startIndex));
      }
    } else {
      state.activeIndex = 0;
    }

    if (!preserveTime) {
      state.currentTime = 0;
    }

    const current = getCurrentTrack();
    if (current) markTrackAsPlayed(current);

    updateFeedFooterUI();
    measureFeedLayout(false);

    feedVirtualIndex = state.activeIndex;
    feedScrollY = feedVirtualIndex * feedLayout.stride;
    if (state.shuffle && state.feedTracks.length > 1) {
      applyShuffleOrderToFeed();
    } else {
      renderFeedViewport(true);
    }
    syncNativeQueue();
    renderStationaryControls();
    renderPlaylists();
  }

  // --- Рандомная очередь в ленте: только вперёд, перенос непрослушанных вперёд и сохранение истории ---
  function shuffleArray(items) {
    const arr = items.slice();
    for (let i = arr.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      const tmp = arr[i];
      arr[i] = arr[j];
      arr[j] = tmp;
    }
    return arr;
  }

  function reorderFeedDomSilently(newTrackOrder, newActiveIndex) {
    if (!newTrackOrder.length) return;
    suppressTonearmAnim(140);
    state.feedTracks = newTrackOrder;
    state.activeIndex = Math.max(0, Math.min(newTrackOrder.length - 1, newActiveIndex));
    feedVirtualIndex = state.activeIndex;
    feedScrollY = feedVirtualIndex * feedLayout.stride;
    renderFeedViewport(true);
  }

  function moveUnplayedBehindForward() {
    if (!state.shuffle || state.feedTracks.length <= 1) return;
    const current = getCurrentTrack();
    if (!current) return;

    markTrackAsPlayed(current);

    const playedBefore = [];
    const unplayedBefore = [];
    for (let i = 0; i < state.activeIndex; i++) {
      const t = state.feedTracks[i];
      if (state.playedTrackIds.has(t.id)) {
        playedBefore.push(t);
      } else {
        unplayedBefore.push(t);
      }
    }

    if (unplayedBefore.length === 0) return;

    const afterPlayed = [];
    const afterUnplayed = [];
    for (let i = state.activeIndex + 1; i < state.feedTracks.length; i++) {
      const t = state.feedTracks[i];
      if (state.playedTrackIds.has(t.id)) {
        afterPlayed.push(t);
      } else {
        afterUnplayed.push(t);
      }
    }

    const combinedUnplayed = shuffleArray(unplayedBefore.concat(afterUnplayed));
    const newOrder = playedBefore.concat([current], afterPlayed, combinedUnplayed);
    reorderFeedDomSilently(newOrder, playedBefore.length);
    syncNativeQueue();
  }

  function applyShuffleOrderToFeed() {
    if (!state.shuffle || state.feedTracks.length <= 1) return;
    const current = getCurrentTrack();
    if (!current) return;

    markTrackAsPlayed(current);

    const playedBefore = [];
    const unplayedBefore = [];
    for (let i = 0; i < state.activeIndex; i++) {
      const t = state.feedTracks[i];
      if (state.playedTrackIds.has(t.id)) {
        playedBefore.push(t);
      } else {
        unplayedBefore.push(t);
      }
    }

    const after = state.feedTracks.slice(state.activeIndex + 1);
    const upcoming = shuffleArray(unplayedBefore.concat(after));
    const newOrder = playedBefore.concat([current], upcoming);
    reorderFeedDomSilently(newOrder, playedBefore.length);
  }

  function restoreNormalOrderInFeed() {
    if (state.feedTracks.length <= 1) return;
    const current = getCurrentTrack();
    let sourceList = tracks;
    if (state.selectedPlaylistId) {
      const pl = playlists.find((p) => p.id === state.selectedPlaylistId);
      const plTracks = getPlaylistTracks(pl);
      if (plTracks.length) sourceList = plTracks;
    }
    const newOrder = sourceList.slice();
    const nextActive = current ? Math.max(0, newOrder.findIndex((t) => t.id === current.id)) : 0;
    reorderFeedDomSilently(newOrder, nextActive);
  }

  function startNextShuffleCycleForward(shouldPlay = true) {
    if (state.feedTracks.length <= 1) {
      state.currentTime = 0;
      if (shouldPlay || state.isPlaying) startAudioPlayback();
      renderStationaryProgress();
      return;
    }

    const current = getCurrentTrack();
    state.playedTrackIds.clear();
    if (current) state.playedTrackIds.add(current.id);

    const others = shuffleArray(state.feedTracks.filter((t) => !current || t.id !== current.id));
    const newOrder = current ? [current].concat(others) : others;
    reorderFeedDomSilently(newOrder, 0);

    showToast(
      state.selectedPlaylistId
        ? 'Плейлист прослушан — новый случайный круг'
        : 'Все треки прослушаны — новый случайный круг'
    );

    glideToTrackIndex(1, 0, shouldPlay, true);
  }

  function goToNextTrack(forcePlay = false) {
    const total = state.feedTracks.length;
    if (!total) return;

    if (total <= 1) {
      state.currentTime = 0;
      if (forcePlay || state.isPlaying) startAudioPlayback();
      renderStationaryProgress();
      return;
    }

    if (state.shuffle) {
      if (state.playedTrackIds.size >= total) {
        startNextShuffleCycleForward(forcePlay || state.autoPlayOnScroll);
        return;
      }
      moveUnplayedBehindForward();
      glideToTrackIndex(feedVirtualIndex + 1, 0, forcePlay || state.autoPlayOnScroll, true);
      return;
    }

    glideToTrackIndex(feedVirtualIndex + 1, 0, forcePlay || state.autoPlayOnScroll, true);
  }

  function goToPrevTrack() {
    const total = state.feedTracks.length;
    if (!total) return;

    if (total <= 1) {
      state.currentTime = 0;
      if (state.isPlaying) startAudioPlayback();
      renderStationaryProgress();
      return;
    }

    glideToTrackIndex(feedVirtualIndex - 1, 0, state.autoPlayOnScroll, true);
  }

  // ==========================================================================
  // Единый обработчик свайпов (rAF-синхронизированный, без дерганий на 90/120 Гц)
  // ==========================================================================
  function pushSample(y, t) {
    motion.samples.push({ y, t });
    while (motion.samples.length > 2 && t - motion.samples[0].t > 95) {
      motion.samples.shift();
    }
  }

  function computeReleaseVelocity(now) {
    const samples = motion.samples;
    if (samples.length < 2) return 0;
    const newest = samples[samples.length - 1];
    if (now - newest.t > 95) return 0;

    let oldest = samples[0];
    for (let i = samples.length - 2; i >= 0; i--) {
      oldest = samples[i];
      if (newest.t - oldest.t >= 35) break;
    }
    const dt = Math.max(12, newest.t - oldest.t);
    return -(newest.y - oldest.y) / dt;
  }

  // Состояние вращения пластинки пальцем (по часовой -> быстрее, против -> медленнее)
  const vinylScratch = {
    pending: false,
    active: false,
    pointerId: null,
    slot: null,
    cx: 0,
    cy: 0,
    startRx: 0,
    startRy: 0,
    startR: 0,
    startX: 0,
    startY: 0,
    prevAngle: 0,
    rawRate: 1.0,
    smoothedDTheta: 0,
  };

  function cancelVinylScratch(flushChanges = false, shouldBounce = false) {
    const prevSlot = vinylScratch.slot;
    if (prevSlot && prevSlot.vinylPressLayer) {
      prevSlot.vinylPressLayer.classList.remove('is-vinyl-pressed');
    }
    if (vinylScratch.active) {
      if (prevSlot) {
        prevSlot.el.classList.remove('is-scratching');
      }
      setActiveSpeedThumbGlow(false);
      if (flushChanges) {
        flushNativePlaybackSpeed(state.playbackRate);
        saveLibraryState(false);
      }
    } else if (shouldBounce && prevSlot) {
      triggerVinylPressBounce(prevSlot);
    }
    vinylScratch.pending = false;
    vinylScratch.active = false;
    vinylScratch.pointerId = null;
    vinylScratch.slot = null;
  }

  function beginSwipeSurfacePointerDown(e, fromControlsDock) {
    if (!state.feedTracks.length) return;
    if (e.target.closest('#progressTrack, #btnFeedResetPlaylist, .track-delete-btn, .speed-control, #feedEmpty')) return;
    if (e.pointerType === 'mouse' && e.button !== 0) return;

    const wasGliding = motion.gliding;
    cancelGlide();
    cancelVinylScratch(false);
    clearTimeout(motion.wheelSettleTimer);

    // Проверяем, коснулся ли пользователь виниловой пластинки на активной карточке
    if (!fromControlsDock) {
      const discWrap = e.target.closest('.vinyl-disc-wrap');
      if (discWrap) {
        const activeSlot = feedPool.find((s) => s.visible && s.isActive && s.vinylDiscWrap === discWrap);
        if (activeSlot) {
          const rect = discWrap.getBoundingClientRect();
          if (rect.width > 20 && rect.height > 20) {
            const cx = rect.left + rect.width * 0.5;
            const cy = rect.top + rect.height * 0.5;
            const rx = e.clientX - cx;
            const ry = e.clientY - cy;
            const r = Math.hypot(rx, ry);
            if (r <= rect.width * 0.54) {
              vinylScratch.pending = true;
              vinylScratch.active = false;
              vinylScratch.pointerId = e.pointerId;
              vinylScratch.slot = activeSlot;
              vinylScratch.cx = cx;
              vinylScratch.cy = cy;
              vinylScratch.startRx = rx;
              vinylScratch.startRy = ry;
              vinylScratch.startR = r;
              vinylScratch.startX = e.clientX;
              vinylScratch.startY = e.clientY;
              vinylScratch.prevAngle = Math.atan2(ry, rx);
              if (activeSlot.vinylPressLayer) {
                resetSlotVinylPress(activeSlot);
                activeSlot.vinylPressLayer.classList.add('is-vinyl-pressed');
              }
            }
          }
        }
      }
    }

    const stride = Math.max(1, feedLayout.stride);
    motion.wasGlidingOnDown = wasGliding;
    motion.pointerId = e.pointerId;
    motion.startX = e.clientX;
    motion.startY = e.clientY;
    motion.lastY = e.clientY;
    motion.dragBaseY = e.clientY;
    motion.dragBaseScrollTop = feedScrollY;
    motion.startCardIndex = isFeedCircular() ? Math.round(feedScrollY / stride) : 0;
    motion.maxMove = 0;
    motion.samples = [];
    pushSample(e.clientY, performance.now());

    const hitButton = Boolean(e.target.closest('button'));
    motion.startedOnButton = fromControlsDock && hitButton;
    motion.pendingDrag = true;
    motion.dragging = false;

    if (wasGliding && !fromControlsDock) {
      motion.suppressClickUntil = performance.now() + 260;
    }
  }

  el.feedScroller.addEventListener('pointerdown', (e) => beginSwipeSurfacePointerDown(e, false));
  el.controlsDock.addEventListener('pointerdown', (e) => beginSwipeSurfacePointerDown(e, true));

  function interceptSuppressedClick(e) {
    if (performance.now() < motion.suppressClickUntil) {
      e.preventDefault();
      e.stopPropagation();
    }
  }
  el.controlsDock.addEventListener('click', interceptSuppressedClick, true);
  el.feedScroller.addEventListener('click', interceptSuppressedClick, true);

  window.addEventListener('pointermove', (e) => {
    // 1. Активное вращение пластинки пальцем (высокоточный непрерывный аккумулятор без скачков)
    if (vinylScratch.active && e.pointerId === vinylScratch.pointerId) {
      const rx = e.clientX - vinylScratch.cx;
      const ry = e.clientY - vinylScratch.cy;
      const r = Math.hypot(rx, ry);
      if (r >= 18) {
        const curAngle = Math.atan2(ry, rx);
        let dTheta = curAngle - vinylScratch.prevAngle;
        if (dTheta > Math.PI) dTheta -= Math.PI * 2;
        if (dTheta < -Math.PI) dTheta += Math.PI * 2;
        vinylScratch.prevAngle = curAngle;

        // Отсекаем случайные скачки угла при проходе пальца слишком близко к оси
        dTheta = Math.max(-0.32, Math.min(0.32, dTheta));
        vinylScratch.smoothedDTheta = vinylScratch.smoothedDTheta * 0.35 + dTheta * 0.65;
        const smoothStep = vinylScratch.smoothedDTheta;

        // Поворачиваем пластинку плавно вслед за пальцем
        const slot = vinylScratch.slot;
        if (slot && slot.vinylDiscWrap) {
          slot.vinylDragAngle += smoothStep * (180 / Math.PI);
          slot.vinylDiscWrap.style.transform = `rotate(${slot.vinylDragAngle.toFixed(2)}deg) translateZ(0)`;
        }

        // По часовой -> ускорение; против часовой -> замедление
        // 1 полный оборот (360°) = 32% темпа -> удобно ловить точный slowed без перелётов!
        const deltaRate = (smoothStep / (Math.PI * 2)) * 0.32;
        vinylScratch.rawRate = Math.max(SPEED_MIN, Math.min(SPEED_MAX, vinylScratch.rawRate + deltaRate));
        applyPlaybackSpeed(vinylScratch.rawRate, { persist: false, immediateNative: false });
      }
      return;
    }

    // 2. Различаем вращение пластинки (тангенциально по дорожкам) и обычный вертикальный свайп ленты
    if (vinylScratch.pending && e.pointerId === vinylScratch.pointerId && !motion.dragging) {
      const vdx = e.clientX - vinylScratch.startX;
      const vdy = e.clientY - vinylScratch.startY;
      const moveDist = Math.hypot(vdx, vdy);
      if (moveDist >= 7) {
        const r0 = Math.max(1, vinylScratch.startR);
        const radial = Math.abs(vdx * vinylScratch.startRx + vdy * vinylScratch.startRy) / r0;
        const tangential = Math.abs(-vdx * vinylScratch.startRy + vdy * vinylScratch.startRx) / r0;

        if (vinylScratch.startR >= 16 && tangential >= radial * 0.85) {
          vinylScratch.pending = false;
          vinylScratch.active = true;
          vinylScratch.prevAngle = Math.atan2(e.clientY - vinylScratch.cy, e.clientX - vinylScratch.cx);
          vinylScratch.rawRate = speedMotion.target;
          vinylScratch.smoothedDTheta = 0;
          motion.pendingDrag = false;
          motion.dragging = false;
          motion.pointerId = null;
          motion.suppressClickUntil = performance.now() + 450;
          if (vinylScratch.slot) {
            if (vinylScratch.slot.vinylPressLayer) {
              vinylScratch.slot.vinylPressLayer.classList.remove('is-vinyl-pressed');
            }
            vinylScratch.slot.el.classList.add('is-scratching');
          }
          setActiveSpeedThumbGlow(true);
          return;
        } else {
          // Движение по прямой через центр -> обычный свайп треков
          if (vinylScratch.slot && vinylScratch.slot.vinylPressLayer) {
            vinylScratch.slot.vinylPressLayer.classList.remove('is-vinyl-pressed');
          }
          vinylScratch.pending = false;
          vinylScratch.pointerId = null;
          vinylScratch.slot = null;
        }
      } else {
        return;
      }
    }

    if ((!motion.pendingDrag && !motion.dragging) || e.pointerId !== motion.pointerId) return;

    const dx = e.clientX - motion.startX;
    const dy = e.clientY - motion.startY;
    const absDx = Math.abs(dx);
    const absDy = Math.abs(dy);
    motion.maxMove = Math.max(motion.maxMove, absDy);

    if (motion.pendingDrag && !motion.dragging) {
      const threshold = motion.startedOnButton ? 9 : 4;
      if (absDy > threshold && absDy >= absDx * 0.75) {
        cancelVinylScratch(false);
        motion.pendingDrag = false;
        motion.dragging = true;
        motion.dragBaseY = motion.startY + Math.sign(dy) * threshold;
        motion.dragBaseScrollTop = feedScrollY;
        motion.samples = [];
        pushSample(e.clientY, performance.now());

        el.feedScroller.classList.add('is-dragging');
        el.controlsDock.classList.add('is-dragging');
        setSwipingBodyState(true);
        motion.suppressClickUntil = performance.now() + 500;
      } else {
        return;
      }
    }

    if (!motion.dragging) return;

    motion.lastY = e.clientY;
    const now = performance.now();
    pushSample(e.clientY, now);

    const deltaFromBase = motion.dragBaseY - e.clientY;
    if (isFeedCircular()) {
      feedScrollY = motion.dragBaseScrollTop + deltaFromBase;
    } else {
      const maxTop = getMaxScrollTop();
      feedScrollY = Math.max(0, Math.min(maxTop, motion.dragBaseScrollTop + deltaFromBase));
    }
    scheduleDragRender();
  }, { passive: true });

  function finishUnifiedSwipe(e) {
    if ((vinylScratch.pending || vinylScratch.active) && (!e || e.pointerId === vinylScratch.pointerId)) {
      const wasScratching = vinylScratch.active;
      const isTapBounce = vinylScratch.pending && !wasScratching && !motion.dragging && (!e || e.type === 'pointerup');
      cancelVinylScratch(wasScratching, isTapBounce);
      if (wasScratching) {
        motion.suppressClickUntil = performance.now() + 300;
        return;
      }
    }
    if ((!motion.pendingDrag && !motion.dragging) || (e && e.pointerId !== motion.pointerId)) return;

    const wasDragging = motion.dragging;
    const startCardIdx = motion.startCardIndex;
    const dragStartScrollTop = motion.dragBaseScrollTop;
    const gestureDeltaPx = motion.dragBaseY - motion.lastY;

    motion.pendingDrag = false;
    motion.dragging = false;
    motion.pointerId = null;
    motion.wasGlidingOnDown = false;
    if (motion.dragRafId !== null) {
      cancelAnimationFrame(motion.dragRafId);
      motion.dragRafId = null;
    }

    el.feedScroller.classList.remove('is-dragging');
    el.controlsDock.classList.remove('is-dragging');

    if (!wasDragging) {
      setSwipingBodyState(false);
      return;
    }

    motion.suppressClickUntil = performance.now() + 260;

    const now = performance.now();
    const velPxMs = computeReleaseVelocity(now);
    const speed = Math.abs(velPxMs);
    const stride = Math.max(1, feedLayout.stride);
    const currentTop = feedScrollY;
    const dragCards = (currentTop - dragStartScrollTop) / stride;
    const absGesturePx = Math.max(Math.abs(gestureDeltaPx), Math.abs(currentTop - dragStartScrollTop));
    const circular = isFeedCircular();
    const maxIdx = Math.max(0, state.feedTracks.length - 1);

    let swipeDir = 0;
    if (speed > 0.12) {
      swipeDir = Math.sign(velPxMs);
    } else if (Math.abs(dragCards) > 0.10) {
      swipeDir = Math.sign(dragCards);
    } else if (Math.abs(gestureDeltaPx) > 22) {
      swipeDir = Math.sign(gestureDeltaPx);
    }

    if (swipeDir === 0) {
      const nearest = circular ? Math.round(currentTop / stride) : Math.max(0, Math.min(maxIdx, Math.round(currentTop / stride)));
      glideToTrackIndex(nearest, 0, false, true);
      return;
    }

    // Не широкий жест (< ~44% высоты карточки) -> переключение строго по одному треку.
    // Широкий / большой жест (>= ~44% высоты карточки) -> свободная раскрутка ленты.
    const largeGesturePx = Math.min(195, Math.max(130, stride * 0.44));
    const isLargeGesture = absGesturePx >= largeGesturePx;

    if (!isLargeGesture) {
      if (Math.abs(dragCards) > 0.11 || speed > 0.20) {
        const rawTarget = startCardIdx + swipeDir;
        const targetIndex = circular ? rawTarget : Math.max(0, Math.min(maxIdx, rawTarget));
        glideToTrackIndex(targetIndex, velPxMs, false, true);
      } else {
        glideToTrackIndex(startCardIdx, 0, false, true);
      }
      return;
    }

    // Большой жест: крутим ленту по инерции!
    if (!state.softSnap) {
      if (speed > 0.12) {
        const boostedVel = swipeDir * speed * (1.15 + Math.min(1.6, speed * 0.48));
        startFreeMomentumGlide(boostedVel);
      } else {
        setSwipingBodyState(false);
        const visualIdx = renderFeedViewport(false);
        commitActiveTrackIndex(visualIdx, false);
      }
      return;
    }

    if (speed > 0.12) {
      const boostedSpeed = speed * (1.15 + Math.min(1.85, speed * 0.52));
      const throwDistance = swipeDir * (boostedSpeed / 0.0021);
      const maxThrowPx = stride * 16;
      const clampedThrow = Math.max(-maxThrowPx, Math.min(maxThrowPx, throwDistance));

      const projectedTop = currentTop + clampedThrow;
      let targetIndex = Math.round(projectedTop / stride);

      if (speed > 0.35 && Math.abs(targetIndex - startCardIdx) < 2) {
        targetIndex = startCardIdx + swipeDir * 2;
      }

      if (!circular) {
        targetIndex = Math.max(0, Math.min(maxIdx, targetIndex));
      }
      glideToTrackIndex(targetIndex, velPxMs, false, false);
    } else {
      const rawTarget = Math.round(currentTop / stride);
      const targetIndex = circular ? rawTarget : Math.max(0, Math.min(maxIdx, rawTarget));
      glideToTrackIndex(targetIndex, 0, false, false);
    }
  }

  window.addEventListener('pointerup', finishUnifiedSwipe);
  window.addEventListener('pointercancel', finishUnifiedSwipe);

  function handleWheelScroll(e) {
    if (!state.feedTracks.length) return;
    e.preventDefault();
    cancelGlide();

    const stepPx = e.deltaMode === 1 ? e.deltaY * 36 : e.deltaY;
    feedScrollY = isFeedCircular() ? (feedScrollY + stepPx) : Math.max(0, Math.min(getMaxScrollTop(), feedScrollY + stepPx));
    const visualIdx = renderFeedViewport(false);

    clearTimeout(motion.wheelSettleTimer);
    motion.wheelSettleTimer = setTimeout(() => {
      if (state.softSnap) {
        glideToTrackIndex(visualIdx, 0, false, true);
      } else {
        commitActiveTrackIndex(visualIdx, false);
      }
    }, 140);
  }

  el.feedViewport.addEventListener('wheel', handleWheelScroll, { passive: false });
  el.controlsDock.addEventListener('wheel', handleWheelScroll, { passive: false });

  window.addEventListener('keydown', (e) => {
    if (!el.modalAdd.hidden || !el.modalSettings.hidden) {
      if (e.key === 'Escape') closeAllModals();
      return;
    }
    if (e.target.tagName === 'INPUT') return;
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      goToPrevTrack();
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      goToNextTrack(false);
    } else if (e.code === 'Space') {
      e.preventDefault();
      togglePlayPause();
    }
  });

  // ==========================================================================
  // Stationary Controls Rendering & Handlers
  // ==========================================================================
  let lastProgressTrack = null, lastProgressPct = 0;
  let lastShownCurrentLabel = '';
  let lastShownDurationLabel = '';

  function renderStationaryProgress(rateOverride = null) {
    const track = getCurrentTrack();
    if (!track) {
      if (lastShownCurrentLabel !== '0:00') {
        el.timeCurrent.textContent = '0:00';
        lastShownCurrentLabel = '0:00';
      }
      if (lastShownDurationLabel !== '0:00') {
        el.timeDuration.textContent = '0:00';
        lastShownDurationLabel = '0:00';
      }
      lastProgressTrack = null;
      el.progressTrack.classList.remove('is-advancing');
      el.progressFill.style.width = '0%';
      el.progressThumb.style.left = '0%';
      el.progressTrack.setAttribute('aria-valuenow', '0');
      return;
    }

    const duration = track.duration > 0 ? track.duration : 0;
    const rawRate = typeof rateOverride === 'number' && Number.isFinite(rateOverride)
      ? rateOverride
      : ((speedMotion && Number.isFinite(speedMotion.visual)) ? speedMotion.visual : state.playbackRate);
    const rate = Math.max(SPEED_MIN, Math.min(SPEED_MAX, rawRate || 1.0));

    // Реальная длительность и текущее время с учётом ускорения / замедления
    const effectiveDuration = duration > 0 ? Math.max(1, Math.round(duration / rate)) : 0;
    const rawEffectiveCurrent = state.currentTime > 0 ? (state.currentTime / rate) : 0;
    const effectiveCurrent = effectiveDuration > 0
      ? Math.min(effectiveDuration, Math.floor(rawEffectiveCurrent))
      : Math.floor(rawEffectiveCurrent);

    const pct = duration > 0 ? Math.min(100, Math.max(0, (state.currentTime / duration) * 100)) : 0;
    const curLabel = formatTime(effectiveCurrent);
    const durLabel = formatDurationLabel(effectiveDuration);

    if (lastShownCurrentLabel !== curLabel) {
      el.timeCurrent.textContent = curLabel;
      lastShownCurrentLabel = curLabel;
    }
    if (lastShownDurationLabel !== durLabel) {
      el.timeDuration.textContent = durLabel;
      lastShownDurationLabel = durLabel;
    }

    el.progressTrack.classList.toggle('is-advancing', state.isPlaying && !seeking &&
      lastProgressTrack === track && pct >= lastProgressPct && pct - lastProgressPct < 2);
    lastProgressTrack = track;
    lastProgressPct = pct;
    el.progressFill.style.width = pct + '%';
    el.progressThumb.style.left = `${pct}%`;
    el.progressTrack.setAttribute('aria-valuenow', String(Math.round(pct)));
  }

  function renderStationaryControls() {
    coverQueue.sync();
    el.btnPlayPause.classList.toggle('is-playing', state.isPlaying);
    el.btnRepeat.classList.toggle('is-active', state.repeat);
    el.btnRepeat.setAttribute('aria-pressed', String(state.repeat));
    el.btnShuffle.classList.toggle('is-active', state.shuffle);
    el.btnShuffle.setAttribute('aria-pressed', String(state.shuffle));
    syncVinylSpinState();
    renderStationaryProgress();
  }

  function togglePlayPause() {
    if (!getCurrentTrack()) return;
    state.isPlaying = !state.isPlaying;
    if (state.isPlaying) {
      startAudioPlayback();
    } else {
      pauseAudioPlayback();
    }
    renderStationaryControls();
  }

  el.btnPlayPause.addEventListener('click', togglePlayPause);
  el.btnPrev.addEventListener('click', goToPrevTrack);
  el.btnNext.addEventListener('click', () => goToNextTrack(false));

  el.btnRepeat.addEventListener('click', () => {
    state.repeat = !state.repeat;
    syncNativeQueue();
    renderStationaryControls();
  });

  el.btnShuffle.addEventListener('click', () => {
    state.shuffle = !state.shuffle;
    saveSettings();
    cancelGlide();

    if (state.shuffle) {
      applyShuffleOrderToFeed();
      showToast('Рандом без повторов включён');
    } else {
      restoreNormalOrderInFeed();
      showToast('Обычный порядок треков');
    }
    syncNativeQueue();
    renderStationaryControls();
  });

  let seeking = false;
  function seekFromPointer(clientX) {
    const track = getCurrentTrack();
    if (!track || !track.duration) return;
    const rect = el.progressTrack.getBoundingClientRect();
    const ratio = Math.min(1, Math.max(0, (clientX - rect.left) / Math.max(1, rect.width)));
    state.currentTime = ratio * track.duration;
    if (isUsingNativePlayback) {
      const bgPlugin = getNativeBackgroundMediaPlugin();
      if (bgPlugin && typeof bgPlugin.seekNative === 'function') {
        bgPlugin.seekNative({ positionMs: Math.round(state.currentTime * 1000) }).catch(() => {});
      }
    } else if (track.src) {
      htmlAudio.currentTime = state.currentTime;
      scheduleHtmlAudioFade();
    }
    renderStationaryProgress();
  }

  el.progressTrack.addEventListener('pointerdown', (e) => {
    e.stopPropagation();
    seeking = true;
    el.progressTrack.setPointerCapture(e.pointerId);
    seekFromPointer(e.clientX);
  });
  el.progressTrack.addEventListener('pointermove', (e) => {
    if (seeking) seekFromPointer(e.clientX);
  });
  el.progressTrack.addEventListener('pointerup', () => {
    seeking = false;
  });
  el.progressTrack.addEventListener('pointercancel', () => {
    seeking = false;
  });

  // ==========================================================================
  // Playlists: «likes», «downloads», Custom Playlists + Marquee Long Names
  // ==========================================================================
  function setAddMode(active) {
    state.addMode = active;
    el.btnCreatePlaylist.hidden = active;
    el.playlistsDock.querySelector('.playlist-choice').hidden = !active;
    el.playlistsDock.classList.toggle('is-add-mode', active);
    el.btnAddToPlaylist.setAttribute('aria-pressed', String(active));
    const label = active ? 'Отменить выбор плейлиста' : 'Добавить трек в плейлист';
    el.btnAddToPlaylist.title = label;
    el.btnAddToPlaylist.setAttribute('aria-label', label);
  }

  function showPlaylistButtonStatus(type, playlistName) {
    setAddMode(false);
    showToast((type === 'added' ? 'Добавлено в «' : 'Убрано из «') + playlistName + '»');
  }

  el.btnAddToPlaylist.addEventListener('click', () => {
    if (state.addMode) {
      setAddMode(false);
      return;
    }
    if (!getCurrentTrack()) {
      showToast('Сначала добавьте треки');
      return;
    }
    if (!playlists.length) {
      showToast('Сначала создайте плейлист');
      return;
    }
    setAddMode(true);
  });

  function playFromPlaylist(playlistId, trackIndexInPlaylist = 0) {
    const pl = playlists.find((p) => p.id === playlistId);
    const list = getPlaylistTracks(pl);
    if (!list.length) return;

    state.isPlaying = true;
    rebuildFeed({ playlistId, startIndex: trackIndexInPlaylist, preserveTime: false });
    startAudioPlayback();
    renderStationaryControls();
    closeAllModals();
  }

  function exitPlaylistMode() {
    rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
    if (state.isPlaying && getCurrentTrack()) startAudioPlayback();
  }

  let deletePlaylistConfirmTimer = null;
  function resetDeletePlaylistConfirm() {
    clearTimeout(deletePlaylistConfirmTimer);
    deletePlaylistConfirmTimer = null;
    el.btnDeleteOpenedPlaylist.classList.remove('is-confirming');
    el.btnDeleteOpenedPlaylist.textContent = '🗑 Удалить';
  }

  function deletePlaylistById(playlistId) {
    const idx = playlists.findIndex((p) => p.id === playlistId);
    if (idx < 0) return;
    const removed = playlists.splice(idx, 1)[0];
    savePlaylistsToStorage();

    if (state.openedPlaylistId === playlistId) {
      state.openedPlaylistId = null;
    }

    const wasActivePlaylist = state.selectedPlaylistId === playlistId;
    closeAllModals();

    if (wasActivePlaylist) {
      rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
      if (state.isPlaying && getCurrentTrack()) startAudioPlayback();
    } else {
      renderPlaylists();
    }

    updateAutoImportStatusUI();
    showToast(`Плейлист «${removed.name}» удалён`);
  }

  el.btnDeleteOpenedPlaylist.addEventListener('click', () => {
    if (!state.openedPlaylistId) return;
    if (el.btnDeleteOpenedPlaylist.classList.contains('is-confirming')) {
      const targetId = state.openedPlaylistId;
      resetDeletePlaylistConfirm();
      deletePlaylistById(targetId);
    } else {
      el.btnDeleteOpenedPlaylist.classList.add('is-confirming');
      el.btnDeleteOpenedPlaylist.textContent = 'Точно удалить?';
      clearTimeout(deletePlaylistConfirmTimer);
      deletePlaylistConfirmTimer = setTimeout(resetDeletePlaylistConfirm, 3000);
    }
  });

  function removeTrackFromOpenedPlaylist(pl, trackId) {
    const idx = pl.trackIds.indexOf(trackId);
    if (idx < 0) return;
    pl.trackIds.splice(idx, 1);
    const removedTrackObj = tracks.find((t) => t.id === trackId);
    if (removedTrackObj && Array.isArray(pl.pendingTrackKeys)) {
      const rmKey = removedTrackObj.importKey || removedTrackObj.id;
      pl.pendingTrackKeys = pl.pendingTrackKeys.filter((k) => k !== rmKey);
    }

    showPlaylistButtonStatus('removed', pl.name);
    savePlaylistsToStorage();
    updateAutoImportStatusUI();

    if (state.selectedPlaylistId === pl.id) {
      const remaining = getPlaylistTracks(pl);
      if (remaining.length === 0) {
        rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
      } else {
        const nextIdx = Math.min(state.activeIndex, remaining.length - 1);
        rebuildFeed({ playlistId: pl.id, startIndex: nextIdx, preserveTime: false });
      }
      if (state.isPlaying && getCurrentTrack()) startAudioPlayback();
    } else {
      renderPlaylists();
    }

    openPlaylistModal(pl);
  }

  function openPlaylistModal(pl) {
    state.openedPlaylistId = pl.id;
    resetDeletePlaylistConfirm();

    const plTracks = getPlaylistTracks(pl);
    const currentTrack = getCurrentTrack();

    el.playlistModalTitle.textContent = pl.name;
    el.playlistModalSub.textContent = pluralTracks(plTracks.length);
    const missing = pl.onlineTracks?.filter(t => !t.trackId).length || 0;
    const resume = document.getElementById('resumeImport');
    resume.hidden = !missing;
    resume.textContent = 'Найти недостающие треки · ' + missing;

    el.playlistModalCover.innerHTML = '';
    const coverArt = document.createElement('div');
    coverArt.className = 'playlist-sheet-cover-art';
    coverArt.style.backgroundImage = pl.art;
    el.playlistModalCover.appendChild(coverArt);

    el.btnPlayOpenedPlaylist.disabled = plTracks.length === 0;
    el.btnExitPlaylistMode.hidden = state.selectedPlaylistId === null;

    clearListCovers();
    el.playlistTracksList.innerHTML = '';
    if (plTracks.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'playlist-empty-msg';
      empty.textContent = missing ? 'Список сохранён. Откройте поиск недостающих треков, чтобы выбрать записи.' : pl.id === DOWNLOADS_PLAYLIST_ID
        ? 'Включите автодобавление MP3 в настройках или выберите файлы в меню «Создать плейлист».'
        : 'Чтобы добавить текущий трек, нажмите «+» и выберите этот плейлист.';
      el.playlistTracksList.appendChild(empty);
    } else {
      plTracks.forEach((track, idx) => {
        const isCurrent = Boolean(currentTrack) && state.selectedPlaylistId === pl.id && currentTrack.id === track.id;

        const item = document.createElement('div');
        item.className = `playlist-track-item${isCurrent ? ' is-current' : ''}`;

        const mainBtn = document.createElement('button');
        mainBtn.type = 'button';
        mainBtn.className = 'playlist-track-main';

        const thumb = createThumbnail(track);

        const info = document.createElement('span');
        info.className = 'playlist-track-info';
        const title = document.createElement('span');
        title.className = 'playlist-track-title';
        title.textContent = coverQueue.displayTitle(track.title) || 'Без названия';
        const meta = document.createElement('span');
        meta.className = 'playlist-track-meta';
        const durStr = formatDurationLabel(track.duration);
        meta.textContent = isCurrent && state.isPlaying
          ? `▶ Сейчас играет • ${durStr}`
          : durStr;
        info.append(title, meta);

        mainBtn.append(thumb, info);
        mainBtn.addEventListener('click', () => {
          playFromPlaylist(pl.id, idx);
        });

        const removeBtn = document.createElement('button');
        removeBtn.type = 'button';
        removeBtn.className = 'playlist-track-remove-btn';
        removeBtn.setAttribute('aria-label', `Убрать ${track.title} из плейлиста`);
        removeBtn.title = 'Убрать трек из плейлиста';
        removeBtn.textContent = '✕';
        removeBtn.addEventListener('click', (e) => {
          e.stopPropagation();
          removeTrackFromOpenedPlaylist(pl, track.id);
        });

        item.append(mainBtn, removeBtn);
        el.playlistTracksList.appendChild(item);
      });
    }

    openModal(el.modalPlaylist);
  }

  el.btnPlayOpenedPlaylist.addEventListener('click', () => {
    if (state.openedPlaylistId) {
      playFromPlaylist(state.openedPlaylistId, 0);
    }
  });

  el.btnExitPlaylistMode.addEventListener('click', () => {
    exitPlaylistMode();
    closeAllModals();
    showToast('Показаны все треки');
  });

  el.btnFeedResetPlaylist.addEventListener('click', () => {
    exitPlaylistMode();
    showToast('Показаны все треки');
  });

  // Авто-включение бегущей строки только для названий длиннее границы карточки плейлиста
  let marqueeFrame = null;
  function applyPlaylistMarquees() {
    if (marqueeFrame !== null) return;
    marqueeFrame = requestAnimationFrame(() => {
      marqueeFrame = null;
      const boxes = el.playlistsStrip.querySelectorAll('.playlist-name');
      boxes.forEach((box) => {
        const trackSpan = box.querySelector('.playlist-name-track');
        if (!trackSpan) return;
        const fullText = box.dataset.fullName || trackSpan.textContent || '';
        box.classList.remove('is-marquee');
        trackSpan.textContent = fullText;

      });
      // Измеряем все подписи до изменения DOM, чтобы не пересчитывать макет в цикле.
      const overflowing = [...boxes].filter(box =>
        box.querySelector('.playlist-name-track').scrollWidth > box.clientWidth + 1
      );
      for (const box of overflowing) {
          const trackSpan = box.querySelector('.playlist-name-track');
          const fullText = trackSpan.textContent;
          const copy1 = document.createElement('span');
          copy1.className = 'playlist-name-copy';
          copy1.textContent = fullText;

          const copy2 = document.createElement('span');
          copy2.className = 'playlist-name-copy';
          copy2.textContent = fullText;

          trackSpan.textContent = '';
          trackSpan.append(copy1, copy2);

          const durSec = Math.max(4.8, Math.min(14, (fullText.length * 0.36)));
          box.style.setProperty('--marquee-dur', `${durSec.toFixed(1)}s`);
          box.classList.add('is-marquee');
      }
    });
  }


  // ==========================================================================
  // Long-Press Playlist Editor: Cover Image, Move Left/Right, Batch Track Delete
  // ==========================================================================
  function openPlaylistEditModal(pl) {
    if (!pl) return;
    state.editingPlaylistId = pl.id;
    state.editSelectedTrackIds.clear();
    renderPlaylistEditModal();
    openModal(el.modalPlaylistEdit);
  }

  function renderPlaylistEditModal() {
    const idx = playlists.findIndex((p) => p.id === state.editingPlaylistId);
    if (idx < 0) {
      closeAllModals();
      return;
    }
    const pl = playlists[idx];
    const plTracks = getPlaylistTracks(pl);

    el.playlistEditTitle.textContent = pl.name;
    el.playlistEditPos.textContent = `Позиция: ${idx + 1} из ${playlists.length}`;

    el.playlistEditCover.innerHTML = '';
    const coverDiv = document.createElement('div');
    coverDiv.className = 'playlist-sheet-cover-art';
    coverDiv.style.backgroundImage = pl.art;
    el.playlistEditCover.appendChild(coverDiv);

    el.btnMovePlaylistLeft.disabled = idx <= 0;
    el.btnMovePlaylistRight.disabled = idx >= playlists.length - 1;
    el.btnResetPlaylistCover.disabled = !pl.customArt;

    // Убираем из выделения уже удалённые ID
    const validIds = new Set(plTracks.map((t) => t.id));
    Array.from(state.editSelectedTrackIds).forEach((id) => {
      if (!validIds.has(id)) state.editSelectedTrackIds.delete(id);
    });

    el.playlistEditTracksList.innerHTML = '';
    if (plTracks.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'playlist-empty-msg';
      empty.textContent = 'В этом плейлисте пока нет треков.';
      el.playlistEditTracksList.appendChild(empty);
      el.btnEditSelectAll.disabled = true;
    } else {
      el.btnEditSelectAll.disabled = false;
      plTracks.forEach((track) => {
        const isChecked = state.editSelectedTrackIds.has(track.id);
        const row = document.createElement('label');
        row.className = `edit-track-row${isChecked ? ' is-checked' : ''}`;

        const cb = document.createElement('input');
        cb.type = 'checkbox';
        cb.className = 'edit-track-checkbox';
        cb.checked = isChecked;
        cb.addEventListener('change', () => {
          if (cb.checked) {
            state.editSelectedTrackIds.add(track.id);
          } else {
            state.editSelectedTrackIds.delete(track.id);
          }
          row.classList.toggle('is-checked', cb.checked);
          updateEditSelectionFooter(plTracks.length);
        });

        const info = document.createElement('span');
        info.className = 'edit-track-info';
        const title = document.createElement('span');
        title.className = 'edit-track-title';
        title.textContent = coverQueue.displayTitle(track.title) || 'Без названия';
        const dur = document.createElement('span');
        dur.className = 'edit-track-dur';
        dur.textContent = formatDurationLabel(track.duration);
        info.append(title, dur);

        row.append(cb, info);
        el.playlistEditTracksList.appendChild(row);
      });
    }

    updateEditSelectionFooter(plTracks.length);
  }

  function updateEditSelectionFooter(totalCount) {
    const selectedCount = state.editSelectedTrackIds.size;
    el.btnRemoveSelectedTracks.textContent = `Удалить выбранные (${selectedCount})`;
    el.btnRemoveSelectedTracks.disabled = selectedCount === 0;
    el.btnEditSelectAll.textContent = totalCount > 0 && selectedCount === totalCount
      ? 'Снять выбор'
      : 'Выбрать все';
  }

  function moveEditingPlaylist(delta) {
    const idx = playlists.findIndex((p) => p.id === state.editingPlaylistId);
    if (idx < 0) return;
    const nextIdx = idx + delta;
    if (nextIdx < 0 || nextIdx >= playlists.length) return;

    const [moved] = playlists.splice(idx, 1);
    playlists.splice(nextIdx, 0, moved);
    savePlaylistsToStorage();
    renderPlaylists();
    renderPlaylistEditModal();
  }

  el.btnMovePlaylistLeft.addEventListener('click', () => moveEditingPlaylist(-1));
  el.btnMovePlaylistRight.addEventListener('click', () => moveEditingPlaylist(1));

  el.btnEditSelectAll.addEventListener('click', () => {
    const pl = playlists.find((p) => p.id === state.editingPlaylistId);
    if (!pl) return;
    const plTracks = getPlaylistTracks(pl);
    if (state.editSelectedTrackIds.size === plTracks.length) {
      state.editSelectedTrackIds.clear();
    } else {
      plTracks.forEach((t) => state.editSelectedTrackIds.add(t.id));
    }
    renderPlaylistEditModal();
  });

  el.btnRemoveSelectedTracks.addEventListener('click', () => {
    const pl = playlists.find((p) => p.id === state.editingPlaylistId);
    if (!pl || state.editSelectedTrackIds.size === 0) return;

    const removedCount = state.editSelectedTrackIds.size;
    const byId = new Map(tracks.map(track => [track.id, track]));
    const removedKeys = new Set(
      Array.from(state.editSelectedTrackIds)
        .map((id) => {
          const t = byId.get(id);
          return t ? (t.importKey || t.id) : null;
        })
        .filter(Boolean)
    );
    pl.trackIds = pl.trackIds.filter((id) => !state.editSelectedTrackIds.has(id));
    if (Array.isArray(pl.pendingTrackKeys) && removedKeys.size > 0) {
      pl.pendingTrackKeys = pl.pendingTrackKeys.filter((k) => !removedKeys.has(k));
    }
    state.editSelectedTrackIds.clear();
    savePlaylistsToStorage();
    updateAutoImportStatusUI();

    if (state.selectedPlaylistId === pl.id) {
      const remaining = getPlaylistTracks(pl);
      if (remaining.length === 0) {
        rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
      } else {
        const nextIdx = Math.min(state.activeIndex, remaining.length - 1);
        rebuildFeed({ playlistId: pl.id, startIndex: nextIdx, preserveTime: false });
      }
      if (state.isPlaying && getCurrentTrack()) startAudioPlayback();
    } else {
      renderPlaylists();
    }

    renderPlaylistEditModal();
    showToast(`Убрано треков: ${removedCount}`);
  });

  function compressImageToDataUrl(file, maxSize = 256) {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onerror = reject;
      reader.onload = () => {
        const img = new Image();
        img.onerror = reject;
        img.onload = () => {
          const canvas = document.createElement('canvas');
          const side = Math.min(img.width, img.height);
          const sx = Math.floor((img.width - side) / 2);
          const sy = Math.floor((img.height - side) / 2);
          canvas.width = maxSize;
          canvas.height = maxSize;
          const ctx = canvas.getContext('2d');
          ctx.drawImage(img, sx, sy, side, side, 0, 0, maxSize, maxSize);
          resolve(canvas.toDataURL('image/jpeg', 0.84));
        };
        img.src = reader.result;
      };
      reader.readAsDataURL(file);
    });
  }

  el.playlistCoverInput.addEventListener('change', async () => {
    const file = el.playlistCoverInput.files && el.playlistCoverInput.files[0];
    el.playlistCoverInput.value = '';
    if (!file || !state.editingPlaylistId) return;

    const pl = playlists.find((p) => p.id === state.editingPlaylistId);
    if (!pl) return;

    try {
      const dataUrl = await compressImageToDataUrl(file, 256);
      pl.customArt = dataUrl;
      pl.art = `url('${dataUrl}')`;
      savePlaylistsToStorage();
      renderPlaylists();
      renderPlaylistEditModal();
      showToast('Обложка плейлиста обновлена');
    } catch (_) {
      showToast('Не удалось загрузить обложку');
    }
  });

  el.btnResetPlaylistCover.addEventListener('click', () => {
    const pl = playlists.find((p) => p.id === state.editingPlaylistId);
    if (!pl) return;
    pl.customArt = null;
    pl.art = getDefaultArtForPlaylist(pl.id);
    savePlaylistsToStorage();
    renderPlaylists();
    renderPlaylistEditModal();
    showToast('Обложка сброшена');
  });

  function renderPlaylists() {
    const current = getCurrentTrack();
    // A track change only moves badges. Keep scroll, focus and marquee animations.
    const buttons = el.playlistsStrip.children;
    if (playlists.length && buttons.length === playlists.length && playlists.every((pl, i) =>
      buttons[i].playlist === pl && buttons[i].renderedName === pl.name && buttons[i].renderedArt === pl.art)) {
      playlists.forEach((pl, i) => {
        const button = buttons[i];
        const added = Boolean(current && pl.trackIds.includes(current.id));
        button.classList.toggle('has-track', added);
        button.classList.toggle('is-selected', state.selectedPlaylistId === pl.id);
        if (added) button.setAttribute('aria-label', pl.name + ', текущий трек добавлен');
        else button.removeAttribute('aria-label');
      });
      return;
    }
    el.playlistsStrip.innerHTML = '';

    if (playlists.length === 0) {
      const hint = document.createElement('div');
      hint.className = 'playlists-empty-hint';
      hint.textContent = 'Нажмите «Создать плейлист»';
      el.playlistsStrip.appendChild(hint);
      return;
    }

    playlists.forEach((pl) => {
      const hasTrack = Boolean(current) && pl.trackIds.includes(current.id);
      const isSelected = state.selectedPlaylistId === pl.id;

      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = `playlist-item${hasTrack ? ' has-track' : ''}${isSelected ? ' is-selected' : ''}`;

      btn.playlist = pl;
      btn.renderedName = pl.name;
      btn.renderedArt = pl.art;
      const nameEl = document.createElement('span');
      if (hasTrack) btn.setAttribute("aria-label", pl.name + ", текущий трек добавлен");
      nameEl.className = 'playlist-name';
      nameEl.dataset.fullName = pl.name;

      const nameTrack = document.createElement('span');
      nameTrack.className = 'playlist-name-track';
      nameTrack.textContent = pl.name;
      nameEl.appendChild(nameTrack);

      const thumbEl = document.createElement('span');
      thumbEl.className = 'playlist-thumb';

      const artEl = document.createElement('span');
      artEl.className = 'playlist-thumb-art';
      artEl.style.backgroundImage = pl.art;

      const playingDot = document.createElement('span');
      playingDot.className = 'playlist-playing-dot';
      playingDot.textContent = '▶';

      thumbEl.append(artEl, playingDot);
      btn.append(nameEl, thumbEl);

      // Удержание плейлиста (480 мс) открывает меню: обложка, перемещение, удаление лишних треков
      let holdTimer = null;
      let holdTriggered = false;
      let holdStartX = 0;
      let holdStartY = 0;

      function cancelHold() {
        if (holdTimer !== null) {
          clearTimeout(holdTimer);
          holdTimer = null;
        }
        btn.classList.remove('is-holding');
      }

      btn.addEventListener('pointerdown', (e) => {
        if (e.pointerType === 'mouse' && e.button !== 0) return;
        holdTriggered = false;
        holdStartX = e.clientX;
        holdStartY = e.clientY;
        btn.classList.add('is-holding');
        holdTimer = setTimeout(() => {
          holdTimer = null;
          holdTriggered = true;
          btn.classList.remove('is-holding');
          if (navigator.vibrate) {
            try { navigator.vibrate(25); } catch (_) {}
          }
          openPlaylistEditModal(pl);
        }, 480);
      });

      btn.addEventListener('pointermove', (e) => {
        if (holdTimer === null) return;
        if (Math.abs(e.clientX - holdStartX) > 10 || Math.abs(e.clientY - holdStartY) > 10) {
          cancelHold();
        }
      });

      btn.addEventListener('pointerup', cancelHold);
      btn.addEventListener('pointercancel', cancelHold);
      btn.addEventListener('pointerleave', cancelHold);
      btn.addEventListener('contextmenu', (e) => e.preventDefault());

      btn.addEventListener('click', () => {
        if (holdTriggered) {
          holdTriggered = false;
          return;
        }
        const current = getCurrentTrack();
        if (state.addMode && current) {
          const idx = pl.trackIds.indexOf(current.id);
          if (idx >= 0) {
            pl.trackIds.splice(idx, 1);
            if (Array.isArray(pl.pendingTrackKeys)) {
              const curKey = current.importKey || current.id;
              pl.pendingTrackKeys = pl.pendingTrackKeys.filter((k) => k !== curKey);
            }
            showPlaylistButtonStatus('removed', pl.name);
            savePlaylistsToStorage();
            updateAutoImportStatusUI();

            if (state.selectedPlaylistId === pl.id) {
              const remaining = getPlaylistTracks(pl);
              if (remaining.length === 0) {
                rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
              } else {
                const nextIdx = Math.min(state.activeIndex, remaining.length - 1);
                rebuildFeed({ playlistId: pl.id, startIndex: nextIdx, preserveTime: false });
              }
              return;
            }
          } else {
            pl.trackIds.push(current.id);
            showPlaylistButtonStatus('added', pl.name);
            savePlaylistsToStorage();
            updateAutoImportStatusUI();
          }
          renderPlaylists();
          return;
        }

        openPlaylistModal(pl);
      });

      el.playlistsStrip.appendChild(btn);
    });

    applyPlaylistMarquees();
  }

  // ==========================================================================
  // Vertical System Phone Volume Slider (Smooth Lagged Glide + White Glow)
  // ==========================================================================
  const VOL_THUMB_RADIUS = 13;
  let volDragging = false;
  let ignoreExternalVolUntil = 0;
  let lastNativeVolSent = -1;
  let lastNativeSendTime = 0;

  // Визуальная позиция (0..100) догоняет целевую громкость с небольшим запаздыванием через rAF
  const volMotion = {
    target: state.volume,
    visual: state.volume,
    rafId: null,
    lastFrameTime: 0,
    lastSentTarget: -1,
    nativeSyncTimer: null,
  };

  function setThumbPositionFromVisual(val) {
    const clamped = Math.max(0, Math.min(100, val));
    const ratio = (100 - clamped) / 100;
    el.volumeTrack.style.setProperty('--level', clamped + '%');
    el.volumeThumb.style.top = `calc(${VOL_THUMB_RADIUS}px + (100% - ${VOL_THUMB_RADIUS * 2}px) * ${ratio})`;
  }

  function flushNativeVolume(val) {
    const nativeVol = getNativeVolumePlugin();
    if (!state.usingSystemVolume || !nativeVol || document.hidden) return;
    const rounded = Math.max(0, Math.min(100, Math.round(val)));
    const now = performance.now();
    if (rounded === lastNativeVolSent && now - lastNativeSendTime < 90) return;
    lastNativeVolSent = rounded;
    lastNativeSendTime = now;
    ignoreExternalVolUntil = now + 260;
    nativeVol.setVolume({ volume: rounded }).catch(() => {});
  }

  function scheduleNativeVolumeStep(val) {
    if (!state.usingSystemVolume) return;
    const rounded = Math.max(0, Math.min(100, Math.round(val)));
    if (rounded === volMotion.lastSentTarget) return;
    volMotion.lastSentTarget = rounded;

    if (volMotion.nativeSyncTimer === null) {
      flushNativeVolume(rounded);
      volMotion.nativeSyncTimer = setTimeout(() => {
        volMotion.nativeSyncTimer = null;
        if (state.usingSystemVolume) {
          flushNativeVolume(volMotion.target);
        }
      }, 65);
    }
  }

  function stepVolumeGlide(now) {
    if (!volMotion.lastFrameTime) {
      volMotion.lastFrameTime = now;
    }
    const dt = Math.min(34, Math.max(1, now - volMotion.lastFrameTime));
    volMotion.lastFrameTime = now;

    // На Android анимация меняет только положение ползунка.
    const tauMs = volDragging ? 115 : 135;
    const alpha = 1 - Math.exp(-dt / tauMs);
    volMotion.visual += (volMotion.target - volMotion.visual) * alpha;

    if (Math.abs(volMotion.target - volMotion.visual) < 0.08) {
      volMotion.visual = volMotion.target;
    }

    setThumbPositionFromVisual(volMotion.visual);
    const shownValue = Math.round(volMotion.visual);
    if (el.volumeValue.textContent !== String(shownValue)) {
      el.volumeValue.textContent = String(shownValue);
      el.volumeTrack.setAttribute('aria-valuenow', String(shownValue));
    }

    if (!state.usingSystemVolume) {
      htmlAudio.volume = Math.min(1, volMotion.visual / 100 * webDuckFactor * htmlFadeGain);
    }

    if (Math.abs(volMotion.target - volMotion.visual) >= 0.08) {
      volMotion.rafId = requestAnimationFrame(stepVolumeGlide);
    } else {
      volMotion.rafId = null;
      volMotion.lastFrameTime = 0;
    }
  }

  function startVolumeGlideIfNeeded() {
    if (volMotion.rafId === null) {
      volMotion.lastFrameTime = performance.now();
      volMotion.rafId = requestAnimationFrame(stepVolumeGlide);
    }
  }

  function renderVolumeUI(instant = false) {
    const displayVal = instant ? state.volume : Math.round(volMotion.visual);
    el.volumeValue.textContent = String(displayVal);
    if (instant) {
      volMotion.target = state.volume;
      volMotion.visual = state.volume;
      volMotion.lastSentTarget = state.volume;
      setThumbPositionFromVisual(state.volume);
    }
    el.volumeTrack.setAttribute('aria-valuenow', String(displayVal));
  }

  let volumeRevision = 0;
  function applyVolume(newVol) {
    volumeRevision++;
    state.volume = Math.max(0, Math.min(100, Math.round(newVol)));
    volMotion.target = state.volume;
    // Только жест пользователя может менять системную громкость.
    if (state.usingSystemVolume) scheduleNativeVolumeStep(state.volume);
    startVolumeGlideIfNeeded();
  }

  function cancelVolumeMotion() {
    volumeRevision++;
    clearTimeout(volMotion.nativeSyncTimer);
    volMotion.nativeSyncTimer = null;
    cancelAnimationFrame(volMotion.rafId);
    volMotion.rafId = null;
    volMotion.lastFrameTime = 0;
  }

  function displaySystemVolume(data) {
    if (!Number.isFinite(data?.volume)) return;
    cancelVolumeMotion();
    state.usingSystemVolume = true;
    lastNativeVolSent = state.volume = Math.max(0, Math.min(100, Math.round(data.volume)));
    applyInternalAudioGain();
    renderVolumeUI(true);
  }

  async function readSystemVolume() {
    const nativeVol = getNativeVolumePlugin();
    if (!nativeVol?.getVolume) return;
    const revision = ++volumeRevision;
    try {
      const data = await nativeVol.getVolume();
      if (revision === volumeRevision && !volDragging && !document.hidden) displaySystemVolume(data);
    } catch (_) {
      renderVolumeUI(true);
    }
  }

  function initSystemVolumeBridge() {
    const nativeVol = getNativeVolumePlugin();
    if (!nativeVol?.getVolume) return;
    el.volumeValue.textContent = '–';
    el.volumeThumb.style.visibility = 'hidden';
    nativeVol.addListener?.('volumeChange', (data) => {
      if (!volDragging && performance.now() >= ignoreExternalVolUntil) displaySystemVolume(data);
    });
    readSystemVolume().finally(() => { el.volumeThumb.style.visibility = ''; });
  }

  for (let i = 0; i < 15; i++) {
    const tick = document.createElement('span');
    tick.className = 'vol-tick';
    el.volumeTicks.appendChild(tick);
  }

  function volumeFromPointer(clientY) {
    const rect = el.volumeTrack.getBoundingClientRect();
    const usable = Math.max(1, rect.height - VOL_THUMB_RADIUS * 2);
    const offsetY = clientY - (rect.top + VOL_THUMB_RADIUS);
    const ratio = 1 - Math.min(1, Math.max(0, offsetY / usable));
    applyVolume(ratio * 100);
  }

  function setVolumeActiveGlow(active) {
    el.volumeThumb.classList.toggle('is-active', active);
  }

  el.volumeTrack.addEventListener('pointerdown', (e) => {
    volDragging = true;
    setVolumeActiveGlow(true);
    el.volumeTrack.setPointerCapture(e.pointerId);
    volumeFromPointer(e.clientY);
  });
  el.volumeTrack.addEventListener('pointermove', (e) => {
    if (volDragging) volumeFromPointer(e.clientY);
  });
  el.volumeTrack.addEventListener('pointerup', () => {
    if (!volDragging) return;
    volDragging = false;
    setVolumeActiveGlow(false);
    ignoreExternalVolUntil = performance.now() + 260;
    if (state.usingSystemVolume) {
      flushNativeVolume(volMotion.target);
    }
  });
  el.volumeTrack.addEventListener('pointercancel', () => {
    volDragging = false;
    setVolumeActiveGlow(false);
  });
  el.volumeTrack.addEventListener(
    'wheel',
    (e) => {
      e.preventDefault();
      applyVolume(state.volume + (e.deltaY < 0 ? 5 : -5));
    },
    { passive: false }
  );

  // ==========================================================================
  // Modals: Playlist, Rename, Equalizer, Add, Settings
  // ==========================================================================
  let dialogOpener = null;
  function openModal(modal) {
    modal.hidden = false;
    if (modal.classList.contains('music-dialog')) {
      modal.querySelector('.sheet-content').scrollTop = 0;
      dialogOpener = document.activeElement;
      [...el.app.children].forEach((child) => {
        if (child !== modal && child !== el.toast) child.inert = true;
      });
      modal.querySelector('.modal-close').focus({ preventScroll: true });
    }
  }
  function closeAllModals() {
    clearListCovers();
    if (!el.modalAdd.hidden || !el.modalSettings.hidden) {
      [...el.app.children].forEach((child) => { child.inert = false; });
    }
    resetDeletePlaylistConfirm();
    renamingTrackId = null;
    state.editingPlaylistId = null;
    state.editSelectedTrackIds.clear();
    el.modalPlaylistEdit.hidden = true;
    el.modalPlaylist.hidden = true;
    el.modalRenameTrack.hidden = true;
    el.modalSearch.hidden = true;
    if (!onlineModal.hidden) {
      onlineMusic.cancel();
      onlineModal.hidden = true;
    }
    el.modalEq.hidden = true;
    el.modalAdd.hidden = true;
    el.modalSettings.hidden = true;
    dialogOpener?.focus({ preventScroll: true });
    dialogOpener = null;
  }

  // --- Поиск треков по названию ---
  function normalizeSearchText(str) {
    return String(str || '').toLowerCase().replace(/ё/g, 'е').trim();
  }

  function playTrackFromSearch(trackId) {
    const inCurrentFeedIdx = state.feedTracks.findIndex((t) => t.id === trackId);
    closeAllModals();

    if (inCurrentFeedIdx >= 0) {
      state.isPlaying = true;
      const targetVIdx = nearestVirtualIndexForReal(inCurrentFeedIdx, feedVirtualIndex);
      glideToTrackIndex(targetVIdx, 0, true, true);
      return;
    }

    const allIdx = tracks.findIndex((t) => t.id === trackId);
    if (allIdx < 0) return;

    state.isPlaying = true;
    rebuildFeed({ playlistId: null, startIndex: allIdx, preserveTime: false, keepTrackId: trackId });
    startAudioPlayback();
    renderStationaryControls();
  }

  function renderSearchResults(rawQuery = '') {
    if (!el.searchResultsList || !el.searchResultsMeta) return;
    const query = normalizeSearchText(rawQuery);
    if (el.btnClearSearch) {
      el.btnClearSearch.hidden = rawQuery.length === 0;
    }

    const tokens = query ? query.split(/\s+/).filter(Boolean) : [];
    const matched = tokens.length === 0
      ? tracks
      : tracks.filter((t) => {
          const normTitle = normalizeSearchText(t.title);
          return tokens.every((tok) => normTitle.includes(tok));
        });

    el.searchResultsMeta.textContent = tokens.length === 0
      ? `Всего в библиотеке: ${pluralTracks(tracks.length)}`
      : `Найдено: ${pluralTracks(matched.length)}`;

    clearListCovers();
    el.searchResultsList.innerHTML = '';

    if (tracks.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'playlist-empty-msg';
      empty.textContent = 'Пока нет треков. Выберите файлы в меню «Создать плейлист».';
      el.searchResultsList.appendChild(empty);
      return;
    }

    if (matched.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'playlist-empty-msg';
      empty.textContent = `По запросу «${rawQuery.trim()}» ничего не найдено.`;
      el.searchResultsList.appendChild(empty);
      return;
    }

    const currentTrack = getCurrentTrack();
    const frag = document.createDocumentFragment();
    const limit = Math.min(matched.length, 150);

    for (let i = 0; i < limit; i++) {
      const track = matched[i];
      const isCurrent = Boolean(currentTrack) && currentTrack.id === track.id;

      const item = document.createElement('div');
      item.className = `playlist-track-item${isCurrent ? ' is-current' : ''}`;

      const mainBtn = document.createElement('button');
      mainBtn.type = 'button';
      mainBtn.className = 'playlist-track-main';

      const thumb = createThumbnail(track);

      const info = document.createElement('span');
      info.className = 'playlist-track-info';
      const title = document.createElement('span');
      title.className = 'playlist-track-title';
      title.textContent = coverQueue.displayTitle(track.title) || 'Без названия';
      const meta = document.createElement('span');
      meta.className = 'playlist-track-meta';
      const durStr = formatDurationLabel(track.duration);
      meta.textContent = isCurrent && state.isPlaying
        ? `▶ Сейчас играет • ${durStr}`
        : durStr;
      info.append(title, meta);

      mainBtn.append(thumb, info);
      mainBtn.addEventListener('click', () => {
        playTrackFromSearch(track.id);
      });

      item.appendChild(mainBtn);
      frag.appendChild(item);
    }

    el.searchResultsList.appendChild(frag);
  }

  function openSearchModal() {
    if (el.searchTracksInput) {
      el.searchTracksInput.value = '';
    }
    renderSearchResults('');
    openModal(el.modalSearch);
    setTimeout(() => {
      if (el.searchTracksInput) el.searchTracksInput.focus();
    }, 40);
  }

  if (el.btnSearch) {
    el.btnSearch.addEventListener('click', openSearchModal);
  }

  if (el.searchTracksInput) {
    el.searchTracksInput.addEventListener('input', () => {
      renderSearchResults(el.searchTracksInput.value);
    });
  }

  if (el.btnClearSearch && el.searchTracksInput) {
    el.btnClearSearch.addEventListener('click', () => {
      el.searchTracksInput.value = '';
      renderSearchResults('');
      el.searchTracksInput.focus();
    });
  }

  el.btnEq.addEventListener('click', () => openModal(el.modalEq));

  // Закрепляем показанный трек, даже если во время ввода заиграл следующий.
  let draftTrack = null;
  let draftCover = null;
  function updateCreateForm() {
    const input = el.newPlaylistName;
    el.playlistNameCount.textContent = `${input.value.length} / ${input.maxLength}`;
    el.createPlaylistBtn.disabled = !input.value.trim() || el.chooseNewCover.disabled;
    el.clearNewCover.hidden = !draftCover;
    el.newCoverPreview.style.backgroundImage = draftCover
      ? `url('${draftCover}')` : getDefaultArtForPlaylist('custom');
  }

  function openCreatePlaylist() {
    setAddMode(false);
    draftTrack = getCurrentTrack();
    el.includeTrackRow.hidden = !draftTrack;
    el.includeTrackTitle.textContent = draftTrack ? draftTrack.title : '';
    el.includeTrack.checked = !!draftTrack;
    el.btnShareTrackTelegram.hidden = !draftTrack;
    updateCreateForm();
    openModal(el.modalAdd);
  }

  el.newPlaylistName.addEventListener('input', updateCreateForm);
  el.chooseNewCover.addEventListener('click', () => el.newCoverInput.click());
  el.clearNewCover.addEventListener('click', () => {
    draftCover = null;
    updateCreateForm();
  });
  el.newCoverInput.addEventListener('change', async () => {
    const file = el.newCoverInput.files[0];
    if (!file) return;
    el.newCoverInput.value = '';
    el.chooseNewCover.disabled = true;
    el.clearNewCover.disabled = true;
    updateCreateForm();
    try {
      draftCover = await compressImageToDataUrl(file);
    } catch (_) {
      showToast('Не удалось загрузить обложку');
    } finally {
      el.chooseNewCover.disabled = false;
      el.clearNewCover.disabled = false;
      updateCreateForm();
    }
  });

  el.btnCreatePlaylist.addEventListener('click', openCreatePlaylist);
  el.btnSettings.addEventListener('click', () => {
    updateAutoImportStatusUI();
    updateBackupStatusTextUI();
    openModal(el.modalSettings);
  });

  el.btnEmptyUpload.addEventListener('click', openCreatePlaylist);
  async function pullAllPhoneMp3s({ closeModalOnSuccess = false } = {}) {
    const scanner = getNativeScannerPlugin();
    if (!scanner) {
      // В обычном браузере нет прямого доступа к памяти телефона — открываем выбор MP3
      showToast('Автопоиск без выборки работает в Android APK');
      el.mp3QuickInput.click();
      return;
    }

    const pullBtn = el.btnPullAllPhoneMp3;
    const pullLabel = pullBtn.querySelector('strong');
    const prevLabel = pullLabel.textContent;
    if (pullBtn) {
      pullBtn.disabled = true;
      pullLabel.textContent = 'Сканируем телефон…';
    }

    try {
      state.autoImportMp3 = true;
      el.toggleAutoImportMp3.checked = true;
      saveSettings();
      await syncNativeMp3Scanner({ requestPermission: true, silent: false });
      if (closeModalOnSuccess) {
        closeAllModals();
      }
    } finally {
      if (pullBtn) {
        pullBtn.disabled = false;
        pullLabel.textContent = prevLabel;
      }
    }
  }

  el.btnPullAllPhoneMp3.addEventListener('click', () => {
    pullAllPhoneMp3s({ closeModalOnSuccess: true });
  });

  el.btnEmptyScan.addEventListener('click', () => {
    pullAllPhoneMp3s({ closeModalOnSuccess: false });
  });

  const onlineModal = document.getElementById('modalOnline');
  const onlineMusic = createOnlineMusic({
    library: () => tracks,
    open: openModal,
    close: closeAllModals,
    showList: openPlaylistModal,
    addSong(file, song) {
      if (!file?.path) throw new Error('Файл не сохранён');
      state.deletedMp3Keys.delete(file.path);
      addNativeMp3EntriesToDownloads([{ ...file, title: song.title }], { silent: true, keepSelection: true });
      const track = tracks.find(t => t.nativePath === file.path);
      if (!track) throw new Error('Не удалось добавить трек');
      saveLibraryState(true);
      return track;
    },
    storeList(draft) {
      let pl = draft.playlist;
      if (!pl) {
        pl = { id: 'p_' + Date.now(), customArt: null, art: getDefaultArtForPlaylist('custom'), trackIds: [] };
        playlists.push(pl);
      }
      pl.name = draft.name;
      pl.onlineTracks = draft.rows.map(({ title, trackId }) => ({ title, trackId }));
      pl.trackIds = [...new Set([...pl.onlineTracks.map(t => t.trackId).filter(Boolean), ...pl.trackIds])];
      if (state.selectedPlaylistId === pl.id) {
        rebuildFeed({ playlistId: pl.id, preserveTime: true, keepTrackId: getCurrentTrack()?.id });
      } else {
        renderPlaylists();
      }
      saveLibraryState(true);
      return pl;
    },
  });
  document.getElementById('onlineSearchBtn').onclick = () => onlineMusic.start('song', el.searchTracksInput.value);
  document.getElementById('onlineImportBtn').onclick = () => onlineMusic.start('list');
  document.getElementById('resumeImport').onclick = () => {
    const pl = playlists.find(p => p.id === state.openedPlaylistId);
    if (pl?.onlineTracks) onlineMusic.resume(pl);
  };

  document.querySelectorAll('[data-close-modal]').forEach((btn) => {
    btn.addEventListener('click', closeAllModals);
  });
  [el.modalPlaylist, el.modalPlaylistEdit, el.modalRenameTrack, el.modalSearch, el.modalEq, el.modalAdd, el.modalSettings, onlineModal].forEach((backdrop) => {
    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) closeAllModals();
    });
  });

  function formatDbVal(v) {
    return v > 0 ? `+${v}` : String(v);
  }

  function buildEqUI() {
    el.eqSliders.innerHTML = '';
    EQ_LABELS.forEach((label, idx) => {
      const band = document.createElement('div');
      band.className = 'eq-band';
      const valEl = document.createElement('span');
      valEl.className = 'eq-db-val';
      valEl.textContent = formatDbVal(state.eqBands[idx]);

      const input = document.createElement('input');
      input.type = 'range';
      input.min = '-12';
      input.max = '12';
      input.step = '1';
      input.value = String(state.eqBands[idx]);
      input.addEventListener('input', () => {
        const val = Number(input.value);
        state.eqBands[idx] = val;
        valEl.textContent = formatDbVal(val);
        el.eqPresets.querySelectorAll('.preset-chip').forEach((c) => c.classList.remove('active'));
        // Coalesce a slider drag into a single dip instead of muting on every pixel.
        clearTimeout(eqSliderTimer);
        eqSliderTimer = setTimeout(() => syncEqToActiveEngine(false), 140);
      });
      input.addEventListener('change', () => {
        syncEqToActiveEngine(true);
      });

      const caption = document.createElement('span');
      caption.textContent = label;
      band.append(valEl, input, caption);
      el.eqSliders.appendChild(band);
    });
  }

  el.eqPresets.addEventListener('click', (e) => {
    const chip = e.target.closest('[data-preset]');
    if (!chip) return;
    const preset = EQ_PRESET_MAP[chip.dataset.preset];
    if (!preset) return;
    state.eqBands = [...preset];
    el.eqPresets.querySelectorAll('.preset-chip').forEach((c) => c.classList.remove('active'));
    chip.classList.add('active');
    syncEqToActiveEngine(true);
    buildEqUI();
    showToast(`Пресет EQ: ${chip.textContent}`);
  });

  el.createPlaylistForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const name = el.newPlaylistName.value.trim();
    if (!name || el.chooseNewCover.disabled) return;
    const cur = el.includeTrack.checked && tracks.includes(draftTrack) ? draftTrack : null;
    playlists.push({
      id: `p_${Date.now()}`,
      name,
      customArt: draftCover,
      art: draftCover ? `url('${draftCover}')` : getDefaultArtForPlaylist('custom'),
      trackIds: cur ? [cur.id] : [],
    });
    savePlaylistsToStorage();
    el.newPlaylistName.value = '';
    draftCover = null;
    renderPlaylists();
    closeAllModals();
    if (cur) {
      showPlaylistButtonStatus('added', name);
    } else {
      showToast(`Плейлист «${name}» создан`);
    }
  });

  if (el.btnPickAudioFiles) {
    el.btnPickAudioFiles.addEventListener('click', async () => {
      const nativeStorage = getNativeLibraryStoragePlugin();
      if (nativeStorage && typeof nativeStorage.pickAudioFiles === 'function') {
        const label = el.btnPickAudioFiles.querySelector('strong');
        const prevText = label.textContent;
        el.btnPickAudioFiles.disabled = true;
        label.textContent = 'Открываем файлы…';
        try {
          const res = await nativeStorage.pickAudioFiles();
          if (res && !res.cancelled && Array.isArray(res.tracks) && res.tracks.length > 0) {
            // Если пользователь вручную выбрал ранее удалённый трек — разрешаем повторный импорт
            res.tracks.forEach((item) => {
              const key = item.path || `media_${item.id}` || item.displayName;
              if (key) state.deletedMp3Keys.delete(key);
            });
            const added = addNativeMp3EntriesToDownloads(res.tracks, { silent: true });
            if (added > 0) {
              state.isPlaying = true;
              rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
              startAudioPlayback();
              renderStationaryControls();
              saveLibraryState(true);
              closeAllModals();
              showToast(`Импортировано треков: ${added}`);
            } else {
              showToast('Эти треки уже есть в библиотеке');
            }
          }
        } catch (_) {
          // Фоллбэк на браузерный input, если системный пикер недоступен
          el.audioFileInput.click();
        } finally {
          el.btnPickAudioFiles.disabled = false;
          label.textContent = prevText;
        }
      } else {
        el.audioFileInput.click();
      }
    });
  }

  if (el.btnShareTrackTelegram) {
    el.btnShareTrackTelegram.addEventListener('click', async () => {
      const track = getCurrentTrack();
      if (!track) {
        showToast('Нет активного трека для отправки');
        return;
      }
      const nativeStorage = getNativeLibraryStoragePlugin();
      if (nativeStorage && typeof nativeStorage.shareTrack === 'function' && (track.nativePath || track.contentUri)) {
        try {
          await nativeStorage.shareTrack({
            path: track.nativePath || '',
            contentUri: track.contentUri || '',
            title: track.title || 'Music Gnom',
            target: 'telegram',
          });
          closeAllModals();
        } catch (_) {
          showToast('Не удалось отправить трек');
        }
      } else {
        showToast('Отправка трека в Telegram работает в Android APK');
      }
    });
  }

  el.audioFileInput.addEventListener('change', () => {
    handleUploadedAudioFiles(el.audioFileInput.files, { forceDownloadsForMp3: false });
    el.audioFileInput.value = '';
  });

  el.mp3QuickInput.addEventListener('change', () => {
    handleUploadedAudioFiles(el.mp3QuickInput.files, { forceDownloadsForMp3: true });
    el.mp3QuickInput.value = '';
  });

  el.toggleAutoImportMp3.addEventListener('change', () => {
    state.autoImportMp3 = el.toggleAutoImportMp3.checked;
    saveSettings();

    if (state.autoImportMp3) {
      ensureDownloadsPlaylist();
      renderPlaylists();
      if (getNativeScannerPlugin()) {
        syncNativeMp3Scanner({ requestPermission: true, silent: false });
      } else {
        updateAutoImportStatusUI();
        showToast('Новые MP3 будут попадать в «downloads»');
      }
    } else {
      syncNativeMp3Scanner({ requestPermission: false, silent: true });
      updateAutoImportStatusUI();
      showToast('Автодобавление MP3 выключено');
    }
  });

  el.btnScanMp3Now.addEventListener('click', () => {
    pullAllPhoneMp3s({ closeModalOnSuccess: false });
  });

  function changeCoverMode(online, vinyl) {
    onlineCovers = online;
    state.noCovers = vinyl;
    try { localStorage.setItem(coverPreference, online ? 'on' : 'off'); } catch (_) {}
    syncSettingsCheckboxesUI();
    saveSettings();
    coverQueue.sync(true);
    renderFeedViewport(true);
  }

  el.toggleOnlineCovers.addEventListener('change', () => {
    changeCoverMode(el.toggleOnlineCovers.checked, false);
  });

  el.toggleNoCovers.addEventListener('change', () => {
    changeCoverMode(false, el.toggleNoCovers.checked);
  });

  el.toggleAutoPlay.addEventListener('change', () => {
    state.autoPlayOnScroll = el.toggleAutoPlay.checked;
    saveSettings();
  });

  el.toggleSoftSnap.addEventListener('change', () => {
    state.softSnap = el.toggleSoftSnap.checked;
    saveSettings();
  });

  el.toggleVolumeKeyControls.addEventListener('change', () => {
    state.volumeKeyControls = el.toggleVolumeKeyControls.checked;
    saveSettings();
    syncBackgroundMediaState();
  });

  el.btnResetPlaylistFilter.addEventListener('click', () => {
    exitPlaylistMode();
    closeAllModals();
    showToast('Показаны все треки');
  });

  // ==========================================================================
  // Тема интерфейса (Зелёный / Камень) и Экспорт/Импорт резервной копии
  // ==========================================================================
  const appearancePicker = document.getElementById('appearancePicker');
  appearancePicker.addEventListener('click', event => {
    const option = event.target.closest('[data-appearance-choice]');
    if (!option || state.appearance === option.dataset.appearanceChoice) return;
    state.appearance = option.dataset.appearanceChoice;
    applyTheme(state.theme, false);
    saveLibraryState(true);
  });

  function applyTheme(themeId, persist = true) {
    document.documentElement.dataset.appearance = state.appearance;
    for (const button of appearancePicker.querySelectorAll('button')) {
      button.setAttribute('aria-pressed', String(button.dataset.appearanceChoice === state.appearance));
    }
    const validTheme = VALID_THEMES.includes(themeId) ? themeId : 'green';
    state.theme = validTheme;

    if (validTheme === 'green') {
      document.documentElement.removeAttribute('data-theme');
    } else {
      document.documentElement.setAttribute('data-theme', validTheme);
    }

    const themeMeta = document.querySelector('meta[name="theme-color"]');
    if (themeMeta) {
      themeMeta.setAttribute('content', state.appearance === 'plain'
        ? getComputedStyle(document.documentElement).getPropertyValue('--plain-bg').trim()
        : THEME_META_COLORS[validTheme]);
    }

    if (el.themeSwitcher) {
      el.themeSwitcher.querySelectorAll('[data-theme-choice]').forEach((btn) => {
        const active = btn.dataset.themeChoice === validTheme;
        btn.classList.toggle('is-active', active);
        btn.setAttribute('aria-pressed', String(active));
      });
    }

    refreshPlaylistDefaultArts();
    renderPlaylists();
    if (!el.modalPlaylist.hidden && state.openedPlaylistId) {
      const openPl = playlists.find((p) => p.id === state.openedPlaylistId);
      if (openPl) openPlaylistModal(openPl);
    }
    if (!el.modalPlaylistEdit.hidden && state.editingPlaylistId) {
      renderPlaylistEditModal();
    }

    if (persist) {
      saveLibraryState(false);
    }
  }

  if (el.themeSwitcher) {
    el.themeSwitcher.addEventListener('click', (e) => {
      const btn = e.target.closest('[data-theme-choice]');
      if (!btn) return;
      const choice = btn.dataset.themeChoice;
      if (choice === state.theme) return;
      applyTheme(choice, true);
      showToast(`Тема: ${THEME_LABELS[choice] || 'Зелёный'}`);
    });
  }

  function syncSettingsCheckboxesUI() {
    el.toggleAutoImportMp3.checked = state.autoImportMp3;
    el.toggleOnlineCovers.checked = onlineCovers && !state.noCovers;
    el.toggleNoCovers.checked = state.noCovers;
    el.toggleAutoPlay.checked = state.autoPlayOnScroll;
    el.toggleSoftSnap.checked = state.softSnap;
    el.toggleVolumeKeyControls.checked = state.volumeKeyControls;
    el.app.classList.toggle('no-covers', state.noCovers);
  }

  // Экспорт и импорт полной резервной копии (.zip с аудиофайлами + обратная совместимость с .json)
  let backupTransferBusy = false;
  const cloudBusy = setupCloud({
    snapshot: buildLibrarySnapshot, restore: applyImportedBackupText,
    pluralTracks, busy: () => backupTransferBusy,
  });

  function setBackupTransferBusy(busy, statusMsg = null) {
    backupTransferBusy = busy;
    if (el.btnExportTelegram) el.btnExportTelegram.disabled = busy;
    if (el.btnExportBackup) el.btnExportBackup.disabled = busy;
    if (el.btnImportBackup) el.btnImportBackup.disabled = busy;
    if (statusMsg && el.backupStatusText) {
      el.backupStatusText.textContent = statusMsg;
    } else if (!busy) {
      updateBackupStatusTextUI();
    }
  }

  function initBackupProgressListener() {
    const nativeStorage = getNativeLibraryStoragePlugin();
    if (!nativeStorage || typeof nativeStorage.addListener !== 'function') return;
    nativeStorage.addListener('backupProgress', (data) => {
      if (!backupTransferBusy || !data || !el.backupStatusText) return;
      const cur = Number(data.current) || 0;
      const tot = Number(data.total) || 0;
      if (data.phase === 'export') {
        el.backupStatusText.textContent = tot > 0
          ? `Упаковка треков в архив: ${cur} из ${tot}...`
          : `Упаковка треков: ${cur}...`;
      } else if (data.phase === 'import') {
        el.backupStatusText.textContent = `Распаковка треков: ${cur}...`;
      }
    });
  }
  initBackupProgressListener();

  function formatSizeMb(bytes) {
    if (!bytes || bytes <= 0) return '';
    const mb = bytes / (1024 * 1024);
    if (mb < 0.1) return `${Math.max(1, Math.round(bytes / 1024))} КБ`;
    return `${mb.toFixed(1)} МБ`;
  }

  const cancelExport = document.getElementById("cancelExport");
  cancelExport.onclick = async () => {
    cancelExport.disabled = true;
    try { await getNativeLibraryStoragePlugin().cancelExport(); }
    catch (_) { cancelExport.disabled = false; showToast("Не удалось остановить сборку"); }
  };

  async function handleExportBackup(target = 'share') {
    if (backupTransferBusy || cloudBusy()) return showToast('Дождитесь окончания операции с копией');
    const nativeStorage = getNativeLibraryStoragePlugin();
    const json = JSON.stringify(buildLibrarySnapshot(), null, 2);

    if (nativeStorage && typeof nativeStorage.exportBackup === 'function') {
      const hasTracks = tracks.some((t) => Boolean(t && (t.nativePath || t.contentUri)));
      setBackupTransferBusy(
        true,
        hasTracks ? `Собираем архив (${pluralTracks(tracks.length)})...` : 'Подготавливаем копию...'
      );
      try {
        cancelExport.disabled = false;
        cancelExport.hidden = !tracks.length;
        const res = await nativeStorage.exportBackup({ json, target, includeTracks: true });
        if (res?.cancelled) return showToast("Сборка отменена");
        if (res && res.isBundle) {
          const sizeStr = formatSizeMb(res.fileSizeBytes);
          showToast(
            sizeStr
              ? `Архив готов: ${pluralTracks(res.packedTracks || 0)} (${sizeStr})`
              : `Архив готов: ${pluralTracks(res.packedTracks || 0)}`
          );
        } else {
          showToast(target === 'telegram' ? 'Открываем Telegram...' : 'Открываем меню отправки...');
        }
      } catch (_) {
        showToast('Не удалось собрать архив с треками');
      } finally {
        cancelExport.hidden = true;
        setBackupTransferBusy(false);
      }
      return;
    }

    // Веб-фоллбэк (браузер): Web Share API или скачивание файла
    try {
      const file = new File([json], 'music-gnom-backup.json', { type: 'application/json' });
      if (navigator.canShare && navigator.canShare({ files: [file] })) {
        await navigator.share({
          title: 'Music Gnom — резервная копия',
          files: [file],
        });
        return;
      }

      const blob = new Blob([json], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'music-gnom-backup.json';
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1500);
      showToast('Резервная копия сохранена');
    } catch (_) {
      showToast('Не удалось экспортировать копию');
    }
  }

  async function applyImportedBackupText(text, meta = null) {
    if (!text || !text.trim()) {
      showToast('Файл копии пуст');
      return;
    }
    const snap = JSON.parse(text);
    if (!snap || typeof snap !== 'object') {
      showToast('Некорректный файл копии');
      return;
    }
    if (state.isPlaying) pauseAudioPlayback();
    state.isPlaying = false;
    applyLibrarySnapshot(snap);
    syncSettingsCheckboxesUI();
    buildEqUI();
    syncEqToActiveEngine(false);
    applyTheme(state.theme, false);
    await restoreStoredBlobsFromIdb();
    restoreFeedAfterHydration();
    saveLibraryState(true);
    updateAutoImportStatusUI();
    updateBackupStatusTextUI();
    if (state.autoImportMp3 && getNativeScannerPlugin()) {
      syncNativeMp3Scanner({ requestPermission: false, silent: true });
    }
    if (meta && meta.isBundle) {
      showToast(`Перенесено с аудио: ${pluralTracks(tracks.length)}, плейлистов: ${playlists.length}`);
    } else {
      showToast(`Восстановлено: ${pluralTracks(tracks.length)}, плейлистов: ${playlists.length}`);
    }
  }

  if (el.btnExportTelegram) {
    el.btnExportTelegram.addEventListener('click', () => handleExportBackup('telegram'));
  }

  if (el.btnExportBackup) {
    el.btnExportBackup.addEventListener('click', () => handleExportBackup('share'));
  }

  if (el.btnImportBackup && el.backupImportInput) {
    el.btnImportBackup.addEventListener('click', async () => {
      if (backupTransferBusy || cloudBusy()) return showToast('Дождитесь окончания операции с копией');
      const nativeStorage = getNativeLibraryStoragePlugin();
      if (nativeStorage && typeof nativeStorage.importBackupFile === 'function') {
        setBackupTransferBusy(true, 'Выберите файл копии (.zip или .json)...');
        try {
          const res = await nativeStorage.importBackupFile();
          if (res && !res.cancelled && res.json) {
            setBackupTransferBusy(true, 'Восстанавливаем плейлисты и треки...');
            await applyImportedBackupText(res.json, res);
          }
        } catch (_) {
          showToast('Не удалось импортировать архив');
        } finally {
          setBackupTransferBusy(false);
        }
        return;
      }
      el.backupImportInput.click();
    });

    el.backupImportInput.addEventListener('change', async () => {
      const file = el.backupImportInput.files && el.backupImportInput.files[0];
      el.backupImportInput.value = '';
      if (!file) return;
      try {
        const text = await file.text();
        await applyImportedBackupText(text, { isBundle: false });
      } catch (_) {
        showToast('Не удалось прочитать файл копии');
      }
    });
  }

  async function restoreStoredBlobsFromIdb() {
    if (!Array.isArray(state.pendingBlobTracks) || state.pendingBlobTracks.length === 0) return 0;
    const toRestore = state.pendingBlobTracks.slice();
    state.pendingBlobTracks = [];
    let restoredCount = 0;

    for (let i = 0; i < toRestore.length; i++) {
      const meta = toRestore[i];
      if (!meta || !meta.importKey || state.importedMp3Keys.has(meta.importKey) || state.deletedMp3Keys.has(meta.importKey)) {
        continue;
      }
      const blob = await loadAudioBlobFromIdb(meta.importKey);
      if (!blob) continue;

      const url = URL.createObjectURL(blob);
      const restoredTrack = {
        id: meta.id || `local_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        importKey: meta.importKey,
        nativePath: null,
        contentUri: null,
        title: state.renamedTitles[meta.importKey] || meta.title || 'Трек',
        duration: meta.duration || 0,
        art: null,
        src: url,
        isBlobStored: true,
      };
      state.importedMp3Keys.add(meta.importKey);
      tracks.push(restoredTrack);
      hydratePendingPlaylistTracks(restoredTrack);
      restoredCount += 1;
    }

    return restoredCount;
  }

  function restoreFeedAfterHydration() {
    const desiredPl = state.selectedPlaylistId && playlists.some((p) => p.id === state.selectedPlaylistId)
      ? state.selectedPlaylistId
      : null;

    // При включении приложения в центре всегда первый трек (индекс 0),
    // а сверху благодаря кольцевой ленте виден последний трек плейлиста!
    rebuildFeed({ playlistId: desiredPl, startIndex: 0, preserveTime: false });
    updateAutoImportStatusUI();
    updateBackupStatusTextUI();
  }

  async function hydrateFromNativeBackupAndIdb() {
    let restoredFromNative = false;
    const nativeStorage = getNativeLibraryStoragePlugin();

    if (nativeStorage && typeof nativeStorage.loadState === 'function') {
      try {
        const res = await nativeStorage.loadState();
        if (res && typeof res.json === 'string' && res.json.trim().length > 2) {
          const nativeSnap = JSON.parse(res.json);
          const nativeTime = Number(nativeSnap.updatedAt) || 0;
          const localHasData = tracks.length > 0 || state.libraryUpdatedAt > 0;

          // Если localStorage очистился при обновлении или нативная копия новее — восстанавливаем из Android-файла
          if (!localHasData || nativeTime > state.libraryUpdatedAt) {
            applyLibrarySnapshot(nativeSnap);
            syncSettingsCheckboxesUI();
            applyTheme(state.theme, false);
            buildEqUI();
            syncEqToActiveEngine(false);
            try {
              localStorage.setItem(LIBRARY_STORAGE_KEY, res.json);
            } catch (_) {}
            restoredFromNative = true;
          } else if (tracks.length > 0) {
            // Иначе синхронизируем свежий localStorage в нативное хранилище
            flushNativeLibrarySave();
          }
        } else if (tracks.length > 0 || playlists.length > 2) {
          // Первый запуск с новым плагином: сразу создаём нативную резервную копию
          flushNativeLibrarySave();
        }
      } catch (_) {}
    }

    const restoredBlobs = await restoreStoredBlobsFromIdb();
    if (restoredFromNative || restoredBlobs > 0) {
      restoreFeedAfterHydration();
    } else {
      updateBackupStatusTextUI();
    }

    // Если нативный сервис уже воспроизводит трек при открытии приложения — синхронизируем без повторной анимации иглы
    await syncUiFromNativeService(true);

    if (state.autoImportMp3 && getNativeScannerPlugin()) {
      syncNativeMp3Scanner({ requestPermission: false, silent: true });
    }
  }

  document.addEventListener('visibilitychange', () => {
    const isBg = document.hidden;
    document.body.classList.toggle('is-bg', isBg);
    if (isBg) {
      coverQueue.sync();
      if (getNativeVolumePlugin()) {
        cancelVolumeMotion();
        volDragging = false;
        ignoreExternalVolUntil = 0;
        setVolumeActiveGlow(false);
      }
      if (el.app) el.app.classList.add('no-tonearm-anim');
      flushNativeLibrarySave();
    } else {
      readSystemVolume();
      if (onlineCovers) renderFeedViewport(true);
      // При возврате в приложение не проигрываем заново анимацию поворота иглы
      suppressTonearmAnim(280);
      syncUiFromNativeService(true);
      renderStationaryControls();
      renderAllSpeedUIs();
    }
  });

  window.addEventListener('focus', () => {
    if (state.isPlaying) {
      suppressTonearmAnim(200);
    }
  });

  window.addEventListener('pagehide', () => {
    flushNativeLibrarySave();
  });

  // --- Инициализация ---
  suppressTonearmAnim(360);
  syncSettingsCheckboxesUI();
  applyTheme(state.theme, false);

  buildEqUI();
  renderVolumeUI(true);
  initSystemVolumeBridge();
  initBackgroundMediaBridge();
  restoreFeedAfterHydration();
  speedMotion.target = clampSpeed(state.playbackRate);
  speedMotion.visual = speedMotion.target;
  applyHtmlPlaybackRate(speedMotion.visual);
  renderAllSpeedUIs(speedMotion.visual);
  hydrateFromNativeBackupAndIdb();

  if (typeof ResizeObserver !== 'undefined') {
    const ro = new ResizeObserver(() => {
      measureFeedLayout(true);
      applyPlaylistMarquees();
    });
    ro.observe(el.feedViewport);
  }
  window.addEventListener('resize', () => {
    measureFeedLayout(true);
    applyPlaylistMarquees();
  });
})();
