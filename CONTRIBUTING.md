# Contributing & Branching Workflow

## 1. Branch Strategy

```mermaid
flowchart LR
    MAIN["main (Stable Release)"] --> DEV["develop (Integration)"]
    DEV --> F1["feature/mesh-enhancements"]
    DEV --> F2["feature/ui-polish"]
    F1 -->|"PR + Tests Pass"| DEV
    F2 -->|"PR + Tests Pass"| DEV
    DEV -->|"Milestone PR"| MAIN
```

- **`main`:** Reviewed integration branch. A passing build does not by itself prove BLE behavior on physical phones; record device verification separately.
- **`develop`:** Integration branch where team PRs are merged and tested together.
- **`feature/<topic>`:** Individual feature branches created from `develop`.

---

## 2. Module Ownership & Architectural Rules

1. **Keep `:core:protocol` and `:core:mesh` 100% Android-free** — never import `android.*` inside those two modules.
2. **UI modules (`:feature:*`) must never import `android.bluetooth.*` or Room `@Dao`s directly** — always go through `:core:domain` (`CampusMeshRepository` / `MeshSessionController`).
3. **Always run tests before opening a PR:**
   ```bash
   ./gradlew test :app:assembleDebug -x :app:stripDebugDebugSymbols
   ```
4. **Never commit secrets, `local.properties`, or generated `build/` directories.** Publish a demo APK as a versioned GitHub Release asset; label debug-signed builds clearly and do not present them as production-signed releases.
