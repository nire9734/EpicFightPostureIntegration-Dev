# HANDOFF — 比較基盤追加修正（PARITY-01 / VIEW-01〜03 / METRIC-01）完了・再視覚評価待ち（`feature/animation-quality`）

- 作業ブランチ: **`feature/animation-quality`**（分岐元: `feature/body-profile-compatibility` / `93da403731995d8fe18d91db8fa8cd4b0bc942fc`）。
- 保全基準ブランチ: `feature/body-profile-compatibility`（検証済み基準として未変更維持・コード固定 `b214da24d9f45885f5192bc845e74b650ae01954` / FULL CI Run [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558) 全 3 ジョブ success）。
- **正式完了承認済み**: `ARCH` / `DETECT`（CI Run `52773480054`）・`MULTIPART`（code `b214da2`・FULL CI Run `52876084558`。**一般 Multipart 既定有効化は未承認・既定 `false` 維持**）。
- **プロトコル・本番経路**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4`、既存 EF/CE 本番処理・移動・戦闘イベント・同期・Multipart 保護・`src/main` Mixin は**未変更**。

## 今回の修正結果（`PARITY-01` / `VIEW-01〜03` / `METRIC-01`）

| ID | 原因・対応内容 | 検証根拠 |
| --- | --- | --- |
| **PARITY-01** | **根本原因**: `BaseCapture.joint()` は DFS 巡回順で `joints[]` を出力するのに対し、`model[]`/`skin[]`/`sourceFrames`/`mesh.joints` は実 `joint.getId()` 添字。`minecraft:enderman`（21関節）のみ DFS 順≠ID 順（`Knee_R=18` が index 3 等）のため、`FourWayExporter.parseBindRig()` で添字がずれていた。<br>**汎用修正**: `parseBindRig()` を実 `joint.getId()`（`0..n-1` 連続一意検証・不正時は fail-closed）に正規化。Mob 固有例外ゼロ。`BindRetargetQualityTest` に非 DFS 順回帰テストを追加。BIND 未変更時の `A=C` 一致検証を追加。 | **全 10 Mob・全 30 クリップで `parityOk=True`**（`model ≤ 1e-6`, `skin ≤ 2e-6`）。Enderman 3 クリップ（`gb`: `m=0/s=1e-6`, `exec`: `m=1e-6/s=1e-6`, `assass.`: `m=1e-6/s=1e-6`）のメッシュ破綻が完全解消、`A=C` 一致も `≤ 2e-6`。 |
| **VIEW-01** | 既定キャンバス背景を明色ニュートラルグレー（`#cfd5dd`）へ変更し、全パネル一括の「暗色背景 / 明色背景」切替を追加。グリッド（X/Z 軸強調）・骨格・Wire・通知色を両テーマで最適化。<br>**正面カメラ修正**: MC/EF モデル正面は `-Z` だが旧 `yaw=0` は `+Z`（背面）を向いていたため、`正面`=`yaw=π`・既定=`yaw=π-0.35` に修正。 | 実ブラウザ検証で明色既定・明/暗切替・`minecraft:zombie` 正面で顔/胸が正面投影されることを確認。 |
| **VIEW-02** | 一律 `OK` バッジを廃止し、`基準一致確認済み` / `生成成功`（≠品質保証をツールチップ明記）/ `基準不一致`（比較保留バナー表示）/ `描画資産不足` / `未対応・生成不能` の 5 状態を区別。 | 実ブラウザで A=`基準一致確認済み`・B/C/D=`生成成功` の表示を確認。 |
| **VIEW-03** | 取得ツール専用 [tools/base/forge/ExtraLayerCaptureBridge.java](tools/base/forge/ExtraLayerCaptureBridge.java) を追加し、本番と同じ `LivingRenderLayerReplay` / `SourceModelPreparation` スコープ下で各 `RenderLayer` を個別取得（`.efpi-local/forge-base-20261231-025835-846/`、**9 枚の実 PNG テクスチャ抽出**）。`FourWayExporter` (`schema: 3`)・`build_viewer.py`（インライン化）・`viewer.html`（`レイヤー` ON/OFF・`実α`/`α強調` 切替・`#layers-bar` 誠実表示）へ汎用接続。 | **`Maledictus_Layer`**（`maledictus_ghost.png`, `primary_mesh_reuse`, `α=0.24`）が A/B/C/D で胴体/翼に追従表示。`Netherite_Monstrosity_Layer/Layer2/Flare`・`Scylla_Snake_Layer`・`LayerGenericGlowing`・`SpiderEyesLayer` も追従可。`EnderEyesLayer` は `static_bind_geometry`（Bind 静止のみ・変形未対応）、条件非表示レイヤー（`Maledictus_Cicle_Layer`/`Ignis_Armor_Crack_Layer` 等）は理由付きで明示。 |
| **METRIC-01** | `rawEdgeStretch` が細分化前後で異辺集合を比較しかつ 1〜5mm の微細エッジ（`sliver`）に支配される制約（Zombie 1.1mm 肘エッジで A から `117.5×`）を HUD・`README.md` に明記。元メッシュ共通評価点指標（`commonEdge(≥5cm) p95/max`・`areaDist p95/max`・`seamGapMax`・`vertDispVsA`）を追加。 | `Netherite Monstrosity` は `rawEdgeStretch` `1.42→2.71×` だが共通辺 `commonEdge(≥5cm, n=2540) p95 = 1.000×`、`seamGapMax = 0m`。 |

