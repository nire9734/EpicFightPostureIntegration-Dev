# HANDOFF — BIND / RETARGET 並行研究開発開始・初期試作＆4方式数値比較完了（`feature/animation-quality`）

- 作業ブランチ: **`feature/animation-quality`**（分岐元: `feature/body-profile-compatibility` / `93da403731995d8fe18d91db8fa8cd4b0bc942fc`）。
- 保全基準ブランチ: `feature/body-profile-compatibility`（検証済み成果として未変更維持・コード固定 `b214da24d9f45885f5192bc845e74b650ae01954` / FULL CI Run [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558) 全 3 ジョブ success）。
- **正式完了承認済み**: `ARCH` / `DETECT`（CI Run `52773480054`・code `0022078`）、`MULTIPART`（検証範囲内・code `b214da2`・FULL CI Run `52876084558`。**一般 Multipart 既定有効化は別途判断・既定 `efpi.enableMultipartProductionCandidate=false` 維持**）。
- **次バージョン工程（[ROADMAP](docs/ROADMAP.md)）**: `BASE → ARCH → DETECT → MULTIPART → BIND / RETARGET（並行） → VERIFY → RELEASE`（`SPIDER`・`SELECT`・`QUALITY` 延期）。
- **プロトコル・本番実行経路**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4`、既存 EF/CE 本番処理・移動・戦闘イベント・同期・Multipart 保護は**未変更**。

## 初期実装・共通契約（`common/src/main/java/.../compat/humanoid/retarget/`・本番未接続）

| ファイル | 役割 |
| --- | --- |
| `AffineMat3x4.java` | 純 Java 17 倍精度 3×4 アフィン＋Higham 極分解（旧 4.0.0 `AffineBindMotion.factor()` 選択移植。非剛体歪み除去・反転/特異/非有限行列拒否） |
| `RigQualityContracts.java` | **BIND ↔ RETARGET 共通入出力契約**（`BindRig` / `RetargetOptions` / `RetargetPose` / `PoseRetargeter` / `ComparisonVariant` A・B・C・D） |
| `PoseRetargeting.java` | `CURRENT`（現行基準 A/C）と `REFERENCE_FIT`（旧 4.0.0 `ReferenceRigFitter.applySourcePose()` 選択移植 B/D：極分解回転・非拡大 Root 視覚オフセット・比例非 Root 局所並進・未対応補助関節保持） |
| `HumanoidBindRefiner.java` | 汎用・opt-in `BIND` 改善試作（① 逆転胴体軸復元 `CHEST.y <= ROOT.y`、② 水平非脚ブランチ検出・`TORSO (7)` 再割当、③ `+Y` 安全胴体 Weight）。巨大立方体細分化は既存 `SkinningSubdivision` を再利用 |
| `BindRetargetQualityTest.java` | 同一性・Bind 保持・極分解・反転拒否・Root モード・比例局所並進・補助関節保持・`Maledictus`/`Ignis`/正常対照・4 方式分離の単体テスト |

- **テスト結果**: Forge 1.20.1（Java 17）**`BindRetargetQualityTest` 7/7 passed**（`57s`）、NeoForge 1.21.1（Java 21）**`BindRetargetQualityTest` 7/7 passed**（`30s`）。`neoforge-1.21.1/build.gradle` 変更不要（`compat/humanoid/retarget/**` は既存 source/test set に含まれる）。

## 4 方式（A/B/C/D）実キャプチャ数値評価（`.efpi-local/forge-base-20261230-094417-555/capture/`・ローカル保全 `.efpi-local/bind-retarget-4way/report_4way.json`）

| 対象 | クリップ（`eligible`） | 観測された改善（A/B → C/D） | A vs B 関節変位差 |
| --- | --- | --- | --- |
| **Maledictus**（`ratio=1.882`）<br>逆転 `CHEST.y: 1.275→1.856` | `guard_break` (`true`)<br>`execution` (`true`)<br>`assassination` (`false`/診断) | 上体 vs `CHEST(8)` 誤差:<br>`1.959m → 0.000m`<br>`2.127m → 0.000m`<br>`0.526m → 0.000m` | `0.107m`<br>`0.099m`<br>`0.270m` |
| **Ignis**（`ratio=1.775`）<br>水平非脚 240 頂点 → `TORSO(7)` | `guard_break` (`true`)<br>`execution` (`true`)<br>`assassination` (`false`/診断) | 水平腰装甲 vs `TORSO(7)` 振れ:<br>`0.879/0.877m → 0.000m`<br>`1.170/1.171m → 0.000m`<br>`1.438/1.408m → 0.000m` | `0.094m`<br>`0.087m`<br>`0.238m` |
| **Netherite Monstrosity**（`ratio=2.209`）<br>未細分化脚 `1.81m`（中間頂点 0） | `guard_break` (`false`/診断) | 未細分化脚コード崩れ `0.489m`（`SkinningSubdivision` 16 分割で辺伸縮 `1.049×`） | `0.146m` |
| **正常対照**（`Coral Golem` / `Zombie` / `Skeleton` / `Iron Golem`） | 全 3 種 (`true`) | `BIND C` による変化 **0**。`Zombie` A vs B `<= 0.00003m`、`Iron Golem`（固有骨格）`0.00000m`、`Coral Golem`（`ratio=0.655`）`0.042/0.039/0.106m` | — |

- 全 7 体・全クリップで **Bind Pose 保持誤差 `<= 1.7e-7`**（float キャプチャ精度、`double` 厳密 `~1e-16`）、`RETARGET B/D` は EF 実クリップの非剛体歪み（`5.4e-4` / `6.0e-4` / `9.1e-4`）を除去、`root_delta = 0.0000`（`ROTATION_ONLY`）。

## 残存課題・次の改善方針

- **未接続・未検証**: `BIND C` / `RETARGET B` の実アダプタ接続（`ModelPartHumanoidMeshAdapter` への `SkinningSubdivision` 導入、`HumanoidSkeletonResolver` / `HumanoidSkinWeightResolver` の opt-in 接続）、4 方式の視覚比較基盤（HTML 方式またはゲーム内方式）。
- **`Netherite Monstrosity` 再キャプチャ**: 現行ローカルキャプチャは `MULTIPART` 完了前のもので `guard_break`（診断）のみ。`efpi.enableMultipartProductionCandidate=true` 下で `execution` 含む再取得と、**脚部細分化単独 vs 外側 `KNEE` ピボット（`+0.212m`）補正**の分離評価が必要。
- **`Ignis` 境界頂点**: `256` 水平腰装甲頂点のうち `240` が単独再割当対象、残り `16` 混合境界頂点の実形状確認が必要。
- **同期契約制約**: `BIND C` の Weight/細分化は Client 描画のみ、胴体ピボット補正は既存 `rig-sync v4` 17 関節形式内。一方 `RETARGET B` の実行時姿勢変換は本番接続時に **Server Part 追従との姿勢整合** が必須。
- **承認境界**: 初期実装段階のため開発者の手動実機検証はまだ不要。一般 Multipart 既定有効化、新方式の本番既定採用、大規模通信変更、`main` 統合、既存ブランチ削除、公開は未承認。
