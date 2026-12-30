# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・検証済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: 3 adapter を `BodyProfilePipeline.evaluate()` へ直接接続、`ModelPartSourceRigAdapter.captureRoot` 抽出済み、`LionfishSourceRigAdapterTest` 4 件通過。Cataclysm 3.31 全 70 モデルは `HierarchicalModel`/`AdvancedEntityModel`/`ZombieModel`/`HumanoidModel` のみ（非 `HierarchicalModel` 人型なし）。**実機登録 25 体ログで `minecraft:frog`・`cataclysm:modern_remnant` の `EXTENDED_HUMANOID` 誤登録を確認**（`validateTopology` に直立比率チェックなし、後続調査・修正対象）。
  - **MULTIPART（M-01〜M-16R3 対応・診断限定、本番既定は `STRUCTURAL_MULTIPART` 拒否維持）**:
    - **M-14R**: Server に client `SkinnedMesh` ヒントがないため `evidence=PROXIMITY_ONLY_DIAGNOSTIC` 明示を維持。型単位の Bind 空間関節 AABB 包絡を `BridgeNetwork` で新規送信する案は単一 Mob 診断段階では費用対効果が見合わないため未実装（複数 Mob 一般化承認後に再評価）。
    - **M-15R**: `FollowState.lastNeutralTick` で厳密な連続 tick（`lastNeutralTick == nowTick - 1`）を強制し、`neutralStableTicks >= 2` 後にのみバインド。
    - **M-16R1〜R3**: ロールバックの Part 復元を個別 `try/catch` で隔離し `clearFollow(key)` を `finally` 化（R1）、一過性 `HOLD_STABILIZING` 中は `pausedByHold` で追従を一時停止（R2）、`TrackKey` の `identityHashCode(level)` を衝突なし単調増加 `levelToken` へ置換（R3）。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 1m 13s`**。
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 36s`**（前ターン確認、今回変更は Forge bridge・probe のみ）。
  - **Forge 1.20.1 実戦検証プローブ（`-PefpiCombatProbe=true`, `.efpi-local/forge-combat-mp-20261230-112047-408`）**:
    - `FOLLOW BOUND (evidence=PROXIMITY_ONLY_DIAGNOSTIC) mapped=1 unmapped=0 neutralTicks=2`、`GUARD_BREAK_10`/`GUARD_BREAK_25`/`EXECUTION_30` すべて **`dist=0.758m`**。
    - **M-16R2 実観測**: `CLIENT tick=199` で `POST_ATTACH_HOLD ... decision=HOLD_STABILIZING; follow paused until stable`。
    - **`MID_EXEC_DEATH`**: `EXECUTION_30`（`executing=true prot=true`）で `mob.kill()` → Server `tick=228`・Client `tick=227` 双方 `QUARANTINED`、`POST_DEATH prot=false posture=null`、`clientClearedAfterDeath=true`。
    - **`DPS_CAP_QUANT`（`19.0f`/20 tick 間隔×5 打）**: `#1 hpLoss=7.209/post=0.4071`、`#2〜#5 hpLoss=14.323/post=0.8914`、平均 `12.900`/`0.7945`。`hitsToKill=46.511 < hitsToBreak=60.971`（`canBreakBeforeDeathVanillaHit=false`）となり、現行 `dpsCap`・実 HP 差分契約下では vanilla fallback 打撃で枯渇前に死亡することを定量確認（計算契約無断変更なし）。
- **未確認・次の作業**:
  1. `minecraft:frog` / `cataclysm:modern_remnant` の Bind 座標を実測し、既存正例 23 体を壊さない最小の直立比率ガードを設計・検証。
  2. 実 Epic Fight 武器の `IMPACT`/Parry 経路での体幹減少測定。
  3. 途中参加/再接続/Chunk 再読込、専用 Server、NeoForge 実機展開、固定 HEAD 両 loader FULL CI。
  4. 一般 Multipart 本番許可、他実 multipart MOD 検証（方針上当面延期）、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
