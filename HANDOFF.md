# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 方針整理（2026-12-29 JST）：**INTEGRATION工程は汎用基盤の機能的成立を優先**し、高度な連続メッシュ/LBS/DQS/細分化/重み最適化等は **`QUALITY` 工程へ移管**。詳細は [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。41工程総数・正式進捗13/41・既存安全基準は不変。
- 現行コードHEAD **`23fe0a9`**（`origin/4.0.0` 一致、`03353c3` から UV/法線/色/材質継承 66/66・`MeshRebuildStrategy` 境界 `SOCKETED_RIGID_HINGE`・`retargetPose` 共通化・ローカル3D HTML5プレビュー生成器 `tools/preview/PreviewExporter.java` を追加）。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 固定3.5.0 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`、公開repo、第三者資産、本番Patch/Renderer/HUD/CE Task/damage/syncは変更禁止。

## 今回達成した3本柱（ローカル確認済み）
1. **オフライン対話型3D研究プレビュー完成（目視確認可能）**
   - ローカル出力: `.efpi-local/preview/index.html`（8.36 MB、**9実Biped Clip**・**66/66 UV継承**、外部CDN/サーバー/npm不要、ブラウザでそのまま開くだけ）。
   - 比較: **EF Source ／ Target Original (Bind) ／ Rebuilt Common Rig (Socket)** を3体並列表示。再生/停止/シーク/速度・カメラ回転/拡大/視点切替・Solid/Skin Weight/UV Checker/Normal RGB・Wireframe・Armature（元関節/仮想ヒンジ色分け）・HUD（`socketGap`/`maxDisp`/`lenDrift`/`inv`/`UV継承`）。
   - 第三者由来geometry/poseは `.efpi-local/` 限定（Git未追跡）。生成器 `tools/preview/PreviewExporter.java` のみGit保存。
2. **将来の連続メッシュ差替に備えた責務分離・UV継承**
   - `CommonBodyRigBuilder` に `MeshRebuildStrategy.SOCKETED_RIGID_HINGE`・`RebuiltArtifact`・`retargetPose()` を追加し、元モデルのUV/法線/色/材質を継承（`ABSENT`/`UNKNOWN`は偽装せず維持）。
   - `core-lab` 全純テスト **177/177 passed（8s、`--offline --daemon`）**。
3. **`INTEGRATION.1` 本番接続設計（承認待ち）と `QUALITY` 移管記録を確定**
   - [INTEGRATION.1_CONNECTION_DESIGN.md](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md) に、Armature/Patch競合防止・非人型自動入口・3動作事前適格性・Client/Server整合性・初期化失敗ロールバック・キャッシュ/ライフサイクル・I2–I5循環依存整理・`QUALITY`移管資産を記録。

## 残存未実施・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` のローカル目視確認（隙間・突出・面反転・自己交差・運動方向）。
2. 承認後、本番接続設計に基づく `INTEGRATION.1` 最小接続、または最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client検証・正式FULL/Client CI・heap/GPU実測** へ進む。新規本番Patch/Renderer/HUD/CE/ダメージ/ネットワーク接続は別承認。
