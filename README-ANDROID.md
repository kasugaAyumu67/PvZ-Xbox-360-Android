# Plants vs. Zombies: Console Edition, Android

Port a Android de la recompilación de PvZ (ReXGlue v0.10.0): APK arm64 para GPUs Mali, controles táctiles y
compilación por GitHub Actions.

- Documentación completa, decisiones y riesgos: [docs/ANDROID-PORT.md](docs/ANDROID-PORT.md)
- Workflow: [.github/workflows/android.yml](.github/workflows/android.yml)
- App (Kotlin): [android-app/](android-app/)
- Build nativo: [native-android/](native-android/) (parches del SDK en `native-android/sdk-patches/`)

Requiere tu propia copia del juego (XBLA o `.iso`). Este repo no incluye datos del juego.

El build de escritorio (`Start.bat`, `build.bat`) no cambia.
