# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD `480705d`（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。`a9bb73dc` 以降の3 commits：
  - `cce6d29`：Windows Forge Clientの `fmlearlydisplay` 回避（`earlyWindowControl = false`）と `tools/test_dev.py` のWindowsパス期待値修正。
  - `bdeca18`：読取専用 `RegionMotionDecomposition`（回転FKと対角Scale/Shear/動的平行移動の分離診断）＋ `SegmentGraphTest` 1件。
  - `480705d`：読取専用 `RegionPartHinge`（純粋領域三角形分離・C⁰ seam分割・剛体回転FK＋`pivotDiff`/`seamGap`分離計測）＋ `SegmentGraphTest` 1件。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 固定3.5.0 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`、公開repo、第三者資産、本番Patch/Renderer/HUD/CE Task/damage/syncは変更禁止。既存専用/Native保護、Root UNKNOWN→PENDING、3動作共通適格性は維持。
- 開始は [AGENTS](AGENTS.md) と本書、コードHEAD照合のみ。[ローカル開発](docs/ai/LOCAL_DEVELOPMENT.md) にセットアップ・実験・Git/AI交代手順。

## Windowsローカル環境検証（完了）
- Forge `SegmentGraphTest`: **25/25 passed**（skip/fail/error 0、初回全体6m17s、test 1.232s）
- NeoForge `SegmentGraphTest`: **25/25 passed**（skip/fail/error 0、初回Gradle 9.2.1取得込み全体8m45s、test 0.741s）
- Forge 実Client診断+Capture: **LOCAL_PASS（exit 0、133.75s）**、ローカル`.efpireplay` **14件取得**（`.efpi-local/`ローカル限定）。
- Capture→Replay数値一致: **14/14 完全一致**（`elapsedNanos` 除く、合計82.8s、1件5.15–7.11s、`--offline --daemon`）。
- `tools/test_dev.py`: **4/4 passed**。`core-lab`: `SegmentGraphTest` **27/27 passed（4s）**、全純テスト **passed（5s）**。

## 最新 I1研究結果（全14実Capture横断、既存予算緩和なし）
1. **`RegionMotionDecomposition`（全14 fixture横断）**
   - **CE 8 Clip × 2腕（16/16）**: `SCALE_ONLY_SMALL`（Shear `≤ 9.87e-16`、動的平行移動 `0.0000`、`maxAffVsRotVertDisp ≤ 0.00002 blocks`、`lengthDrift ≤ 2.8e-16`）。`LOCAL_BUDGET`超過原因は微小対角Scaleのみ（Arm `~3e-5`）。
   - **CE 8 Clip × 2脚（16/16）**: `HELPER_TRANSLATION`（`trans 0.0681–0.3305`、`disp 0.0681–0.3305`）。
   - **EF Native `guard_break1` 四肢（4/4）**: `HELPER_TRANSLATION`（`Elbow_L/R` 等、`trans 0.0647–0.1004`、`disp 0.0545–0.1206`）。
   - **`SHEAR_OR_NONRIGID` は全14 fixtureで 0件**。
2. **`RegionPartHinge`（全14 fixture横断・36候補評価）**
   - **正当なBiped腕候補18/18**（9 Clip × 左右腕、最大肘屈曲149°含む）：
     - `opposed`：**`0`（18/18）**（旧 `aff2: 0–10`、`aff8: 56–80`）
     - `normalDelta`：**`0.0055–0.0080`**（旧 `2.000` 比 **約250倍改善**）
     - `areaDelta`：**`0.000037–0.000124`**（旧 `0.008` 比 **約100倍改善**）
     - `lengthDrift`：**`1.1e-16–4.4e-16`**
     - `intraSurface`（target肩pivot基準）：`0.053–0.107`、うち **`pivotDiff = 0.06276–0.06277`（ちょうど1px）** の剛体レバーアーム差を分離すると **`alignedSurface = 0.00086–0.00154 blocks`**。
     - `seamGap`（関節屈曲時の剛体半身間隙）：`0.1001–0.1861 blocks`（明示計測、隠蔽なし）。
   - **誤対応候補18/18**（胴体+肩+腕→片腕）：`aligned 0.200–0.603`、`norm 0.560–1.995`、`pivotDiff 0.58045`、`opp 32–48`（10/18）。**解剖名・人型判定なしで正誤を2桁以上の差で識別可能**。

## 次の作業
1. `RegionPartHinge` の **`seamGap`（屈曲時1px–3pxの間隙）を埋める最小補助構造**（または重複キャップ/内部関節面の検証）と、**非独立末端（脚）** を含む全身領域対応（親/頭部copy/胴体四肢）への拡張。
2. 共通Rig・Skin Weight再構築を全3動作（GUARD_BREAK / EXECUTION / ASSASSINATION）横断で評価し、未使用モデル（Illusioner / Silverfish等）汎用性検証へ進む。
3. 成立候補で両ローダーFULL CI・Client CI（NeoForge実Client含む）・目視検証を実行。新規Patch/Renderer接続は別承認。
