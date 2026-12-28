# SONIC MANIFOLD AI

**Карманная научная акустическая лаборатория для Android** (Kotlin · Jetpack Compose · OpenGL ES 2.0 · Room).

Программа записывает звук с микрофона (или открывает файлы WAV/MP3/M4A/FLAC) и в реальном времени превращает его в точный спектр частот, спектрограмму, MFCC-векторы, интерактивную 3D-карту (PCA + k-Means++) и математическую модель, которую можно сохранить в архив или экспортировать в `.txt`, `.json` (с повторным импортом), `.py` (NumPy) и `.csv`. Все расчёты выполняются **100% локально на устройстве**.

## Скриншоты (визуальный обзор модулей)

> *Иллюстративные превью-макеты всех четырёх экранов приложения из `docs/screenshots/`:*

| Spectrum Lab | Manifold 3D | Live Analysis | Experiments |
|:---:|:---:|:---:|:---:|
| ![Spectrum Lab](docs/screenshots/01_spectrum_lab.jpg) | ![Manifold 3D](docs/screenshots/02_manifold_3d.jpg) | ![Live Analysis](docs/screenshots/03_live_analysis.jpg) | ![Experiments](docs/screenshots/04_experiments.jpg) |

## Основные разделы
- **Spectrum Lab:** FFT-спектр, заморозка, эталонная кривая A/B, водопад спектрограммы, осциллограф, MFCC, dBA/dBC SPL, Pitch F0 (YIN), Flatness, Rolloff 85, Crest Factor.
- **Manifold 3D:** интерактивная 3D-сцена OpenGL ES 2.0 с орбитой/зумом, кластеризацией k-Means++ и инспектором событий.
- **Live Analysis:** запись `AudioRecord`, временные метки, захват шумового пола, калибровка SPL, гейт и генератор тестовых сигналов (`SINE`, `SWEEP`, `PINK`, `WHITE`).
- **Experiments:** локальная база Room, повторный импорт `.json`-моделей, парное сравнение записей (`Cosine Sim`, `MFCC Dist`, `Freq Ratio`).

## Документация и тесты
- **Полная документация:** [DOCUMENTATION.md](DOCUMENTATION.md)
- **Запуск тестов:** `./gradlew :app:testDebugUnitTest` (`12/12 passed`)
