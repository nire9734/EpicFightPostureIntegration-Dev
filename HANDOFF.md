# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・検証済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: 3 adapter を `BodyProfilePipeline.evaluate()` へ直接接続。`ModelPartSourceRigAdapter.captureRoot(ModelPart, SkeletonKey)` 抽出済み（Renderer 探索側は非 `HierarchicalModel` の安全な Root 取得契約未確定のため `HierarchicalModel` 限定維持）。`LionfishSourceRigAdapterTest` 4 件で非有限値・循環・共有子・null・空名フォールバック・分離ルートを検証済み。
  - **MULTIPART（M-01〜M-16 対応・診断限定、本番既定は `STRUCTURAL_MULTIPART` 拒否維持）**:
    - **M-13**: 特殊状態開始時の古いワールド座標復元を廃止し、終了/中断/死亡/隔離時は停止のみで最新 native `tick()` を優先。
    - **M-14**: Server に client `SkinnedMesh` 所有権ヒントがない点を明示（`evidence=PROXIMITY_ONLY_DIAGNOSTIC`）。
    - **M-15**: 中立基準姿勢（`|xRot|<=5°`, `|head-body|<=10°`, horiz speed²`<=0.01`, 2連続tick安定）確認後にのみバインド。
    - **M-16**: `identityHashCode` 依存を `WeakHashMap`+`AtomicLong` 単調トークンへ置換、複数 Part 更新途中の例外時は同 tick 原子的ロールバック。M-09 の `ADMITTED_ENTITIES` も `WeakReference<Mob>` で実体一致・生存・未削除を再検証。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 48s`**（`LionfishSourceRigAdapterTest`・`MultipartJointBinderTest`・`ForgeExistingPatchRefreshTest` 含む）。
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 36s`**（前ターン確認、今回変更は Forge テスト・bridge のみ）。
  - **Forge 1.20.1 実戦検証プローブ（`-PefpiCombatProbe=true`, `.efpi-local/forge-combat-mp-20261230-111228-403`）**:
    - Server/Client 双方 `FOLLOW BOUND (evidence=PROXIMITY_ONLY_DIAGNOSTIC) mapped=1 unmapped=0 neutralTicks=2`。`GUARD_BREAK_10` / `GUARD_BREAK_25` / `EXECUTION_30` すべて **`dist=0.758m`**。死亡時は `partOffset=(0.04, 3.65, -1.80) d=4.07` で native 復帰確認。
    - 通常処刑（M-09 実体照合）`tryExecuteStarted=true`, `execDurationTicks=128`, `execEndedCleanly=true`。M-08 初期 HUD `48.44/48.44`、`1.644` 比率、無敵ブロック、暗殺ボス規則維持、死亡復帰成立。
    - 自然体幹枯渇（100 打 × 25.0f / 2 tick 間隔）は Cataclysm `dpsCap=20.0` で `41.68/48.44` 未達（`debugBreak` フォールバック）。
- **未確認・必要な追加素材・次の作業**:
  1. 他実 multipart MOD がローカル未導入のため、多 Part・非人型・別倍率検証には 1.20.1 対応別 MOD（例: Ice and Fire / Bosses of Mass Destruction / Twilight Forest 等）の導入が必要（合成検証と区別）。
  2. Server 側へのメッシュ/Skin Weight 由来の Part 所有権ヒント連携（設計要）、非 `HierarchicalModel` 向け安全 Root 取得契約。
  3. `dpsCap` 下の通常戦闘体幹枯渇、処刑途中の異常隔離、途中参加/再接続/Chunk 再読込、専用 Server、NeoForge 実機、固定 HEAD 両 loader FULL CI。
  4. 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
