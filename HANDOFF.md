# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`9ef5c0d`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `32587c3`：5×6 異種基準骨格交差検証・Ref/Target/Clip切替付き60fpsプレビュー。
  - `9ef5c0d`：**肩・上腕異常（非皮膚化親関節バインド）の修正＋`unskinnedBoundJoints` 診断追加＋無次元比率ハブ判定による `vex → zombie/skeleton` 偽陽性排除**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [5×6 交差検証マトリクス](docs/ai/CROSS_RIG_MATRIX.md) ／ [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回特定した原因と修正（`9ef5c0d`）
- **肩・上腕異常の確定原因（`Enderman` / `Vex → Zombie/Skeleton` 共通原因）**：2関節分割で皮膚なし中継関節 `Shoulder_L/R (v=0)` が `sProx` としてメッシュに割当されていた（正常10組はすべて `v>0`）。
  - **汎用修正**：`ReferenceRigFitter` で `srcJointVertPts.containsKey(sPar)` を必須化し、`Result` に `unskinnedBoundJoints` 診断を追加。`enderman → zombie/skeleton` が `[Arm_L/R (v=54), Hand_L/R (v=42)]` となり、`gap` が `0.051/0.026 → 0.004` へ改善。
- **`Vex → Zombie/Skeleton` 偽陽性の確定原因（独立した不具合）**：`Arm_R/L` 配下の補助関節 `Elbow_R/L (12–13v)` を1枝と数えたため `Arm` が胴体ハブと誤認され、`chainSplit` 禁止を回避していた。
  - **汎用修正**：`BodyRegionMatcher` の主枝カウントを無次元比率 `bCount * 3 >= maxBranchSize` へ変更。`vex → zombie` (5/6)・`vex → skeleton` (4/6) が `PARTIAL_BODY_DIAGNOSTIC_PENDING` として安全保留。
- **`Vex → Vex` / `Spider → Spider` 保留原因の確定**：`ModelLayers.VEX` は未回転 rest pose で腕が胴体と `21.3%` 重複、`ModelLayers.SPIDER` は未回転 rest pose で8脚が X 軸上に並んで `50.0%` 重複（`Illusioner: 68.4–70.8%`、`Silverfish: 25.0–100%`）。閾値緩和はせず安全保留を維持。
- **再検証結果（`core-lab` 177/177 passed・30組 `FIT_OK=12`, 保留/拒否=18）**：全12組で `unskinnedBoundJoints=0`, `bind=2.2–8.9e-16`, `conn=5.0e-16–1.2e-15`, `pair=0.0000`, `inv=0`, `build=6.8–33.0ms`。
- **更新済みプレビュー**：`.efpi-local/preview/index.html`（27.25 MB、30組、`ok=12`/`held=18`、12,548 frames、生成15.66s、Consoleエラー0件）。`enderman→zombie` (`draw 9.5ms`) / `enderman→skeleton` (`8.4ms`) の肩・上腕追従改善、および `vex→zombie` (`5.3ms`) の保留バナーを実ブラウザ確認済。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の再確認（`enderman → zombie/skeleton`、`vex → zombie` 保留表示）。
2. `vex` / `spider` の未回転 rest pose 重複への対応（実姿勢 `setupAnim` 後の幾何取得、または可視状態/実メッシュ交差による分類）。
3. 最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）。
4. 身体構造に応じた関節自由度・運動伝達量の適応、連続メッシュ変形、接地/IK等は `QUALITY` 工程へ移管。
