# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・接続済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: `ModelPartHumanoidMeshAdapter` / `GeckoResolvedHumanoidRig` / `LionfishHumanoidMeshAdapter` を `BodyProfilePipeline.evaluate()` へ直接接続（二重解析なし・`defaultPipeline()`・両 loader で `uniqueBackend` 共有）。`LionfishSourceRigAdapter.capture` 到達可能ルート収集。`ModelPart` は現行 `HierarchicalModel` 公開 `root()` 限定。
  - **MULTIPART（M-01〜M-04 対応済み）**: `MultipartParentObserver`（厳密な連続 tick `tick == lastTick + 1`、`TrackKey(clientSide, levelGeneration, levelKey, parentUuid)`）＋ `ForgeExistingPatchRefresh.refreshSingle`（`resolveReflection()` 初期化済み）＋ `ForgeMultipartParentBridge`（`-Defpi.diagnosticMultipartParent=true` 限定・失敗時 `FAILED_ATTACH` ラッチ・Leave/Stop 破棄）を接続。**本番既定は無変更で `STRUCTURAL_MULTIPART` を拒否。** `DamageForwardingGuard` は重複非発生のため本番未接続。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 54s`**（`--offline --no-daemon`）。
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 37s`**（`--offline --no-daemon`）。
  - **隔離 Forge 1.20.1 実 Client 診断（`-PefpiDiagnosticMultipart=true`, `.efpi-local/forge-diag-mp-20261230-095803-883`）**:
    - 親個体 `cataclysm:netherite_monstrosity`: `REJECT_NO_PARTS`（tick 114）→ `REJECT_OUT_OF_RANGE_OFFSET`（tick 115, Y=60.0）→ `HOLD_STABILIZING`（1/2）→ `ALLOWED_DIAGNOSTIC_ONLY`（2/2）。Client/Server 完全分離動作を確認。
    - 子 Part `Netherite_Monstrosity_Part`: **`NOT_LIVING allowed=false`** で確実に拒否。
    - **発見した具体的阻害要因**: `refreshSingle` → `LivingEntityPatch.onJoinWorld` が **`IllegalArgumentException: Can't find attribute epicfight:weight`** を送出し、atomic rollback で安全に復帰。
    - 既存 9 体: `guard_break`/`execution`/`assassination` 診断用資産取得維持（`minecraft:spider` 暗殺は診断のみ・非対応）。
- **未確認・次の作業**:
  1. `cataclysm:netherite_monstrosity` に対する **`epicfight:weight` 属性の供給経路確認**（Epic Fight の `EntityAttributeModificationEvent` と EFPI 登録タイミングの照合）。これが解消されれば診断 opt-in 下での実 Patch 装着・Posture バー・3 動作実再生・Part AABB と EF 描画位置差の実測へ進む。
  2. 固定 HEAD の両 loader FULL CI、NeoForge 側展開、専用 Server 検証。
  3. 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
