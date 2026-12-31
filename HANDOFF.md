# HANDOFF — D方式（新BIND＋新RETARGET）本番一本化・自動検証完了（独立監査待ち・`feature/animation-quality`）

- 作業ブランチ: **`feature/animation-quality`**（開始 HEAD: `fba40f155970ea43b0599a97bfdd1341a06f6fd3` / 比較基盤固定コード: `9f5a53badb98d00fceff03f2e33aa98cbccecb9b`）。
- 保全基準ブランチ: `feature/body-profile-compatibility`（未変更維持・コード `b214da24d9f45885f5192bc845e74b650ae01954` / FULL CI Run [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558) 全 3 ジョブ success）。
- **正式完了承認済み**: `ARCH` / `DETECT`（CI Run `52773480054`）・`MULTIPART`（code `b214da2`・FULL CI Run `52876084558`。**一般 Multipart 既定有効化は未承認・既定 `false` 維持**）。
- **プロトコル**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4`（新規パケットなし）。EF/他 Mod 所有 Patch、専用経路、バニラ蜘蛛型、通常 AI・描画、発動条件・再生時間・音・エフェクト・ダメージイベントは未変更。

## `CONNECT.2〜3` — D 方式一本化の内容

- **切替なし・単一方式**: 本番 `src/main` に A/B/C/D 切替や暫定有効化フラグなし。`RigQualityContracts.ComparisonVariant` と `PoseRetargeting.CURRENT` を本番 `src/main` から削除し、旧ローカル差分比較処理を開発専用 [tools/quality/BaselineCurrentRetargeter.java](tools/quality/BaselineCurrentRetargeter.java) へ分離（`src/main` 残存 0 件確認済み）。
- **BIND 統合（ModelPart / Lionfish / GeckoLib 全 3 経路共通）**:
  - [HumanoidSkeletonResolver.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidSkeletonResolver.java): `recoverInvertedTorsoAxis()`（`HumanoidBindRefiner.correctInvertedTorsoAxis()`）を `validateTopology()` 前に統合。補正後 17 関節座標をそのまま `rig-sync v4` で Server へ同期。
  - [HumanoidSkinWeightResolver.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/HumanoidSkinWeightResolver.java): `safeTorsoWeights()` および `isHorizontalNonLegBranch()` / `rerouteHorizontalNonLeg()` を常時適用。
  - [ModelPartHumanoidMeshAdapter.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartHumanoidMeshAdapter.java)・[GeckoHumanoidMeshAdapter.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/GeckoHumanoidMeshAdapter.java): 既存 `LionfishHumanoidMeshAdapter` と同じ適応的 Quad `SkinningSubdivision` を統合（巻方向 `(0,1,3)/(3,1,2)` 維持）。
- **RETARGET 統合（Client / Server 単一経路）**:
  - [RetargetingHumanoidArmature.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/runtime/epicfight/RetargetingHumanoidArmature.java) を追加し、[HumanoidArmatureFactory.java](common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/runtime/epicfight/HumanoidArmatureFactory.java) の戻り値を統一（Forge Client・NeoForge Client・Dedicated Server 同期の全 3 生成箇所に自動反映）。
  - `setPose()` / `getPoseAsTransformMatrix()` / `getBoundTransformByJointIndex()` / `deepCopy()` すべてで不変 canonical BIPED から `PoseRetargeting.REFERENCE_FIT`（`ROTATION_AND_VERTICAL_OFFSET`＋`rootHeightRatio` 比例局所並進）を単一評価（二重適用なし・スレッドセーフ・正のローカルスケール保持・特異/反転行列時は Bind Pose フォールバック）。
  - [neoforge-1.21.1/build.gradle](neoforge-1.21.1/build.gradle) の明示 `include` に `RetargetingHumanoidArmature.java` / `RetargetingHumanoidArmatureTest.java` を追加。

## `CONNECT.4` — 自動検証結果

| 検証項目 | 結果 |
| --- | --- |
| Forge 1.20.1 `test build` | `BUILD SUCCESSFUL in 1m 25s`（`checkHumanoidCoreDependencies`・`reobfJar`・`reobfJarJar` 含む）。**105 suites / `611/611 passed`**（`0 skipped, 0 failures, 0 errors`、XML 照合済み）。 |
| NeoForge 1.21.1 `test build` | `BUILD SUCCESSFUL in 39s`。**99 suites / `578/578 passed`**（`0 skipped, 0 failures, 0 errors`、XML 照合済み）。 |
| 実機 Forge キャプチャ（本番 D 方式） | `.efpi-local/forge-base-20261231-042512-203/`（`BUILD SUCCESSFUL in 2m 19s`）。**全 10 Mob `native_pair_captured`**・`serverPatch`/`clientPatch`/`executionTarget`/`assassinationEligible` すべて移行前と完全一致（回帰 0）。`EFPI RETARGET` フォールバック 0、`QUARANTINE` 0、`PRODUCTION` モード Server/Client 双方 `ATTACHED`・`FOLLOW BOUND`。 |
| 実機 `LIVE == REFERENCE_FIT` 検証 | `guard_break` 全 5 体 `maxModel ≤ 1e-6`, `maxSkin ≤ 1e-6`。`execution`/`assassination` は `0.000858`/`0.000777`（CE クリップの微小 `JointTransform.scale()` 残差 `max=0.000927` 保持に起因）。EF 所有 5 体（Zombie/Skeleton/Enderman/Iron Golem/Spider）は旧実機と `max_model_delta=0.00000`。 |
| `tools/base/replay.py`（範囲限定） | `--sample-step 4 --no-crossings`: `targets=10 evaluated=10 nativePairs=10 sampledClips=30 replayVertexMax=9.76594e-07 replayDrawMax=1.49553e-06`。 |
| Forge Dedicated Server 起動スモーク | 新 `forge-1.20.1-3.4.1.jar` を一時複製サーバー（port `25599`）で起動・停止: `Server Done seen: True`, `Exit code: 0`, `25 target(s)`（3 vanilla + 22 extended）および保存済み同期骨格復元完了、`ERROR`/`FATAL`/`NoClassDefFoundError` 0 件（検証後に一時ディレクトリ削除済み）。 |
| 閲覧用 HTTP サーバー | 停止済み（稼働タスク 0 件）。閲覧時は [tools/quality/open_viewer.bat](tools/quality/open_viewer.bat) で手動起動・`Ctrl+C` 停止。 |

## プレビュー版 D との実出力上の差異（誠実記録）

1. **`Maledictus` の `Shoulder_R/L`**: プレビュー版 D（`FourWayExporter`）は `Torso`/`Chest` のみ補正したが、実機 `HumanoidArmatureFactory.shoulderHelper()` は補正後 `Chest`（`1.275→1.856`）と `Arm_R/L` の間で `Shoulder_R/L` も再補間（`1.786→2.070`）。`Maledictus` 本体は Quad 細分化により `verts 936→2024` / `corners 1404→4668`、`Maledictus_Layer` も 4,668 corners で追従。
2. **`Netherite Monstrosity` の細分化範囲**: プレビュー版 D は脚三角形のみスライス試作だったが、実機 `ModelPartHumanoidMeshAdapter` は脚だけでなく胴体・胸を含む全可変 Quad に適応的 `SkinningSubdivision` を適用（`verts 2064→4670` / `corners 3096→16308`、発光 3 レイヤーすべて 16,308 corners で追従）。
3. **`Ignis` の頂点数**: 水平非脚 240 頂点すべてが `TORSO(7)` に再割当された結果、脚境界の細分化が不要になり `verts 5482→5290` / `corners 19224→18648`（`Ignis_Shield_Layer` も 18,648 corners で追従）。
4. **`Scylla` の胴体 Quad 細分化**: `verts 1680→1734` / `corners 2520→2718`（2 レイヤーとも 2,718 corners で追従）。
5. **微小スケール残差**: `RetargetingHumanoidArmature` は baby head `1.25×` 等の正ローカルスケールを保持するため、CE クリップの微小 float32 スケール残差（`max=0.000927`）が `execution`/`assassination` で `0.000858`/`0.000777` として残る（視覚影響なし・特異/反転は拒否）。

## 未確認事項・承認境界

- **独立監査待ち・`BIND`/`RETARGET` 正式完了保留**（手動実機検証は独立監査後）。
- **未確認**: 新 JAR での Dedicated Server 実クライアント接続による骨格再同期・Part 追従・戦闘・承認取消/復帰、NeoForge 1.21.1 実クライアント/Dedicated Server 実機、実機 GeckoLib モデル（ローカル未導入のため単体検証まで）、`tools/base/replay.py` の `region_crossings`（`--no-crossings`）、旧キャッシュ上の `cataclysm:maledictus` との初回再探索時の `hash` 更新挙動（新補正 `CHEST.y=1.856` により旧キャッシュ値から変わる可能性あり）。
- **未承認**: 一般 Multipart 既定有効化、`main` 統合、旧ブランチ削除、公開、`SPIDER`/`SELECT`/`QUALITY` 拡張。
- **将来設計（方針承認・実装未承認）**: [ARCHITECTURE](docs/ARCHITECTURE.md#将来設計--既知の身体プロファイル単位での互換拡張) に既知の基準骨格型ごとの互換拡張を記録。現CONNECTのBIPED完成・独立監査を優先し、後続プロファイル追加・共通基盤一般化には着手しない。
- **今回の文書更新**: コード変更なし（実装基準 `78e7874` のまま）。既存検証状態・承認境界を維持。
