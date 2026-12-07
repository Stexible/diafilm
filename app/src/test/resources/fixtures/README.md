# HTML-фикстуры diafilmy.su

Сохранены с живого сайта **2026-12-04**; `category_all_page303.html` — **2026-12-07**. Обычный браузерный User-Agent.
Используются unit-тестами `DiafilmyHtmlParserTest`; тесты не ходят в сеть.

| Файл | URL | Размер | Что проверяем |
|------|-----|--------|----------------|
| `catalog_base_php.html` | `https://diafilmy.su/base.php` | 2,7 МБ | 6 351 строка таблицы, 17 колонок, поля фильма |
| `category_skazki_page1.html` | `https://diafilmy.su/diafilmy/skazki/` | 75 КБ | 21 карточка `.news`, обложки, категории |
| `category_voiced_page1.html` | `https://diafilmy.su/diafilmy/diafilmy_sound/` | 73 КБ | 18 озвученных карточек, `hasAudio = true` |
| `category_all_page303.html` | `https://diafilmy.su/diafilmy/page/303/` | 55 КБ | последняя страница: 9 карточек, текущая страница в `<span>` |
| `film_5_gorshok_kashi.html` | `https://diafilmy.su/5-gorshok-kashi.html` | 42 КБ | 34 кадра, аудио нет, метаданные, обложка |
| `film_7411_chudodejnoe_kolechko.html` | `https://diafilmy.su/7411-chudodejnoe-kolechko.html` | 56 КБ | 54 кадра, 48 MP3 в `alt`, категории |

## Правила обновления

1. Скачивать страницу целиком, без ручной правки HTML.
2. Не добавлять вымышленные строки/атрибуты: фикстура должна быть реальным
   ответом сайта.
3. Обновлять дату и URL в этой таблице при перезаписи файла.
4. Не сохранять cookies, токены и персональные данные.
5. После обновления прогнать `./gradlew testDebugUnitTest` и обновить
   ожидаемые значения в тестах, если сайт изменил разметку.
