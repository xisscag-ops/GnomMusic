# Music Gnom

Мобильный интерфейс музыкального плеера с вертикальным листанием треков в стиле **Reels**, вертикальным регулятором громкости, 5-полосным эквалайзером и режимом без обложек.

## Структура проекта

```text
music-gnom/
├── index.html          # Разметка плеера и модальных окон
├── styles.css          # Стили и палитра из исходников Inkscape
├── app.js              # Логика Reels-свайпов, Web Audio синтезатора, EQ и плейлистов
├── manifest.json       # Манифест для установки на телефон как PWA
├── .gitignore
├── README.md
└── assets/
    └── svg/            # Оригинальные SVG-исходники интерфейса
```

## Быстрый старт

Просто откройте `index.html` в браузере или запустите локальный сервер:

```bash
npx serve .
```

## Публикация на GitHub Pages

1. Закоммитьте файлы в репозиторий:
   ```bash
   git init
   git add .
   git commit -m "Initial commit: Music Gnom mobile UI"
   git branch -M main
   git remote add origin https://github.com/<username>/<repo>.git
   git push -u origin main
   ```
2. В настройках репозитория откройте **Settings → Pages → Deploy from a branch (`main` / `root`)** — после этого плеер можно будет открыть прямо с телефона по ссылке.
