# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・接続済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: `ModelPartHumanoidMeshAdapter` / `GeckoResolvedHumanoidRig` / `LionfishHumanoidMeshAdapter` の 3 箇所すべてを `BodyProfilePipeline.evaluate()` へ直接接続（二重解析なし・`defaultPipeline()` 追加・`uniqueBackend` を両 loader で共有）。`LionfishSourceRigAdapter.capture` は到達可能ルート収集を維持。`ModelPart` 取得は現行 `HierarchicalModel` の公開 `root()` 限定。
  - **MULTIPART**: `MultipartParentObserver`（`(levelKey, parentUuid, generation)` 単位の連続安定 tick 観測・Leave/Stop 自動破棄）と Forge `ForgeMultipartParentBridge`（`-Defpi.diagnosticMultipartParent=true` 限定、`VanillaHumanoidCompat.canPreparePatch` 接続）を実装。**本番既定は無変更で `STRUCTURAL_MULTIPART` を拒否。** `DamageForwardingGuard` は重複非発生のため本番未接続。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 55s`**（`--offline --no-daemon`）。
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 41s`**（`--offline --no-daemon`、`MultipartParentObserverTest` 含む）。
  - **隔離 Forge 1.20.1 実 Client 取得**（`d3f4b48` 時点, `.efpi-local/forge-base-20261230-094417-555`）: 既存 9 体すべて 3 動作の診断用資産取得成功（**注意: 資産取得成功 ≠ 実戦適格性・実戦再生。`minecraft:spider` 暗殺は従来どおり診断のみ・非対応**）。`netherite_monstrosity` は初期 tick Y=60.0 未初期化→後続両側 `[-0.8, 2.4, 0.85, 0.8, 4.9, 2.45]` 一致・本番保留を確認。
- **未確認・残課題**:
  - 固定 HEAD の両 loader FULL CI。
  - `-Defpi.diagnosticMultipartParent=true` + 登録後リフレッシュ経路での `Netherite Monstrosity` 親個体実戦検証（Postureバー・体幹ダメージ・3 動作実再生・Part AABB と EF 描画位置差の実測・1.5 倍転送/無効化条件・重複有無・専用 Server 同期・終了/死亡/復帰）。
  - 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
