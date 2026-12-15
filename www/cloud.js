// The browser and the native plugin handle authorization. No passwords in the WebView.
function setupCloud({ snapshot, restore, pluralTracks, busy }) {
  const api = window.Capacitor?.Plugins?.Nextcloud;
  const get = name => document.getElementById('cloud' + name);
  const panel = get('Panel'), status = get('Status'), stop = get('Stop');
  let active = false;
  let pending = null;

  function message(text) {
    status.textContent = text;
    status.hidden = !text;
  }

  let queueTimer;
  async function refreshQueue(options = {}) {
    clearTimeout(queueTimer);
    if (!api?.autoSave || get('Account').hidden) return;
    try {
      const info = await api.autoSave(options);
      get('Auto').checked = info.enabled;
      const label = !info.enabled ? 'Автосохранение выключено' :
        info.syncing ? 'Сохраняем музыку в Nextcloud…' :
        info.queued ? 'В очереди · ' + pluralTracks(info.queued) +
          (info.problem ? '. ' + info.problem + ' Повторим позже.' : '') :
        info.lastSync ? 'Последнее автосохранение · ' + new Date(info.lastSync).toLocaleString('ru-RU') :
        'Новые треки сохранятся автоматически';
      get('Queue').textContent = label;
      if (info.queued && !document.hidden && !get('Panel').closest('[hidden]')) {
        queueTimer = setTimeout(refreshQueue, 5000);
      }
    } catch (error) { message(error.message); }
  }
  get('Auto').onchange = () => refreshQueue({ enabled: get('Auto').checked });
  document.getElementById('btnSettings').addEventListener('click', () => refreshQueue());
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden && !panel.closest('[hidden]')) refreshQueue();
  });

  function account(info) {
    get('Connect').hidden = !!info.user;
    get('Account').hidden = !info.user;
    get('User').textContent = info.user ? info.user + ' · ' + info.host : '';
    if (info.server) get('Server').value = info.server;
    refreshQueue();
  }

  function controls() {
    get('Confirm').hidden = !pending;
    for (const element of panel.querySelectorAll('#cloudAccount button, #cloudConnect button, input')) {
      element.disabled = !!pending || active;
    }
  }

  async function run(task, cancellable = true) {
    if (active) return;
    if (busy()) {
      controls();
      return message('Дождитесь завершения работы с файлом копии.');
    }
    if (!api) return message('Для подключения откройте приложение на Android.');
    active = true;
    controls();
    stop.hidden = !cancellable;
    try {
      await task();
    } catch (error) {
      message(error.message || 'Не удалось подключиться к облаку.');
    } finally {
      active = false;
      stop.hidden = true;
      controls();
    }
  }

  get('Signup').onclick = () => run(async () => {
    await api.signup();
    message('После регистрации укажите адрес сервера из письма.');
  }, false);
  get('Login').onclick = () => run(async () => {
    const server = get('Server').value.trim();
    if (!server) return message('Введите адрес сервера Nextcloud.');
    message('Подтвердите доступ в браузере и вернитесь в плеер.');
    account(await api.connect({ server }));
    message('Аккаунт подключён. Автосохранение новых треков включено.');
  });
  get('Logout').onclick = () => run(async () => {
    message('Отключаем аккаунт…');
    const result = await api.logout();
    account({});
    get('Server').value = '';
    message(result.revoked ? 'Аккаунт отключён. Копия осталась в облаке.'
      : 'Вы вышли на телефоне. Отзовите доступ GnomMusic в настройках безопасности Nextcloud.');
  }, false);

  function libraryContent() {
    const { tracks, playlists } = snapshot();
    return JSON.stringify([tracks.map(t => [t.id, t.title]), playlists]);
  }

  function prepare(upload) {
    run(async () => {
      if (upload && !snapshot().tracks.length) return message('Сначала добавьте треки в медиатеку.');
      message('Проверяем облачную копию…');
      const info = await api.inspect();
      if (!info.exists && !upload) return message('В этом аккаунте ещё нет копии.');
      const current = info.exists
        ? 'В облаке ' + pluralTracks(info.count) + ' от ' + new Date(info.date).toLocaleString('ru-RU') + '. '
        : '';
      message(current + (upload
        ? 'Сохранить в Nextcloud ' + pluralTracks(snapshot().tracks.length) + ', плейлисты и настройки?' +
          (info.exists ? ' Это заменит список в облаке.' : '')
        : 'Заменить медиатеку и настройки на телефоне данными из этой копии?'));
      pending = { upload, etag: info.etag, content: libraryContent() };
    });
  }

  get('Backup').onclick = () => prepare(true);
  get('Restore').onclick = () => prepare(false);
  get('No').onclick = () => { pending = null; controls(); message(''); };
  get('Yes').onclick = () => {
    if (!pending) return;
    const { upload, etag, content } = pending;
    pending = null;
    if (content !== libraryContent()) {
      controls();
      return message('Список песен изменился. Выберите действие ещё раз.');
    }
    run(async () => {
      message(upload ? 'Сохраняем музыку…' : 'Загружаем музыку…');
      if (upload) {
        const result = await api.backup({ json: JSON.stringify(snapshot()), etag });
        message('Сохранено в Nextcloud · ' + pluralTracks(result.count) + '. Новых файлов — ' + result.uploaded + '.');
      } else {
        const result = await api.restore({ etag });
        stop.hidden = true;
        if (content !== libraryContent()) {
          return message('Во время загрузки медиатека изменилась. Повторите восстановление.');
        }
        await restore(result.json, { isBundle: true });
        message('Восстановлено · ' + pluralTracks(result.count));
      }
    });
  };
  stop.onclick = () => {
    message('Останавливаем…');
    api.cancel().catch(() => message('Не удалось остановить операцию.'));
  };
  if (api) {
    api.addListener('progress', info => {
      if (active) message((info.upload ? 'Сохранение' : 'Восстановление') + ' · ' + info.index + ' из ' + info.total);
    });
    api.account().then(info => { if (!active) account(info); }).catch(() => message('Войдите в Nextcloud заново.'));
  }
  return () => active || !!pending;
}
