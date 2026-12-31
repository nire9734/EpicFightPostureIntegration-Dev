# HANDOFF — CONNECT.5b 残存監査検証完了（`C-05`/`C-06`/C-01 実機再取得済み・`CONNECT.6` 引き継ぎ待ち）

- 作業ブランチ: **`feature/animation-quality`**（実装コード HEAD: **`3dc81b9dd0d6eba4f48d2ebe2fe4f11d3ad8cecb`** — `CONNECT.5b` では本番コード変更なし・スキーマ変更なし）。
- 保全基準ブランチ: `feature/body-profile-compatibility`（未変更維持・コード `b214da24d9f45885f5192bc845e74b650ae01954` / FULL CI Run [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558) 全 3 ジョブ success）。
- **正式完了承認済み**: `ARCH` / `DETECT`（CI Run `52773480054`）・`MULTIPART`（code `b214da2`・FULL CI Run `52876084558`。**一般 Multipart 既定有効化は未承認・既定 `false` 維持**）。
- **プロトコル**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4`（変更なし）。EF/他 Mod 所有 Patch、専用経路、バニラ蜘蛛型、通常 AI・描画、発動条件・再生時間・音・エフェクト・ダメージイベントは未変更。

## 現行本番 D 方式（`78e7874` → `3dc81b9`）

- **切替なし・単一方式**: 本番 `src/main` に A/B/C/D 切替・暫定フラグなし（`ComparisonVariant` と `PoseRetargeting.CURRENT` は [tools/quality/BaselineCurrentRetargeter.java](tools/quality/BaselineCurrentRetargeter.java) へ分離済み）。
- **BIND（全 3 経路共通）**: [HumanoidSkeletonResolver.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidSkeletonResolver.java)（`recoverInvertedTorsoAxis`）、[HumanoidSkinWeightResolver.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/HumanoidSkinWeightResolver.java)（`safeTorsoWeights` / `rerouteHorizontalNonLeg`）、[ModelPartHumanoidMeshAdapter.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartHumanoidMeshAdapter.java) / [GeckoHumanoidMeshAdapter.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/GeckoHumanoidMeshAdapter.java)（`LionfishHumanoidMeshAdapter` と同じ適応的 Quad `SkinningSubdivision`）。
- **RETARGET（Client / Server 単一経路）**: [RetargetingHumanoidArmature.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/runtime/epicfight/RetargetingHumanoidArmature.java)（`C-01` 親先順階層スケール伝播・`front_result` 対応・`SCALE_EPS=1.0E-3`、`C-02` 単一 `try/catch` 有限性検査・Bind Pose 退避・60s レート制限警告、`C-04` 非スケール時 `inverse()` スキップ・空 `Pose` 高速経路）を [HumanoidArmatureFactory.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/runtime/epicfight/HumanoidArmatureFactory.java) 経由で Forge/NeoForge Client・Server 同期に統一適用。

## `CONNECT.5a` — JUnit・性能基準（コード `3dc81b9`・本工程でコード変更なしのため再実行不要）

| 検証項目 | 結果 |
| --- | --- |
| Forge 1.20.1 フル JUnit | `BUILD SUCCESSFUL in 1m 2s`。**105 suites / `611/611 passed`**（`0 skipped, 0 failures, 0 errors`）。 |
| NeoForge 1.21.1 フル JUnit | `BUILD SUCCESSFUL in 47s`。**99 suites / `578/578 passed`**（`0 skipped, 0 failures, 0 errors`）。 |
| `C-04` 性能計測（20 関節 × 10,000） | `getPose(bind/empty)`: **`19.99 µs / 86.3 KB` → `0.31 µs / 1.7 KB`**。`setPose(anim)`: **`27.62 µs / 88.0 KB`**。`getBoundTransform ×6`: `118.4 µs / 526.7 KB`（repo 内ホット呼出 0 件・可変 `Pose` のためキャッシュ不採用）。 |

## `CONNECT.5b` — 残存監査検証結果（本番コード変更 0 件）

| 項目 | 結果・根拠 |
| --- | --- |
| **C-05 メッシュ細分化境界** | **新規破綻・修正要不具合なし（`same_comp=0, same_norm=0, badNorm=0, badUV=0`）**。`OLD`（`025835-846`）vs `NEW`（`042512-203`）比較:<br>- `Maledictus`: `seamPairs=0, maxSeamGap=0.00000m, tjunc=168, maxTjGap=0.00000m`。<br>- `Ignis` / `Scylla` / `Coral Golem` / `Zombie`: `OLD`/`NEW` で最大隙間同一（既存隙間のみ、`Ignis` `0.44600m/0.31379m`、`Scylla` `0.26715m/0.29316m`）。<br>- `Netherite Monstrosity` の T 接合検出 4 件（最大 `2.62565m`）は、`Chest`（`v=364`, `n=(+1,0,0)`, `w=Chest`）が細分化により隣接する別剛体 `Arm_R`（`v=3591/3593/3602/3604`, `n=(-1,0,0)/(0,0.09,1)`, `w=Arm_R`）の既存接触面エッジ上に来たもので、同一面・同一連結成分の割れではない（`OLD` でも両箱は `x=2.3125` で接する別剛体）。<br>- **プレビュー D vs 本番 D の差異理由**: [tools/quality/FourWayExporter.java](tools/quality/FourWayExporter.java) は既存メッシュの脚三角形のみ後処理分割するのに対し、本番は `ModelPart`/`Lionfish`/`Gecko` 各アダプタが可変重み Quad 全域（胴体・肩・腕・脚）を直接分割（`Maledictus` `936→2024`、`Monstrosity` `2064→4670`、`Scylla` `1680→1734`、`Ignis` `5482→5290`）。 |
| **C-06 旧キャッシュ移行** | **スキーマ更新不要（`schema: 4` 維持）・修正要不具合なし**。実保全キャッシュ（`dedserver-multipart` / `dedserver-neoforge-multipart` / `pre-b214da2`、22 拡張対象）を監査: 胴体反転は **`cataclysm:maledictus` 1 体のみ**（旧 `ROOT=1.438, SPINE=1.356, CHEST=1.275, hash=5da5c73dc9acfdcd` → 新 `C-01` 実測 `SPINE=1.6469, CHEST=1.8562, NECK=2.0844, hash=abbae13ad336b8a3`, `maxJointDelta=0.6033 > MATCH_EPSILON=0.02`）。<br>- **Client**: `renderer-discovery.json` を読まず（Dedicated Server 専用）、常に実モデルから新座標を計算・送信。<br>- **単一 OP 更新**: [RendererDiscoveryStore.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/RendererDiscoveryStore.java) `acceptOperatorReport()` が同一 OP の旧エントリを置換・永続化し、[RendererDiscoveryReportProcessor.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/RendererDiscoveryReportProcessor.java) が `Armature` 再構築・生存 Mob 更新（戦闘中は `M-24` 延期）を実行。<br>- **混在 2 OP / 旧キャッシュ先行起動**: `maxJointDelta > 0.02` で `skeletonConflicts` へ入り fail-closed 保留。非 OP 新 Client が旧キャッシュのまま接続した場合は `contractHash` 不一致で `EntityFollowGate` が安全に追従停止（`RendererDiscoverySkeletonSyncTest`・`RendererDiscoveryReportProcessorTest` で契約カバー済み）。 |
| **C-01 後 新規 Forge キャプチャ** | `.efpi-local/forge-base-20261231-051035-284/`（`BUILD SUCCESSFUL in 1m 21s`）。**全 10 Mob `native_pair_captured`**・`serverPatch`/`clientPatch`/`executionTarget`/`assassinationEligible`/3 動作状態すべて `diffs=[]`・`act_diffs=[]`（回帰 0）。EF/CE 所有 5 体（`Zombie`/`Skeleton`/`Enderman`/`Iron Golem`/`Spider`）は `vs_base=0.00000`, `vs_preC01=0.0000000`。<br>- Cataclysm 5 体の `vs_preC01=0.0007487`（`assassination[164] Tool_R`、`guard_break=0.0000000`）は、ネイティブ EF `Zombie`（`det=0.999405, norms=(1.000017,0.999998,0.999390)`）と照合し、C-01（`det=0.999408, norms=(1.000000,1.000001,0.999408)`）が `pre-C-01` の微小剪断（`norms=(1.000533,1.000073,0.998803)`）を解消した正常結果と確認。 |
| **追加描画レイヤー整合** | `primary_mesh_reuse` 全対象が更新後コーナー数に完全一致: `Ignis_Shield_Layer`=`18648`, `Maledictus_Layer`=`4668`, `Netherite_Monstrosity_Layer`/`Layer2`/`Flare`=`16308`, `Scylla_Snake_Layer`/`LayerGenericGlowing`=`2718`, `SpiderEyesLayer`=`396`。 |
| **`replay.py` 全 10 体** | `.efpi-local/replay-c01-all-20261231/`（`--sample-step 4 --no-crossings`）: `targets=10 evaluated=10 nativePairs=10 detachedPairs=0 sampledClips=30 replayVertexMax=9.76594e-07 replayDrawMax=1.49553e-06`。 |
| **`replay.py` `region_crossings`（Cataclysm 5 体）** | `.efpi-local/replay-c01-crossings-20261231/`（`--sample-step 15 crossings=on`）: `replayVertexMax=9.76594e-07 replayDrawMax=1.49553e-06`。<br>- `seamGrowth`（OLD→C-01）: `Maledictus` `0.631→0.382 / 1.028→0.506 / 0.756→0.452`（大幅改善）、`Ignis` `0.581→0.494 / 0.620→0.621 / 1.022→0.979`、`Coral Golem` `0.595→0.564 / 0.765→0.764 / 0.715→0.681`、`Scylla` `0.396→0.507 / 0.589→0.647 / 0.728→0.740`、`Monstrosity` `1.307→1.729 / 1.978→2.247 / 2.221→1.625`（別剛体間距離含む）。<br>- `newCross`（`trunc`）: `Maledictus` `1010/1225/1471 (0/0/0)`、`Scylla` `1617/2705/2344 (0/0/0)`、`Coral Golem` `913/1393/1449 (0/0/0)`、`Ignis` `772/1427/1748 (0/0/2)`、`Monstrosity` `1198(0) / 909(21) / 793(9)`（細分化増により一部フレームで評価予算上限到達・比較元 `--no-crossings` のため今回が基準値）。 |
| **NeoForge 1.21.1 DedServer スモーク** | `3dc81b9` 再ビルド JAR（`neoforge-1.21.1:jar` `12s`）を一時複製サーバー（port `25598`、旧 `schema: 4` キャッシュ 26 対象込み）で起動・停止: `Server Done seen: True`, `Exit code: 0`, 26 対象（4 vanilla + 22 extended）復元完了、`ERROR`/`FATAL`/`NoClassDefFoundError` 0 件（一時ディレクトリ削除済み）。 |
| **稼働タスク / サーバー** | バックグラウンドタスク **0 件**・閲覧用 HTTP サーバー停止済み（手動閲覧時は [tools/quality/open_viewer.bat](tools/quality/open_viewer.bat)）。 |

## 未確認事項（`CONNECT.6` 引き継ぎ）・承認境界

- **ローカル未確認 → `CONNECT.6` へ引き継ぎ**:
  1. 新 JAR での Forge/NeoForge Dedicated Server **実クライアント接続**による旧キャッシュ `Maledictus` 初回 `hash` 更新・再承認・混在 2 OP 競合・戦闘中延期・Part 追従・戦闘・死亡解放。
  2. **実機 GeckoLib モデル**（`.efpi-local/` に GeckoLib 実 Entity Mod JAR 未導入のため、単体テスト・アダプタ静的確認まで）。
  3. 実登録 BIPED への**合成非一様スケール＋補助関節**の実機描画確認（`RetargetingHumanoidArmatureTest` の単体検証まで。実アニメーション上の微小スケール雑音伝播は確認済み）。
  4. `Netherite Monstrosity` / `Ignis` の `region_crossings` 予算超過フレーム（`trunc=21/9/2`）および他 5 体（EF/CE 所有）の `crossings=on` 評価。
  5. 正式工程の **GitHub Actions FULL CI**（Forge/NeoForge）と承認後の手動実機検証。
- **承認境界**: `BIND`/`RETARGET` 正式完了保留（手動実機検証未開始）。一般 Multipart 既定有効化、`main` 統合、旧ブランチ削除、公開、`SPIDER`/`SELECT`/`QUALITY` 拡張は未承認。
- **将来設計（方針承認・実装未承認）**: [ARCHITECTURE](docs/ARCHITECTURE.md#将来設計--既知の身体プロファイル単位での互換拡張) に記録済み（現工程中は未着手）。
