# HANDOFF — CONNECT.6a Posture 同期ライフサイクル修正完了（C-07 / C-08・ローカル検証済み・独立監査待ち）

- 作業ブランチ: **`feature/animation-quality`**（開始コード: `3dc81b9dd0d6eba4f48d2ebe2fe4f11d3ad8cecb` / 前回文書: `0f1f1d04f2d4e03ab427260ded0587d91cb4d2f9`）。
- 保全基準ブランチ: `feature/body-profile-compatibility`（未変更・コード `b214da24d9f45885f5192bc845e74b650ae01954` / FULL CI Run [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558) 全 3 ジョブ success）。
- **正式完了承認済み**: `ARCH` / `DETECT`（CI Run `52773480054`）・`MULTIPART`（code `b214da2`・FULL CI Run `52876084558`。**一般 Multipart 既定有効化は未承認・既定 `false` 維持**）。
- **プロトコル**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4`（変更なし）。BIND・RETARGET アルゴリズム、Mob 固有処理、通常周期同期のパケット数・走査量は未変更。

## `CONNECT.6` 手動実機検証結果（`3dc81b9`・合格＋2 件発見）

- **証拠保全先**: `.efpi-local/manual-verify-3dc81b9/`（`forge-logs/`・`neoforge-logs/`・`pre-state-backup/`。旧 NeoForge 重複 JAR は `pre-state-backup/neoforge/` へ退避済み・未削除）。
- **合格**: Forge 1.20.1 / NeoForge 1.21.1 双方で旧キャッシュ更新（`cataclysm:maledictus` `5da5c73dc9acfdcd` → **`3b0fec4bffb9433c`** / `contract=71dbcfbb85786c56`、`royal_draugr` `92687948f9e65d38`、`draugr` `0f49d2a719a08a2d` — 両 Loader 完全一致）、重点 3 体（`Maledictus`/`Netherite Monstrosity`/`Ignis`）＋`Zombie` 目視確認、追加レイヤー、Multipart 追従（`liveBindDelta=0.0000`）、再起動復元、`RETARGET` 退避 0・`QUARANTINE` 0・例外 0。
- **発見不具合**:
  - **C-07（Medium）**: Forge で承認取消後に未ダメージ `Netherite Monstrosity` を攻撃すると赤 HP＋黄/白 Posture バーが表示され、満タンのまま減らない（NeoForge の未ダメージ条件では未再現・不存在とは断定せず）。
  - **C-08（暫定 High）**: NeoForge で `revoke` → 切断 → 再接続（2 回目ログイン）直後、`StartTracking` が再承認より `0.289s` 先行したため `Maledictus` が一時的に `UNSUPPORTED / ENTITY_BLACKLISTED` となり、3 回目ログインで再承認・`selectRig`・Patch 更新なしに自然復帰。
- **旧版発生条件確認**: `b214da2` の実コード照合で、`PostureSyncEvents.onStartTracking` / `NeoForgePostureSync.onStartTracking` が `LAST_SENT`/`LAST` 未登録のまま `present=true` を送信し、`ForgeExistingPatchRefresh` / `NeoForgeExistingPatchRefresh` が初期化済み既存 Patch を `SKIPPED` して再同期しない構造が同一であることを確認済み。

## `CONNECT.6a` 修正内容（共通状態機械＋両 Loader 統一契約）

- **新規共通クラス**: [PostureSyncTracker.java](common/src/main/java/dev/nire9734/epicfightposture/PostureSyncTracker.java)（純 Java 17・`neoforge-1.21.1/build.gradle` の明示 `include` に追加）。
  - 状態分離: `UNTRACKED` / `PRISTINE_SYNCED`（単一 Player の `StartTracking` のみ、`primedPlayers` で弱参照管理・`lastBroadcast` 非汚染）/ `BROADCAST_SYNCED`（Entity 単位の broadcast）。
  - **C-07**:
    - [PostureSyncEvents.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/sync/PostureSyncEvents.java) / [NeoForgePostureSync.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/network/NeoForgePostureSync.java) を `PostureSyncTracker` へ委譲。
    - `syncPeriodic()` は `lastBroadcast == null` の未ダメージ個体を誤消去しない。
    - `removeNow()` は `lastBroadcast` だけでなく `primedPlayers` からも `present=false` を送信。
    - `HumanoidDiscoveryServer.revokeReport()` / `NeoForgeRendererDiscoveryServer.revokeReport()` で `previous \ current` の **最終承認喪失 `EntityType` のみ** `removeWithdrawnTypes()` を呼び、`forceRemoveTracking()` で `LAST` 未登録状態からも確実に消去（部分取消時は非消去、実行中 `keepExcludedExecution` は保護）。
  - **C-08**:
    - `PostureSyncEvents.resyncAfterApproval()` / `NeoForgePostureSync.resyncAfterApproval()` が `forceResyncTracking()` により同一値でも再同期を実行（`snapshot == null` の非適格/非所有/隔離/延期対象は送信拒否）。
    - [ForgeExistingPatchRefresh.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/ForgeExistingPatchRefresh.java) / [NeoForgeExistingPatchRefresh.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/compat/NeoForgeExistingPatchRefresh.java) で初期化済み EFPI 所有 Patch（`SKIPPED_OWNED_READY`）および `UPDATED` を、非隔離・非延期・Server 適格性（NeoForge は `canUsePatch` / `rigProof` 含む）確認後に再同期。非所有 Patch は再同期しない。
    - [VanillaHumanoidCompat.java](forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/VanillaHumanoidCompat.java) / [NeoForgeAutoCompatibility.java](neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/compat/NeoForgeAutoCompatibility.java) の `tickPendingArmatureUpdates()` で戦闘中延期解除時に `resyncApprovedType()`、戦闘後取消時に `removeWithdrawnTypes()` を実行。
- **新規回帰テスト**: [PostureSyncTrackerTest.java](common/src/test/java/dev/nire9734/epicfightposture/PostureSyncTrackerTest.java)（8 テストケース・C-07/C-08/複数 Player 順序/部分取消 vs 最終取消/戦闘中延期・解除/非所有・隔離対象ガード/leave・clear を両 Loader で実行）。

## ローカル検証結果（`CONNECT.6a`）

| 検証項目 | 結果 |
| --- | --- |
| Forge 1.20.1 フル JUnit | `BUILD SUCCESSFUL in 48s`。**106 suites / `619/619 passed`**（`0 skipped, 0 failures, 0 errors`、`PostureSyncTrackerTest` **`8/8`**）。 |
| NeoForge 1.21.1 フル JUnit | `BUILD SUCCESSFUL in 40s`。**100 suites / `586/586 passed`**（`0 skipped, 0 failures, 0 errors`、`PostureSyncTrackerTest` **`8/8`**）。 |
| 性能影響 | 通常周期同期の追加走査・追加パケット **0**（`revoke` / 再承認 / 延期解除の稀少イベント時のみ）。 |
| 稼働タスク / サーバー | **0 件**（ポート `25565` 解放済み）。 |

## 未確認事項・次の作業・承認境界

- **次工程**: `CONNECT.6a` の独立監査 → 承認後に **Forge / NeoForge 手動再検証**（C-07 消去確認、C-08 2 回目再接続直後の即時復帰確認）。
- **`VERIFY` へ引き継ぎ**: GeckoLib 実モデル（Mod JAR 未導入）、複数 OP 競合実機、合成非一様スケール＋補助関節の実機描画、残存 `region_crossings`（`Monstrosity`/`Ignis` 予算超過フレーム・EF/CE 5 体）、性能評価、FULL CI、Coral Golem 既知接地問題（除外）。
- **未承認**: 一般 Multipart 既定有効化、`main` 統合、旧ブランチ削除、公開、FULL CI 実行。
