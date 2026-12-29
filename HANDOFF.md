# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`ee6e654`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `88812b4`：非人型 `Spider → Spider` 成立（11/11, `FIT_OK`）＋15軸SAT OBB＆live `PartPose` キャプチャ。
  - `ee6e654`：**`Vex → Vex` 成立（6/6, `FIT_OK`）・`solidCoreFrame` 正規化＆2D平面部位の回転不変対応**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [5×6 交差検証マトリクス](docs/ai/CROSS_RIG_MATRIX.md) ／ [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回実施した `Vex → Vex` 成立（`ee6e654`）
- **採用した汎用方式（Vex専用コード・羽角度固定値・Mob ID・Entity偽造・閾値緩和なし）**：
  1. `solidCoreFrame`：2D平面部位（厚さ0の羽・マント・ヒレ等）を正規化フレーム計算から除外し、立体コアのみ（`f.ownerJoint()` 剛体所有面基準）で正規化。
  2. 2D平面部位（`flat=true`）同士の回転不変マッチング（Y高さ・左右符号・ソート済み正規寸法）。立体↔平面の誤対応も同時に禁止。
  3. リーフソース領域で剛体所有頂点（`f.ownerJoint()`）を優先し、羽根元の微小ブレンドウェイトによる見かけ上の3D化を防止。
- **30組再検証結果（`core-lab` 177/177 passed・`MATCH_OK=14`, `FIT_OK=14`, `HELD=16`）**：
  - **`Vex → Vex` 成立（6/6, 全コスト `0.115–0.199`）**：`j=17/17`, `uv=59/59`, `bind=1.1e-16`, `conn=3.9e-16`, `gap=0.000`, `pair=0.0000`, `build=8.6ms`（`inv=64` は厚さ0の羽の縮退側面quad 8面×8サンプルの計数）。
  - **`Spider → Spider` 維持（11/11, `FIT_OK`）**、既存12組も完全維持（`unskinnedBoundJoints=0`）。
  - **`Vex → Zombie/Skeleton`** 偽陽性再発なし（`4/6`・`3/6` 保留）、**`Illusioner` / `Silverfish`** 保留完全維持。
- **更新済みプレビュー**：`.efpi-local/preview/index.html`（27.50 MB、30組、`ok=14`/`held=16`、12,767 frames、生成15.40s、Consoleエラー0件）。`vex → vex` の Bind Pose (`draw 10.6ms`) と `f=36/79` (`draw 5.2ms`) を実ブラウザ目視確認済（頭・胴体・両腕は `EF Source` に一致。羽は基準姿勢の折畳み角 `+Z` vs `±X` 差がそのまま再生時オフセットとして残る）。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の `vex → vex` 確認。
2. 予定通り `Dragon` / `Wither` の有限追加検証（汎用基盤の成立範囲・拒否条件整理）。
3. 必要に応じた `Vex` 羽の基準姿勢向き整合（または実Entity `setupAnim` 取得）。
4. 最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）。
