# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・検証済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**:
    - 3 adapter を `BodyProfilePipeline.evaluate()` へ直接接続、`ModelPartSourceRigAdapter.captureRoot` 抽出済み、`LionfishSourceRigAdapterTest` 4 件通過。Cataclysm 3.31 全 70 モデルは `HierarchicalModel`/`AdvancedEntityModel`/`ZombieModel`/`HumanoidModel` のみ。
    - **直立肩-腰比率ガード実装・実機検証済み**: `RigProportionAudit` で実測（`frog`: `0.000`, `modern_remnant`: `-0.005`, 正常人型 23 体: `0.213〜0.530`）。`HumanoidSkeletonResolver.validateTopology` に `(avgShoulderY - avgHipY) >= max(EPSILON, bounds.height() * 0.05F)` を追加し、`HumanoidSkeletonResolverTest` 回帰 3 件・Forge 実機（`stage=REGISTERED` **25 → 23**、除外は `minecraft:frog`・`cataclysm:modern_remnant` のみ、退行ゼロ）を確認。
  - **MULTIPART（M-01〜M-16R3 対応・診断限定、本番既定は `STRUCTURAL_MULTIPART` 拒否維持）**:
    - M-14R 設計/費用対効果評価済み（`PROXIMITY_ONLY_DIAGNOSTIC` 明示維持、新規ネットパケット見送り）。M-15R 厳密連続 tick 中立確認、M-16R1〜R3 個別ロールバック隔離・`HOLD_STABILIZING` 一時停止・衝突なし `levelToken` 導入済み。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 1m 16s`**。
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 14s`**。
  - **Forge 1.20.1 実戦検証プローブ（`-PefpiCombatProbe=true`, `.efpi-local/forge-combat-mp-20261230-113115-436`）**: `EXIT=0`、`ACCEPTED_COUNT=23`（`frog` / `modern_remnant` のみ除外）、`FOLLOW BOUND` / `MID_EXEC_DEATH`（両側 `QUARANTINED`、`POST_DEATH prot=false posture=null`）/ `DPS_CAP_QUANT`（`hitsToKill=46.511 < hitsToBreak=60.971`、`PostureBalance` 照合により `dpsCap` は比率不変で通常 `impact < 13.4` の直接打撃単独は仕様上枯渇前に死亡する設計と確定）を回帰確認。
- **未確認・次の作業**:
  1. 実 Epic Fight 武器の `IMPACT`/Parry 経路での体幹減少実測。
  2. 途中参加/再接続/Chunk 再読込、専用 Server、NeoForge 実機展開、固定 HEAD 両 loader FULL CI。
  3. 一般 Multipart 本番許可、他実 multipart MOD 検証（方針上当面延期）、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
