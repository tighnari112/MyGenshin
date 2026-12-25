# MyGenshin Generative UI Engine Architecture

> Status: Approved Architecture Blueprint (Rev 2 — incorporates unified ContentBlock messaging, reactive revision consistency, adaptive frame-rate scheduling, interactive Canvas protocol, strict A2UI v0.9 adapter separation, host-recorded provenance, dynamic PTC catalog discovery, centralized budgets, and tests-first from Phase G1).

---

## 1. Design Goal

Build a **general-purpose, native, reactive, extensible Generative UI Engine** on top of Jetpack Compose + Miuix `0.9.5-rc06` + QuickJS-NG `0.19.0`, rather than a hardcoded catalog of Genshin-only cards.

Core principles:
- **Native-first visual consistency**: L1–L3 render 100% natively in Compose + Miuix + `:core:ui` + `:core:designsystem` (honoring light/dark palettes, font family/weight preferences, squircle geometry, and guarded blur).
- **Capability Tiering (Route C — L1 to L4)**:
  - **L1**: Native Declarative Component Tree (generic primitives + verified domain presenters).
  - **L2**: Native Component Tree + Isolated QuickJS-NG Reactive UI Runtime (`State`, `Computed State`, `Data Binding`, `Events`, `Actions` — zero LLM round-trip).
  - **L3**: Native Compose `CanvasView` Dynamic Visualization (interactive vector drawing, transforms, data binding, template iteration).
  - **L4**: On-Demand Isolated WebView Artifact Sheet (zero inline WebViews in chat feed; single full-screen `OverlayBottomSheet` instance instantiated only when opened).
- **Zero hardcoded domain calculators**: Complex interactive tools such as a **Dynamic Damage Calculator** or **Substat ROI Simulator** MUST be composed dynamically from generic L1 controls + L2 reactive JS computation + L3 Canvas visualization.

---

## 2. Codebase Audit Baseline

Audited against repository `main`:
- **Message & Persistence** (`core/model/AiModels.kt`, `core/database/entity/AiEntities.kt`, `core/database/MyGenshinDatabase.kt` v6): previously persisted only `content: String` and `toolTracesJson`; UI cards (`gs-team`) were parsed at render time from Markdown fences (`AiTeamCardParser.kt`).
- **Streaming & PTC** (`app/data/AiChatRepositoryImpl.kt`, `app/data/GenshinPtcToolHost.kt`, `core/ptc/GsPtcBootstrap.kt`): `AiStreamEvent` lacked a structured UI envelope stream, and PTC had no side-channel UI emitter or dynamic catalog discovery.
- **QuickJS-NG Native Layer** (`core/ptc/src/main/cpp/ptc_jni.cpp`, `QuickJsPtcRuntime.kt`): `nativeEval` is one-shot ephemeral and binds privileged `__gs_host_call`; L2 requires a separate, zero-privilege persistent session JNI boundary with LRU VM pooling.
- **Assistant UI & Navigation** (`feature/assistant/AssistantScreen.kt`, `AssistantViewModel.kt`, `app/MainShell.kt`): lacked a centralized controlled `GenUiActionDispatcher` for navigation, verified writes, and explicit confirmation dialogs.
- **Offline WebView Baseline** (`feature/assistant/rich/RichVisualBlocks.kt`): `OfflineRichAssetWebViewClient` already demonstrates virtual-host offline interception (`https://rich.local/`), serving as the base for L4.

---

## 3. Unified ContentBlock Message Model

`AiChatMessage` is upgraded from a flat Markdown string to an **ordered, freely interleaved sequence of `AiContentBlock`s**:

```kotlin
sealed interface AiContentBlock {
    data class Markdown(val text: String) : AiContentBlock
    data class Reasoning(val text: String, val collapsedByDefault: Boolean = true) : AiContentBlock
    data class ToolCall(val traceId: String) : AiContentBlock
    data class ToolResult(val traceId: String, val summary: String, val isError: Boolean = false) : AiContentBlock
    data class SurfaceRef(val surfaceId: String) : AiContentBlock
    data class ArtifactRef(val artifactId: String, val title: String, val summary: String = "") : AiContentBlock
}
```

