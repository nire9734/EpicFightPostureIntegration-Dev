# EFPI 4-Way Quality Viewer (`tools/quality`)

BIND / RETARGET の 4 方式（A/B/C/D）を、**実際の Java 実装の出力**によって同期再生・数値比較する恒久開発支援ツールです。

## Git 管理境界

- **Git 管理対象**: 本ディレクトリ（`viewer.html`・`FourWayExporter.java`・`build_viewer.py`・`README.md`）。
- **Git 管理対象外（`.efpi-local/` 専用）**: 実キャプチャ、第三者 MOD 由来のモデル・テクスチャ・アニメーション、生成済み `*_4way.json`・`manifest.json`・`summary.json`・ローカル HTML。

## 4 方式の定義

| 方式 | BIND | RETARGET | 実装 |
| --- | --- | --- | --- |
| A | 現行（実キャプチャ EF 出力） | 現行（実キャプチャ EF 出力） | `capture/*.json` の実フレームを無改変保持 |
| B | 現行 | 新方式（`REFERENCE_FIT`） | Java `PoseRetargeting.REFERENCE_FIT` |
| C | 新方式（`HumanoidBindRefiner` + `SkinningSubdivision`） | 現行 | Java `PoseRetargeting.CURRENT` |
| D | 新方式 | 新方式（`REFERENCE_FIT`） | Java `PoseRetargeting.REFERENCE_FIT` |

Java 側で全フレームの `model[]`・`skin[]`・メッシュ・Weight を出力し、HTML 側は描画のみを担当します（JS 側での BIND / RETARGET 再実装なし）。

### 生成状態・比較信頼性（`VIEW-02`）

各パネルのバッジは「生成できたか」と「基準一致しているか」を区別します（**生成成功 ≠ アニメーション品質の正常性**）。

- **基準一致確認済み (`VERIFIED_BASELINE`)**: 実 EF 出力と Java `PoseRetargeting.CURRENT` が `model`/`skin` とも `1e-4` 以内で一致。
- **生成成功 (`GENERATED`)**: 基準一致済みクリップから B/C/D を生成完了。
- **基準不一致 (`PARITY_MISMATCH`)**: `model` または `skin` が `1e-4` 超で乖離、または BIND 未変更時に A≠C。パネル上に「比較保留」バナーを表示。
- **描画資産不足 (`MISSING_RENDER_ASSETS`)**: ベースメッシュまたはテクスチャが不足。
- **未対応・生成不能 (`UNAVAILABLE`)**: `sourceFrames` 欠落または生成不能（他方式での代用なし）。

### 追加描画レイヤー（`VIEW-03`）

`tools/base/forge/ExtraLayerCaptureBridge.java` が本番と同じ `LivingRenderLayerReplay` / `SourceModelPreparation` スコープ下で各 `RenderLayer` を個別に Bind Pose で記録します。

- `primary_mesh_reuse`: 本体メッシュをそのまま再利用するレイヤー（例: 透過 ghost / 発光 / 目のレイヤー）。A/B/C/D の各変形姿勢に完全追従して描画。
- `static_bind_geometry`: 二次モデル・独自エフェクト等の非本体ジオメトリ。Skin Weight 未取得のため Bind Pose 表示時のみ描画し、アニメーション変形追従は未対応として明示。
- `conditional_not_emitted`: 取得時のエンティティ状態（HP・フェーズ・盾・騎乗等）で頂点 0 だった条件付きレイヤー。非表示理由を記録。
- `capture_error`: 取得時に例外が発生したレイヤー。

### 指標の制約（`METRIC-01`）

- 従来の `maxEdgeStretch`（`rawEdgeStretch`）は細分化前後で**異なる辺集合**を比較しており、また 1〜5mm 程度の関節切断面の微細エッジ（`sliver`）に大きく支配されます（例: Zombie の 1.1mm 肘エッジは現行 A でも `117.5×`）。そのため品質の優劣判定には使用しません。
- 併記する `commonMetrics`（`commonEdge(≥5cm) p95/max`・`areaDist p95/max`・`seamGapMax`・`vertDispVsA`）は、細分化前の**元メッシュ共通評価点**上で A/B/C/D を同一条件評価します。

## 実行方法

1. （初回・コード変更時）実キャプチャを取得:
   ```powershell
   powershell -ExecutionPolicy Bypass -File tools/base/run_forge.ps1 -Mods '.efpi-local/mods' -ProductionCandidate
   ```
2. Java `FourWayExporter` で 4 方式データを出力し `viewer.html` を配置:
   ```powershell
   py -3 tools/quality/build_viewer.py '.efpi-local/<captureRun>/capture' '.efpi-local/quality-4way' --scale root
   ```
   - ビューワー UI（`viewer.html`）のみ更新したい場合は `--skip-java` を付与すれば再抽出・Minecraft 再起動は不要です。
3. ローカル HTTP サーバーで開く（開発者による手動起動・停止運用）:
   - **[open_viewer.bat](open_viewer.bat) をダブルクリック**すると、`127.0.0.1:8765` で専用コンソールを起動し、既定のブラウザで `http://127.0.0.1:8765/viewer.html` を自動で開きます。
   - Python 3 未導入・再生データ（`viewer.html` / `manifest.json`）未生成・ポート `8765` 競合時はエラーメッセージを表示して停止します。
   - サーバーを停止するには、開いたコンソールウィンドウで `Ctrl+C` を押してください。
   - コマンドライン起動例:
     ```powershell
     py -3 -m http.server 8765 --bind 127.0.0.1 --directory '.efpi-local/quality-4way'
     ```

## カメラ・表示（`VIEW-01`）

- 既定背景は明るいニュートラルグレー（`#cfd5dd`）。ヘッダーのボタンで明色／暗色を全パネル一括切替可能。
- Minecraft/EF モデル正面（`-Z`）を基準に「正面」=`yaw=π`、既定は正面斜め（`yaw=π-0.35`）。

## データ形式（`schema: 3`）

- `manifest.json`: `{ scaleMode, targets: { <mobId>: { ..., fourWayFile } } }`
- `<mob>_4way.json`: `{ schema: 3, id, captureMode, scaleMode, texture, sourceDraw, extraLayers, references, variants: { A, B, C, D }, clips: { <clip>: { animation, selectionEligible, source, duration, frameCount, sourceFrames, variantStatuses, variants: { A, B, C, D } } }, summary }`
- `summary.json`: 全対象 Mob のパリティ誤差、`aVsC` 一致検証、体格比（`root`/`torso`/`shoulder`）、`maxPolarDistortion`、`upperTorsoVsChestA/C`、`commonMetrics`（`METRIC-01`）、追加レイヤー要約。
