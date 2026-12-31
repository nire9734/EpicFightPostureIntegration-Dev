# HANDOFF — CONNECT.6b Posture 同期追加修正完了（C-09 / C-10 / C-11・ローカル検証済み・再監査待ち）

- 作業ブランチ: **`feature/animation-quality`**（前回監査 HEAD: `2552f68f69690b42b6c4046a3453efe46140f042` / `C-09・C-10` 修正前: `1b1b50be080fc555bfec4082e6aec36eba029e88` / `CONNECT.6` 検証基準コード: `3dc81b9dd0d6eba4f48d2ebe2fe4f11d3ad8cecb`）。
- 保全基準ブランチ: `feature/body-profile-compatibility`（未変更・コード `b214da24d9f45885f5192bc845e74b650ae01954` / FULL CI Run [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558) 全 3 ジョブ success）。
- **正式完了承認済み**: `ARCH` / `DETECT`（CI Run `52773480054`）・`MULTIPART`（code `b214da2`・FULL CI Run `52876084558`。**一般 Multipart 既定有効化は未承認・既定 `false` 維持**）。
- **プロトコル**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4`（変更なし）。BIND・RETARGET アルゴリズム、Mob 固有処理、既存安全性検査（`rigProof` / `EntityFollowGate`）は未変更。

## `CONNECT.6b` — 独立監査指摘（C-09 / C-10 / C-11）対応内容

### C-09（High）— 再同期後の未ダメージ HUD 誤消去
- **修正前失敗確認**: `forceResyncPristineSurvivesPeriodicTicksAndClearsOnRevocation_C09`（L231）および `syncInitialNowPristineSurvivesPeriodicTicks_C09`（L259）を先に追加し、Forge 実行で **`10 tests completed, 2 failed`** を確認済み。
- **修正**: [PostureSyncTracker.java](common/src/main/java/dev/nire9734/epicfightposture/PostureSyncTracker.java) の `Entry` を **3 状態分離**（`lastActive` / `lastPristine` / `primedPlayers`）し、`BroadcastKind`（`ACTIVE` / `PRISTINE`）を明示化（満タン値推定なし）。
  - `syncPeriodic(entity, activeSnapshot, stillEligible, sender)` は、未追跡個体（`entry == null`）では `stillEligible` を呼ばず即 return（追加負荷 0）。追跡済みかつ `activeSnapshot == null` の場合のみ遅延適格性確認（[PostureManager.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/PostureManager.java) `canKeepPristineHud` / [NeoForgePostureServerEvents.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/NeoForgePostureServerEvents.java) `canKeepPristineHud` — `observe()` 副作用なし・O(1)）を実行。
  - **適格かつ未ダメージ（`lastActive == null`）**: `lastPristine` / `primedPlayers` を誤消去せずパケット 0 件。
  - **非適格化（取消・報告更新・競合・隔離・ブラックリスト）**: `lastActive` / `lastPristine` / `primedPlayers` いずれであっても `present=false` で確実に消去。
  - `PRISTINE` 送信は既存の `ACTIVE` バーを上書きせず、`ACTIVE` が `null` に戻った場合は従来どおり消去。
  - [PostureSyncEvents.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/sync/PostureSyncEvents.java) / [NeoForgePostureSync.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/network/NeoForgePostureSync.java) の `syncInitialNow` / `resyncAfterApproval` も `BroadcastKind.ACTIVE` / `PRISTINE` を明示。

### C-10（Medium）— 本番呼出経路の共有化・追加検証
- **共通ヘルパー抽出（本番直接利用）**:
  - `PostureSyncTracker.withdrawnTargets(previous, current)`: [HumanoidDiscoveryServer.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/HumanoidDiscoveryServer.java) と [NeoForgeRendererDiscoveryServer.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/discovery/NeoForgeRendererDiscoveryServer.java) の **`revokeReport()` だけでなく `processReport()` / `acceptReport()`** でも呼出し、報告内容更新・種別/骨格競合による承認喪失時も即座に `removeWithdrawnTypes()` を実行。
  - `PostureSyncTracker.shouldResyncExistingPatch(...)`: [ForgeExistingPatchRefresh.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/ForgeExistingPatchRefresh.java) と [NeoForgeExistingPatchRefresh.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/compat/NeoForgeExistingPatchRefresh.java) 双方で直接呼出し、非所有・未初期化・隔離・延期中・`canUsePatch()==false` を一律抑止。
- **追加テスト（[PostureSyncTrackerTest.java](common/src/test/java/dev/nire9734/epicfightposture/PostureSyncTrackerTest.java) `8 → 14` 件）**:
  - C-09 2 件（`forceResyncTracking` / `syncInitialNow` の pristine が複数 `syncPeriodic(null)` を越えて維持され、非適格化/取消時に消去）
  - 未追跡個体の `stillEligible` 未呼出＋`PRISTINE` 非上書き＋`ACTIVE` 期限切れ消去
  - `shouldResyncExistingPatch` 全 7 ガード条件
  - `RendererDiscoveryStore`＋`RendererDiscoveryReportProcessor` を通した **報告更新・競合（`CONFLICT`）時の承認喪失→消去→部分取消による復帰→周期維持**
  - `Snapshot.REMOVAL`（`0,0,false,present=false`）と `ClientPostureStore.remove()` 整合確認（Forge `PostureSyncPacket.handle` / NeoForge `NeoForgePostureNetworking.receiveOnClient` はともに `present=false` で値無視・削除）
- **ヘッドレス JUnit の限界（未検証範囲の明示）**: `ServerLevel` / `EntityPatchProvider` / `AttachmentEntityPatchProvider` を伴う実 Minecraft ワールド上での `HumanoidDiscoveryServer`・`ForgeExistingPatchRefresh`・`NeoForgeExistingPatchRefresh`・`PostureSyncPacket` ワイヤ送受信のエンドツーエンド実行は、後続の手動実機再検証で確認する。

### C-11（Medium）— 周期同期の本番到達性
- **実 living tick 経路の確認**: Forge（[CommonEvents.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/CommonEvents.java#L71-L78)）・NeoForge（[NeoForgePostureServerEvents.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/NeoForgePostureServerEvents.java#L130-L137)）ともに、`ENGINE.tick()` が `true` の場合のみ `syncPeriodic()` を呼ぶ構造を確認。`ENGINE.tick()` が `false` となる未ダメージ `PRISTINE` 個体および再生完了（`isDisposable()`、[PostureEngine.java](common/src/main/java/dev/nire9734/epicfightposture/PostureEngine.java#L318-L324)）個体には、従来の周期適格性チェックが到達しなかった。
- **明示消去と周期確認の整理**: 発見取消・報告更新・競合時は `removeWithdrawnTypes()`、隔離時は `removeNow()` が即座に消去する。これに加え、非発見系の適格性喪失（設定ブラックリスト切替・Patch 消失/未初期化化等）を確実に回収するため、[PostureSyncTracker.java](common/src/main/java/dev/nire9734/epicfightposture/PostureSyncTracker.java) に `checkTrackedEligibility(entity, stillEligible, sender)` を追加し、両 loader の `else` 分岐から `SYNC_INTERVAL_TICKS` 周期で呼び出す（[PostureSyncEvents.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/sync/PostureSyncEvents.java) / [NeoForgePostureSync.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/network/NeoForgePostureSync.java)）。
- **契約整合・負荷**:
  - `canKeepPristineHud()`（Forge [PostureManager.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/PostureManager.java) / NeoForge [NeoForgePostureServerEvents.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/NeoForgePostureServerEvents.java)）を `ENGINE.snapshot(entity, true)` の読取専用 `PostureExecutionEligibility.evaluate(...)` 契約に整合（`observe()`・`MissingHumanoidNeutralize` 変更・`liveInputs()` 属性計算なし）。
  - `PostureEngine.tick()` L319-324 の再生完了後フルバー保持契約を維持（適格な `PRISTINE` / 再生完了済み `ACTIVE` 個体はいずれも誤消去しない）。
  - 未追跡個体（`entry == null || !entry.hasAnyClientEntry()`）は `stillEligible` を呼ばず単一 Map lookup で即 return。
- **追加テスト（[PostureSyncTrackerTest.java](common/src/test/java/dev/nire9734/epicfightposture/PostureSyncTrackerTest.java) `14 → 15` 件）**: `checkTrackedEligibilityHandlesTickFalsePristineAndRegeneratedContracts_C11` を追加（未追跡 0 負荷、`PRISTINE` 保持/非適格消去、再生完了 `ACTIVE` 保持/非適格消去）。

## ローカル検証結果（`CONNECT.6b`）

| 検証項目 | 結果 |
| --- | --- |
| Forge 1.20.1 フル JUnit | `BUILD SUCCESSFUL`。**106 suites / `626/626 passed`**（`0 skipped, 0 failures, 0 errors`、`PostureSyncTrackerTest` **`15/15`**）。 |
| NeoForge 1.21.1 フル JUnit | `BUILD SUCCESSFUL`。**100 suites / `593/593 passed`**（`0 skipped, 0 failures, 0 errors`、`PostureSyncTrackerTest` **`15/15`**）。 |
| 性能影響 | 未追跡個体への追加負荷 **0**（`stillEligible` 未呼出・パケット **0**）。追跡済み未ダメージ/再生完了個体も `SYNC_INTERVAL_TICKS` 周期の読取専用確認のみでパケット増加 **0**。 |
| 稼働タスク / サーバー | **0 件**（ポート `25565` 解放済み）。 |

## 次の作業・承認境界

- **次工程**: `CONNECT.6b`（C-09 / C-10 / C-11）再監査 → 承認後に Forge / NeoForge 手動実機再検証（C-07 取消消去、C-08 再承認 2 回目ログイン直後の即時復帰、C-09 再同期後の未ダメージ HUD 維持、C-11 `ENGINE.tick()==false` 追跡個体の非適格消去・再生完了バー保持）。
- **`CONNECT.6` 証拠保全先**: `.efpi-local/manual-verify-3dc81b9/`（`forge-logs/`・`neoforge-logs/`・`pre-state-backup/`。旧 NeoForge 重複 JAR 退避済み・未削除）。
- **`VERIFY` 引き継ぎ**: GeckoLib 実モデル（Mod JAR 未導入）、複数 OP 競合実機、合成非一様スケール＋補助関節、残存 `region_crossings`（`Monstrosity`/`Ignis` 予算超過フレーム・EF/CE 5 体）、性能評価、FULL CI、Coral Golem 既知接地問題（除外）。
- **未承認**: 手動実機検証開始、一般 Multipart 既定有効化、`main` 統合、旧ブランチ削除、公開、FULL CI 実行。
