# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・検証済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: 3 adapter を `BodyProfilePipeline.evaluate()` へ直接接続。`ModelPartSourceRigAdapter.captureRoot(ModelPart, SkeletonKey)` 抽出により非 `HierarchicalModel` 拡張の入口を整備。`LionfishSourceRigAdapter` に非有限 bind 値拒否を追加。
  - **MULTIPART（M-01〜M-12 対応・診断限定、本番既定は `STRUCTURAL_MULTIPART` 拒否維持）**:
    - **M-09**: `ExecutionRange.diagnosticMultipartAdmitted`（fail-closed）へ `ForgeMultipartParentBridge.isDiagnosticExecutionPlacementAllowed` を接続（`ADMITTED`・非 `QUARANTINED`・`OWNED`・`LightweightHumanoidPatch` のみ）。
    - **M-10/M-11/M-12**: `MultipartJointBinder` に `meshOwnerHints` 検証、SO(3) 回転行列検証（`ORTHO_EPSILON=5.0E-3`: EF `Tool_R`/`Tool_L` float32 `0.9988` 対応）、重複関節 ID 拒否、`(partEntityId, instanceToken)`、`skeletonGeneration` を実装。`MultipartJointBinderTest` を実不変条件 5 テストへ置換。
    - **診断限定 post-tick Part 追従**: `-Defpi.diagnosticMultipartFollow=true` 限定、`CommonEvents.onLevelTickEnd`（native `tick()` 後）で剛体フレーム追従し、終了/死亡/隔離/再生成時に保存済み native 座標へ復帰。
- **ローカル検証済み**:
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 36s`**（`MultipartJointBinderTest` 含む）。
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 56s`**（`MultipartJointBinderTest`・`ForgeExistingPatchRefreshTest` 含む）。
  - **Forge 1.20.1 実戦検証プローブ（`-PefpiCombatProbe=true`, `.efpi-local/forge-combat-mp-20261230-105811-743`）**:
    - **post-tick Part 追従成立**: `part#4->joint#9(Head)` で **`GUARD_BREAK_10`（Server/Client）・`GUARD_BREAK_25`（追従前 `3.549m`）・`EXECUTION_30`（追従前 `2.619m`/`2.960m`）すべて `dist=0.758m`（Bind オフセット完全一致）**。
    - **通常処刑（M-09）・同期・復帰**: `diagPlacement=true`, `tryExecuteStarted=true`, `execDurationTicks=128`, `execEndedCleanly=true`。M-08 初期 HUD `48.44/48.44`、`1.644` 比率、無敵ブロック、暗殺ボス規則維持、死亡復帰成立。
    - 自然体幹枯渇（100 打 × 25.0f / 2 tick 間隔）は Cataclysm `dpsCap=20.0` で `41.68/48.44` 未達（`debugBreak` フォールバック）。
- **未確認・次の作業**:
  1. 実 multipart MOD はローカルで Cataclysm 3.31 のみ（他実 MOD 検証未実施・合成検証と区別）。
  2. `dpsCap` 下の通常戦闘体幹枯渇、処刑途中の異常隔離、Lionfish 異常系単体テスト追加、途中参加/再接続/Chunk 再読込、専用 Server、NeoForge 実機展開、固定 HEAD 両 loader FULL CI。
  3. 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
