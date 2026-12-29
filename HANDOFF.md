# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`04ca624`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `43baf9e`：opt-in 実時刻60fpsキャプチャ（`AnimationClip.getPoseInTime`）＋コンパクトA/Bプレビュー（2,895 frames、13.31 MB）。
  - `04ca624`：**方式 B（`ReferenceRigFitter`）の比例スケール付き非root局所並進デルタ伝達修正＋`maxPairwiseSpacingError` 診断追加**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回特定した根本原因と修正（`04ca624`）
- **原因（身体比率差ではなく実装不具合）**：
  - Bind Pose股関節間隔はほぼ一致（`EF Source: 0.2500` / `Zombie: 0.2375` / `方式B: 0.2469`）。
  - `applySourcePose` / `retargetPose` が **非root関節の authored 局所並進デルタ**（60fps全9 Clip最大：`Thigh_R 0.3068` / `Thigh_L 0.3373` / `Knee_L/R 0.0647–0.0673` / `Elbow_L/R 0.0855–0.1004`）を破棄していた。
  - `colossalsword 0.000s` では `Root` 180°回転に伴う左右反転補正並進が失われ、`Thigh_R/L` が左右反転（`R: +0.148 → -0.050`、`L: -0.151 → +0.050`）し `KNEE` 間隔が `-0.2594` 縮小していた。
- **汎用修正（Mob ID・関節名・人型判定なし）**：
  - 各非root関節で `scaledDelta = diag(tgtBoxSize/srcBoxSize) * (srcLocalCur - srcLocalBind)` を `fittedRig.localBind` へ加算（Bind Pose `~1e-16` 維持、管理/視覚Rootは非拡大オフセットのまま分離維持）。
- **修正前後比較**：
  - `colossalsword 0.000s`：`Thigh_R.x = +0.152` / `Thigh_L.x = -0.154`、`HIP`差 `-0.0905 → +0.0070`（**13×改善**）、`KNEE`差 `-0.2594 → -0.0135`（**19×改善**）。
  - `spear 6.317s`：`HIP`差 `-0.1347 → -0.0047`（**29×改善**）、`KNEE`差 `-0.1408 → -0.0146`（**10×改善**）。
  - **全9 Clip（`core-lab` 177/177 passed）**：`pairErr = 0.0113–0.0179 blocks`、`conn = 4.4–7.8e-16`、`inv = 0`。
  - **2,895 frames 60fpsプレビュー**：`.efpi-local/preview/index.html`（13.31 MB、生成8.53s、Consoleエラー0件、`draw 12.0–15.1ms`）。`spear 6.317s` で方式 A（狭い平行脚）に対し方式 B が `EF Source` と一致する股関節幅・立ち姿へ改善したことを目視確認済み。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の修正確認（`colossalsword 0.000s` / `spear 6.317s`）。
2. 方式 B 主方式の正式採用後、固有追加部位（翼・尻尾等）の保持検証、最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）へ進む。
3. 連続メッシュ変形・`socketGap`高度補正は予定どおり `QUALITY.3` へ移管。
