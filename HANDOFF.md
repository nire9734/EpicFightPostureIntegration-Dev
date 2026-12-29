# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`7693a63`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `04ca624`：方式 B（`ReferenceRigFitter`）の比例スケール付き非root局所並進デルタ伝達修正。
  - `7693a63`：**複数Mob汎用性検証（第一段階：Skeleton / Enderman / Iron Golem ＋ 第二段階候補：Vex / Spider）＋局所領域フィッティング＋優勢メッシュ子関節チェーン補完＋Mob切替付き60fpsプレビュー**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回実施した複数Mob汎用性検証（`7693a63`）
- **Forge実Client Capture（opt-in `efpi.densePreviewDir`）**：`skeleton` / `enderman` / `iron_golem` / `vex` / `spider` の baked `ModelPart` スナップショットを `.efpi-local/dense60/mobs/` へローカル保存（すべて `staticOwner=PROTECTED`、検証時のみ未知Mob扱い）。登録済み非Biped資産も確認：`epicfight:enderman/neutralized` (21t)・`epicfight:spider/neutralized` (11t)・`epicfight:vex/neutralized` (17t)・`epicfight_posture_integration:iron_golem/neutralized` (15t)。
- **発見した汎用アルゴリズム不足と修正（Mob ID・関節名・固定座標なし）**：
  1. **全体AABB比による関節配置歪み**：`Enderman` の `ef:7/8`（腰・胸）が胴体下端 `y=1.625` へ潰れ、股関節 `ef:1/4` が脚中腹 `y=1.035` へ低下、`Skeleton` の股関節幅が細い腕に引っ張られ `±0.093` に縮小していた → 各対応領域の `(srcRegionBox -> tgtPartBox)` 局所正規化フィッティングへ変更。
  2. **長脚Mobの膝関節未分割**：`Enderman` は近位 `ef:1/4`（大腿）が対応し、子に `Leg`（84頂点）と補助 `Knee`（24頂点）の2つが存在するため `socketed=3` で脚が剛体化し、プレビュー上で両脚が交差して見えた → 頂点数2倍以上の優勢メッシュ子関節を自動追加し `socketed=5`（膝屈曲あり）へ修正。
  3. **`maxPairwiseSpacingError` 診断の親ローカル化**：非一様な肩幅・股関節幅を正しく尊重した際に全体比基準で誤検出しないよう、親ローカル座標系でのアニメ変位デルタ差へ修正（全4 Mobで `0.0000`）。
- **第一段階・第二段階結果（`core-lab` 177/177 passed）**：
  - `zombie`（回帰基準）：6/6一致、`20/20`、`socketed=5`、`uv=72/72`、`conn=7.2e-16`、`gap=0.116`、`pair=0.0000`、`inv=0`、`build=42.98ms`
  - `skeleton`：6/6一致、`20/20`、`socketed=5`、`uv=72/72`、`conn=7.8e-16`、`gap=0.116`、`pair=0.0000`、`inv=0`、`build=18.32ms`
  - `enderman`：6/6一致（注：`hat`が`head`より小さいため包含判定が逆転するが同中心で追従）、`20/20`、`socketed=5`、`uv=72/72`、`conn=1.1e-15`、`gap=0.116`、`pair=0.0000`、`inv=0`、`build=12.70ms`
  - `iron_golem`：6/6一致、`20/20`、`socketed=5`、`uv=66/66`、`conn=8.9e-16`、`gap=0.247`、`pair=0.0000`、`inv=0`、`build=13.26ms`
  - `vex`（第二段階候補）：`VARIANT_CONFLICT_PENDING`（3/5部分一致、腕と胴体の重複で安全保留）
  - `spider`（第二段階候補）：`VARIANT_CONFLICT_PENDING`（1/11部分一致、8脚のラジアル重複・非人型構造で安全保留）
- **マルチMob 60fpsプレビュー**：`.efpi-local/preview/index.html`（37.31 MB、4 mobs × 9 clips = 11,580 mob-frames、生成21.39s、JSON検証済、Consoleエラー0件、`draw 7.7–10.1ms`）。`skeleton` / `enderman` / `iron_golem` の各フレームを実ブラウザで目視確認済み（`enderman` の膝屈曲修正・`iron_golem` の脚分離としゃがみ姿勢再現を確認）。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の4 Mob目視確認。
2. 第二段階：非Biped基準骨格（`spider/neutralized` 11t）の適用検証、および重複部（`vex` の腕・翼）の取扱い整理。
3. 最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）へ進む。
4. 連続メッシュ変形・`socketGap`高度補正は予定どおり `QUALITY.3` へ移管。
