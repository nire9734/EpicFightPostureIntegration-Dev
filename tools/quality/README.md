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

Java 側で全フレームの `model[]`・`skin[]`・メッシュ・Weight を出力し、HTML 側は描画のみを担当します（JS 側での BIND / RETARGET 再実装なし）。未生成の方式は代用せず「未生成」と明示します。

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
3. ローカル HTTP サーバーで開く:
   ```powershell
   py -3 -m http.server 8765 --directory '.efpi-local/quality-4way'
   ```
   ブラウザで `http://localhost:8765/viewer.html` を開きます。

## データ形式（`schema: 2`）

- `manifest.json`: `{ scaleMode, targets: { <mobId>: { ..., fourWayFile } } }`
- `<mob>_4way.json`: `{ schema: 2, id, captureMode, scaleMode, texture, sourceDraw, references, variants: { A, B, C, D }, clips: { <clip>: { animation, selectionEligible, source, duration, frameCount, sourceFrames, variants: { A, B, C, D } } }, summary }`
- `summary.json`: 全対象 Mob の Q-01 パリティ誤差（`PoseRetargeting.CURRENT` vs 実 EF 出力）、Q-05 体格比（`root`/`torso`/`shoulder`）、`maxPolarDistortion`、`maxAvsBJointDelta`、`upperTorsoVsChestA/C`、`maxEdgeStretchRatioA/C`。
