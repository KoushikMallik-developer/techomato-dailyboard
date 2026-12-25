Kotlin + Compose Multiplatform app (no Material): `shared/` (app and tests), `android/`, `web/`. See README.md.

Before declaring a task done:

```bash
./gradlew :shared:jvmTest :android:assembleDebug :web:wasmJsBrowserDistribution
```
