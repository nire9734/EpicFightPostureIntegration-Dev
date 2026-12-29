# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`e8c7f1a`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `a0e5491`：方式 A（`CommonBodyRigBuilder`）の運動要求ベース不足関節検出（胴体屈曲修正）。
  - `e8c7f1a`：**方式 B（`ReferenceRigFitter`：基準骨格フィッティング）試験実装・3者並列A/B比較プレビュー・単体テスト追加**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 最新検証結果（`e8c7f1a`）
- **A vs B（Zombie × 全9実Biped Clip・81 samples・負例5件）**:
  - 方式 A（`CommonBodyRigBuilder`）：14関節（`reparented=7`、`>5.0°`閾値依存）、`totalMs=137.71`、UV `72/72`、`rootErr=0`、`connDrift=2.8–5.6e-16`、`gap=0.01327–0.11572`、`inv=0`、負例5/5 `PENDING`。
  - **方式 B（`ReferenceRigFitter`・主方式推奨）**：**20関節（基準階層100%保持、`reparented=0`、閾値0、Tool/Elbow/Knee/Shoulder 9関節保持）**、`buildMs=5.59–6.63` / `totalMs=83.83`（**1.64×高速**）、UV `72/72`、`bindPos=4.44e-16`、`rootErr=2–3e-16`、`connDrift=3.3–5.0e-16`、`gap=0.01327–0.11572`、`inv=0`、負例5/5 `PENDING`。
- **テスト**: `core-lab` 全純テスト **177/177 passed（6s、`--offline --daemon`）**。
- **実ブラウザ3者並列A/Bプレビュー（`.efpi-local/preview/index.html`、8.72 MB、ローカル限定）**:
  - Consoleエラー **0件**。`GUARD_BREAK` (2/9, `0.117s`) および `EXECUTION colossalsword` (3/9, `1.567s`) で `EF Source (20)` / `A (14)` / `B (20)` の3体一致を目視確認済み。

## 次の判断・作業
1. ユーザーによる `.efpi-local/preview/index.html` の3者並列比較確認と、**方式 B（`ReferenceRigFitter`）を INTEGRATION 主方式とする判断**。
2. 承認後、固有追加部位（翼・尻尾等）の保持設計確認、最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）へ進む。
