# EFPI 4.0.0 — 5×6 異種基準骨格・身体構造 交差検証マトリクス

- 検証コードHEAD: `c44aeca`（`origin/4.0.0`）
- 正式進捗: **13/41**（`INTEGRATION.1` 承認済・正式完了保留、本番経路未接続）
- 検証方式: 方式B（`ReferenceRigFitter`）＋元メッシュ/UV保持（`79a4d38`）＋非皮膚化親バインド禁止・無次元比率ハブ判定（`9ef5c0d`）＋15軸SAT OBB・live `PartPose`（`88812b4`）＋`solidCoreFrame` 正規化・2D平面部位の回転不変対応（`ee6e654`）＋2D平面部位のBind Pose方向整合・ヒンジピボット保持・退化面/法線反転分離（`c44aeca`）

## 1. 実登録基準資産インベントリ（Forge 1.20.1 実Client取得）

| 基準骨格 | 関節数 | 頂点/面 | `srcRegions` | 利用可能アクション | クリップID / 時間 | トラック / キー |
|---|---:|---:|---:|---|---|---:|
| `biped` | 20 | 1416 / 472 | 17 | `GUARD_BREAK` / `EXECUTION`×6 / `ASSASSINATION`×2 | `epicfight:biped/skill/guard_break1` 他8本 (2.00–6.33s) | 20t / 340–3160k |
| `enderman` | 21 | 744 / 248 | 16 | `GUARD_BREAK` のみ | `epicfight:enderman/neutralized` (2.00s) | 21t / 420k |
| `iron_golem` | 15 | 1638 / 546 | 15 | `GUARD_BREAK` のみ | `epicfight_posture_integration:iron_golem/neutralized` (2.00s) | 15t / 2520k |
| `vex` | 17 | 924 / 308 | 12 | `GUARD_BREAK` のみ | `epicfight:vex/neutralized` (1.30s) | 17t / 136k |
| `spider` | 11 | 396 / 132 | 11 | `GUARD_BREAK` のみ | `epicfight:spider/neutralized` (2.33s) | 11t / 176k |

※ `dragon/neutralized` (38t)・`wither/neutralized` (6t) も登録済みだが本マトリクス対象外。3動作すべてが揃っている基準骨格は **`biped` のみ**。技術的適用成立とEFPI本番対応資格は区別する。

## 2. 5×6 交差検証マトリクス（30組：`MATCH_OK=14`, `FIT_OK=14`, `HELD/REJECTED=16`）

| 対象Mob | `biped` | `enderman` | `iron_golem` | `vex` | `spider` |
|---|---|---|---|---|---|
| `zombie` | ✅ `FIT_OK` 20j `uv=62/62` `conn=6.1e-16` `gap=0.046` | ✅ `FIT_OK` 21j `uv=66/66` `conn=6.7e-16` `gap=0.004` | ✅ `FIT_OK` 15j `uv=58/58` `conn=6.7e-16` `gap=0.017` | ⛔ `PARTIAL` (4/6) | ⛔ `PARTIAL` (3/6) |
| `skeleton` | ✅ `FIT_OK` 20j `uv=62/62` `conn=5.0e-16` `gap=0.046` | ✅ `FIT_OK` 21j `uv=66/66` `conn=7.8e-16` `gap=0.004` | ✅ `FIT_OK` 15j `uv=58/58` `conn=6.7e-16` `gap=0.009` | ⛔ `PARTIAL` (3/6) | ⛔ `PARTIAL` (5/6) |
| `enderman` | ✅ `FIT_OK` 20j `uv=62/62` `conn=1.1e-15` `gap=0.046` | ✅ `FIT_OK` 21j `uv=66/66` `conn=1.1e-15` `gap=0.004` | ✅ `FIT_OK` 15j `uv=58/58` `conn=8.9e-16` `gap=0.009` | ⛔ `PARTIAL` (3/6) | ⛔ `PARTIAL` (5/6) |
| `iron_golem` | ✅ `FIT_OK` 20j `uv=74/74` `conn=8.9e-16` `gap=0.094` | ✅ `FIT_OK` 21j `uv=83/83` `conn=1.2e-15` `gap=0.017` | ✅ `FIT_OK` 15j `uv=64/64` `conn=1.1e-15` `gap=0.021` | ⛔ `PARTIAL` (3/6) | ⛔ `PARTIAL` (4/6) |
| `vex` | ⛔ `PARTIAL` (4/6) | ⛔ `PARTIAL` (3/6) | ⛔ `PARTIAL` (3/6) | ✅ `FIT_OK` 17j `uv=59/59` `conn=3.9e-16` `gap=0.000`※ | ⛔ `NON_HOMOLOGOUS` (2/6) |
| `spider` (posed) | ⛔ `NON_HOMOLOGOUS` (3/11) | ⛔ `NON_HOMOLOGOUS` (5/11) | ⛔ `NON_HOMOLOGOUS` (2/11) | ⛔ `NON_HOMOLOGOUS` (2/11) | ✅ `FIT_OK` 11j `uv=66/66` `conn=2.8e-16` `gap=0.000` |

