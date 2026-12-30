# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・検証済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: `ModelPartHumanoidMeshAdapter` / `GeckoResolvedHumanoidRig` / `LionfishHumanoidMeshAdapter` を `BodyProfilePipeline.evaluate()` へ直接接続（二重解析なし・`defaultPipeline()`・両 loader で `uniqueBackend` 共有）。`LionfishSourceRigAdapter.capture` 到達可能ルート収集。`ModelPart` は現行 `HierarchicalModel` 公開 `root()` 限定。
  - **MULTIPART（M-01〜M-08 修正済み・診断限定、本番既定は `STRUCTURAL_MULTIPART` 拒否維持）**:
    - **M-04R2**: 終端隔離時に既存機構で状態解除（Server: `PostureManager.forgetState(mob, true)`・`PostureSyncEvents.removeNow(mob)`・`ExecutionVictimProtection.onLeave(mob)`、Client: `ClientPostureStore.remove`・`ClientExecutionProtection.receive(..., false)`、両側: `stopPlaying(BIPED_COMMON_NEUTRALIZED)`）＋`PostureManager.isBlacklisted` で再突入阻止。`VanillaHumanoidCompat.isRegisteredSpider` により蜘蛛型 multipart 拡張を明示遮断。
    - **M-07R**: `LivingEntityPatch.onConstructed`/`onJoinWorld` バイトコード監査に基づき、`AttributeSnapshot.restore` で `supplier`・`WEIGHT` インスタンス/基底値・`dirtyAttributes` を非破壊復元（`ForgeExistingPatchRefreshTest` 3件で意図的失敗復元を検証済み）。
    - **M-08**: Server 動的装着直後に `PostureSyncEvents.syncInitialNow(mob)` を送信。`createSyncedEntityData` は `MixinLivingEntity` により無条件定義済みと確認。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 49s`**（`ForgeExistingPatchRefreshTest` 含む）。
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 16s`**（前ターン確認、`common`/Forge のみ今回変更）。
  - **Forge 1.20.1 実戦検証プローブ（`-PefpiCombatProbe=true`, `.efpi-local/forge-combat-mp-20261230-103116-851`）**:
    - `cataclysm:netherite_monstrosity` 両側装着、Client 装着前に初期 HUD `48.44/48.44` 同期成立。
    - `headPart` 被弾（`hpLoss=10.57`, `postureLoss=0.63`）vs 本体（`hpLoss=6.43`, `postureLoss=0.36`）比率 `1.644`、Posture 非重複、`getAttackState()==4` 無敵ブロック、`canAssassinate=false`/`tryAssassinate=false`（ボス規則維持）。
    - `debugBreak` → `SUCCESS`、両側 `broken=true`/`protection=true`/`overrideRender=true`。死亡時両側 `QUARANTINED` となり `prot=false`, `posture=null`, `clientClearedAfterDeath=true`。
    - 同一座標系の `Head` 関節 vs `headPart` AABB: Bind/Idle `0.758m`、GB tick 10 `0.566m`/`0.483m`、GB tick 25 **`deltaY=-2.506m`（`dist=2.629m`）**。
    - **処刑阻害の確定要因**: EF モード・全 7 前提成立下で **`ExecutionHandler.calculateExecutionPosition` が `null`**（`ExecutionRange.usesSurfaceDistance` の multipart 除外 × `BodyCollided=true`）。
- **未確認・判断待ち・次の作業**:
  1. 設計判断待ち: `Netherite Monstrosity` に対する CE `calculateExecutionPosition`（`BodyCollided=true`）と、GB 崩壊時の `headPart` 垂直乖離 `2.51m` の補正要否。
  2. 未実施: 実処刑アニメーション完走、途中参加/再接続/Chunk 再読込同期、専用 Server 検証、NeoForge 側への multipart 診断・属性契約展開、固定 HEAD の両 loader FULL CI。
  3. 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
