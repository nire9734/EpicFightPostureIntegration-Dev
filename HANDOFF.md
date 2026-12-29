# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`88812b4`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `9ef5c0d`：肩・上腕異常（非皮膚化親バインド）修正＋`unskinnedBoundJoints` 診断＋無次元比率ハブ判定。
  - `88812b4`：**非人型 `Spider → Spider` 成立（11/11, `FIT_OK`）＋`Vex` 身体領域分類解消（6/6 `PRIMARY_SOLID`）＋live `PartPose` キャプチャ＋15軸SAT OBB＆放射肢ソケット判定**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [5×6 交差検証マトリクス](docs/ai/CROSS_RIG_MATRIX.md) ／ [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回実施した非人型対応（`88812b4`）
- **採用した姿勢取得・領域解析方式（Mob ID・関節名・閾値緩和なし）**：
  1. `ModelPartSnapshotAdapter.captureCurrentPose`（opt-in）：既存 `capture()` を変更せず、`setupAnim(null, 0, 0, 0, 0, 0)` 後の live `PartPose`（`storePose()`）から中立姿勢を取得。
  2. `BodyRegionMatcher` に **15軸SAT OBB交差判定**＋**`Math.min(aabbOv, 8×8×8 OBB交差体積)`** を追加（`Spider` の回転した8脚のAABB膨張重複を `65.2% → 11.1%` へ削減、`Enderman` の面接触誤検出も防止）。
  3. 親子ソケット重複（`ratioMin < 0.35`）の対称処理（`Vex` の腕と胴体）および同一親の放射状分岐肢（`ratioMin < 0.20` かつ `|dot(axisX)| < 0.96`、`Spider` の脚付け根）を追加。`Illusioner` / `Silverfish` の安全保留は完全維持。
- **30組再検証結果（`core-lab` 177/177 passed・`MATCH_OK=13`, `FIT_OK=13`, `HELD=17`）**：
  - **`Spider → Spider` 成立**：11/11、`j=11/11`, `f=66`, `uv=66/66`, `bind=3.4e-16`, `conn=2.8e-16`, `gap=0.000`, `pair=0.0000`, `inv=0`, `build=6.5ms`。
  - **既存12組**（`biped`/`enderman`/`iron_golem` × `zombie`/`skeleton`/`enderman`/`iron_golem`）完全維持（`unskinnedBoundJoints=0`）。
  - **`Vex → Zombie/Skeleton`** 偽陽性再発なし（`PARTIAL` 5/6・4/6）、**`Spider ↔ 人型`** 8組すべて安全拒否。
  - **`Vex → Vex` の残存阻害要因**：領域分類は **6/6 `PRIMARY_SOLID`** に解消済みだが、ゼロ Entity 診断では `VexModel.setupAnim(null, ...)` が `entity.isCharging()` で NPE となるため羽が `+Z` に閉じたままとなり、`EF Vex`（羽を `±X` 展開）と X/Z 比率が反転して `NON_HOMOLOGOUS_PENDING (2/6)`。
- **更新済みプレビュー**：`.efpi-local/preview/index.html`（27.38 MB、30組、`ok=13`/`held=17`、12,688 frames、生成15.29s、Consoleエラー0件）。`spider→spider`（Bind Pose `draw 10.5ms` / `f=46/140` `draw 8.4ms`）および `vex→vex` 保留バナー（`5.3ms`）を実ブラウザ確認済。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の `spider → spider` 確認。
2. `Vex → Vex` 成立に向けた実 Entity または安全な羽展開 neutral pose 取得経路の検討。
3. 最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）。
4. 身体構造に応じた関節自由度・運動伝達量の適応、連続メッシュ変形、接地/IK等は `QUALITY` 工程へ移管。
