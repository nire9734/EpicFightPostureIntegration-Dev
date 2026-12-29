# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`79a4d38`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `7693a63`：複数Mob汎用性検証（Skeleton / Enderman / Iron Golem ＋ Vex / Spider）＋局所領域フィッティング＋優勢メッシュ子関節チェーン補完。
  - `cdec6bc`：60fpsプレビュー表示構成変更（`EF Source` ／ `方式B` ／ `Target Original`）・Nearest-Neighbor実テクスチャ表示・`Bind Pose` 切替・同一倍率/座標基準化。
  - `79a4d38`：**方式Bの元メッシュ形状・UV保持修正（AABB Box置換を廃止し、元ポリゴン保持＋分割対象のみ局所Y平面 Sutherland–Hodgman クリッピング・属性線形補間へ変更）**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回特定した原因と修正（`79a4d38`）
- **原因**：`ReferenceRigFitter.buildBoxFaces` が元ポリゴンを破棄して単一AABB Boxへ置換し、テンプレート面のUVを頂点インデックス順 `k=0..3` のままコピーしていたため、(1) `Iron Golem` の突出した3Dの鼻等の複数Cube・装飾形状が消失、(2) 全4 Mobで目・服・模様のUVが90°回転していた。
- **汎用修正（Mob ID・関節名・部位個別処理なし）**：
  - 非分割部位・`NESTED_ACCESSORY` は元ポリゴン・頂点順・UV・法線・色・材質・Texture Layerをそのまま複製（`emitPreservedPartFaces`）。
  - 2関節に分割される部位のみ、関節カット面 `y = cutY ± delta` で元ポリゴンを Sutherland–Hodgman クリッピングし、新規頂点の座標・法線・全UVセット・色を線形補間（`emitSplitPartFaces`）。
- **検証結果（`core-lab` 177/177 passed・`MeshUvFidelityProbe`・Biped 9 Clip）**：
  - `zombie`：`42f/168v → 62f/248v`、`uv=62/62`、`boxErr=0.0e+00`、`exactOrig=168/168`、`maxUvErr=0.0e+00`、`interp=80`、`maxInterpUv=0.0e+00`、`orphan=0`、`bindPos=2.2e-16`、`conn=7.2e-16`、`gap=0.116`、`pair=0.0000`、`inv=0`、`build=40.25ms`
  - `skeleton`：`42f/168v → 62f/248v`、`uv=62/62`、`boxErr=0.0e+00`、`exactOrig=168/168`、`maxUvErr=0.0e+00`、`interp=80`、`maxInterpUv=0.0e+00`、`orphan=0`、`bindPos=2.2e-16`、`conn=7.8e-16`、`gap=0.116`、`pair=0.0000`、`inv=0`、`build=13.64ms`
  - `enderman`：`42f/168v → 62f/248v`、`uv=62/62`、`boxErr=0.0e+00`、`exactOrig=168/168`、`maxUvErr=0.0e+00`、`interp=80`、`maxInterpUv=0.0e+00`、`orphan=0`、`bindPos=4.4e-16`、`conn=1.1e-15`、`gap=0.116`、`pair=0.0000`、`inv=0`、`build=13.37ms`
  - `iron_golem`：`48f/192v → 74f/296v`、`uv=74/74`、`boxErr=0.0e+00`、`exactOrig=192/192`、`maxUvErr=0.0e+00`、`interp=80`、`maxInterpUv=0.0e+00`、`orphan=0`、`bindPos=4.4e-16`、`conn=8.9e-16`、`gap=0.247`、`pair=0.0000`、`inv=0`、`build=17.59ms`
  - **テクスチャ付き60fpsプレビュー**：`.efpi-local/preview/index.html`（24.89 MB、4 mobs × 9 clips = 11,580 mob-frames、生成15.29s、Consoleエラー0件、`draw 10.4–22.4ms`）。`zombie` / `skeleton` / `enderman` / `iron_golem` 全4体で `Bind Pose` の形状・UVが `Target Original` とピクセル単位で一致（`iron_golem` の3Dの鼻・横並び赤目・苔模様を実ブラウザ確認済）。

## 残存課題・次の作業
1. ユーザーによる `.efpi-local/preview/index.html` の修正確認（`Bind Pose`・アニメーション再生）。
2. 第二段階：非Biped基準骨格（`spider/neutralized` 11t）の適用検証、および重複部（`vex` の腕・翼）の取扱い整理。
3. 最新HEADでの **Forge/NeoForge関連テスト・NeoForge実Client診断・正式FULL/Client CI・heap/GPU実測**、および **`INTEGRATION.1` 最小本番接続**（別承認）へ進む。
4. 連続メッシュ変形・`socketGap`高度補正は予定どおり `QUALITY.3` へ移管。