## 再検証結果

- **Forge 1.20.1 実再キャプチャ**: `tools/base/run_forge.ps1 -Mods '.efpi-local/mods' -ProductionCandidate` → `.efpi-local/forge-base-20261231-025835-846/capture/`（`BUILD SUCCESSFUL in 2m 20s`・全 10 Mob `native_pair_captured`・全 30 クリップ取得・追加レイヤー例外 0）。
- **ネイティブ Replay 検証（範囲限定）**: `py -3 tools/base/replay.py ... --sample-step 4 --no-crossings` → `targets=10 evaluated=10 nativePairs=10 sampledClips=30 replayVertexMax=1.0584e-06 replayDrawMax=1.06409e-06`（全フレーム頂点・描画一致検証済み。※`region_crossings` は `crossings=off`、重計算辺/面/seam は `sampleStep=4`）。
- **単体テスト（XML 照合済み）**:
  - Forge 1.20.1 `BindRetargetQualityTest`: **`11/11 passed`** (`0 skipped, 0 failures, 0 errors`, `0.125s`)
  - NeoForge 1.21.1 `BindRetargetQualityTest`: **`11/11 passed`** (`0 skipped, 0 failures, 0 errors`, `0.138s`)
- **実ブラウザ検証**（`http://127.0.0.1:8765/viewer.html`、**検証終了後に停止済み・現在稼働サーバーなし**）: JS コンソールエラー **0**、HTTP 4xx/5xx **0**（11/11 成功）。明色/暗色背景切替、正面投影（Zombie）、Enderman `guard_break` 1.000s（破綻解消）、Maledictus `Maledictus_Layer`（`実α`/`α強調`/OFF 切替 & `execution` 再生 `0.000→3.850s`）、Monstrosity `execution` 2.000s（発光 3 レイヤー）、Ignis `guard_break`（`Ignis_Shield_Layer`）を確認。
- **手動起動スクリプト**: [tools/quality/open_viewer.bat](tools/quality/open_viewer.bat)（ダブルクリックで `127.0.0.1:8765` 起動＋既定ブラウザ自動起動、`Ctrl+C` 停止、Python未導入/データ未生成/ポート競合チェック付き、リポジトリ相対パスのみ）。今後は開発者自身で起動・停止し、AI は検証後必ず停止する。

## 残存制約・次の作業

- **開発者による再視覚評価待ち**（`BIND`/`RETARGET` 正式完了・本番接続・既定採用は再視覚評価後）。
- **確認済み残存制約（誠実記録）**:
  1. `Ignis_Shield_Layer`: 取得時状態により `entity_cutout_no_cull`（`α=1.00`）で本体メッシュ上に盾テクスチャが重畳描画されるため、正面 `guard_break` 0.0s では胴体・頭部の大半が盾で遮蔽される（`レイヤー` チェックボックス OFF で本体装甲を確認可能）。
  2. `EnderEyesLayer`: `HumanoidModel` 系で `HierarchicalModelLayerMeshMixin` 非対象のため `static_bind_geometry`（Bind Pose 静止のみ、アニメーション時の追従未対応）。
  3. 取得時エンティティ状態で頂点 0 の条件付きレイヤー（`Maledictus_Cicle_Layer`, `MaledictusRiderLayer`, `Ignis_Armor_Crack_Layer`, `Scylla_Eye_Spark_Layer`, `CustomHeadLayer`/`ElytraLayer`/`ItemInHandLayer`/`HumanoidArmorLayer` 等）は非表示理由付きで記録のみ（未再現）。
  4. `tools/base/replay.py` の `region_crossings`（全フレーム三角形交差）は時間都合で `--no-crossings`（未実施・合格扱いせず）。
- **承認境界**: 一般 Multipart 既定有効化、新方式の本番接続・既定採用、`BIND`/`RETARGET` 正式完了、`SPIDER`/`SELECT`/`QUALITY` 拡張、`main` 統合、旧ブランチ削除、公開は未承認。
