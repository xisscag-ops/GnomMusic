/* ==========================================================================
   Music Gnom — Interactive Mobile Player + Reels Swipe + Web Audio Synth/EQ
   ========================================================================== */

(() => {
  'use strict';

  // --- Демо-обложки (одинарные кавычки внутри url(), без перекрытия текста) ---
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
        <circle cx="200" cy="182" r="92" fill="rgba(255,255,255,0.1)"/>
        <text x="200" y="218" text-anchor="middle" font-size="112" font-family="sans-serif">${glyph}</text>
      </svg>`;
    return `url('data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg.trim())}')`;
  }

  // --- Данные треков (стартовый порядок совпадает с макетом: сверху «Нам Конец», активный «Полина») ---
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
  ];

  const playlists = [
    { id: 'p1', name: 'Skee-Lo', art: makeArt('#7b8d99', '#39444d', '#161a1d', '#cbd5e1', '🎤'), trackIds: ['t3'] },
    { id: 'p2', name: 'Полма..', art: makeArt('#c7d3db', '#6a7a87', '#242c33', '#ffffff', '🎸'), trackIds: ['t1', 't2'] },
    { id: 'p3', name: 'Морге..', art: makeArt('#e0a67e', '#734836', '#261816', '#ffd6a5', '🔥'), trackIds: ['t4'] },
    { id: 'p4', name: 'Янг..', art: makeArt('#dcdcdc', '#6e6e6e', '#1c1c1c', '#ffffff', '🕶️'), trackIds: ['t5'] },
  ];

  // --- Состояние приложения ---
  const state = {
    activeIndex: 1, // «ПОЛМАТЕРИ - Полина» активна, «Нам Конец» выглядывает сверху
    isPlaying: false,
    currentTime: 67, // 1:07 стартовая позиция как на макете
    volume: 100,
    repeat: false,
    shuffle: false,
    noCovers: false,
    autoPlayOnSwipe: true,
    showSwipeHint: true,
    selectedPlaylistId: null,
    eqBands: [0, 0, 0, 0, 0], // 60, 230, 910, 3600, 14000 Hz
  };

  // --- DOM элементы ---
  const el = {
    app: document.getElementById('app'),
    reelsViewport: document.getElementById('reelsViewport'),
    reelsStack: document.getElementById('reelsStack'),
    prevPreviewArt: document.getElementById('prevPreviewArt'),
    prevPreviewTitle: document.getElementById('prevPreviewTitle'),
    peekCard: document.getElementById('peekCard'),
    peekArt: document.getElementById('peekArt'),
    peekTitle: document.getElementById('peekTitle'),
    activeArt: document.getElementById('activeArt'),
    activeTitle: document.getElementById('activeTitle'),
    nextArt: document.getElementById('nextArt'),
    nextTitle: document.getElementById('nextTitle'),
    swipeHint: document.getElementById('swipeHint'),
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
    playlistsStrip: document.getElementById('playlistsStrip'),
    playlistFilterLabel: document.getElementById('playlistFilterLabel'),
    volumeValue: document.getElementById('volumeValue'),
    volumeTrack: document.getElementById('volumeTrack'),
    volumeTicks: document.getElementById('volumeTicks'),
    volumeThumb: document.getElementById('volumeThumb'),
    btnEq: document.getElementById('btnEq'),
    btnAdd: document.getElementById('btnAdd'),
    btnSettings: document.getElementById('btnSettings'),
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

  let toastTimer = null;
  function showToast(msg) {
    el.toast.textContent = msg;
    el.toast.classList.add('is-visible');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.toast.classList.remove('is-visible'), 2000);
  }

  function getActiveTrackList() {
    if (!state.selectedPlaylistId) return tracks;
    const pl = playlists.find((p) => p.id === state.selectedPlaylistId);
    if (!pl || pl.trackIds.length === 0) return tracks;
    const filtered = tracks.filter((t) => pl.trackIds.includes(t.id));
    return filtered.length ? filtered : tracks;
  }

  function getCurrentTrack() {
    const list = getActiveTrackList();
    if (state.activeIndex >= list.length) state.activeIndex = 0;
    return list[state.activeIndex];
  }

  function getAdjacentIndex(delta) {
    const list = getActiveTrackList();
    if (list.length <= 1) return 0;
    if (state.shuffle && delta > 0) {
      let next = state.activeIndex;
      while (next === state.activeIndex) {
        next = Math.floor(Math.random() * list.length);
      }
      return next;
    }
    return (state.activeIndex + delta + list.length) % list.length;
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
      // Fallback if media element already connected
    }
  }

  function playSynthPulse(track) {
    if (!audioCtx || !eqNodes.length) return;
    const now = audioCtx.currentTime;
    const noteFreq = track.scale[synthStep % track.scale.length];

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
      switchTrackWithReels(1, true);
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
          switchTrackWithReels(1, true);
          return;
        }
      }
    }
    renderProgress();
  }, 250);

  // ==========================================================================
  // Rendering
  // ==========================================================================
  function renderTracks() {
    const list = getActiveTrackList();
    const current = getCurrentTrack();
    const prev = list[(state.activeIndex - 1 + list.length) % list.length];
    const next = list[(state.activeIndex + 1) % list.length];

    el.prevPreviewArt.style.backgroundImage = prev.art;
    el.prevPreviewTitle.textContent = prev.title;

    el.peekArt.style.backgroundImage = prev.art;
    el.peekTitle.textContent = prev.title;

    el.activeArt.style.backgroundImage = current.art;
    el.activeTitle.textContent = current.title;

    el.nextArt.style.backgroundImage = next.art;
    el.nextTitle.textContent = next.title;

    el.btnPlayPause.classList.toggle('is-playing', state.isPlaying);
    el.btnRepeat.classList.toggle('is-active', state.repeat);
    el.btnRepeat.setAttribute('aria-pressed', String(state.repeat));
    el.btnShuffle.classList.toggle('is-active', state.shuffle);
    el.btnShuffle.setAttribute('aria-pressed', String(state.shuffle));

    renderProgress();
    renderPlaylists();
  }

  function renderProgress() {
    const track = getCurrentTrack();
    const duration = Math.max(1, track.duration || 1);
    const pct = Math.min(100, Math.max(0, (state.currentTime / duration) * 100));
    el.timeCurrent.textContent = formatTime(state.currentTime);
    el.timeDuration.textContent = formatTime(duration);
    el.progressFill.style.width = `${pct}%`;
    el.progressThumb.style.left = `${pct}%`;
    el.progressTrack.setAttribute('aria-valuenow', String(Math.round(pct)));
  }

  // Позиционируем ползунок громкости строго внутри границ дорожки (отступ = радиус 13px)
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
      // Назначаем через DOM API, чтобы исключить любые проблемы с кавычками в HTML
      artEl.style.backgroundImage = pl.art;

      const checkEl = document.createElement('span');
      checkEl.className = 'playlist-check';
      checkEl.textContent = '✓';

      thumbEl.append(artEl, checkEl);
      btn.append(nameEl, thumbEl);

      btn.addEventListener('click', () => {
        const idx = pl.trackIds.indexOf(current.id);
        if (idx >= 0) {
          pl.trackIds.splice(idx, 1);
          showToast(`Убрано из «${pl.name}»`);
        } else {
          pl.trackIds.push(current.id);
          showToast(`Добавлено в «${pl.name}»`);
        }
        renderPlaylists();
      });

      btn.addEventListener('dblclick', (e) => {
        e.preventDefault();
        state.selectedPlaylistId = state.selectedPlaylistId === pl.id ? null : pl.id;
        state.activeIndex = 0;
        state.currentTime = 0;
        el.playlistFilterLabel.textContent = state.selectedPlaylistId
          ? `плейлист: ${pl.name}`
          : 'добавить в плейлист';
        renderTracks();
        if (state.isPlaying) startAudioPlayback();
      });

      el.playlistsStrip.appendChild(btn);
    });
  }

  // ==========================================================================
  // Reels-Style Vertical Swipe Navigation
  // ==========================================================================
  let isAnimatingReels = false;

  function fadeSwipeHint() {
    if (el.swipeHint) el.swipeHint.classList.add('is-faded');
  }

  setTimeout(fadeSwipeHint, 3500);

  function switchTrackWithReels(direction, forcePlay = false) {
    if (isAnimatingReels) return;
    isAnimatingReels = true;
    fadeSwipeHint();

    const shift = direction > 0 ? -el.reelsViewport.clientHeight * 0.85 : el.reelsViewport.clientHeight * 0.85;
    el.reelsStack.classList.add('is-snapping');
    el.reelsStack.style.transform = `translate3d(0, ${shift}px, 0)`;

    setTimeout(() => {
      el.reelsStack.classList.remove('is-snapping');
      state.activeIndex = getAdjacentIndex(direction);
      state.currentTime = 0;

      el.reelsStack.style.transform = `translate3d(0, ${-shift * 0.16}px, 0)`;
      renderTracks();

      if (forcePlay || state.autoPlayOnSwipe || state.isPlaying) {
        state.isPlaying = true;
        startAudioPlayback();
      }
      renderTracks();

      requestAnimationFrame(() => {
        el.reelsStack.classList.add('is-snapping');
        el.reelsStack.style.transform = 'translate3d(0, 0, 0)';
        setTimeout(() => {
          el.reelsStack.classList.remove('is-snapping');
          isAnimatingReels = false;
        }, 320);
      });
    }, 210);
  }

  let dragStartY = 0;
  let dragDeltaY = 0;
  let dragging = false;

  function isInteractiveControl(target) {
    return Boolean(target.closest('[data-no-swipe="true"], button, input'));
  }

  el.reelsViewport.addEventListener('pointerdown', (e) => {
    if (isAnimatingReels || isInteractiveControl(e.target)) return;
    dragging = true;
    dragStartY = e.clientY;
    dragDeltaY = 0;
    el.reelsViewport.classList.add('is-dragging');
    el.reelsStack.classList.remove('is-snapping');
    el.reelsViewport.setPointerCapture(e.pointerId);
  });

  el.reelsViewport.addEventListener('pointermove', (e) => {
    if (!dragging) return;
    dragDeltaY = e.clientY - dragStartY;
    const damped = dragDeltaY * 0.92;
    el.reelsStack.style.transform = `translate3d(0, ${damped}px, 0)`;
  });

  function finishDrag(e) {
    if (!dragging) return;
    dragging = false;
    el.reelsViewport.classList.remove('is-dragging');
    if (e && el.reelsViewport.hasPointerCapture(e.pointerId)) {
      el.reelsViewport.releasePointerCapture(e.pointerId);
    }

    const threshold = 64;
    if (dragDeltaY <= -threshold) {
      switchTrackWithReels(1, false);
    } else if (dragDeltaY >= threshold) {
      switchTrackWithReels(-1, false);
    } else {
      el.reelsStack.classList.add('is-snapping');
      el.reelsStack.style.transform = 'translate3d(0, 0, 0)';
      setTimeout(() => el.reelsStack.classList.remove('is-snapping'), 300);
    }
    dragDeltaY = 0;
  }

  el.reelsViewport.addEventListener('pointerup', finishDrag);
  el.reelsViewport.addEventListener('pointercancel', finishDrag);

  let wheelLock = 0;
  el.reelsViewport.addEventListener(
    'wheel',
    (e) => {
      e.preventDefault();
      const now = Date.now();
      if (now - wheelLock < 420 || Math.abs(e.deltaY) < 18) return;
      wheelLock = now;
      switchTrackWithReels(e.deltaY > 0 ? 1 : -1, false);
    },
    { passive: false }
  );

  window.addEventListener('keydown', (e) => {
    if (e.target.tagName === 'INPUT') return;
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      switchTrackWithReels(-1, false);
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      switchTrackWithReels(1, false);
    } else if (e.code === 'Space') {
      e.preventDefault();
      togglePlayPause();
    }
  });

  el.peekCard.addEventListener('click', () => {
    if (Math.abs(dragDeltaY) < 6) {
      switchTrackWithReels(-1, false);
    }
  });

  // ==========================================================================
  // Controls: Transport, Seek Bar, Volume Slider
  // ==========================================================================
  function togglePlayPause() {
    state.isPlaying = !state.isPlaying;
    if (state.isPlaying) {
      startAudioPlayback();
    } else {
      pauseAudioPlayback();
    }
    renderTracks();
  }

  el.btnPlayPause.addEventListener('click', togglePlayPause);
  el.btnPrev.addEventListener('click', () => switchTrackWithReels(-1, false));
  el.btnNext.addEventListener('click', () => switchTrackWithReels(1, false));

  el.btnRepeat.addEventListener('click', () => {
    state.repeat = !state.repeat;
    showToast(state.repeat ? 'Повтор включён' : 'Повтор выключен');
    renderTracks();
  });

  el.btnShuffle.addEventListener('click', () => {
    state.shuffle = !state.shuffle;
    showToast(state.shuffle ? 'Случайный порядок' : 'Обычный порядок');
    renderTracks();
  });

  function seekFromPointer(clientX) {
    const rect = el.progressTrack.getBoundingClientRect();
    const ratio = Math.min(1, Math.max(0, (clientX - rect.left) / rect.width));
    const track = getCurrentTrack();
    state.currentTime = ratio * (track.duration || 1);
    if (track.src) {
      htmlAudio.currentTime = state.currentTime;
    }
    renderProgress();
  }

  let seeking = false;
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

  // Вертикальный слайдер громкости (15 делений)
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
  // Modals: Equalizer, Add Playlist / Upload Audio, Settings
  // ==========================================================================
  function openModal(modal) {
    modal.hidden = false;
  }
  function closeAllModals() {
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
  [el.modalEq, el.modalAdd, el.modalSettings].forEach((backdrop) => {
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
    showToast(`Плейлист «${name}» создан`);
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
        src: url,
      };
      tempAudio.addEventListener('loadedmetadata', () => {
        if (!Number.isNaN(tempAudio.duration)) {
          newTrack.duration = tempAudio.duration;
          renderProgress();
        }
      });
      tracks.unshift(newTrack);
    });

    state.selectedPlaylistId = null;
    state.activeIndex = 0;
    state.currentTime = 0;
    state.isPlaying = true;
    renderTracks();
    startAudioPlayback();
    closeAllModals();
    showToast(`Загружено треков: ${files.length}`);
    el.audioFileInput.value = '';
  });

  el.toggleNoCovers.addEventListener('change', () => {
    state.noCovers = el.toggleNoCovers.checked;
    el.app.classList.toggle('no-covers', state.noCovers);
  });

  el.toggleAutoPlay.addEventListener('change', () => {
    state.autoPlayOnSwipe = el.toggleAutoPlay.checked;
  });

  el.toggleSwipeHint.addEventListener('change', () => {
    state.showSwipeHint = el.toggleSwipeHint.checked;
    el.app.classList.toggle('hide-hint', !state.showSwipeHint);
    if (state.showSwipeHint && el.swipeHint) {
      el.swipeHint.classList.remove('is-faded');
    }
  });

  el.btnResetPlaylistFilter.addEventListener('click', () => {
    state.selectedPlaylistId = null;
    el.playlistFilterLabel.textContent = 'добавить в плейлист';
    renderTracks();
    closeAllModals();
    showToast('Показаны все треки');
  });

  // --- Первичная инициализация ---
  buildEqUI();
  renderVolume();
  renderTracks();
})();