全 `FIT_OK` 14組で `unskinnedBoundJoints=0`, `bind=1.1–8.9e-16`, `pair=0.0000`, `build=3.4–34.5ms`。

※ **`Vex → Vex` の補足**：6/6全対応（`Head 0.115` / `Chest 0.115` / `Wing_L 0.191` / `Wing_R 0.191` / `Arm_L 0.199` / `Arm_R 0.199`）。`c44aeca` の汎用 `computePlanarBindAlign` により、再生時の羽の開閉方向・タイミングが `EF Source` と一致（`Wing_R`: `s=0` 閉 `+Z` → `s=5` 開 `+X`）、`Bind Pose` は `Target Original` を保持（`bind=1.1e-16`）。診断上も `inv=0` / `degen=64`（厚さ0の羽平面の側面縮退quad 8面×8サンプル）に分離済み。

## 3. 発見された構造的課題と今回の汎用修正

1. **非皮膚化親関節バインドによる肩・上腕異常（修正済 `9ef5c0d`・共通原因確定）**：`enderman → zombie/skeleton` および `vex → zombie/skeleton` の4組すべてで、2関節分割時に皮膚なし中継関節 `Shoulder_L/R (v=0)` が近位親 `sProx` としてメッシュに割当されていた（正常10組はすべて `unskinnedBoundJoints=0`） → `srcJointVertPts.containsKey(sPar)` を必須化し、結果に `unskinnedBoundJoints` 診断を追加。`enderman → zombie/skeleton` が `[Arm_L/R (v=54), Hand_L/R (v=42)]` へ切り替わり、`gap` が `0.051/0.026 → 0.004` へ改善。
2. **補助キャップ関節によるハブ誤認と `vex → zombie/skeleton` 偽陽性（修正済 `9ef5c0d`）**：`Arm_R/L` 配下に補助関節 `Elbow_R/L (12–13v)` と主枝 `Hand_R/L (42–54v)` の2つがあることで旧 `skinnedBranches >= 2` が `Arm` を胴体ハブと誤認し、`chainSplit` 禁止を回避していた → 無次元比率 `bCount * 3 >= maxBranchSize` による主枝のみカウントへ変更。`vex → zombie` (5/6)・`vex → skeleton` (4/6) が `PARTIAL_BODY_DIAGNOSTIC_PENDING` として正しく保留。
3. **非皮膚化中継関節を含むハブの領域肥大（修正済 `32587c3`）**：`enderman → enderman` が `Chest → body` (`cost=0.053`, `gap=0.004`) で成立。
4. **AABB重複分類の限界（原因確定・安全保留維持）**：`ModelLayers.VEX` は未回転 rest pose で腕が胴体と `21.3%` 重複、`ModelLayers.SPIDER` は未回転 rest pose で8脚が X 軸上に並んで `50.0%` 重複している（`Illusioner`: `68.4–70.8%`、`Silverfish`: `25.0–100%`）。閾値緩和は行わず、**ライブ姿勢適用後（`setupAnim` 後）の幾何取得** または **実メッシュ/OBB交差＋可視状態検証** が必要であることを記録。

## 4. `QUALITY` 工程への移管課題
- 身体構造に応じた関節自由度・運動伝達量の適応（例：硬い胴体側面に接続する肩の上下運動の過剰感抑制。Iron Golem 固有の例外化・Shoulder一律無効化は禁止）
- 補助関節の回転・並進による過剰な運動の分析と抑制
- 身体部位の接続位置・接続形態を考慮した運動制約
- 関節周辺の隙間・貫通・連続メッシュ変形・適応的メッシュ分割・Skin Weight最適化
- 接地・身体支持・IK・ペアアニメーションの接触位置補正
