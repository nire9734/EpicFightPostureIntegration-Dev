# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`c44aeca`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `88812b4`：非人型 `Spider → Spider` 成立（11/11, `FIT_OK`）＋15軸SAT OBB＆live `PartPose` キャプチャ。
  - `ee6e654`：`Vex → Vex` 成立（6/6, `FIT_OK`）・`solidCoreFrame` 正規化＆2D平面部位の回転不変対応。
  - `c44aeca`：**2D平面部位のBind Pose方向整合（`computePlanarBindAlign`）・ヒンジピボット保持・退化面と法線反転の診断分離**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [5×6 交差検証マトリクス](docs/ai/CROSS_RIG_MATRIX.md) ／ [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回実施した翼の運動方向不一致修正・診断分離（`c44aeca`）
- **確定原因**：`BodyRegionMatcher` が2D平面部位（`Wing_L/R`）を回転不変で対応付けた一方、`ReferenceRigFitter.applySourcePose` が基準（`±X` 開）と対象（`+Z` 閉）の90°基準姿勢差を補正せず生 `sMot` を適用していたため、`Wing_R` が `-X → +Z` と誤った弧を描き、開く場面で閉じて見えていた。また平面部位の `mapPoint` がヒンジ位置をZ中央へずらす潜在不具合と、旧 `invertedNormals` が退化面（面積≈0）のみを計数していた不具合も併せて発見。
- **汎用修正（Vex専用処理・固定角度・関節名例外・閾値緩和なし）**：
  1. `computePlanarBindAlign`（3×3対称Jacobi固有値分解）で両平面の主軸フレーム `[span, chord, normal]` から適切な `SO(3)` 回転 `A_j` を算出し、`applySourcePose` で `rMat * A_j * bindJ` を適用。`Bind Pose` は無変更（`bindPositionError=1.1e-16` 維持）。
  2. `A_j` 非単位の2D平面部位では対象自身のヒンジピボットを保持し、回転時の支点ずれを防止。
  3. `ActionReport` で `invertedNormals`（非退化面の `geomN · avgVertN < 0`）と `degenerateFaces`（`geomN.length() <= EPS`）を分離。
- **検証結果**：
  - `core-lab` **178/178 pass**（新規合成テスト `planarBindAlignmentPreservesMotionDirectionAcrossFrames` 追加：回転済みローカル基底＋90°基準姿勢差の左右平面部位で全フレーム `dot > 0.99`、`inv=0`、`degen>0`）。
  - `Vex → Vex`：`Wing_R` が `s=0` 閉（`+Z`）→ `s=5` 開（`+X`）へ `EF Source` と一致（`inv=0`, `degen=64`, `bind=1.1e-16`, `conn=3.9e-16`, `gap=0.000`, `pair=0.0000`, `build=7.1ms`）。
  - 30組交差検証：**`okPairs=14`, `held=16`** 完全維持。全 `FIT_OK` 組で `inv=0`。
- **更新済みプレビュー**：`.efpi-local/preview/index.html`（27.50 MB、30組、12,767 frames、生成11.48s、Consoleエラー0件）。`vex → vex` の `f=0`（閉）・`Bind Pose`（Target Original一致）・`f=50/60`（開・左右羽の展開方向一致）を実ブラウザ目視確認済。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の `vex → vex` 翼開閉方向の確認。
2. 予定通り `Dragon` / `Wither` の有限追加検証（汎用基盤の成立範囲・拒否条件整理）。
3. 最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）。
