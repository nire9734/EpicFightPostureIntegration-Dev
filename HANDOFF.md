# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`32587c3`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `79a4d38`：方式Bの元メッシュ形状・UV保持修正（局所Y平面 Sutherland–Hodgman クリッピング＋属性線形補間）。
  - `6ba2a1e`：簡易 `Y=0` 水平地面＋1 blockグリッド＋`Ground` ON/OFF切替。
  - `32587c3`：**5×6 異種基準骨格交差検証（30組：`FIT_OK=14`, 保留/拒否=16）・`BodyRegionMatcher` 分岐ハブ検出＆非ハブ鎖分割禁止・Ref/Target/Clip切替付き60fpsプレビュー**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [5×6 交差検証マトリクス](docs/ai/CROSS_RIG_MATRIX.md) ／ [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回実施した 5×6 交差検証要点（`32587c3`）
- **実登録基準資産5種を Forge 実Client から取得**（ローカル専用 `.efpi-local/dense60/sources/`）：`biped` (20j, 3動作9本) / `enderman` (21j, `GUARD_BREAK` 1本) / `iron_golem` (15j, 1本) / `vex` (17j, 1本) / `spider` (11j, 1本)。
- **汎用修正（Mob ID・関節名・閾値緩和なし）**：`BodyRegionMatcher` に (1) 子サブツリー皮膚有無による分岐ハブ判定（`enderman → enderman` が 6/6、`cost=0.053`、`gap=0.004` に改善）、(2) 非ハブ肢鎖の異部位分割禁止（`iron_golem → enderman` が `RA1/LA1→arms`, `RR1/LR1→legs` の正対応に改善）を追加。`core-lab` 177/177 passed。
- **主な成立ペア（全組 `bind=2.2–8.9e-16`, `conn=5.0e-16–1.2e-15`, `pair=0.0000`, `inv=0`）**：
  - `biped → zombie/skeleton/enderman/iron_golem` (回帰 4/4)
  - `enderman → zombie/skeleton/enderman/iron_golem` (4/4)
  - `iron_golem → zombie/skeleton/enderman/iron_golem` (4/4)
  - **偽陽性として記録**：`vex → zombie/skeleton`（6/6だが `Tail→left_leg`, `Hand_R→right_leg` 誤対応。自動選択フェーズで対処要）
- **安全保留（16/30）**：`vex`・`spider` 対象全10組は `VARIANT_CONFLICT_PENDING`（AABB重複ガード維持）、`spider` 基準→人型全4組は `PARTIAL_BODY_DIAGNOSTIC_PENDING`、`vex` 基準→`enderman/iron_golem` は `PARTIAL_BODY_DIAGNOSTIC_PENDING`。
- **60fps交差検証プレビュー**：`.efpi-local/preview/index.html`（27.48 MB、30組、`ok=14`/`held=16`、12,706 frames、生成17.52s、JSON検証済、Consoleエラー0件）。`iron_golem→zombie` / `enderman→iron_golem` / `iron_golem→enderman` および `spider→spider` 保留バナーを実ブラウザ目視確認済。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の交差検証確認（`Ref` / `Target` / `Clip` 切替）。
2. AABB重複判定に起因する `vex` / `spider` 保留の解消に向けた、実メッシュ/OBB交差＋関節可動構造に基づく身体領域分類の検討、および `vex → zombie/skeleton` 偽陽性の排除（自動適合性判定設計）。
3. 最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）。
4. 身体構造に応じた関節自由度・運動伝達量の適応、連続メッシュ変形、接地/IK等は `QUALITY` 工程へ移管。
