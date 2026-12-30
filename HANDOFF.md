# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・実処理経路接続済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: `ModelPartHumanoidMeshAdapter.analyseAndBake` / `GeckoResolvedHumanoidRig.resolve` / `LionfishHumanoidMeshAdapter.analyseAndBake` の 3 箇所すべてを `BodyProfilePipeline.evaluate()` へ直接接続（二重解析なし・Forge/NeoForge 双方で自動反映）。`BodyProfilePipeline.uniqueBackend` も両 loader で共有。`LionfishSourceRigAdapter.capture` は到達可能ルート収集を維持。
  - **MULTIPART**: `MultipartParentPolicy` の監査 4 指摘解消済み（既定 `HOLD_PRODUCTION_DISABLED`）。実ダメージ経路監査の結果、`Netherite_Monstrosity_Part` は非Livingのため `LivingAttackEvent`/`LivingDamageEvent` が発火せず、`CommonEvents`/`PostureManager` では Part 転送による重複 Posture 計算が起きないため `DamageForwardingGuard` の本番強制接続は不要と確定。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 51s`**（`--offline --no-daemon`）。
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 37s`**（`--offline --no-daemon`）。
  - **隔離 Forge 1.20.1 実 Client 取得**（`tools/base/run_forge.ps1 -Mods .efpi-local\mods`, `.efpi-local/forge-base-20261230-094417-555`）: **`BUILD SUCCESSFUL in 2m 20s`**。既存 9 体（`zombie`, `skeleton`, `enderman`, `iron_golem`, `spider`, `ignis`, `maledictus`, `scylla`, `coral_golem`）すべて `guard_break`/`execution`/`assassination` 取得成功。`netherite_monstrosity` は `multipartServerEarly`（head Y=60.0 未初期化）→ 後続 `multipartServer`/`multipartClientEarly`/`multipartClient` 両側 `[-0.8, 2.4, 0.85, 0.8, 4.9, 2.45]` 一致・本番安全保留を確認。
- **未確認・残課題**:
  - 固定 HEAD の両 loader FULL CI。
  - `Netherite Monstrosity` 診断 opt-in 下での実戦 3 動作再生・EF 描画と Part AABB の追従誤差実測・1.5 倍ダメージ転送/無効化条件・専用 Server 同期・終了/死亡/復帰。
  - 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
