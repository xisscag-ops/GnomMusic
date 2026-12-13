/* ==========================================================================
   Music Gnom — Seamless 60fps Reels Carousel + Web Audio Synth/EQ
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

  // --- Данные треков (стартовый порядок как на макете: сверху «Нам Конец», активный «Полина») ---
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
    activeIndex: 1, // «ПОЛМАТЕРИ - Полина»
    nextIndexOverride: null, // Заранее выбранный индекс для shuffle, чтобы превью совпадало с итогом
    isPlaying: false,
    currentTime: 67, // 1:07 стартовая позиция как на макете
    volume: 100,
    repeat: false,
    shuffle: false,
    noCovers: false,
    autoPlayOnSwipe: true,
    showSwipeHint: true,
    selectedPlaylistId: null,
    eqBands: [0, 0, 0, 0, 0],
  };

  // --- DOM элементы ---
  const el = {
    app: document.getElementById('app'),
    reelsViewport: document.getElementById('reelsViewport'),
    reelsDeck: document.getElementById('reelsDeck'),
    reelCardTemplate: document.getElementById('reelCardTemplate'),
    swipeHint: document.getElementById('swipeHint'),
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

  function wrapIndex(idx, len) {
    if (len <= 0) return 0;
    return ((idx % len) + len) % len;
  }

  function pickNextIndex() {
    const list = getActiveTrackList();
    if (list.length <= 1) return 0;
    if (state.shuffle) {
      let cand = state.activeIndex;
      while (cand === state.activeIndex) {
        cand = Math.floor(Math.random() * list.length);
      }
      return cand;
    }
    return wrapIndex(state.activeIndex + 1, list.length);
  }

  function ensureNextIndex() {
    const list = getActiveTrackList();
    if (
      state.nextIndexOverride === null ||
      state.nextIndexOverride >= list.length ||
      (list.length > 1 && state.nextIndexOverride === state.activeIndex)
    ) {
      state.nextIndexOverride = pickNextIndex();
    }
    return state.nextIndexOverride;
  }

  function getCurrentTrack() {
    const list = getActiveTrackList();
    state.activeIndex = wrapIndex(state.activeIndex, list.length);
    return list[state.activeIndex];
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
      snapTo(1, 0, true);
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
          snapTo(1, 0, true);
          return;
        }
      }
    }
    syncActiveCardProgress();
  }, 250);

  // ==========================================================================
  // 4-Slot Cyclic Reels Deck (Zero-Jump DOM Rotation + rAF Physics)
  // ==========================================================================
  // Индексы слотов: 0 -> prev2 (-2), 1 -> prev (-1), 2 -> curr (0), 3 -> next (+1)
  const SLOT_OFFSETS = [-2, -1, 0, 1];
  const cards = [];

  function createCardInstance() {
    const frag = el.reelCardTemplate.content.cloneNode(true);
    const root = frag.querySelector('.reel-card');
    const inst = {
      root,
      cover: root.querySelector('.track-cover'),
      art: root.querySelector('.cover-art'),
      caption: root.querySelector('.cover-caption'),
      controls: root.querySelector('.player-controls-panel'),
      timeCurrent: root.querySelector('.time-current'),
      timeDuration: root.querySelector('.time-duration'),
      progressTrack: root.querySelector('.progress-track'),
      progressFill: root.querySelector('.progress-fill'),
      progressThumb: root.querySelector('.progress-thumb'),
      btnRepeat: root.querySelector('.btn-repeat'),
      btnPrev: root.querySelector('.step-prev'),
      btnPlayPause: root.querySelector('.play-pause-btn'),
      btnNext: root.querySelector('.step-next'),
      btnShuffle: root.querySelector('.btn-shuffle'),
      trackIndex: 0,
    };

    // Привязываем обработчики к каждой карточке (реагируют, когда карточка в активном слоте)
    inst.btnPlayPause.addEventListener('click', (e) => {
      e.stopPropagation();
      if (cards[2] !== inst) return;
      togglePlayPause();
    });

    inst.btnPrev.addEventListener('click', (e) => {
      e.stopPropagation();
      if (cards[2] !== inst) return;
      snapTo(-1, 0, false);
    });

    inst.btnNext.addEventListener('click', (e) => {
      e.stopPropagation();
      if (cards[2] !== inst) return;
      snapTo(1, 0, false);
    });

    inst.btnRepeat.addEventListener('click', (e) => {
      e.stopPropagation();
      if (cards[2] !== inst) return;
      state.repeat = !state.repeat;
      showToast(state.repeat ? 'Повтор включён' : 'Повтор выключен');
      syncAllCardsControlStates();
    });

    inst.btnShuffle.addEventListener('click', (e) => {
      e.stopPropagation();
      if (cards[2] !== inst) return;
      state.shuffle = !state.shuffle;
      state.nextIndexOverride = pickNextIndex();
      populateCard(cards[3], state.nextIndexOverride, false);
      showToast(state.shuffle ? 'Случайный порядок' : 'Обычный порядок');
      syncAllCardsControlStates();
    });

    // Перемотка полосы прогресса
    let seeking = false;
    function seekFromPointer(clientX) {
      const rect = inst.progressTrack.getBoundingClientRect();
      const ratio = Math.min(1, Math.max(0, (clientX - rect.left) / Math.max(1, rect.width)));
      const track = getCurrentTrack();
      state.currentTime = ratio * (track.duration || 1);
      if (track.src) {
        htmlAudio.currentTime = state.currentTime;
      }
      syncActiveCardProgress();
    }

    inst.progressTrack.addEventListener('pointerdown', (e) => {
      if (cards[2] !== inst) return;
      e.stopPropagation();
      seeking = true;
      inst.progressTrack.setPointerCapture(e.pointerId);
      seekFromPointer(e.clientX);
    });
    inst.progressTrack.addEventListener('pointermove', (e) => {
      if (seeking) seekFromPointer(e.clientX);
    });
    inst.progressTrack.addEventListener('pointerup', () => {
      seeking = false;
    });
    inst.progressTrack.addEventListener('pointercancel', () => {
      seeking = false;
    });

    el.reelsDeck.appendChild(root);
    return inst;
  }

  for (let i = 0; i < 4; i++) {
    cards.push(createCardInstance());
  }

  function populateCard(inst, trackIndex, isCurrent) {
    const list = getActiveTrackList();
    const safeIdx = wrapIndex(trackIndex, list.length);
    const track = list[safeIdx];
    inst.trackIndex = safeIdx;

    inst.art.style.backgroundImage = track.art;
    inst.caption.textContent = track.title;

    const curTime = isCurrent ? state.currentTime : 0;
    const duration = Math.max(1, track.duration || 1);
    const pct = Math.min(100, Math.max(0, (curTime / duration) * 100));

    inst.timeCurrent.textContent = formatTime(curTime);
    inst.timeDuration.textContent = formatTime(duration);
    inst.progressFill.style.width = `${pct}%`;
    inst.progressThumb.style.left = `${pct}%`;
    inst.progressTrack.setAttribute('aria-valuenow', String(Math.round(pct)));

    const showPlaying = isCurrent ? state.isPlaying : state.isPlaying || state.autoPlayOnSwipe;
    inst.btnPlayPause.classList.toggle('is-playing', showPlaying);
    inst.btnRepeat.classList.toggle('is-active', state.repeat);
    inst.btnRepeat.setAttribute('aria-pressed', String(state.repeat));
    inst.btnShuffle.classList.toggle('is-active', state.shuffle);
    inst.btnShuffle.setAttribute('aria-pressed', String(state.shuffle));
  }

  function syncActiveCardProgress() {
    const inst = cards[2];
    const track = getCurrentTrack();
    const duration = Math.max(1, track.duration || 1);
    const pct = Math.min(100, Math.max(0, (state.currentTime / duration) * 100));
    inst.timeCurrent.textContent = formatTime(state.currentTime);
    inst.timeDuration.textContent = formatTime(duration);
    inst.progressFill.style.width = `${pct}%`;
    inst.progressThumb.style.left = `${pct}%`;
    inst.progressTrack.setAttribute('aria-valuenow', String(Math.round(pct)));
  }

  function syncAllCardsControlStates() {
    cards.forEach((inst, idx) => {
      const isCurr = idx === 2;
      const showPlaying = isCurr ? state.isPlaying : state.isPlaying || state.autoPlayOnSwipe;
      inst.btnPlayPause.classList.toggle('is-playing', showPlaying);
      inst.btnRepeat.classList.toggle('is-active', state.repeat);
      inst.btnRepeat.setAttribute('aria-pressed', String(state.repeat));
      inst.btnShuffle.classList.toggle('is-active', state.shuffle);
      inst.btnShuffle.setAttribute('aria-pressed', String(state.shuffle));
    });
  }

  function refreshAllCardsData() {
    const list = getActiveTrackList();
    const len = list.length;
    state.activeIndex = wrapIndex(state.activeIndex, len);
    const nextIdx = ensureNextIndex();
    const prevIdx = wrapIndex(state.activeIndex - 1, len);
    const prev2Idx = wrapIndex(state.activeIndex - 2, len);

    populateCard(cards[0], prev2Idx, false);
    populateCard(cards[1], prevIdx, false);
    populateCard(cards[2], state.activeIndex, true);
    populateCard(cards[3], nextIdx, false);

    updateSlotClasses();
    renderPlaylists();
  }

  function updateSlotClasses() {
    cards.forEach((inst, idx) => {
      inst.root.classList.toggle('is-peek', idx <= 1);
      inst.root.setAttribute('aria-hidden', idx === 2 || idx === 1 ? 'false' : 'true');
    });
  }

  // --- Кэширование геометрии ленты (0 layout-чтений во время свайпа!) ---
  const layout = {
    baseY: 110,      // T + G (верх активной карточки)
    stride: 460,     // P + G (точный шаг между карточками)
    coverShift: 130, // На сколько сдвигается обложка вниз в peek-состоянии
  };

  function measureLayout() {
    const vpH = el.reelsViewport.clientHeight;
    const cardH = cards[2].root.offsetHeight;
    if (vpH <= 0 || cardH <= 0) return;

    const appStyle = getComputedStyle(el.app);
    const gap = parseFloat(appStyle.gap) || 8;
    const topRowH = Math.max(0, vpH - cardH - gap);

    layout.baseY = topRowH + gap;
    layout.stride = cardH + gap;

    const cardStyle = getComputedStyle(cards[2].root);
    const innerGap = parseFloat(cardStyle.rowGap || cardStyle.gap) || 10;
    const controlsH = cards[2].controls.offsetHeight || 120;
    layout.coverShift = controlsH + innerGap;

    applyDeckTransforms(deck.progress);
  }

  // --- Состояние физики Reels-ленты ---
  // progress = 0: покой
  // progress -> +1: свайп ВВЕРХ (к следующему треку)
  // progress -> -1: свайп ВНИЗ (к предыдущему треку)
  const deck = {
    progress: 0,
    dragging: false,
    animating: false,
    rafId: null,
    animStartProgress: 0,
    animTarget: 0,
    animStartTime: 0,
    animDuration: 300,
    animForcePlay: false,
  };

  function applyDeckTransforms(p) {
    deck.progress = p;
    for (let i = 0; i < 4; i++) {
      const inst = cards[i];
      const slotPos = SLOT_OFFSETS[i] - p;
      const y = layout.baseY + slotPos * layout.stride;

      // peekness = 0 для активной и нижней карточки, плавно растёт до 1 при входе в верхний слот
      const peekness = Math.min(1, Math.max(0, -slotPos));
      const coverY = peekness * layout.coverShift;
      const controlsOpacity = Math.max(0, 1 - peekness * 1.65);

      inst.root.style.transform = `translate3d(0, ${y.toFixed(2)}px, 0)`;
      inst.cover.style.transform = `translate3d(0, ${coverY.toFixed(2)}px, 0)`;
      inst.controls.style.opacity = controlsOpacity.toFixed(3);
    }
  }

  function cancelDeckAnimation() {
    if (deck.rafId !== null) {
      cancelAnimationFrame(deck.rafId);
      deck.rafId = null;
    }
    deck.animating = false;
  }

  // Бесшовная ротация 4 DOM-карточек в момент, когда progress ровно +1 или -1
  // Видимые карточки остаются на своих местах — 0 перерисовок и 0 скачков!
  function commitRotation(direction, forcePlay) {
    const list = getActiveTrackList();
    const len = list.length;

    if (direction > 0) {
      // old cards[3] (next) уже стоит ровно в слоте curr!
      const recycled = cards.shift(); // снимаем old prev2 (ушедшую за верх)
      cards.push(recycled);           // переносим её вниз как новую next

      state.activeIndex = cards[2].trackIndex;
      state.nextIndexOverride = pickNextIndex();
      state.currentTime = 0;

      // Обновляем ТОЛЬКО ушедшую за экран карточку next!
      populateCard(cards[3], state.nextIndexOverride, false);
    } else if (direction < 0) {
      // old cards[1] (prev) уже стоит ровно в слоте curr!
      const recycled = cards.pop();   // снимаем old next (ушедшую за низ)
      cards.unshift(recycled);        // переносим её наверх как новую prev2

      state.activeIndex = cards[2].trackIndex;
      state.nextIndexOverride = cards[3].trackIndex;
      state.currentTime = 0;

      // Обновляем ТОЛЬКО ушедшую за экран карточку prev2!
      populateCard(cards[0], wrapIndex(state.activeIndex - 2, len), false);
    }

    updateSlotClasses();
    deck.progress = 0;
    applyDeckTransforms(0);

    if (forcePlay || state.autoPlayOnSwipe || state.isPlaying) {
      state.isPlaying = true;
      startAudioPlayback();
    }
    syncAllCardsControlStates();
    syncActiveCardProgress();
    renderPlaylists();
  }

  function easeOutQuint(t) {
    return 1 - Math.pow(1 - t, 5);
  }

  function snapTo(target, velocityProgressPerMs = 0, forcePlay = false) {
    cancelDeckAnimation();
    fadeSwipeHint();

    const startP = deck.progress;
    const distance = Math.abs(target - startP);
    if (distance < 0.002) {
      if (target !== 0) {
        commitRotation(target > 0 ? 1 : -1, forcePlay);
      } else {
        applyDeckTransforms(0);
      }
      return;
    }

    // Длительность плавно подстраивается под оставшееся расстояние и скорость свайпа
    const speedBoost = Math.min(130, Math.abs(velocityProgressPerMs) * 180);
    const duration = Math.max(150, Math.min(340, 210 + distance * 130 - speedBoost));

    deck.animating = true;
    deck.animStartProgress = startP;
    deck.animTarget = target;
    deck.animStartTime = performance.now();
    deck.animDuration = duration;
    deck.animForcePlay = forcePlay;

    function tick(now) {
      const elapsed = now - deck.animStartTime;
      const t = Math.min(1, elapsed / deck.animDuration);
      const eased = easeOutQuint(t);
      const currentP = deck.animStartProgress + (deck.animTarget - deck.animStartProgress) * eased;

      applyDeckTransforms(currentP);

      if (t < 1) {
        deck.rafId = requestAnimationFrame(tick);
      } else {
        deck.rafId = null;
        deck.animating = false;
        if (deck.animTarget !== 0) {
          commitRotation(deck.animTarget > 0 ? 1 : -1, deck.animForcePlay);
        } else {
          applyDeckTransforms(0);
        }
      }
    }

    deck.rafId = requestAnimationFrame(tick);
  }

  function fadeSwipeHint() {
    if (el.swipeHint) el.swipeHint.classList.add('is-faded');
  }
  setTimeout(fadeSwipeHint, 3500);

  // --- Обработка жестов пальцем и мышью (1-к-1 + инерция флика + прерывание) ---
  let pointerId = null;
  let startY = 0;
  let startProgress = 0;
  let lastY = 0;
  let lastTime = 0;
  let velocityY = 0; // px / ms
  let maxMove = 0;
  let downTargetCard = null;

  function isInteractiveControl(target) {
    return Boolean(target.closest('[data-no-swipe="true"], button, input'));
  }

  el.reelsViewport.addEventListener('pointerdown', (e) => {
    if (isInteractiveControl(e.target)) return;
    if (e.button !== undefined && e.button !== 0 && e.pointerType === 'mouse') return;

    // Если анимация доводки ещё идёт — мягко подхватываем её на лету
    if (deck.animating) {
      // Если карточка уже почти долетела (> 0.85), завершаем ротацию перед новым свайпом
      if (Math.abs(deck.progress) > 0.85 && deck.animTarget !== 0) {
        const dir = deck.animTarget > 0 ? 1 : -1;
        const fp = deck.animForcePlay;
        cancelDeckAnimation();
        commitRotation(dir, fp);
      } else {
        cancelDeckAnimation();
      }
    }

    deck.dragging = true;
    pointerId = e.pointerId;
    startY = e.clientY;
    lastY = e.clientY;
    lastTime = performance.now();
    velocityY = 0;
    maxMove = 0;
    startProgress = deck.progress;
    downTargetCard = e.target.closest('.reel-card');

    el.reelsViewport.classList.add('is-dragging');
    el.reelsViewport.setPointerCapture(e.pointerId);
  });

  el.reelsViewport.addEventListener('pointermove', (e) => {
    if (!deck.dragging || e.pointerId !== pointerId) return;
    const now = performance.now();
    const dt = Math.max(1, now - lastTime);
    const dy = e.clientY - lastY;

    // Сглаженная скорость для точного определения быстрого флика
    const instantVel = dy / dt;
    velocityY = velocityY * 0.45 + instantVel * 0.55;

    lastY = e.clientY;
    lastTime = now;

    const totalDy = e.clientY - startY;
    maxMove = Math.max(maxMove, Math.abs(totalDy));

    // Свайп вверх (totalDy < 0) -> progress > 0
    const rawProgress = startProgress - totalDy / Math.max(1, layout.stride);
    const clamped = Math.max(-1.08, Math.min(1.08, rawProgress));
    applyDeckTransforms(clamped);
  });

  function finishDrag(e) {
    if (!deck.dragging || (e && e.pointerId !== pointerId)) return;
    deck.dragging = false;
    el.reelsViewport.classList.remove('is-dragging');
    if (e && el.reelsViewport.hasPointerCapture(e.pointerId)) {
      el.reelsViewport.releasePointerCapture(e.pointerId);
    }

    // Короткий тап по верхней выглядывающей карточке переключает на предыдущий трек
    if (maxMove < 8 && downTargetCard === cards[1].root && Math.abs(deck.progress) < 0.08) {
      snapTo(-1, 0, false);
      return;
    }

    const velP = -velocityY / Math.max(1, layout.stride); // progress / ms
    const p = deck.progress;

    // Порог переключения: либо протянули больше 22%, либо сделали быстрый флик
    const isFlickUp = velocityY < -0.38 && p > 0.04;
    const isFlickDown = velocityY > 0.38 && p < -0.04;

    if (p > 0.22 || isFlickUp) {
      snapTo(1, velP, false);
    } else if (p < -0.22 || isFlickDown) {
      snapTo(-1, velP, false);
    } else {
      snapTo(0, velP, false);
    }
  }

  el.reelsViewport.addEventListener('pointerup', finishDrag);
  el.reelsViewport.addEventListener('pointercancel', finishDrag);

  // Колёсико мыши и клавиши ↑ / ↓ / Space
  let wheelLock = 0;
  el.reelsViewport.addEventListener(
    'wheel',
    (e) => {
      e.preventDefault();
      const now = Date.now();
      if (now - wheelLock < 360 || Math.abs(e.deltaY) < 16) return;
      wheelLock = now;
      if (deck.animating && deck.animTarget !== 0) {
        const dir = deck.animTarget > 0 ? 1 : -1;
        const fp = deck.animForcePlay;
        cancelDeckAnimation();
        commitRotation(dir, fp);
      }
      snapTo(e.deltaY > 0 ? 1 : -1, 0, false);
    },
    { passive: false }
  );

  window.addEventListener('keydown', (e) => {
    if (e.target.tagName === 'INPUT') return;
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      snapTo(-1, 0, false);
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      snapTo(1, 0, false);
    } else if (e.code === 'Space') {
      e.preventDefault();
      togglePlayPause();
    }
  });

  // ==========================================================================
  // Playback, Playlists & Volume
  // ==========================================================================
  function togglePlayPause() {
    state.isPlaying = !state.isPlaying;
    if (state.isPlaying) {
      startAudioPlayback();
    } else {
      pauseAudioPlayback();
    }
    syncAllCardsControlStates();
  }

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
        state.nextIndexOverride = null;
        state.currentTime = 0;
        el.playlistFilterLabel.textContent = state.selectedPlaylistId
          ? `плейлист: ${pl.name}`
          : 'добавить в плейлист';
        cancelDeckAnimation();
        refreshAllCardsData();
        applyDeckTransforms(0);
        if (state.isPlaying) startAudioPlayback();
      });

      el.playlistsStrip.appendChild(btn);
    });
  }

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
          syncActiveCardProgress();
        }
      });
      tracks.unshift(newTrack);
    });

    state.selectedPlaylistId = null;
    state.activeIndex = 0;
    state.nextIndexOverride = null;
    state.currentTime = 0;
    state.isPlaying = true;
    cancelDeckAnimation();
    refreshAllCardsData();
    applyDeckTransforms(0);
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
    syncAllCardsControlStates();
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
    state.activeIndex = 1;
    state.nextIndexOverride = null;
    el.playlistFilterLabel.textContent = 'добавить в плейлист';
    cancelDeckAnimation();
    refreshAllCardsData();
    applyDeckTransforms(0);
    closeAllModals();
    showToast('Показаны все треки');
  });

  // --- Инициализация и пересчёт размеров при ресайзе/повороте экрана ---
  buildEqUI();
  renderVolume();
  refreshAllCardsData();
  measureLayout();

  if (typeof ResizeObserver !== 'undefined') {
    const ro = new ResizeObserver(() => measureLayout());
    ro.observe(el.reelsViewport);
  }
  window.addEventListener('resize', measureLayout);
})();
