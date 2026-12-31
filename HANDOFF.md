# HANDOFF — 4方式 HTML ビューワー成立・監査指摘 Q-01〜Q-06 対応完了（視覚比較待ち・`feature/animation-quality`）

- 作業ブランチ: **`feature/animation-quality`**（分岐元: `feature/body-profile-compatibility` / `93da403731995d8fe18d91db8fa8cd4b0bc942fc`）。
- 保全基準ブランチ: `feature/body-profile-compatibility`（検証済み成果として未変更維持・コード固定 `b214da24d9f45885f5192bc845e74b650ae01954` / FULL CI Run [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558) 全 3 ジョブ success）。
- **正式完了承認済み**: `ARCH` / `DETECT`（CI Run `52773480054`）・`MULTIPART`（code `b214da2`・FULL CI Run `52876084558`。**一般 Multipart 既定有効化は未承認・既定 `false` 維持**）。
- **プロトコル・本番経路**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4`、既存 EF/CE 本番処理・移動・戦闘イベント・同期・Multipart 保護は**未変更**。

## 監査指摘 Q-01〜Q-06 対応結果

| ID | 対応内容 | 検証根拠 |
| --- | --- | --- |
| **Q-01** | 最新コード＋`efpi.enableMultipartProductionCandidate=true` で実キャプチャ再取得（`.efpi-local/forge-base-20261231-023013-350/capture`・全 10 体 `mode=attached`・`Netherite Monstrosity` も `guard_break`/`execution`/`assassination` 取得）。実 EF の Root 処理（X/Z 固定・Y 視覚変位のみ保持）を `RootTransferMode.ROTATION_AND_VERTICAL_OFFSET` として追加。 | Java `FourWayExporter` による `PoseRetargeting.CURRENT` vs 実 EF フレーム一致誤差: **9/10 体（全 BIPED・Iron Golem・Spider）で `model=0.00e+00〜1.00e-06`・`skin=0.00e+00〜2.00e-06`**。例外は固有 21 関節骨格で `biped` 異種クリップを再生する `minecraft:enderman`（`execution`/`assassination` で `2.83m / 5.42m`）。 |
| **Q-02** | `HumanoidBindRefiner.isHorizontalNonLegBranch(hip, ankle, torsoSpan)` へ多要素条件追加（`hip.y - ankle.y >= 0.25 * torsoSpan` なら張出脚として保持）。負例追加（張出脚・傾斜胴体・浮遊型実脚・退化ゼロ長）。 | `BindRetargetQualityTest` 合格。`Ignis` の `HIP_SW=0` は再割当後の自明な結果のため単独根拠とせず、非自明指標（`maxEdgeStretch` 等）も併記。 |
| **Q-03** | `PoseRetargeting.REFERENCE_FIT` で非単位 `bindAlignRotations` を相似変換 `R_align * R_src * R_align^T * bindJ` に修正（Bind Pose 完全保持）。剛体 vs 非剛体一致を区別。Root `ROTATION_ONLY` / `ROTATION_AND_VERTICAL_OFFSET` / `ROTATION_AND_VISUAL_OFFSET` を明確化。 | `nonIdentityBindAlignPreservesBindPoseExactly_Q03`・`referenceFitStripsScaleAndShearAndRejectsReflection` 合格。 |
| **Q-04** | `BindRig` の `parentIndices()` 防御コピー、重複名・不正親・自己親・複数 Root・循環・`bindLocal`/`bindModel`/`inverseBindModel` 不整合の検証を追加。`fromLocal` でも事前範囲検査を実施。 | `bindRigEnforcesImmutabilityHierarchyAndBindConsistency_Q04` 合格。 |
| **Q-05** | `rootHeightRatio` に加え `torsoHeightRatio`・`shoulderSpanRatio` を追加し、3 指標すべてを `summary.json` とビューワー HUD に出力（初期プレビュー暫定採用は `root`、最適方式は視覚比較後に判断）。 | `bindRefinerNegativeCasesAndScaleRatios_Q02_Q05` 合格。 |
| **Q-06** | Git 管理ツール群 [tools/quality/](tools/quality/)（`viewer.html`・`FourWayExporter.java`・`build_viewer.py`・`README.md`）を整備。第三者資産・生成 JSON/HTML は `.efpi-local/quality-4way/` に隔離。 | JS 側での BIND/RETARGET 再実装ゼロ。`--skip-java` で UI のみ即時更新可能。 |

## 実 Java 4 方式（A/B/C/D）評価結果（最新キャプチャ `forge-base-20261231-023013-350`）

| 対象 | クリップ（`eligible`） | `parity`（m / s） | `scale`（r / t / s） | `\|A-B\|joint` | `upperTorsoErr` | `maxEdgeStretch`（A → C） |
| --- | --- | --- | --- | --- | --- | --- |
| **Maledictus**（`TORSO_AXIS_RECOVERED`） | `guard_break` (`true`) / `execution` (`true`) / `assassination` (`false`) | `0.00e+00 / 1.00e-06`（全3種） | `1.882 / 0.464 / 1.121` | `0.107 / 0.099 / 0.271m` | `1.959→0` / `2.127→0` / `0.526→0` | `1.061→1.507` / `1.263→1.473` / `1.062→1.187` |
| **Ignis**（`HORIZONTAL_NON_LEG_REROUTED 240v`） | `guard_break` (`true`) / `execution` (`true`) / `assassination` (`false`) | `1.00e-06 / 1.00e-06` | `1.775 / 1.393 / 2.633` | `0.094 / 0.087 / 0.238m` | `0 → 0` | `4.490→4.490` / `5.133→5.133` / `1.867→1.867` |
| **Netherite Monstrosity**（`SKINNING_SUBDIVIDED +480t`） | `guard_break` (`true`) / `execution` (`true`) / `assassination` (`false`) | `1.00e-06 / 2.00e-06` | `2.209 / 1.429 / 6.167` | `0.147 / 0.135 / 0.372m` | `0 → 0` | `1.254→2.072` / `1.418→2.709` / `1.185→2.526` |
| **Scylla / Coral Golem / Skeleton / Zombie** | 全 3 種 | `<= 1.00e-06` | 各種出力 | `0.000〜0.196m` | `0 → 0` | 変化なし |
| **Iron Golem**（固有骨格） | 全 3 種 (`true`) | `0.00e+00 / 0.00e+00` | `1.000 / 1.000 / 1.000` | `0.0000m` | `0 → 0` | 変化なし |
| **Enderman**（固有 21 関節） | `guard_break` (`true`) / `exec・assass.` (`true`) | `0/5.23`（gb）, `2.83/5.42`（exec） | `2.494 / 1.000 / 0.836` | `0.0001 / 2.28 / 2.65m` | `0 → 0` | 既知制約（異種骨格規約差） |

## 4 方式 HTML ビューワー起動・確認結果

- **起動**: `py -3 -m http.server 8765 --bind 127.0.0.1 --directory '.efpi-local/quality-4way'` → **`http://127.0.0.1:8765/viewer.html`**（現在起動中）
- **UI 再ビルド不要**: `py -3 tools/quality/build_viewer.py ... --skip-java`
- **実ブラウザ検証結果**: JS コンソールエラー **0**、HTTP 4xx/5xx **0**。`A/B/C/D`・`EF Source`・`元Renderer`・`Texture` / `Weight` / `Wire` / `骨格` / `Bind Pose` / `再生・停止・シーク` の全動作を確認。v2 データ反映後の `#diag` でも `Maledictus`（`model=0 skin=0.000001`, `upperTorsoErr: 2.1267m → 0m`）・`Netherite Monstrosity`（`model=0.000001 skin=0.000002`）を確認。

