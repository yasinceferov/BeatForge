# BeatForge Studio — мобильная DAW (Kotlin + Jetpack Compose)

## Сборка через GitHub Actions (из Termux)
```bash
pkg install git unzip
unzip BeatForge.zip && cd BeatForge
git init && git add . && git commit -m "BeatForge Studio"
git branch -M main
git remote add origin https://github.com/<ваш_логин>/BeatForge.git
git push -u origin main
```
Откройте вкладку **Actions** → «Build Debug APK» → артефакт **BeatForge-debug-apk** (zip с `app-debug.apk`).
Workflow сам ставит JDK 17, Android SDK и Gradle 8.9 — gradle wrapper в репозитории не нужен.

## Локальная сборка (ПК с Android SDK)
`gradle :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`

## Структура
- `audio/` — AudioTrack-движок (MODE_STREAM, 44.1 кГц, 16-bit stereo, поток URGENT_AUDIO), MixRenderer (сэмпл-точный секвенсор, микшер, delay/reverb/LPF, soft-clip), синтез ударных, полифонический синт с ADSR, MediaExtractor+MediaCodec декодер, запись с микрофона, WAV-экспорт через MediaStore.
- `model/` — модель проекта, JSON-сериализация, 2 демо-проекта.
- `data/` — хранение проектов и пресетов.
- `ui/` — транспорт, плейлист, пиано-ролл/драм-секвенсор, рэк с крутилками, браузер звуков.
