# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`43baf9e`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `e8c7f1a`：方式 B（`ReferenceRigFitter`）試験実装・A/B比較プレビュー・単体テスト。
  - `43baf9e`：**opt-in 実時刻 60fps 原資産キャプチャ（`-PefpiDensePreviewDir` / `AnimationClip.getPoseInTime`）＋コンパクト格納（静止ジオメトリ1回＋フレーム別関節行列→ブラウザ側JSスキニング）＋60fps/30fps・コマ送り対応プレビュー**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 最新検証結果（`43baf9e`、実時刻 60fps・2,895 frames）
- **Forge 実Client 60fps キャプチャ**: **EXIT=0（1m46s）**、`.efpi-local/dense60/` に10 `.efpidense` 取得（ローカル限定・約2.9 MB）。
- **コンパクト A/B 比較 HTML**: `.efpi-local/preview/index.html`（**13.31 MB、9 Clip・2,895 frames、生成 10.27s**、Python JSON検証 OK）。
  - 旧9フレーム版（8.72 MB）に対し **36倍のフレーム数で容量1.5倍（4.6 KB/frame・3体分）**。
- **全2,895フレーム変形指標**:
  - 方式 A（14関節）: `connDrift = 6.1e-16–8.9e-16`、`lenDrift = 5.0e-16–6.7e-16`、`inv = 0`。
  - 方式 B（20関節）: `connDrift = 5.6e-16–7.8e-16`、`lenDrift = 5.6e-16–7.8e-16`、`inv = 0`。
- **実ブラウザ確認**: **Consoleエラー0件**、`draw: 8.0–11.9 ms`、`60 fps`（1フレーム送り）・`30 fps`（2フレーム送り）・`Pause`/`◀`/`▶`/シークバー・`GUARD_BREAK` (8/121, `0.117s`) の3体一致を目視確認済み。

## 次の作業
1. ユーザーによる `.efpi-local/preview/index.html`（60fps/30fps版）の目視確認。
2. 方式 B 主方式化の正式承認後、固有追加部位（翼・尻尾等）保持確認、最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）へ進む。