- **Backward compatibility**: `content: String` and `toolTraces: List<AiToolCallTrace>` are preserved on `AiChatMessage` for LLM history serialization and zero-loss migration of legacy messages (when `blocks` is empty on an old row, `AiMessageBlockMigrator` synthesizes `blocks` from `content` + `toolTraces`, compiling any legacy ```` ```gs-team ```` blocks via `LegacyTeamCardAdapter`).
- **Independent Surface Persistence** (Room `MIGRATION_6_7`):
  - `ai_chat_messages` adds `blocksJson: String NOT NULL DEFAULT '[]'`.
  - New table `ai_ui_surfaces`:
    - `surfaceId` (PK), `messageId` (indexed), `sessionId` (indexed), `catalogId`, `tier` (`L1|L2|L3|L4`), `componentsJson`, `initialDataModelJson`, `userDataModelJson`, `stateRevision`, `computedRevision`, `extensionMetaJson`, `provenanceJson`, `validationIssuesJson`, `orderIndex`, `updatedAtMillis`.
  - **Data Model is the single persistable state source**: `userDataModelJson` stores user-modified state (e.g., slider positions, toggle switches, selected tabs); implicit mutable JS closure state is forbidden from holding non-recoverable state.

---

## 4. A2UI v0.9 Compatibility & Protocol Adapter Layer

### 4.1 Strict Separation of Standard A2UI vs MyGenshin Extensions
Google's **A2UI v0.9** `server_to_client.json` enforces `"additionalProperties": false` on `createSurface`, `updateComponents`, `updateDataModel`, and `deleteSurface`.
Therefore, we build a dedicated **`A2uiProtocolAdapter`** layer:
- **Standard A2UI v0.9 Envelopes** (100% schema-compliant):
  - `createSurface`: `{ surfaceId, catalogId, theme?, sendDataModel? }`
  - `updateComponents`: `{ surfaceId, components: [{ id, component, ... }] }` (adjacency list, required `id = "root"`)
  - `updateDataModel`: `{ surfaceId, path, value }` (RFC 6901 JSON Pointer upsert/patch)
  - `deleteSurface`: `{ surfaceId }`
  - Client-to-host events: `action(name, surfaceId, sourceComponentId, timestamp, context)` & `error(code, surfaceId, path?, message)`.
  - `DynamicValue`: literal | `{ "path": "/..." }` (absolute root scope or relative child template scope) | `FunctionCall(call, args)`.
  - `ChildList`: static `ComponentId[]` OR template `{ "componentId": "...", "path": "/items" }`.
- **MyGenshin Extension Sidecar (`GenUiExtensionEnvelope`)**:
  - Carried as a distinct sibling/sidecar envelope (`extensionUpdate` or out-of-band `meta` argument in `gs.ui.emit(envelopes, meta)`), NEVER mutating strict A2UI v0.9 core objects.
  - Holds L2 reactive logic (`logicScript`, `computedDeps`, `handlers`), L4 artifact payloads, and host-recorded provenance.
  - If A2UI upgrades to v1.0 (`@path`, etc.), only `A2uiProtocolAdapter` changes — the internal engine (`GenUiSurfaceState`, reducer, renderer, runtime) remains untouched.

### 4.2 Dual Ingestion Pipeline
1. **Primary Channel — PTC `gs.ui.*`**:
   - `gs.ui.catalog.list(tier?)` — lists available component names, tier, and 1-line summary.
   - `gs.ui.catalog.describe(componentName)` — returns exact property schema, binding rules, and minimal example on demand (avoiding permanent system prompt bloat!).
   - `gs.ui.validate(payload)` — runs the exact host `GenUiValidationPipeline` inside PTC so scripts can self-check before emitting.
   - `gs.ui.emit(payload, extensions?)` — validates, attaches host-recorded provenance, immediately streams `AiStreamEvent.UiEnvelope` to the UI, and returns only a compact receipt (`{ ok, surfaceId, warnings }`) to the LLM.
2. **Fallback Channel — Markdown ```` ```gs-ui ```` / ```` ```a2ui ````**:
   - Incremental JSON / JSONL extractor converts fenced blocks into the exact same `GenUiEnvelope` pipeline.
   - Provenance is automatically tagged `MODEL_ASSUMED` unless backed by verified DB entity lookups.
3. **Legacy Compatibility — ```` ```gs-team ````**:
   - `LegacyTeamCardAdapter` compiles `gs-team` JSON into a standard `GenUiSurface` (`Card` + `GsTeamRoster` + `Button(write.save_team)`), unifying all historical and new messages.

---

## 5. Reactive State Consistency & Adaptive Scheduling (L2)

### 5.1 Revisioned State Consistency
Every Surface tracks:
- `stateRevision: Long` — monotonically incremented on every user input mutation (`Slider`, `TextField`, `Switch`, `ChoicePicker`, `Stepper`) or `updateDataModel` envelope.
- `computedRevision: Long` — revision of the `stateRevision` for which `/computed/**` was last successfully computed.
- **Latest-Wins Scheduling**: If user input advances `stateRevision` from `N` to `N+3` while `compute(N)` is still running in QuickJS, the stale result for `N` is **discarded** (`result.baseRevision < currentStateRevision`) and NEVER allowed to overwrite newer state.
- **Atomic Patch Commit**: Computed patches (`/computed/**` or handler patches) are validated as a batch (size, path count, numeric sanity) and committed atomically to the immutable `JsonObject` Data Model inside a single `StateFlow` transaction.
- **Reserved Dependency Tracking**: Each computed block/binding may declare `dependencies: List<JsonPointer>` (e.g. `["/inputs/critRate", "/inputs/critDmg"]`) so future incremental dirty-path evaluation skips unaffected derived subtrees.

### 5.2 Adaptive Frame-Rate Scheduling
Fixed `30 tick/s` caps are **not** used:
- **Native UI input**: Always responds at native display refresh rate (60 / 90 / 120 Hz) via immediate Kotlin `StateFlow` update.
- **Adaptive Compute Cadence**:
  - Reads device refresh interval `frameBudgetMs = 1000f / displayRefreshRate` (e.g., `8.3ms` @ 120Hz, `16.6ms` @ 60Hz).
  - Tracks Exponential Moving Average (`emaComputeMs`) of actual QuickJS execution time per surface:
    - Fast script (`emaComputeMs < 0.4 * frameBudgetMs`): runs immediately on next frame (1x refresh rate, true real-time).
    - Moderate script (`< 16ms`): coalesced to 1 frame / 16ms tail-edge (`conflate` + latest-wins).
    - Heavy script (`>= 16ms`): dynamically backs off to `ceil(emaComputeMs * 2.0)` ms (capped cleanly) to protect UI smoothness.
  - **`60ms` is strictly the safety hard-interrupt timeout ceiling**, not a target refresh rate.

---

## 6. Interactive Canvas Protocol (L3)

`CanvasView` is designed as a **general-purpose interactive 2D scene graph**, not a static display-only widget.

- **Core Drawing Primitives (implemented in G3)**:
  - `viewport: { width, height }`, `aspectRatio?`
  - Primitives: `path` (SVG path data), `line`, `rect`, `roundRect`, `circle`, `arc`, `polygon`, `text` (via Compose `TextMeasurer`)
  - Styling: `ThemeColor` tokens (`primary`, `onSurface`, `outline`, `error`, `element.pyro..geo`, `alpha`), `strokeWidth`, `dashPattern`, `gradient` (`linear` / `radial` with ThemeColor stops)
  - Transforms & Clipping: `transform { translateX, translateY, rotateDeg, scaleX, scaleY }`, `clip { rect | path }`
  - Dynamic Binding & Template Iteration: all numeric/text attributes accept `DynamicNumber` / `DynamicString`; `forEach { path, as }` repeats primitive groups over data arrays.
- **Interactive Protocol Fields (reserved in G1 schema, progressively activated in G3+)**:
  - `coordinateMapping`: `{ domainX: [min, max], domainY: [min, max], padding }` for data-space ↔ viewport-space mapping.
  - `hitTesting`: per-primitive `hitId`, `hitSlopDp`, `action` (dispatched via standard A2UI `action` with tapped point / datum index).
  - `pointerEvents`: `onTap`, `onDrag`, `onHover` bindings.
  - `panZoom`: `{ enabled, minScale, maxScale, bindViewportPath? }`.
  - `tooltip`: `{ targetPath, format }` native Miuix overlay popover on tap/scrub.
  - `animation`: `{ durationMs, easing }` for smooth state transitions when `/computed` updates.

---

## 7. Security Boundaries, Isolation & Host-Recorded Provenance

### 7.1 Runtime Isolation & Process Boundary Interface
- **QuickJS UI Runtime** (`QuickJsUiRuntime`) is strictly separated from `QuickJsPtcRuntime`: zero `__gs_host_call`, zero DB/network/cookie/API-key access, frozen globals only.
- **Explicit Security Note**: An in-process QuickJS `JSRuntime` provides language/memory/CPU sandboxing, **NOT OS-level process isolation**. All UI script execution goes through an abstract `GenUiScriptExecutor` interface (serialized over pure JSON/String payloads), allowing drop-in migration to an Android `android:isolatedProcess="true"` `Service` (Binder IPC) without touching engine callers.

### 7.2 Controlled Action Verification Chain
Every `GenUiActionRequest` dispatched to `AppGenUiActionDispatcher` MUST pass **all 5 checks**:
1. **Surface existence**: `surfaceId` exists in the active session's validated surfaces.
2. **Component & declaration binding**: `sourceComponentId` exists in that surface AND explicitly declares the requested action name.
3. **Action whitelist**: action name matches allowed namespace (`nav.*`, `chat.send_prompt`, `write.*`, `artifact.open`).
4. **Argument schema & entity validation**: parameters validated against expected types and Wiki entity records.
5. **Real user interaction provenance**: requires a one-time `UserInteractionToken` minted exclusively by Compose pointer/click/confirm callbacks — JS scripts, `compute()`, and stream envelopes can NEVER mint or forge a user interaction token.
6. **Mandatory Write Confirmation**: ALL `write.*` actions (`write.save_team`, `write.add_character_plan`, `write.add_weapon_plan`) open a Miuix `OverlayDialog` listing exact target entities and parameters; DB writes execute ONLY after explicit user confirmation.

### 7.3 L4 WebView Defense-in-Depth
- Static HTML keyword scanning is **auxiliary only**.
- Primary security enforcement is runtime-level:
  - Zero network access (`shouldInterceptRequest` serves only local virtual host `https://artifact.local/` and returns `403` for everything else).
  - Navigation locked (`shouldOverrideUrlLoading = true`).
  - Strict CSP header (`default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:;`).
  - `allowFileAccess = false`, `allowContentAccess = false`, `domStorageEnabled = false`, `databaseEnabled = false`, `mixedContentMode = NEVER_ALLOW`, `setJavaScriptCanOpenWindowsAutomatically(false)`.
  - Zero privileged `@JavascriptInterface` bridges (only height/close/read-only theme sync).

### 7.4 Host-Recorded Data Provenance
Provenance is **computed and recorded exclusively by the host runtime** (never trusted from LLM self-claims):
- `REAL_DB_DATA`: populated directly from verified local Room/Wiki/Box/Chronicle/Gacha queries in `GenshinPtcToolHost` with entities matching `WikiDao`.
- `DETERMINISTIC_COMPUTED`: output of `gs.calc.*` or L2 QuickJS UI Runtime — explicitly labeled **「沙盒试算（公式由脚本定义）」** (deterministic execution ≠ guaranteed game-accurate formula!).
- `MODEL_ASSUMED`: authored directly by the LLM (e.g. Markdown ```` ```gs-ui ```` or unverified parameters/entities) — labeled **「模型估算」**.
- Surfaces display a compact provenance badge reflecting the lowest/mixed trust level present, plus per-entity warnings if any character/weapon/artifact fails `WikiDao` verification.

---

## 8. Centralized Resource Budgets (`GenUiBudgetConfig`)

All limits live in a single immutable configuration object (`GenUiBudgetConfig`) tunable after on-device profiling:

| Resource | Default Budget | Enforcement Point |
|---|---|---|
| Raw components per surface | `100` | `GenUiValidator` |
| **Post-template-expansion rendered nodes** | `180` | `GenUiValidator` & `GenUiRenderer` (expanded count, not just raw count!) |
| Component tree max depth | `8` | `GenUiValidator` (DFS + cycle detection) |
| Surfaces per message | `6` | `GenUiIngestionPipeline` |
| Data Model JSON max bytes | `256 KB` | `SurfaceReducer` & Room persistence |
| Single Patch max bytes / ops | `32 KB` / `64 ops` | `SurfaceReducer` |
| Canvas primitives / Path commands | `240` / `128` | `GenUiValidator` & `GenUiCanvasRenderer` |
| L2 UI Runtime heap / stack | `6 MB` / `256 KB` | `QuickJsUiNative` |
| L2 init / tick hard timeout | `120 ms` / `60 ms` | `JS_SetInterruptHandler` |
| L2 live VM LRU pool size | `3` | `SurfaceSessionManager` |
| L2 circuit breaker threshold | `3` consecutive faults | `SurfaceSessionManager` (degrades to static snapshot) |
| L4 Artifact HTML max bytes | `128 KB` | `ArtifactValidator` |

---

## 9. Module Graph

```text
:core:model        Pure Kotlin protocol models (AiContentBlock, A2UI v0.9 AST, GenUiSurface,
                   GenUiBudgetConfig, GenUiProvenance, GenUiActionRequest, AiStreamEvent.UiEnvelope)
:core:ptc          QuickJS-NG 0.19.0 native runtime: QuickJsPtcRuntime (agent) + QuickJsUiRuntime (L2 UI, G2)
:core:genui        Generative UI Engine:
                   - protocol/    A2uiProtocolAdapter, JsonPointer (RFC 6901), SurfaceReducer, LegacyTeamCardAdapter
                   - catalog/     GenUiCatalogRegistry (list/describe/validate)
                   - validation/  GenUiValidator (cycles, depth, expanded-node budget, entity/number checks)
                   - state/       SurfaceStateStore (stateRevision/computedRevision, latest-wins, atomic patch)
                   - renderer/    Compose + Miuix + Gs* L1 renderer, L3 Canvas (G3), L4 ArtifactSheet (G4)
                   - action/      GenUiActionDispatcher, UserInteractionToken, WriteConfirmDialog
:core:database     AiUiSurfaceEntity, AiUiSurfaceDao, AiChatMessageEntity.blocksJson, MIGRATION_6_7
:app               AppGenUiActionDispatcher, GenshinPtcToolHost (gs.ui.*), AiChatRepositoryImpl
:feature:assistant AssistantScreen/ViewModel consuming :core:genui GenUiSurfaceHost & ContentBlock stream
```

---

## 10. Phased Implementation Plan & Tests-First Strategy

- **Phase G1 (Active)**:
  - Unified `AiContentBlock` model + `ai_ui_surfaces` Room table (`MIGRATION_6_7`).
  - `:core:genui` module: `A2uiProtocolAdapter` (v0.9 + extension separation), RFC 6901 `JsonPointer`, `SurfaceReducer`, revisioned `SurfaceStateStore` (`stateRevision`/`computedRevision`/latest-wins/atomic patch), `GenUiBudgetConfig`, `GenUiValidator` (cycles, depth, **post-template expanded nodes**, numeric sanity, Wiki entity verification), `GenUiCatalogRegistry` (`list`/`describe`/`validate`), `LegacyTeamCardAdapter`.
  - L1 Compose + Miuix + `Gs*` Renderer (layout, display, input controls, verified Genshin domain presenters) + `GenUiActionDispatcher` with 5-check verification + `OverlayDialog` write confirmation.
  - PTC `gs.ui.emit`, `gs.ui.catalog.list/describe`, `gs.ui.validate` + host-recorded provenance + Markdown ```` ```gs-ui ```` fallback + Assistant integration.
  - **G1 Tests**: A2UI v0.9 compatibility & strict schema tests, legacy message & `gs-team` migration tests, malicious component tree tests (cycles, depth bombs, template expansion bombs, oversized state), revision consistency & stale-patch rejection tests, lifecycle cleanup & action-verification tests.
- **Phase G2**: L2 Isolated QuickJS UI Runtime (`QuickJsUiNative` + `GenUiScriptExecutor` process-isolation seam), LRU VM pool, adaptive refresh-rate scheduler, circuit breaker, dynamic damage calculator E2E.
- **Phase G3**: L3 Native `GenUiCanvasRenderer` (primitives, transforms, gradients, clip, data binding, `forEach`, coordinate mapping, initial tap hit-testing/tooltip), substat ROI simulator & character build charts.
- **Phase G4**: L4 On-Demand Isolated WebView Artifact Sheet (`https://artifact.local/`, CSP, theme token injection, read-only data snapshot).
- **Phase G5**: Prompt/Skill catalog refinement, Catalog Debug Screen interactive GenUI showcase, on-device profiling on `PLZ110` & budget tuning.
