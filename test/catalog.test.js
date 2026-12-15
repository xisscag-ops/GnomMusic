const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

function catalog(get) {
  const window = { Capacitor: { Plugins: { CapacitorHttp: { get } } } };
  const code = fs.readFileSync(require.resolve('../www/online.js'), 'utf8');
  return vm.runInNewContext(code + '\nMusicCatalog', { window, URL });
}

test('Both Yandex link formats preserve artist, title and order', async () => {
  const calls = [];
  const api = catalog(({ url }) => {
    calls.push(url);
    const tracks = [{ track: { title: 'Один', artists: [{ name: 'А' }] } }, { title: 'Два' }];
    const playlist = { title: 'Выбор', tracks };
    return { status: 200, data: { result: calls.length > 1 ? playlist : { playlist } } };
  });
  for (const link of ['playlists/abc-123?utm_source=share', 'users/example/playlists/42']) {
    const list = await api.readList('https://music.yandex.ru/' + link);
    assert.equal(list.name, 'Выбор');
    assert.deepEqual(Array.from(list.rows, t => t.title), ['А - Один', 'Два']);
  }
  assert.deepEqual(calls, ['https://api.music.yandex.net/playlist/abc-123',
    'https://api.music.yandex.net/users/example/playlists/42']);
});

test('Yandex ID-only tracks resolve in playlist order, even when metadata arrives reversed', async () => {
  const api = catalog(({ url }) => {
    const result = url.endsWith('/tracks?track-ids=1,2')
      ? [{ id: '2', title: 'Second' }, { id: 1, title: 'First' }]
      : { tracks: [{ id: '1' }, { track: { title: 'Middle' } }, { id: 2 }] };
    return { status: 200, data: { result } };
  });
  const list = await api.readList('https://music.yandex.ru/playlists/ch.abc-123');
  assert.deepEqual(Array.from(list.rows, t => t.title), ['First', 'Middle', 'Second']);
});

test('Local lists omit duplicate titles, folders and stream addresses', async () => {
  const api = catalog();
  const text = await api.readList('1. Кино — Звезда\nКино - Звезда\n/Downloads/Band - Song.mp3');
  assert.deepEqual(Array.from(text.rows, t => t.title), ['Кино — Звезда', 'Band - Song']);
  const list = await api.readList('#EXTM3U\n#EXTINF:60,Artist - Hello, world\nhttps://example.org/song');
  assert.deepEqual(Array.from(list.rows, t => t.title), ['Artist - Hello, world']);
  await assert.rejects(api.readList('https://example.org/playlist/42'), /Поддерживаются ссылки/);
});

test('Audius search excludes restricted and non-downloadable tracks', async () => {
  const song = { id: 'abc123', title: 'Song', user: { name: 'Band' }, is_downloadable: true,
    download: { url: 'https://example.org/song' }, orig_filename: 'song.mp3' };
  const data = [song, { ...song, is_download_gated: true }, { ...song, download_conditions: {} },
    { ...song, is_downloadable: false }, { ...song, download: null }];
  const results = await catalog(() => ({ status: 200, data: { data } })).search('Band - Song');
  assert.deepEqual(Array.from(results, t => t.title), ['Band - Song']);
});

test('Regional restriction offers text import', async () => {
  const api = catalog(() => ({ status: 451 }));
  await assert.rejects(api.readList('https://music.yandex.ru/playlists/abc-123'), /список песен текстом/);
});
