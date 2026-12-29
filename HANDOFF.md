# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`8694d6a`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。`23fe0a9` 以降：
  - `3c0cb04`：プレビュー初回 `rAF` 負 `dt` クラッシュ修正（実ブラウザ確認済み）。
  - `8694d6a`：**`CommonBodyRigBuilder` の汎用運動階層再構築・Root伝達分離（`efpi:motion-root`）・全身接続性診断（`connDrift`/`rootErr`/`rootTrans`）** および **`PreviewExporter` ピクセル単位Z-buffer化**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 方針整理・設計書: [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番Patch・Renderer・HUD・CE・ダメージ・同期は未変更。

## 最新検証結果（`8694d6a`、全9実Biped Clip横断）
- **再構築運動階層（解剖名・Mob ID・人型判定なし、`reparented=7`、`orig=8 + virt=5`）**:
  - `r0` (management root) → `efpi:motion-root`（`RootTransferMode.ROTATION_AND_VISUAL_OFFSET`、非拡大視覚オフセット）
  - `efpi:motion-root` → `body` → `head` → `hat`、`body` → `left_arm`/`right_arm`（各遠位仮想ヒンジ）、`efpi:motion-root` → `left_leg`/`right_leg`（各遠位仮想ヒンジ）
- **数値結果（単一共通Rig/Mesh・`facesUv=66/66`・`bindPos=6.36e-17`）**:
  - 全9 Clip（`GUARD_BREAK` 1 / `EXECUTION` 6 / `ASSASSINATION` 2）：**`rootErr = 0.0e+00`**、**`connDrift = 2.2e-16–5.6e-16`**、**`socketGap = 0.00000–0.00015`**、**`inv = 0`**、`rootTrans = 0.920–2.020`（非拡大）。
- **テスト**: `core-lab` 全純テスト **177/177 passed（5s、`--offline --daemon`）**。
- **実ブラウザZ-bufferプレビュー確認（`.efpi-local/preview/index.html`、7.31 MB、ローカル限定）**:
  - Consoleエラー **0件**。`GUARD_BREAK` (5/9) および `ASSASSINATION` (5/9) で体幹の傾き・転倒・膝/肘屈曲・Root追従・Z-buffer深度順を目視確認済み。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html`（Z-buffer版）の再確認。
2. 承認後、[INTEGRATION.1_CONNECTION_DESIGN.md](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md) に基づく `INTEGRATION.1` 最小本番接続、および最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測** へ進む。新規本番接続は別承認。