## 未解決の品質問題・次の作業

- **開発者による 4 方式視覚比較待ち**（本格的な品質改善・本番接続は視覚評価後）。
- **視覚確認で注視すべき課題**:
  1. `Maledictus` の `maxEdgeStretch` 上昇（`1.06→1.51×` / `1.26→1.47×`）— 胴体軸補正に伴う遷移境界の伸び具合。
  2. `Netherite Monstrosity` の `SKINNING_SUBDIVIDED(+480_tris)`（単一三角形スライス試作）における `maxEdgeStretch` 上昇（`1.42→2.71×`）— Quad 単位細分化への改良・外側 `KNEE` ピボット（`+0.212m`）補正との分離評価が必要。
  3. `Ignis` の混合境界 16 頂点・`scaleMode` 選択（`root=1.775` vs `torso=1.393` vs `shoulder=2.633`、`Monstrosity` `shoulder=6.167` は要注意）。
  4. `minecraft:enderman` 固有 21 関節骨格上での `biped` 異種クリップ再生パリティ差。
  5. `Maledictus` 等の広翼モデルでは初期自動ズームがやや遠いため、必要に応じフォーカスボタン追加を検討。
- **承認境界**: 一般 Multipart 既定有効化、新方式の本番既定採用、`BIND`/`RETARGET` 正式完了、`SPIDER`/`SELECT`/`QUALITY` 拡張、`main` 統合、旧ブランチ削除、公開は未承認。
