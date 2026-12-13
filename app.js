/* ==========================================================================
   Music Gnom — Velocity-Sensitive Multi-Track Inertial Feed + Swipeable Controls
   ========================================================================== */

(() => {
  'use strict';

  // --- Демо-обложки ---
  function makeArt(c1, c2, c3, accent, glyph) {
    const svg = `
      <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 400">
        <defs>
          <linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stop-color="${c1}"/>
            <stop offset="55%" stop-color="${c2}"/>
            <stop offset="100%" stop-color="${c3}"/>
          </linearGradient>
        </defs>
        <rect width="400" height="400" fill="url(#g)"/>
        <circle cx="315" cy="90" r="105" fill="${accent}" opacity="0.22"/>
        <circle cx="85" cy="300" r="130" fill="rgba(0,0,0,0.2)"/>
        <circle cx="200" cy="195" r="95" fill="rgba(255,255,255,0.1)"/>
        <text x="200" y="232" text-anchor="middle" font-size="112" font-family="sans-serif">${glyph}</text>
      </svg>`;
    return `url('data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg.trim())}')`;
  }

  // --- Базовый каталог треков ---
  const tracks = [
    {
      id: 't2',
      title: 'ПОЛМАТЕРИ - Нам Конец',
      duration: 146,
      bpm: 124,
      scale: [196, 233.08, 261.63, 293.66, 349.23],
      art: makeArt('#f4c76b', '#d1784f', '#522c24', '#fff2b2', '🌅'),
      src: null,
    },
    {
      id: 't1',
      title: 'ПОЛМАТЕРИ - Полина',
      duration: 92, // 1:32 как на макете
      bpm: 138,
      scale: [220, 261.63, 293.66, 329.63, 392.0],
      art: makeArt('#e05b98', '#752d63', '#2a1b2e', '#ffd166', '🎸'),
      src: null,
    },
    {
      id: 't3',
      title: 'Skee-Lo - I Wish',
      duration: 249,
      bpm: 98,
      scale: [164.81, 196.0, 220.0, 246.94, 293.66],
      art: makeArt('#628496', '#31424d', '#141a1f', '#a8dadc', '🏀'),
      src: null,
    },
    {
      id: 't4',
      title: 'Моргенштерн - Ночной бит',
      duration: 134,
      bpm: 130,
      scale: [146.83, 174.61, 196.0, 220.0, 261.63],
      art: makeArt('#4281b5', '#213a54', '#141720', '#90e0ef', '⚡'),
      src: null,
    },
    {
      id: 't5',
      title: 'Янг Трэппа - Оливковый вайб',
      duration: 168,
      bpm: 112,
      scale: [174.61, 207.65, 233.08, 261.63, 311.13],
      art: makeArt('#88aa00', '#4a5e00', '#1d2405', '#d9ff4d', '🎧'),
      src: null,
    },
    {
      id: 't6',
      title: 'Skee-Lo - Top of the Stairs',
      duration: 214,
      bpm: 102,
      scale: [174.61, 220.0, 261.63, 293.66, 349.23],
      art: makeArt('#7b93a8', '#3c4f61', '#1a232b', '#dbeafe', '🎤'),
      src: null,
    },
    {
      id: 't7',
      title: 'Моргенштерн - Неон',
      duration: 142,
      bpm: 134,
      scale: [155.56, 185.0, 207.65, 233.08, 277.18],
      art: makeArt('#e07a5f', '#7a3428', '#241413', '#ffbe98', '🔥'),
      src: null,
    },
    {
      id: 't8',
      title: 'Янг Трэппа - Зелёный свет',
      duration: 158,
      bpm: 118,
      scale: [196.0, 220.0, 261.63, 293.66, 329.63],
      art: makeArt('#6a994e', '#386641', '#1b2b1d', '#a7c957', '🕶️'),
      src: null,
    },
    {
      id: 't9',
      title: 'ПОЛМАТЕРИ - Ярче солнца',
      duration: 121,
      bpm: 142,
      scale: [246.94, 293.66, 329.63, 369.99, 440.0],
      art: makeArt('#ff7b54', '#b83b5e', '#3a1c35', '#ffd56b', '☀️'),
      src: null,
    },
    {
      id: 't10',
      title: 'Gnom Wave - Полночь',
      duration: 184,
      bpm: 108,
      scale: [146.83, 196.0, 220.0, 261.63, 293.66],
      art: makeArt('#5f5aa2', '#353266', '#161529', '#b8c0ff', '🌙'),
      src: null,
    },
    {
      id: 't11',
      title: 'Lo-Fi Gnom - Дождь за окном',
      duration: 175,
      bpm: 88,
      scale: [174.61, 207.65, 261.63, 293.66, 349.23],
      art: makeArt('#4ea8de', '#26547c', '#132638', '#ade8f4', '🌧️'),
      src: null,
    },
    {
      id: 't12',
      title: 'ПОЛМАТЕРИ - Гараж',
      duration: 116,
      bpm: 146,
      scale: [220.0, 246.94, 293.66, 329.63, 392.0],
      art: makeArt('#bc4749', '#6a2c2c', '#261414', '#f2e8cf', '🥁'),
      src: null,
    },
  ];

  // Генератор бесконечной волны рекомендаций при прокрутке ленты вниз
  const WAVE_TEMPLATES = [
    { artist: 'Gnom Mix', title: 'Оливковый драйв', bpm: 126, c: ['#80a100', '#3f5200', '#181f03', '#d4ff33'], glyph: '🎛️' },
    { artist: 'ПОЛМАТЕРИ', title: 'Репетиция #2', bpm: 140, c: ['#d65a8f', '#6b274b', '#261321', '#ffb3d9'], glyph: '🎸' },
    { artist: 'Skee-Lo', title: 'Old School Flow', bpm: 96, c: ['#5c7a89', '#2b3d47', '#121a1f', '#a8dadc'], glyph: '📻' },
    { artist: 'Night Synth', title: 'Неоновый пульс', bpm: 118, c: ['#52796f', '#2f3e46', '#161d21', '#84a98c'], glyph: '🎹' },
    { artist: 'Bass Gnom', title: 'Глубокий бас', bpm: 132, c: ['#b56576', '#6d597a', '#241f30', '#eaac8b'], glyph: '🔊' },
  ];

  const playlists = [
    { id: 'p1', name: 'Skee-Lo', art: makeArt('#7b8d99', '#39444d', '#161a1d', '#cbd5e1', '🎤'), trackIds: ['t3', 't6'] },
    { id: 'p2', name: 'Полма..', art: makeArt('#c7d3db', '#6a7a87', '#242c33', '#ffffff', '🎸'), trackIds: ['t1', 't2', 't9', 't12'] },
    { id: 'p3', name: 'Морге..', art: makeArt('#e0a67e', '#734836', '#261816', '#ffd6a5', '🔥'), trackIds: ['t4', 't7'] },
    { id: 'p4', name: 'Янг..', art: makeArt('#dcdcdc', '#6e6e6e', '#1c1c1c', '#ffffff', '🕶️'), trackIds: ['t5', 't8'] },
  ];

  // --- Состояние приложения ---
  const state = {
    feedTracks: [],
    catalogCursor: 0,
    waveNumber: 1,
    isLoadingMore: false,
    activeIndex: 1, // «ПОЛМАТЕРИ - Полина»
    isPlaying: false,
    currentTime: 67, // 1:07 стартовая позиция как на макете
    volume: 100,
    repeat: false,
    shuffle: false,
    noCovers: false,
    autoPlayOnScroll: true,
    softSnap: true,
    showSwipeHint: true,
    selectedPlaylistId: null,
    openedPlaylistId: null,
    addMode: false,
    eqBands: [0, 0, 0, 0, 0],
  };

  // --- DOM элементы ---
  const el = {
    app: document.getElementById('app'),
    feedViewport: document.getElementById('feedViewport'),
    feedScroller: document.getElementById('feedScroller'),
    feedList: document.getElementById('feedList'),
    feedLoader: document.getElementById('feedLoader'),
    feedLoaderText: document.getElementById('feedLoaderText'),
    btnFeedResetPlaylist: document.getElementById('btnFeedResetPlaylist'),
    feedCardTemplate: document.getElementById('feedCardTemplate'),
    swipeHint: document.getElementById('swipeHint'),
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
    btnEq: document.getElementById('btnEq'),
    btnAdd: document.getElementById('btnAdd'),
    btnSettings: document.getElementById('btnSettings'),
    modalPlaylist: document.getElementById('modalPlaylist'),
    playlistModalCover: document.getElementById('playlistModalCover'),
    playlistModalTitle: document.getElementById('playlistModalTitle'),
    playlistModalSub: document.getElementById('playlistModalSub'),
    btnPlayOpenedPlaylist: document.getElementById('btnPlayOpenedPlaylist'),
    btnExitPlaylistMode: document.getElementById('btnExitPlaylistMode'),
    playlistTracksList: document.getElementById('playlistTracksList'),
    modalEq: document.getElementById('modalEq'),
    modalAdd: document.getElementById('modalAdd'),
    modalSettings: document.getElementById('modalSettings'),
    eqSliders: document.getElementById('eqSliders'),
    eqPresets: document.getElementById('eqPresets'),
    createPlaylistForm: document.getElementById('createPlaylistForm'),
    newPlaylistName: document.getElementById('newPlaylistName'),
    audioFileInput: document.getElementById('audioFileInput'),
    toggleNoCovers: document.getElementById('toggleNoCovers'),
    toggleAutoPlay: document.getElementById('toggleAutoPlay'),
    toggleSoftSnap: document.getElementById('toggleSoftSnap'),
    toggleSwipeHint: document.getElementById('toggleSwipeHint'),
    btnResetPlaylistFilter: document.getElementById('btnResetPlaylistFilter'),
    toast: document.getElementById('toast'),
  };

  // --- Утилиты ---
  function formatTime(sec) {
    const safe = Math.max(0, Math.floor(sec || 0));
    const m = Math.floor(safe / 60);
    const s = safe % 60;
    return `${m}:${String(s).padStart(2, '0')}`;
  }

  function pluralTracks(n) {
    const mod10 = n % 10;
    const mod100 = n % 100;
    if (mod10 === 1 && mod100 !== 11) return `${n} трек`;
    if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return `${n} трека`;
    return `${n} треков`;
  }

  let toastTimer = null;
  function showToast(msg) {
    el.toast.textContent = msg;
    el.toast.classList.add('is-visible');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.toast.classList.remove('is-visible'), 1800);
  }

  function fadeSwipeHint() {
    if (el.swipeHint) el.swipeHint.classList.add('is-faded');
  }
  setTimeout(fadeSwipeHint, 3800);

  function getPlaylistTracks(pl) {
    if (!pl) return [];
    return pl.trackIds
      .map((id) => tracks.find((t) => t.id === id))
      .filter(Boolean);
  }

  function getCurrentTrack() {
    if (!state.feedTracks.length) return tracks[0];
    const safeIdx = Math.max(0, Math.min(state.feedTracks.length - 1, state.activeIndex));
    state.activeIndex = safeIdx;
    return state.feedTracks[safeIdx];
  }

  // ==========================================================================
  // Audio Engine: HTML5 <audio> for local uploads + Web Audio Synth for demo
  // ==========================================================================
  const EQ_FREQS = [60, 230, 910, 3600, 14000];
  const EQ_LABELS = ['60', '230', '910', '3.6k', '14k'];
  const EQ_PRESET_MAP = {
    flat: [0, 0, 0, 0, 0],
    bass: [7, 4, 0, -1, 1],
    punk: [4, 2, -1, 4, 5],
    vocal: [-2, 1, 5, 4, 1],
  };

  let audioCtx = null;
  let masterGain = null;
  let eqNodes = [];
  const htmlAudio = new Audio();
  let mediaSourceNode = null;
  let synthTimer = null;
  let synthStep = 0;

  function initAudioContext() {
    if (audioCtx) {
      if (audioCtx.state === 'suspended') audioCtx.resume();
      return;
    }
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (!Ctx) return;
    audioCtx = new Ctx();
    masterGain = audioCtx.createGain();
    masterGain.gain.value = state.volume / 100;

    eqNodes = EQ_FREQS.map((freq, idx) => {
      const filter = audioCtx.createBiquadFilter();
      filter.type = idx === 0 ? 'lowshelf' : idx === EQ_FREQS.length - 1 ? 'highshelf' : 'peaking';
      filter.frequency.value = freq;
      filter.Q.value = 1.1;
      filter.gain.value = state.eqBands[idx];
      return filter;
    });

    for (let i = 0; i < eqNodes.length - 1; i++) {
      eqNodes[i].connect(eqNodes[i + 1]);
    }
    eqNodes[eqNodes.length - 1].connect(masterGain);
    masterGain.connect(audioCtx.destination);

    try {
      mediaSourceNode = audioCtx.createMediaElementSource(htmlAudio);
      mediaSourceNode.connect(eqNodes[0]);
    } catch (_) {
      // Fallback
    }
  }

  function playSynthPulse(track) {
    if (!audioCtx || !eqNodes.length || !track) return;
    const now = audioCtx.currentTime;
    const scale = track.scale || [220, 261.63, 329.63, 392.0];
    const noteFreq = scale[synthStep % scale.length];

    if (synthStep % 2 === 0) {
      const kickOsc = audioCtx.createOscillator();
      const kickGain = audioCtx.createGain();
      kickOsc.type = 'sine';
      kickOsc.frequency.setValueAtTime(125, now);
      kickOsc.frequency.exponentialRampToValueAtTime(42, now + 0.14);
      kickGain.gain.setValueAtTime(0.28, now);
      kickGain.gain.exponentialRampToValueAtTime(0.001, now + 0.16);
      kickOsc.connect(kickGain);
      kickGain.connect(eqNodes[0]);
      kickOsc.start(now);
      kickOsc.stop(now + 0.17);
    }

    const osc = audioCtx.createOscillator();
    const gain = audioCtx.createGain();
    osc.type = synthStep % 4 === 0 ? 'triangle' : 'sawtooth';
    osc.frequency.setValueAtTime(noteFreq, now);
    gain.gain.setValueAtTime(0.09, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.22);
    osc.connect(gain);
    gain.connect(eqNodes[0]);
    osc.start(now);
    osc.stop(now + 0.24);

    synthStep += 1;
  }

  function stopSynth() {
    if (synthTimer) {
      clearInterval(synthTimer);
      synthTimer = null;
    }
  }

  function startAudioPlayback() {
    initAudioContext();
    const track = getCurrentTrack();
    stopSynth();

    if (track.src) {
      if (htmlAudio.src !== track.src) {
        htmlAudio.src = track.src;
      }
      htmlAudio.currentTime = Math.min(state.currentTime, track.duration || 0);
      htmlAudio.play().catch(() => {});
    } else {
      htmlAudio.pause();
      const intervalMs = Math.max(180, Math.round((60 / (track.bpm || 120)) * 500));
      playSynthPulse(track);
      synthTimer = setInterval(() => {
        if (state.isPlaying) playSynthPulse(getCurrentTrack());
      }, intervalMs);
    }
  }

  function pauseAudioPlayback() {
    stopSynth();
    htmlAudio.pause();
  }

  htmlAudio.addEventListener('ended', () => {
    if (state.repeat) {
      state.currentTime = 0;
      startAudioPlayback();
    } else {
      goToNextTrack(true);
    }
  });

  setInterval(() => {
    if (!state.isPlaying) return;
    const track = getCurrentTrack();
    if (track.src && !Number.isNaN(htmlAudio.duration) && htmlAudio.duration > 0) {
      state.currentTime = htmlAudio.currentTime;
      track.duration = htmlAudio.duration;
    } else {
      state.currentTime += 0.25;
      if (state.currentTime >= track.duration) {
        if (state.repeat) {
          state.currentTime = 0;
        } else {
          goToNextTrack(true);
          return;
        }
      }
    }
    renderStationaryProgress();
  }, 250);

  // ==========================================================================
  // Continuous Inertial Feed + Velocity-Sensitive Multi-Track Throw
  // ==========================================================================
  const feedLayout = {
    cardH: 320,
    gap: 8,
    stride: 328,
    topPad: 100,
  };

  let feedCardElements = [];

  // Состояние единого движка инерционной прокрутки (работает на ленте И на панели управления)
  const motion = {
    rafId: null,
    gliding: false,
    pendingDrag: false,
    dragging: false,
    pointerId: null,
    startedOnButton: false,
    startX: 0,
    startY: 0,
    dragBaseY: 0,
    dragBaseScrollTop: 0,
    maxMove: 0,
    samples: [], // [{ y, t }] за последние ~95 мс для точного расчёта силы свайпа
    suppressClickUntil: 0,
    wheelSettleTimer: null,
  };

  function cancelGlide() {
    if (motion.rafId !== null) {
      cancelAnimationFrame(motion.rafId);
      motion.rafId = null;
    }
    motion.gliding = false;
  }

  function measureFeedLayout(preserveActiveAlignment = false) {
    const vpH = el.feedViewport.clientHeight;
    if (vpH <= 0) return;

    const appStyle = getComputedStyle(el.app);
    const gap = parseFloat(appStyle.gap) || 8;
    const toolsEl = document.querySelector('.tools-capsule');
    const topRowH = toolsEl ? toolsEl.offsetHeight : 92;

    const topPad = topRowH + gap;
    const cardH = Math.max(170, vpH - topPad);

    feedLayout.cardH = cardH;
    feedLayout.gap = gap;
    feedLayout.stride = cardH + gap;
    feedLayout.topPad = topPad;

    el.feedViewport.style.setProperty('--feed-card-h', `${cardH}px`);
    el.feedViewport.style.setProperty('--feed-top-pad', `${topPad}px`);

    if (preserveActiveAlignment && !motion.dragging && !motion.gliding) {
      el.feedScroller.scrollTop = state.activeIndex * feedLayout.stride;
    }
  }

  function getMaxScrollTop() {
    return Math.max(0, el.feedScroller.scrollHeight - el.feedScroller.clientHeight);
  }

  function createFeedCardNode(track, index) {
    const frag = el.feedCardTemplate.content.cloneNode(true);
    const card = frag.querySelector('.feed-card');
    const art = card.querySelector('.cover-art');
    const badge = card.querySelector('.cover-badge');
    const caption = card.querySelector('.cover-caption');

    card.dataset.index = String(index);
    art.style.backgroundImage = track.art;
    caption.textContent = track.title;

    if (track.badge) {
      badge.textContent = track.badge;
      badge.hidden = false;
    }

    card.addEventListener('click', () => {
      if (performance.now() < motion.suppressClickUntil) return;
      const idx = Number(card.dataset.index);
      if (idx !== state.activeIndex) {
        glideToTrackIndex(idx, 0, true);
      }
    });

    return card;
  }

  function appendTracksToFeedDOM(newTracks) {
    const fragment = document.createDocumentFragment();
    newTracks.forEach((track) => {
      const idx = state.feedTracks.length;
      state.feedTracks.push(track);
      const node = createFeedCardNode(track, idx);
      feedCardElements.push(node);
      fragment.appendChild(node);
    });
    el.feedList.insertBefore(fragment, el.feedLoader);
    updateActiveCardHighlight(state.activeIndex);
  }

  function generateNextWaveBatch(count = 5) {
    const batch = [];
    for (let i = 0; i < count; i++) {
      const tpl = WAVE_TEMPLATES[i % WAVE_TEMPLATES.length];
      const waveIdx = state.waveNumber;
      const baseFreq = 150 + ((waveIdx * 17 + i * 29) % 90);
      const newTrack = {
        id: `wave_${waveIdx}_${i}_${Date.now().toString(36)}`,
        title: `${tpl.artist} - ${tpl.title} (Волна ${waveIdx})`,
        duration: 115 + ((waveIdx * 19 + i * 23) % 95),
        bpm: tpl.bpm + ((waveIdx % 3) - 1) * 4,
        scale: [baseFreq, baseFreq * 1.189, baseFreq * 1.335, baseFreq * 1.498, baseFreq * 1.782],
        art: makeArt(tpl.c[0], tpl.c[1], tpl.c[2], tpl.c[3], tpl.glyph),
        badge: `Волна #${waveIdx}`,
        src: null,
      };
      tracks.push(newTrack);
      batch.push(newTrack);
    }
    state.waveNumber += 1;
    return batch;
  }

  function updateFeedLoaderUI() {
    if (state.selectedPlaylistId) {
      const pl = playlists.find((p) => p.id === state.selectedPlaylistId);
      el.feedLoader.classList.add('is-end');
      el.feedLoaderText.textContent = pl ? `Плейлист «${pl.name}»` : 'Конец плейлиста';
      el.btnFeedResetPlaylist.hidden = false;
    } else {
      el.feedLoader.classList.remove('is-end');
      el.feedLoaderText.textContent = state.isLoadingMore
        ? 'Подгружаем новые треки...'
        : 'Листайте ниже — подгрузятся ещё треки';
      el.btnFeedResetPlaylist.hidden = true;
    }
  }

  // Синхронно гарантируем наличие нужного числа треков в ленте для длинного сильного свайпа
  function ensureTracksLoadedUpTo(minIndex) {
    if (state.selectedPlaylistId) return;
    while (state.feedTracks.length <= minIndex + 3) {
      let batch = [];
      if (state.catalogCursor < tracks.length) {
        batch = tracks.slice(state.catalogCursor, state.catalogCursor + 6);
        state.catalogCursor += batch.length;
      } else {
        batch = generateNextWaveBatch(6);
        state.catalogCursor = tracks.length;
      }
      appendTracksToFeedDOM(batch);
    }
    updateFeedLoaderUI();
  }

  function loadMoreFeedTracks(immediate = false) {
    if (state.selectedPlaylistId || state.isLoadingMore) return;
    state.isLoadingMore = true;
    updateFeedLoaderUI();

    const doAppend = () => {
      let batch = [];
      if (state.catalogCursor < tracks.length) {
        batch = tracks.slice(state.catalogCursor, state.catalogCursor + 5);
        state.catalogCursor += batch.length;
      } else {
        batch = generateNextWaveBatch(5);
        state.catalogCursor = tracks.length;
      }
      appendTracksToFeedDOM(batch);
      state.isLoadingMore = false;
      updateFeedLoaderUI();
    };

    if (immediate) {
      doAppend();
    } else {
      setTimeout(doAppend, 220);
    }
  }

  function checkNearBottomAndLoad(immediate = false) {
    if (state.selectedPlaylistId) return;
    const { scrollTop, clientHeight, scrollHeight } = el.feedScroller;
    if (scrollHeight - (scrollTop + clientHeight) < feedLayout.stride * 1.5) {
      loadMoreFeedTracks(immediate);
    }
  }

  function updateActiveCardHighlight(activeIdx) {
    for (let i = 0; i < feedCardElements.length; i++) {
      feedCardElements[i].classList.toggle('is-active', i === activeIdx);
    }
  }

  function syncVisualHighlightFromScroll() {
    const stride = Math.max(1, feedLayout.stride);
    const maxIdx = Math.max(0, state.feedTracks.length - 1);
    const visualIdx = Math.max(0, Math.min(maxIdx, Math.round(el.feedScroller.scrollTop / stride)));
    updateActiveCardHighlight(visualIdx);
    return visualIdx;
  }

  function commitActiveTrackIndex(newIndex, shouldStartPlayback = false) {
    const safeIdx = Math.max(0, Math.min(state.feedTracks.length - 1, newIndex));
    const changed = safeIdx !== state.activeIndex;
    state.activeIndex = safeIdx;
    updateActiveCardHighlight(safeIdx);

    if (changed) {
      state.currentTime = 0;
      if (shouldStartPlayback || state.autoPlayOnScroll || state.isPlaying) {
        state.isPlaying = true;
        startAudioPlayback();
      }
      renderStationaryControls();
      renderPlaylists();
    } else if (shouldStartPlayback && !state.isPlaying) {
      state.isPlaying = true;
      startAudioPlayback();
      renderStationaryControls();
    }
  }

  // Плавный инерционный перелёт (чистое замедление, согласованное со скоростью свайпа, 0 перелёта)
  function glideToTrackIndex(targetIndex, releaseVelPxMs = 0, shouldPlay = false) {
    cancelGlide();
    fadeSwipeHint();

    if (!state.selectedPlaylistId) {
      ensureTracksLoadedUpTo(targetIndex);
    }

    const maxIdx = Math.max(0, state.feedTracks.length - 1);
    const safeIdx = Math.max(0, Math.min(maxIdx, targetIndex));
    const stride = Math.max(1, feedLayout.stride);

    const startTop = el.feedScroller.scrollTop;
    const targetTop = Math.min(getMaxScrollTop(), safeIdx * stride);
    const delta = targetTop - startTop;

    if (Math.abs(delta) < 1.5) {
      el.feedScroller.scrollTop = targetTop;
      commitActiveTrackIndex(safeIdx, shouldPlay);
      return;
    }

    const trackSpan = Math.abs(delta) / stride;
    const speed = Math.abs(releaseVelPxMs);

    // Длительность плавно растёт с количеством пролистываемых треков:
    // 1 трек ~ 300–490 мс, 3 трека ~ 680 мс, 6 треков ~ 880 мс, 12+ треков ~ 1250 мс
    const tMin = Math.min(760, 210 + Math.sqrt(trackSpan) * 140);
    const tMax = Math.min(1320, 270 + Math.sqrt(trackSpan) * 245);

    let duration;
    let m0;
    if (speed > 0.15) {
      duration = Math.max(tMin, Math.min(tMax, (2.2 * Math.abs(delta)) / speed));
      const rawM0 = (releaseVelPxMs * duration) / delta;
      // 1.6 <= m0 <= 2.9 гарантирует чистое замедление без ускорения и без отскока
      m0 = Math.max(1.6, Math.min(2.9, rawM0));
    } else {
      duration = Math.max(220, Math.min(460, 180 + Math.sqrt(trackSpan) * 170));
      m0 = 2.2;
    }

    const startTime = performance.now();
    motion.gliding = true;

    function tick(now) {
      const elapsed = now - startTime;
      const u = Math.min(1, elapsed / duration);
      const u2 = u * u;
      const u3 = u2 * u;
      // Кубический сплайн Эрмита (m1 = 0 -> идеальная мягкая остановка)
      const p = (u3 - 2 * u2 + u) * m0 + (-2 * u3 + 3 * u2);
      const nextTop = startTop + delta * p;

      el.feedScroller.scrollTop = nextTop;
      syncVisualHighlightFromScroll();

      if (u < 1) {
        motion.rafId = requestAnimationFrame(tick);
      } else {
        motion.rafId = null;
        motion.gliding = false;
        el.feedScroller.scrollTop = targetTop;
        commitActiveTrackIndex(safeIdx, shouldPlay);
        checkNearBottomAndLoad(false);
      }
    }

    motion.rafId = requestAnimationFrame(tick);
  }

  // Свободный инерционный выбег (когда «Мягкая доводка» выключена в настройках)
  function startFreeMomentumGlide(initialVelPxMs) {
    cancelGlide();
    fadeSwipeHint();

    let v = initialVelPxMs;
    let lastT = performance.now();
    motion.gliding = true;

    function tick(now) {
      const dt = Math.min(34, Math.max(1, now - lastT));
      lastT = now;

      const currentTop = el.feedScroller.scrollTop;
      const nextTop = currentTop + v * dt;

      if (!state.selectedPlaylistId && nextTop + el.feedScroller.clientHeight > el.feedScroller.scrollHeight - feedLayout.stride * 2) {
        ensureTracksLoadedUpTo(state.feedTracks.length + 3);
      }

      const maxTop = getMaxScrollTop();
      const clamped = Math.max(0, Math.min(maxTop, nextTop));
      el.feedScroller.scrollTop = clamped;
      const visualIdx = syncVisualHighlightFromScroll();

      // Экспоненциальное затухание скорости
      v *= Math.exp(-0.0024 * dt);

      const hitEdge = (clamped === 0 && v < 0) || (clamped === maxTop && v > 0);
      if (Math.abs(v) > 0.04 && !hitEdge) {
        motion.rafId = requestAnimationFrame(tick);
      } else {
        motion.rafId = null;
        motion.gliding = false;
        commitActiveTrackIndex(visualIdx, false);
      }
    }

    motion.rafId = requestAnimationFrame(tick);
  }

  function rebuildFeed({ playlistId = null, startIndex = 0, preserveTime = false } = {}) {
    cancelGlide();
    state.selectedPlaylistId = playlistId;
    state.isLoadingMore = false;

    feedCardElements.forEach((node) => node.remove());
    feedCardElements = [];
    state.feedTracks = [];

    if (playlistId) {
      const pl = playlists.find((p) => p.id === playlistId);
      const plTracks = getPlaylistTracks(pl);
      if (plTracks.length) {
        appendTracksToFeedDOM(plTracks);
        state.activeIndex = Math.max(0, Math.min(plTracks.length - 1, startIndex));
      } else {
        state.selectedPlaylistId = null;
      }
    }

    if (!state.selectedPlaylistId) {
      const initialCount = Math.min(tracks.length, Math.max(8, startIndex + 5));
      state.catalogCursor = initialCount;
      appendTracksToFeedDOM(tracks.slice(0, initialCount));
      state.activeIndex = Math.max(0, Math.min(state.feedTracks.length - 1, startIndex));
    }

    if (!preserveTime) {
      state.currentTime = 0;
    }

    updateFeedLoaderUI();
    measureFeedLayout(false);

    el.feedScroller.scrollTop = state.activeIndex * feedLayout.stride;
    updateActiveCardHighlight(state.activeIndex);
    renderStationaryControls();
    renderPlaylists();
  }

  function goToNextTrack(forcePlay = false) {
    if (!state.feedTracks.length) return;
    if (state.shuffle) {
      if (!state.selectedPlaylistId && state.feedTracks.length < 8) {
        ensureTracksLoadedUpTo(8);
      }
      if (state.feedTracks.length <= 1) {
        state.currentTime = 0;
        if (forcePlay || state.isPlaying) startAudioPlayback();
        renderStationaryProgress();
        return;
      }
      let nextIdx = state.activeIndex;
      while (nextIdx === state.activeIndex) {
        nextIdx = Math.floor(Math.random() * state.feedTracks.length);
      }
      glideToTrackIndex(nextIdx, 0, forcePlay || state.autoPlayOnScroll);
      return;
    }

    if (state.selectedPlaylistId && state.activeIndex >= state.feedTracks.length - 1) {
      glideToTrackIndex(0, 0, forcePlay || state.autoPlayOnScroll);
      return;
    }

    glideToTrackIndex(state.activeIndex + 1, 0, forcePlay || state.autoPlayOnScroll);
  }

  function goToPrevTrack() {
    if (!state.feedTracks.length) return;
    if (state.activeIndex > 0) {
      glideToTrackIndex(state.activeIndex - 1, 0, state.autoPlayOnScroll);
    } else if (state.selectedPlaylistId && state.feedTracks.length > 1) {
      glideToTrackIndex(state.feedTracks.length - 1, 0, state.autoPlayOnScroll);
    } else {
      state.currentTime = 0;
      if (state.isPlaying) startAudioPlayback();
      renderStationaryProgress();
    }
  }

  // ==========================================================================
  // Единый обработчик свайпов для Ленты треков И Панели управления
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
    // Если палец/мышь замерли перед отпусканием дольше 95 мс — не кидаем инерцию
    if (now - newest.t > 95) return 0;

    let oldest = samples[0];
    for (let i = samples.length - 2; i >= 0; i--) {
      oldest = samples[i];
      if (newest.t - oldest.t >= 35) break;
    }
    const dt = Math.max(12, newest.t - oldest.t);
    // Свайп вверх (y уменьшается) => scrollTop растёт => положительная скорость
    return -(newest.y - oldest.y) / dt;
  }

  function beginSwipeSurfacePointerDown(e, fromControlsDock) {
    // Полоса перемотки (#progressTrack) и кнопка сброса плейлиста обрабатывают свои жесты сами
    if (e.target.closest('#progressTrack, #btnFeedResetPlaylist')) return;
    if (e.pointerType === 'mouse' && e.button !== 0) return;

    const wasGliding = motion.gliding;
    cancelGlide();
    clearTimeout(motion.wheelSettleTimer);

    motion.pointerId = e.pointerId;
    motion.startX = e.clientX;
    motion.startY = e.clientY;
    motion.dragBaseY = e.clientY;
    motion.dragBaseScrollTop = el.feedScroller.scrollTop;
    motion.maxMove = 0;
    motion.samples = [];
    pushSample(e.clientY, performance.now());

    const hitButton = Boolean(e.target.closest('button'));
    motion.startedOnButton = fromControlsDock && hitButton;
    motion.pendingDrag = true;
    motion.dragging = false;

    // Если поймали летящую ленту тапом по карточке — не переключаем лишний раз по клику
    if (wasGliding && !fromControlsDock) {
      motion.suppressClickUntil = performance.now() + 260;
    }
  }

  el.feedScroller.addEventListener('pointerdown', (e) => beginSwipeSurfacePointerDown(e, false));
  el.controlsDock.addEventListener('pointerdown', (e) => beginSwipeSurfacePointerDown(e, true));

  // Блокируем случайный клик по кнопкам панели управления, если жест оказался вертикальным свайпом
  function interceptSuppressedClick(e) {
    if (performance.now() < motion.suppressClickUntil) {
      e.preventDefault();
      e.stopPropagation();
    }
  }
  el.controlsDock.addEventListener('click', interceptSuppressedClick, true);
  el.feedScroller.addEventListener('click', interceptSuppressedClick, true);

  window.addEventListener('pointermove', (e) => {
    if ((!motion.pendingDrag && !motion.dragging) || e.pointerId !== motion.pointerId) return;

    const dx = e.clientX - motion.startX;
    const dy = e.clientY - motion.startY;
    const absDx = Math.abs(dx);
    const absDy = Math.abs(dy);
    motion.maxMove = Math.max(motion.maxMove, absDy);

    if (motion.pendingDrag && !motion.dragging) {
      const threshold = motion.startedOnButton ? 9 : 4;
      if (absDy > threshold && absDy >= absDx * 0.75) {
        motion.pendingDrag = false;
        motion.dragging = true;
        motion.dragBaseY = e.clientY;
        motion.dragBaseScrollTop = el.feedScroller.scrollTop;
        motion.samples = [];
        pushSample(e.clientY, performance.now());

        fadeSwipeHint();
        el.feedScroller.classList.add('is-dragging');
        el.controlsDock.classList.add('is-dragging');
        motion.suppressClickUntil = performance.now() + 500;
      } else {
        return;
      }
    }

    if (!motion.dragging) return;

    const now = performance.now();
    pushSample(e.clientY, now);

    const deltaFromBase = motion.dragBaseY - e.clientY;
    let targetTop = motion.dragBaseScrollTop + deltaFromBase;

    // Если пользователь тянет вниз к концу ленты — сразу подгружаем новые треки
    if (!state.selectedPlaylistId && targetTop + el.feedScroller.clientHeight > el.feedScroller.scrollHeight - feedLayout.stride * 1.5) {
      ensureTracksLoadedUpTo(state.feedTracks.length + 2);
    }

    const maxTop = getMaxScrollTop();
    if (targetTop < 0) {
      targetTop = 0;
    } else if (targetTop > maxTop) {
      targetTop = maxTop;
    }

    el.feedScroller.scrollTop = targetTop;
    syncVisualHighlightFromScroll();
  });

  function finishUnifiedSwipe(e) {
    if ((!motion.pendingDrag && !motion.dragging) || (e && e.pointerId !== motion.pointerId)) return;

    const wasDragging = motion.dragging;
    motion.pendingDrag = false;
    motion.dragging = false;
    motion.pointerId = null;

    el.feedScroller.classList.remove('is-dragging');
    el.controlsDock.classList.remove('is-dragging');

    if (!wasDragging) {
      return;
    }

    // Небольшой буфер, чтобы отпускание после свайпа не сработало как клик по кнопке/карточке
    motion.suppressClickUntil = performance.now() + 260;

    const now = performance.now();
    const velPxMs = computeReleaseVelocity(now); // + вниз по ленте (следующие треки), - вверх (предыдущие)
    const speed = Math.abs(velPxMs);
    const stride = Math.max(1, feedLayout.stride);
    const currentTop = el.feedScroller.scrollTop;

    // Если «Мягкая доводка» выключена — свободный инерционный выбег
    if (!state.softSnap) {
      if (speed > 0.12) {
        const boostedVel = Math.sign(velPxMs) * speed * (1 + Math.min(1.5, speed * 0.4));
        startFreeMomentumGlide(boostedVel);
      } else {
        const visualIdx = syncVisualHighlightFromScroll();
        commitActiveTrackIndex(visualIdx, false);
      }
      return;
    }

    // Расчёт дальности перелёта от силы свайпа:
    // слабый свайп -> 1 трек, средний -> 2–3 трека, сильный -> 5–15 треков!
    const boostedSpeed = speed * (1 + Math.min(1.8, speed * 0.48));
    const throwDistance = Math.sign(velPxMs) * (boostedSpeed / 0.0023);
    const maxThrowPx = stride * 15;
    const clampedThrow = Math.max(-maxThrowPx, Math.min(maxThrowPx, throwDistance));

    let projectedTop = currentTop + clampedThrow;
    let targetIndex = Math.round(projectedTop / stride);

    // Если был чёткий быстрый флик, но дистанция чуть не дотянула до следующего трека — сдвигаем минимум на 1 трек
    if (speed > 0.3 && targetIndex === state.activeIndex) {
      targetIndex = state.activeIndex + (velPxMs > 0 ? 1 : -1);
    }

    targetIndex = Math.max(0, targetIndex);

    if (!state.selectedPlaylistId) {
      ensureTracksLoadedUpTo(targetIndex);
    } else {
      targetIndex = Math.min(state.feedTracks.length - 1, targetIndex);
    }

    glideToTrackIndex(targetIndex, velPxMs, false);
  }

  window.addEventListener('pointerup', finishUnifiedSwipe);
  window.addEventListener('pointercancel', finishUnifiedSwipe);

  // Прокрутка колёсиком мыши работает и на ленте, и на панели управления!
  function handleWheelScroll(e) {
    e.preventDefault();
    fadeSwipeHint();
    cancelGlide();

    const stepPx = e.deltaMode === 1 ? e.deltaY * 36 : e.deltaY;
    const nextTop = el.feedScroller.scrollTop + stepPx;

    if (!state.selectedPlaylistId && nextTop + el.feedScroller.clientHeight > el.feedScroller.scrollHeight - feedLayout.stride * 1.6) {
      ensureTracksLoadedUpTo(state.feedTracks.length + 2);
    }

    el.feedScroller.scrollTop = Math.max(0, Math.min(getMaxScrollTop(), nextTop));
    const visualIdx = syncVisualHighlightFromScroll();

    clearTimeout(motion.wheelSettleTimer);
    motion.wheelSettleTimer = setTimeout(() => {
      if (state.softSnap) {
        glideToTrackIndex(visualIdx, 0, false);
      } else {
        commitActiveTrackIndex(visualIdx, false);
      }
    }, 140);
  }

  el.feedViewport.addEventListener('wheel', handleWheelScroll, { passive: false });
  el.controlsDock.addEventListener('wheel', handleWheelScroll, { passive: false });

  // IntersectionObserver на индикатор подгрузки
  if (typeof IntersectionObserver !== 'undefined') {
    const loaderObserver = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          loadMoreFeedTracks(false);
        }
      },
      { root: el.feedScroller, rootMargin: '260px 0px' }
    );
    loaderObserver.observe(el.feedLoader);
  }

  // Клавиши ↑ / ↓ / Space
  window.addEventListener('keydown', (e) => {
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
  function renderStationaryProgress() {
    const track = getCurrentTrack();
    const duration = Math.max(1, track.duration || 1);
    const pct = Math.min(100, Math.max(0, (state.currentTime / duration) * 100));
    el.timeCurrent.textContent = formatTime(state.currentTime);
    el.timeDuration.textContent = formatTime(duration);
    el.progressFill.style.width = `${pct}%`;
    el.progressThumb.style.left = `${pct}%`;
    el.progressTrack.setAttribute('aria-valuenow', String(Math.round(pct)));
  }

  function renderStationaryControls() {
    el.btnPlayPause.classList.toggle('is-playing', state.isPlaying);
    el.btnRepeat.classList.toggle('is-active', state.repeat);
    el.btnRepeat.setAttribute('aria-pressed', String(state.repeat));
    el.btnShuffle.classList.toggle('is-active', state.shuffle);
    el.btnShuffle.setAttribute('aria-pressed', String(state.shuffle));
    renderStationaryProgress();
  }

  function togglePlayPause() {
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
    renderStationaryControls();
  });

  el.btnShuffle.addEventListener('click', () => {
    state.shuffle = !state.shuffle;
    renderStationaryControls();
  });

  // Перемотка полосы прогресса (изолирована от вертикального свайпа)
  let seeking = false;
  function seekFromPointer(clientX) {
    const rect = el.progressTrack.getBoundingClientRect();
    const ratio = Math.min(1, Math.max(0, (clientX - rect.left) / Math.max(1, rect.width)));
    const track = getCurrentTrack();
    state.currentTime = ratio * (track.duration || 1);
    if (track.src) {
      htmlAudio.currentTime = state.currentTime;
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
  // Interactive «добавить в плейлист» Button & Openable Playlists
  // ==========================================================================
  let pillStatusTimer = null;
  function resetPlaylistPill() {
    clearTimeout(pillStatusTimer);
    pillStatusTimer = null;
    el.btnAddToPlaylist.classList.remove('is-status-added', 'is-status-removed');
    el.btnAddToPlaylist.classList.toggle('is-add-mode', state.addMode);
    el.btnAddToPlaylist.setAttribute('aria-pressed', String(state.addMode));
    el.playlistsDock.classList.toggle('is-add-mode', state.addMode);
    el.btnAddToPlaylist.textContent = state.addMode
      ? 'выберите плейлист'
      : 'добавить в плейлист';
  }

  function showPlaylistButtonStatus(type, playlistName) {
    clearTimeout(pillStatusTimer);
    state.addMode = false;
    el.playlistsDock.classList.remove('is-add-mode');
    el.btnAddToPlaylist.classList.remove('is-add-mode', 'is-status-added', 'is-status-removed');
    el.btnAddToPlaylist.setAttribute('aria-pressed', 'false');

    if (type === 'added') {
      el.btnAddToPlaylist.textContent = `добавлено в «${playlistName}»`;
      el.btnAddToPlaylist.classList.add('is-status-added');
    } else {
      el.btnAddToPlaylist.textContent = `убрано из «${playlistName}»`;
      el.btnAddToPlaylist.classList.add('is-status-removed');
    }

    pillStatusTimer = setTimeout(() => {
      resetPlaylistPill();
    }, 2200);
  }

  el.btnAddToPlaylist.addEventListener('click', () => {
    state.addMode = !state.addMode;
    resetPlaylistPill();
    renderPlaylists();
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
    rebuildFeed({ playlistId: null, startIndex: 1, preserveTime: false });
    if (state.isPlaying) startAudioPlayback();
  }

  function openPlaylistModal(pl) {
    state.openedPlaylistId = pl.id;
    const plTracks = getPlaylistTracks(pl);
    const currentTrack = getCurrentTrack();

    el.playlistModalTitle.textContent = pl.name;
    el.playlistModalSub.textContent = pluralTracks(plTracks.length);

    el.playlistModalCover.innerHTML = '';
    const coverArt = document.createElement('div');
    coverArt.className = 'playlist-sheet-cover-art';
    coverArt.style.backgroundImage = pl.art;
    el.playlistModalCover.appendChild(coverArt);

    el.btnPlayOpenedPlaylist.disabled = plTracks.length === 0;
    el.btnExitPlaylistMode.hidden = state.selectedPlaylistId === null;

    el.playlistTracksList.innerHTML = '';
    if (plTracks.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'playlist-empty-msg';
      empty.textContent = 'В этом плейлисте пока нет треков. Нажмите кнопку «добавить в плейлист», чтобы добавить текущий трек.';
      el.playlistTracksList.appendChild(empty);
    } else {
      plTracks.forEach((track, idx) => {
        const isCurrent = state.selectedPlaylistId === pl.id && currentTrack.id === track.id;
        const row = document.createElement('button');
        row.type = 'button';
        row.className = `playlist-track-row${isCurrent ? ' is-current' : ''}`;

        const thumb = document.createElement('span');
        thumb.className = 'playlist-track-thumb';
        const thumbArt = document.createElement('span');
        thumbArt.className = 'playlist-track-thumb-art';
        thumbArt.style.backgroundImage = track.art;
        thumb.appendChild(thumbArt);

        const info = document.createElement('span');
        info.className = 'playlist-track-info';
        const title = document.createElement('span');
        title.className = 'playlist-track-title';
        title.textContent = track.title;
        const meta = document.createElement('span');
        meta.className = 'playlist-track-meta';
        meta.textContent = isCurrent && state.isPlaying
          ? `▶ Сейчас играет • ${formatTime(track.duration)}`
          : formatTime(track.duration);
        info.append(title, meta);

        row.append(thumb, info);
        row.addEventListener('click', () => {
          playFromPlaylist(pl.id, idx);
        });
        el.playlistTracksList.appendChild(row);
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
    showToast('Показана общая лента');
  });

  el.btnFeedResetPlaylist.addEventListener('click', () => {
    exitPlaylistMode();
    showToast('Показана общая лента');
  });

  function renderPlaylists() {
    const current = getCurrentTrack();
    el.playlistsStrip.innerHTML = '';

    playlists.forEach((pl) => {
      const hasTrack = pl.trackIds.includes(current.id);
      const isSelected = state.selectedPlaylistId === pl.id;

      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = `playlist-item${hasTrack ? ' has-track' : ''}${isSelected ? ' is-selected' : ''}`;

      const nameEl = document.createElement('span');
      nameEl.className = 'playlist-name';
      nameEl.textContent = pl.name;

      const thumbEl = document.createElement('span');
      thumbEl.className = 'playlist-thumb';

      const artEl = document.createElement('span');
      artEl.className = 'playlist-thumb-art';
      artEl.style.backgroundImage = pl.art;

      const badgeEl = document.createElement('span');
      badgeEl.className = 'playlist-badge';
      badgeEl.textContent = hasTrack ? '✓' : '+';

      const playingDot = document.createElement('span');
      playingDot.className = 'playlist-playing-dot';
      playingDot.textContent = '▶';

      thumbEl.append(artEl, badgeEl, playingDot);
      btn.append(nameEl, thumbEl);

      btn.addEventListener('click', () => {
        if (state.addMode) {
          const idx = pl.trackIds.indexOf(current.id);
          if (idx >= 0) {
            pl.trackIds.splice(idx, 1);
            showPlaylistButtonStatus('removed', pl.name);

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
          }
          renderPlaylists();
          return;
        }

        openPlaylistModal(pl);
      });

      el.playlistsStrip.appendChild(btn);
    });
  }

  // ==========================================================================
  // Vertical Volume Slider
  // ==========================================================================
  const VOL_THUMB_RADIUS = 13;
  function renderVolume() {
    el.volumeValue.textContent = String(state.volume);
    const ratio = (100 - state.volume) / 100;
    el.volumeThumb.style.top = `calc(${VOL_THUMB_RADIUS}px + (100% - ${VOL_THUMB_RADIUS * 2}px) * ${ratio})`;
    el.volumeTrack.setAttribute('aria-valuenow', String(state.volume));
    if (masterGain && audioCtx) {
      masterGain.gain.setTargetAtTime(state.volume / 100, audioCtx.currentTime, 0.02);
    }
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
    state.volume = Math.round(ratio * 100);
    renderVolume();
  }

  let volDragging = false;
  el.volumeTrack.addEventListener('pointerdown', (e) => {
    volDragging = true;
    el.volumeTrack.setPointerCapture(e.pointerId);
    volumeFromPointer(e.clientY);
  });
  el.volumeTrack.addEventListener('pointermove', (e) => {
    if (volDragging) volumeFromPointer(e.clientY);
  });
  el.volumeTrack.addEventListener('pointerup', () => {
    volDragging = false;
  });
  el.volumeTrack.addEventListener('pointercancel', () => {
    volDragging = false;
  });
  el.volumeTrack.addEventListener(
    'wheel',
    (e) => {
      e.preventDefault();
      state.volume = Math.min(100, Math.max(0, state.volume + (e.deltaY < 0 ? 4 : -4)));
      renderVolume();
    },
    { passive: false }
  );

  // ==========================================================================
  // Modals: Playlist, Equalizer, Add Playlist / Upload Audio, Settings
  // ==========================================================================
  function openModal(modal) {
    modal.hidden = false;
  }
  function closeAllModals() {
    el.modalPlaylist.hidden = true;
    el.modalEq.hidden = true;
    el.modalAdd.hidden = true;
    el.modalSettings.hidden = true;
  }

  el.btnEq.addEventListener('click', () => openModal(el.modalEq));
  el.btnAdd.addEventListener('click', () => openModal(el.modalAdd));
  el.btnSettings.addEventListener('click', () => openModal(el.modalSettings));

  document.querySelectorAll('[data-close-modal]').forEach((btn) => {
    btn.addEventListener('click', closeAllModals);
  });
  [el.modalPlaylist, el.modalEq, el.modalAdd, el.modalSettings].forEach((backdrop) => {
    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) closeAllModals();
    });
  });

  function buildEqUI() {
    el.eqSliders.innerHTML = '';
    EQ_LABELS.forEach((label, idx) => {
      const band = document.createElement('div');
      band.className = 'eq-band';
      const input = document.createElement('input');
      input.type = 'range';
      input.min = '-12';
      input.max = '12';
      input.step = '1';
      input.value = String(state.eqBands[idx]);
      input.addEventListener('input', () => {
        state.eqBands[idx] = Number(input.value);
        if (eqNodes[idx]) {
          eqNodes[idx].gain.value = state.eqBands[idx];
        }
      });
      const caption = document.createElement('span');
      caption.textContent = label;
      band.append(input, caption);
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
    eqNodes.forEach((node, idx) => {
      node.gain.value = state.eqBands[idx];
    });
    buildEqUI();
    showToast(`Пресет EQ: ${chip.textContent}`);
  });

  el.createPlaylistForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const name = el.newPlaylistName.value.trim();
    if (!name) return;
    playlists.unshift({
      id: `p_${Date.now()}`,
      name,
      art: makeArt('#7f9f02', '#3d4c05', '#191d03', '#bbea02', '🎵'),
      trackIds: [getCurrentTrack().id],
    });
    el.newPlaylistName.value = '';
    renderPlaylists();
    closeAllModals();
    showPlaylistButtonStatus('added', name);
  });

  el.audioFileInput.addEventListener('change', () => {
    const files = Array.from(el.audioFileInput.files || []);
    if (!files.length) return;

    files.forEach((file) => {
      const url = URL.createObjectURL(file);
      const cleanName = file.name.replace(/\.[^/.]+$/, '');
      const tempAudio = new Audio(url);
      const newTrack = {
        id: `local_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        title: cleanName,
        duration: 180,
        bpm: 120,
        scale: [220, 261.63, 329.63, 392.0],
        art: makeArt('#88aa00', '#445500', '#1f2604', '#d9ff4d', '💿'),
        badge: 'Файл',
        src: url,
      };
      tempAudio.addEventListener('loadedmetadata', () => {
        if (!Number.isNaN(tempAudio.duration)) {
          newTrack.duration = tempAudio.duration;
          renderStationaryProgress();
        }
      });
      tracks.unshift(newTrack);
    });

    state.isPlaying = true;
    rebuildFeed({ playlistId: null, startIndex: 0, preserveTime: false });
    startAudioPlayback();
    renderStationaryControls();
    closeAllModals();
    showToast(`Загружено треков: ${files.length}`);
    el.audioFileInput.value = '';
  });

  el.toggleNoCovers.addEventListener('change', () => {
    state.noCovers = el.toggleNoCovers.checked;
    el.app.classList.toggle('no-covers', state.noCovers);
  });

  el.toggleAutoPlay.addEventListener('change', () => {
    state.autoPlayOnScroll = el.toggleAutoPlay.checked;
  });

  el.toggleSoftSnap.addEventListener('change', () => {
    state.softSnap = el.toggleSoftSnap.checked;
  });

  el.toggleSwipeHint.addEventListener('change', () => {
    state.showSwipeHint = el.toggleSwipeHint.checked;
    el.app.classList.toggle('hide-hint', !state.showSwipeHint);
    if (state.showSwipeHint && el.swipeHint) {
      el.swipeHint.classList.remove('is-faded');
    }
  });

  el.btnResetPlaylistFilter.addEventListener('click', () => {
    exitPlaylistMode();
    closeAllModals();
    showToast('Показана общая лента');
  });

  // --- Инициализация ---
  buildEqUI();
  renderVolume();
  rebuildFeed({ playlistId: null, startIndex: 1, preserveTime: true });

  if (typeof ResizeObserver !== 'undefined') {
    const ro = new ResizeObserver(() => measureFeedLayout(true));
    ro.observe(el.feedViewport);
  }
  window.addEventListener('resize', () => measureFeedLayout(true));
})();
