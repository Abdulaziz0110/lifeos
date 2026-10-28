# LIFE OS — Personal Command Center

Oflayn Android ilova: pul (double-entry-lite), maosh va yo'lkira, qarzlar, vaqt (event sourcing), vazifalar va odatlar, formulalar, tezkor yozish (uz/ru/en), zaxira/tiklash, widget'lar. Internet ruxsati yo'q.

- Kotlin 2.1 · Jetpack Compose + Material 3 · Room · WorkManager · DataStore · Glance
- Modullar: `:app`, `:core:engine` (sof Kotlin, testlangan)
- `applicationId`: `uz.lifeos.app` · minSdk 26 · targetSdk 35

**Telefondan build:** [docs/PHONE_BUILD_GUIDE_UZ.md](docs/PHONE_BUILD_GUIDE_UZ.md)
**Holat (nima tekshirilgan / nima yo'q):** [docs/STATUS.md](docs/STATUS.md)

Lokal (kompyuterda): `./gradlew :core:engine:test :app:testDebugUnitTest :app:assembleDebug`

Matnlar: `tools/strings_source.py` → `python3 tools/gen_strings.py`. Traceability: `python3 tools/trace.py`.
