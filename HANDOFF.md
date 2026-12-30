# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・検証済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: 3 adapter すべて `BodyProfilePipeline.evaluate()` へ直接接続。`LionfishSourceRigAdapter.capture` 到達可能ルート収集。
  - **MULTIPART（M-01〜M-08・汎用処刑表面配置・汎用バインダ、診断限定・本番既定は `STRUCTURAL_MULTIPART` 拒否維持）**:
    - `ExecutionRange.usesDiagnosticMultipartPlacement`（`-Defpi.diagnosticMultipartParent=true` 限定・カスタムアンカーなし・CE 組み込み Type のみ）で `ExecutionRangePolicy.longitudinalOffset` を再利用。地形・衝突（対象自身含む）・移動上限 `8.0` 維持。
    - `MultipartJointBinder`（`common`・Mob ID/Part 名/固定フォールバックなし）＋ `MultipartJointBinderTest`（合成 5 テスト・両 loader 明示登録）。実 Part 上書き追従は未接続（診断計測のみ）。
- **ローカル検証済み**:
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 41s`**（`MultipartJointBinderTest` 含む）。
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 56s`**（`MultipartJointBinderTest`・`ForgeExistingPatchRefreshTest` 含む）。
  - **Forge 1.20.1 実戦検証プローブ（`-PefpiCombatProbe=true`, `.efpi-local/forge-combat-mp-20261230-104057-207`）**:
    - 両側装着、Client 装着前に初期 HUD `48.44/48.44` 同期成立、`1.644` 比率（1.5 倍転送・装甲含む）、Posture 非重複、`getAttackState()==4` ブロック、`canAssassinate=false`/`tryAssassinate=false`。
    - 自然体幹枯渇（100 打 × 25.0f / 2 tick 間隔）は Cataclysm `dpsCap=20.0` のため `41.68/48.44` で未達（`debugBreak` へフォールバック）。
    - **通常処刑の実発動・完走成立**: `rawOffset=(1.35,0,0)`（`null`）→ `adjOffset=(2.55,0,0)`（`valid`）→ **`tryExecuteStarted=true`**、両側 `protection=true`、`execDurationTicks=128` で **`execEndedCleanly=true`（`executing=false`, `prot=false`）**。
    - `MultipartJointBinder` 実機読取専用マッチ: `part#4->joint#9(Head) d=0.758`, `unmapped=0`。GB tick 25 で追従目標 `(9.53,-59.15,3.00)`（native 乖離 `2.629m`）。
    - 死亡復帰: `POST_DEATH prot=false posture=null`、`clientClearedAfterDeath=true`。
- **未確認・次の作業**:
  1. 実 MOD はローカル環境で Cataclysm 3.31 のみ（他実 multipart MOD 検証未実施・合成検証と区別）。
  2. `dpsCap` 下の通常戦闘による体幹枯渇、処刑途中の異常隔離、実 Part 座標追従の診断限定接続要否、途中参加/再接続/Chunk 再読込、専用 Server、NeoForge 実機、固定 HEAD 両 loader FULL CI。
  3. 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
