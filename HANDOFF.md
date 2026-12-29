# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`a0e5491`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `8694d6a`：汎用運動階層再構築・Root伝達分離（`efpi:motion-root`）・全身接続性診断・Z-bufferプレビュー化。
  - `a0e5491`：形状依存の細長比判定（`>1.8`）を **運動要求に基づく汎用的な不足関節検出（`maxRelativeAngleDeg > 5.0°`）** へ置換。胴体（`ef:7→ef:8`、最大34.0°–40.2°）が自動的に腰（`r0/4:body`）と上胸仮想関節（`efpi:common-hinge/r0/4:body`）へ分割され、`head`/`left_arm`/`right_arm` が上胸へ接続。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 設計書: [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番Patch・Renderer・HUD・CE・ダメージ・同期は未変更。

## 最新検証結果（`a0e5491`、全9実Biped Clip横断）
- **構成**: `orig=8 + virt=6`（`efpi:motion-root` + 胴体 + 四肢4）、`reparented=7`、`facesUv=72/72`、`bindPos=2.22e-16`。
- **全9 Clip（`GUARD_BREAK` 1 / `EXECUTION` 6 / `ASSASSINATION` 2）**:
  - `rootErr = 0.0e+00`、`connDrift = 2.8e-16–5.6e-16`、`inv = 0`、`rootTrans = 0.920–2.020`（非拡大）。
  - `socketGap`: `0.01327`（暗殺）/ `0.04643`（`GUARD_BREAK`）/ `0.06867`（処刑大剣・剣・短剣）/ `0.11572`（処刑特大・槍・太刀）。腰→胸の水平ねじり角コーナー由来（`QUALITY.3` 連続メッシュ移管対象として明示表示）。
- **テスト**: `core-lab` 全純テスト **177/177 passed（3s、`--offline --daemon`）**。
- **実ブラウザZ-bufferプレビュー確認（`.efpi-local/preview/index.html`、7.42 MB、ローカル限定）**:
  - Consoleエラー **0件**。`GUARD_BREAK guard_break1` Frame `2/9`（`0.117s`）で腰〜上胸の仮想関節による胴体屈曲と、頭・両腕の上胸追従を目視確認済み。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html`（`GUARD_BREAK` 2/9 `0.117s` 含む）の再確認。
2. 承認後、[INTEGRATION.1_CONNECTION_DESIGN.md](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md) に基づく `INTEGRATION.1` 最小本番接続、および最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測** へ進む。新規本番接続は別承認。
