(() => {
  const api = window.Capacitor?.Plugins?.AppUpdates;
  if (!api) return;
  const banner = document.getElementById('updateBanner');
  const settings = document.getElementById('updateSettings');
  settings.hidden = document.getElementById('updatesHeading').hidden = false;
  let info = {}, state = 'idle', note = '', lastAttempt = 0;
  let snooze = {};
  try { snooze = JSON.parse(localStorage.getItem('updateLater') || '{}') || {}; } catch (_) {}

  function show() {
    const version = info.version;
    banner.hidden = !version || (snooze.version === version && Date.now() < snooze.until);
    const action = state === 'checking' ? 'Проверяем…' : state === 'loading' ? 'Отмена' :
      !version ? 'Проверить' : info.ready ? 'Установить' : 'Скачать';
    for (const box of [banner, settings]) {
      box.querySelector('strong').textContent = version ? 'Доступна версия ' + version :
        'GnomMusic ' + (info.installed || '');
      box.querySelector('small').textContent = note || (info.ready ? 'APK проверен' :
        version ? 'Обновление · ' + (info.size / 1048576).toFixed(1).replace('.', ',') + ' МБ' : 'Версия актуальна');
      const button = box.querySelector('.update-action');
      button.disabled = state === 'checking' || state === 'installing';
      button.textContent = action;
    }
  }

  async function check(force) {
    if (state !== 'idle' || !force && (document.hidden || Date.now() - lastAttempt < 1800000)) return;
    state = 'checking';
    lastAttempt = Date.now();
    note = 'Проверяем GitHub…';
    show();
    try {
      info = await api.check({ force });
      note = '';
    } catch (e) {
      note = e.message || 'Проверка недоступна';
    } finally { state = 'idle'; show(); }
  }

  async function act() {
    if (state === 'loading') return api.cancel().catch(() => {});
    if (state !== 'idle') return;
    if (!info.version) return check(true);
    try {
      if (info.ready) {
        state = 'installing';
        show();
        const result = await api.install();
        note = result.permission ? 'Разрешите установку и снова нажмите «Установить»' : 'APK проверен';
      } else {
        state = 'loading';
        note = 'Скачивание · 0%';
        show();
        await api.download();
        info.ready = true;
        note = '';
      }
    } catch (e) {
      if (e.code === 'MISSING') info.ready = false;
      note = e.message || 'Повторите попытку';
    } finally { state = 'idle'; show(); }
  }

  document.querySelectorAll('.update-action').forEach(button => button.onclick = act);
  document.getElementById('updateLater').onclick = () => {
    snooze = { version: info.version, until: Date.now() + 86400000 };
    try { localStorage.setItem('updateLater', JSON.stringify(snooze)); } catch (_) {}
    show();
  };
  api.addListener('progress', data => {
    if (state !== 'loading') return;
    note = data.percent === 100 ? 'Проверяем APK…' : 'Скачивание · ' + data.percent + '%';
    show();
  });
  document.addEventListener('visibilitychange', () => check(false));
  window.addEventListener('online', () => { lastAttempt = 0; check(false); });
  setInterval(() => check(false), 21600000);
  check(false);
})();
