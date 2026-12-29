# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD `03353c3`（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。`a9bb73dc` 以降の4 commits：
  - `cce6d29`：Windows Forge Clientの `fmlearlydisplay` 回避（`earlyWindowControl = false`）と `tools/test_dev.py` のWindowsパス期待値修正。
  - `bdeca18`：読取専用 `RegionMotionDecomposition`（回転FKと対角Scale/Shear/動的平行移動の分離診断）。
  - `480705d`：読取専用 `RegionPartHinge`（純粋領域三角形分離・C⁰ seam分割・剛体回転FK＋`pivotDiff`/`seamGap`分離計測）。
  - `03353c3`：読取専用 `BodyRegionMatcher`（解剖名・人型判定なしの全身固体分類＋正規化フレーム対応）および `CommonBodyRigBuilder`（ソケット重複付き共通Rig/Mesh/Skin Weightによる3動作横断再構築）。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 固定3.5.0 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`、公開repo、第三者資産、本番Patch/Renderer/HUD/CE Task/damage/syncは変更禁止。既存専用/Native保護、Root UNKNOWN→PENDING、3動作共通適格性は維持。
- 開始は [AGENTS](AGENTS.md) と本書、コードHEAD照合のみ。[ローカル開発](docs/ai/LOCAL_DEVELOPMENT.md) にセットアップ・実験・Git/AI交代手順。

## Windowsローカル検証結果（最新）
- `core-lab` 全純テスト：**177/177 passed（8s、`--offline --daemon`）**
- Forge `SegmentGraphTest`: **25/25 passed**（`1da570d`時点）、NeoForge `SegmentGraphTest`: **25/25 passed**（`1da570d`時点）
- Forge 実Client診断+Capture: **LOCAL_PASS（133.75s、`.efpireplay` 14件取得）**、Replay数値一致 **14/14（82.8s、1件5.15–7.11s）**

## 最新 I1研究結果（全14実Capture横断・既存予算緩和なし）
1. **`RegionMotionDecomposition`（`bdeca18`）**：CE 8 Clip×2腕（16/16）=`SCALE_ONLY_SMALL`（Shear `≤9.87e-16`、動的平行移動 `0`、`disp ≤0.00002`）。CE脚（16/16）・EF `guard_break1`四肢（4/4）=`HELPER_TRANSLATION`。`SHEAR_OR_NONRIGID` 0件。
2. **`RegionPartHinge`（`480705d`）**：正当なBiped腕18/18で `opposed=0`、`normalDelta 0.0055–0.0080`（約250倍改善）、`areaDelta 0.000037–0.000124`（約100倍改善）、`lengthDrift 1.1–4.4e-16`、`alignedSurface 0.00086–0.00154`（1pxの`pivotDiff 0.06277`分離後）。誤対応18/18は `aligned 0.200–0.603` / `norm 0.560–1.995` / `pivotDiff 0.58045` で2桁差識別。
3. **Seam Closure計測（ソケット重複 `δ = min(halfWidth, 0.5*segLen)`）**：最大屈曲149°を含む全8/8代表腕で `frac=0.00` の `maxGap 0.089–0.125`（open 18–20）→ **`frac=1.00` で `maxGap 0.00000–0.00013`**（`maxProtrude ≤0.052` = 0.83px）。
4. **`BodyRegionMatcher` ＋ `CommonBodyRigBuilder`（`03353c3`、全14実Capture横断）**
   - **Zombie（`diagnostic:basic`）× 全9 Biped Clip（GUARD_BREAK + 6 EXECUTION + 2 ASSASSINATION）**：
     - **`FULL_BODY_DIAGNOSTIC_PENDING`（coverage `1.00` = 6/6一致、`r0/3:hat`→`r0/4:head` `NESTED_ACCESSORY`自動検出、conflicts `[]`）**。
     - **単一共通Rig `d7f57d30...` / 共通Mesh `64e26653...`**（12 joints = orig8+virt4、264 verts、66 faces、4 socketed limbs = 腕脚、`nestedAttached=1`）で全9 Clip・81 sampleをCPU Skinning完走。
     - `bindPosErr=6.36e-17`、`bindNormErr=1.39e-17`、`lenDrift=1.1–1.7e-16`、`wErr=0.0`、`inv=0`、`maxDisp=1.0643–1.4283`、**`socketGap=0.00000–0.00015`（全9/9 Clip）**。
   - **未使用モデル・異種骨格の安全拒否（5/5 `PENDING`）**：
     - `minecraft:illusioner`（Spider/Biped）：`VARIANT_CONFLICT_PENDING`（crossed arms `r0/4:arms` と `left/right_arm`、ローブと脚の重複を明示検出）→ `PENDING`
     - `minecraft:silverfish`（Spider/Biped）：`VARIANT_CONFLICT_PENDING`（`layer0/1/2`は`NESTED_ACCESSORY`自動検出）→ `PENDING`
     - `diagnostic:basic` × `epicfight:spider/neutralized`：`PARTIAL_BODY_DIAGNOSTIC_PENDING`（coverage `0.50`）→ `PENDING`

## 次の作業
1. `CommonBodyRigBuilder` の **UV/テクスチャ継承** と **親子/Nested Accessory（`hat`・`nose` 等）の厳密な可視性・描画整合**、および **Illusioner 等の `VARIANT_CONFLICT` 解消候補**（交差腕/アクティブ腕の分離評価）をローカル検証。
2. 成立候補で **両ローダー関連テスト・正式FULL CI・Client CI（NeoForge実Client含む）** を実行し、目視検証・ heap/GPU実測へ進む。新規Patch/Renderer接続は別承認。
