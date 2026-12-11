# Shizuku API 13.1.5

These jars are build-time caches, not source:

- `api.jar` — `dev.rikka.shizuku:api:13.1.5` (`classes.jar`)
- `provider.jar` — `dev.rikka.shizuku:provider:13.1.5` (`classes.jar`)
- `aidl.jar` — `dev.rikka.shizuku:aidl:13.1.5` (`classes.jar`)
- `shared.jar` — `dev.rikka.shizuku:shared:13.1.5` (`classes.jar`)
- `annotation.jar` — `androidx.annotation:annotation:1.3.0`

Gradle fetches these from Maven Central / Google Maven. `build.ps1` downloads
and extracts them on first run. They are ignored by git.

Source: https://github.com/RikkaApps/Shizuku-API (MIT License).

The provider is declared manually in `AndroidManifest.xml` with the authority
`io.github.fontguard.shizuku`. If you change the applicationId, change that
authority too.

The app only uses Shizuku to run `settings put secure ...` as the shell user
when the user taps "Shizuku 一键开启". No Sui/root code is used.