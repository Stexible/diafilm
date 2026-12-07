# Архитектура

## Целевые слои

```text
Compose UI
  ├─ Catalogue / Search / Categories
  ├─ Film details
  ├─ Viewer (display + input + audio orchestration)
  └─ Settings / Library
        |
        v
Domain models + use cases
  ├─ SearchFilms
  ├─ LoadFilmDetails
  ├─ SaveProgress / ToggleFavourite
  └─ DownloadForOffline
        |
        +-------------------+
        v                   v
DiafilmySource          Local repositories
(remote site adapter)   (Room + app files/cache)
  ├─ catalogue parser      ├─ favourites/history
  ├─ details parser        ├─ progress/bookmarks
  └─ frame/audio URLs      └─ offline manifest
```

## Remote source boundary

Implemented `DiafilmySource` (see `app/src/main/java/ru/diafilm/app/source/DiafilmySource.kt`):
- `loadFullCatalog(force): List<Film>` — `base.php`; скачивается при первом
  запуске, дальше используется сохранённая копия. Ручное обновление
  (`force = true`) выполняется пунктом «Обновить» в меню;
- `search(query, page): List<Film>` — локальный поиск по кэшу каталога
  (`CatalogSearch`), потому что robots.txt запрещает `*do=search`;
  `CatalogSearch.searchAll` возвращает все совпадения без постраничной
  разбивки — используется в разделе «Категории»;
- поиск в разделе «Категории» идёт по всей локальной базе, а затем сужается
  до открытой категории по полю «Категория» на страницах найденных фильмов
  (до 60 совпадений, по 4 параллельно, с задержкой 400 мс после ввода и
  кэшем карточек в памяти). Это дешевле, чем скачивать все страницы
  категории;
- `filmsInCategory(categoryUrl, page): List<Film>` — `/diafilmy/<slug>/` и `/page/N/`;
- `loadFilm(detailUrl): FilmDetails` — страница `/N-slug.html`.

## Android 5/6 compatibility

`minSdk = 21`. For старые системы:
- `LegacyTls` добавляет корневой сертификат ISRG Root X1 из
  `res/raw/isrg_root_x1.pem` как запасной trust anchor (системный проверяется
  первым). Без него HTTPS к diafilmy.su не работает на Android ниже 7.1.1;
- `buildHttpClient(...)` используется каталогом, `FilmCache`, Coil
  (`DiafilmApplication`) и Media3 (`FrameAudioPlayer`), чтобы все загрузки
  шли через этот клиент;
- включено core library desugaring: Jsoup использует `java.util.function`,
  которого нет в Android 5/6;
- release подписывается схемами v1, v2 и v3 (Android 5 понимает только v1).

The interface exposes normalized domain models, not Jsoup `Element` objects.
Parsing lives in `DiafilmyHtmlParser`; UI must not depend on HTML selectors.

## Audio model

Do not assume one audio file per film or per frame. Research each observed pattern and represent it explicitly. A frame may have:
- no audio;
- its own audio clip;
- a shared soundtrack with verified cue/timing metadata;
- a soundtrack with no reliable timing data.

Use an explicit audio strategy/type in the domain layer. Per-frame clips should advance with the associated frame and handle completion/error/replay. A shared soundtrack without cue points cannot be honestly synchronized to individual frames. Timed slideshow is a separate optional mode.

## Viewer state

Viewer state should include current frame index, frame count, playback state, control visibility, display mode, loading/error state and audio state. Input handling must work even when controls are hidden:
- keyboard: left/right arrows, space if appropriate;
- pointer: wheel and click/tap;
- touch: horizontal swipe; reveal controls by long press or top-edge swipe down;
- remote/TV: D-pad/enter/back where supported.

Avoid conflicts between tap-to-toggle and tap-to-advance; make gestures deterministic and configurable if needed.

## Display geometry
- FIT_4_3: preserve full image and ratio (Compose `ContentScale.Fit`).
- FILL_HEIGHT: scale to height, preserve ratio, crop horizontal overflow (custom sizing or crop).
- STRETCH: fill viewport bounds without preserving ratio (`ContentScale.FillBounds`).
- Side blur is a background treatment behind the frame, not a fourth scaling mode.

## Persistence and offline
Room stores metadata, favourites, viewing history, progress and bookmarks. Large media belongs in app-managed files/cache with a manifest and cleanup policy. Cache covers separately from full-resolution frames. Offline download is user-initiated, cancellable, resumable where practical, and reports storage use.

## UI
Compose + Material 3. Use adaptive layouts for phones/tablets/TV. Keep catalogue UI independent of source HTML. Theme preference is persisted.
