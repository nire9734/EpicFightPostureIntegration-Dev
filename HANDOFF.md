# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・検証済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **MULTIPART 共通化・根拠分類・NeoForge 展開・本番候補ゲート**:
    - `MultipartRuntimeController`（`common`）を抽出し、Forge（`ForgeMultipartParentBridge`）・NeoForge（`NeoForgeMultipartParentBridge`）で完全共有。
    - `BindingEvidence` 3段階分類（`MESH_HINT_VERIFIED` / `GEOMETRY_ANATOMY_VERIFIED` / `PROXIMITY_ONLY_DIAGNOSTIC`）を実装。`AdmissionMode.PRODUCTION` では `PROXIMITY_ONLY_DIAGNOSTIC` による Part 追従を拒否。新規ネットパケットは費用対効果から見送り、`GEOMETRY_ANATOMY_VERIFIED` を Server 側本番候補根拠として採用（詳細分析は [COMPATIBILITY](docs/COMPATIBILITY.md)）。
    - 本番候補フラグ `efpi.enableMultipartProductionCandidate`（既定 **`false`**）と診断フラグ `efpi.diagnosticMultipartParent` を分離。既定 JAR は `STRUCTURAL_MULTIPART` 拒否維持。
    - NeoForge 1.21.1 へ全接続完了（`NeoForgeExistingPatchRefresh.refreshSingle`、`NeoForgePostureSync.syncInitialNow`、`NeoForgeAutoCompatibility`、`NeoForgePostureServerEvents`、`NeoForgePostureClientEvents`、`NeoForgeExecutionRangeMixin`、`neoforge-1.21.1/build.gradle`）。
  - **ARCH / DETECT**:
    - 3 adapter を `BodyProfilePipeline.evaluate()` へ直接接続、`ModelPartSourceRigAdapter.captureRoot` / **`captureNamedRoots`** 抽出済み（`ModelPartSourceRigAdapterTest` 2 件・`LionfishSourceRigAdapterTest` 4 件通過）。
    - 直立肩-腰比率ガードにより Forge 実機 `stage=REGISTERED` **25 → 23**（誤登録 `minecraft:frog`・`cataclysm:modern_remnant` のみ除外、退行ゼロ）。Cataclysm 3.31 全 70 モデルは `HierarchicalModel`/`AdvancedEntityModel`/`ZombieModel`/`HumanoidModel` のみ。
- **ローカルビルド・検証済み**:
  - **Forge 1.20.1 / Java 17**: `gradlew build` **`BUILD SUCCESSFUL in 1m 6s`**（全 JUnit・`checkHumanoidCoreDependencies`・`reobfJar`）。
    - 検証用 JAR: `forge-1.20.1/build/libs/epicfight-posture-integration-forge-1.20.1-3.4.1.jar`（3411.3 KB）
  - **NeoForge 1.21.1 / Java 21**: `gradlew build` **`BUILD SUCCESSFUL in 47s`**（全 JUnit 含む）。
    - 検証用 JAR: `neoforge-1.21.1/build/libs/epicfight-posture-integration-neoforge-1.21.1-3.4.1.jar`（2273.1 KB）
  - **Forge 実機 PRODUCTION 候補プローブ（`forge-prod-cand-20261230-120407-216`, `-Defpi.enableMultipartProductionCandidate=true`・診断フラグなし）**: `EXIT=0`、`ACCEPTED_COUNT=23`、両側 `ALLOWED_PRODUCTION` → `ATTACHED live patch mode=PRODUCTION` → **`FOLLOW BOUND (evidence=GEOMETRY_ANATOMY_VERIFIED)`**、`GUARD_BREAK_10`/`25`/`EXECUTION_30` **`dist=0.76m`**、`diagPlacement=true`、`tryExecuteStarted=true`、`partVsBodyHpRatio=1.644`、`invulnState4Blocked=true`、`canAssassinate=false`、`MID_EXEC_DEATH` 両側 `QUARANTINED` & `POST_DEATH prot=false posture=null`、`clientSawPristineHud=true`、`clientClearedAfterDeath=true`。
- **手動実機検証待ち・未確認事項**:
  1. 手動実機検証（実 EF 武器・`IMPACT`/Parry 体幹減少、自然ブレイク/処刑、見た目当たり判定一致、操作感、`frog`/`modern_remnant` 非対応確認）。
  2. 途中参加/再接続/Chunk 再読込、Dedicated Server、NeoForge 実 multipart MOD 実機検証（NeoForge 1.21.1 対応 Cataclysm 等がローカル未導入）、固定 HEAD 両 loader FULL CI。
  3. 一般 Multipart 既定有効化の確定、他実 multipart MOD 検証、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
