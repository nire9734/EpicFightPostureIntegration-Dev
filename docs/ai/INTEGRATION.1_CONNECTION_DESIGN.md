# INTEGRATION.1 本番接続設計（承認待ち）および QUALITY 移管記録

作成日: 2026-12-29 JST ／ 対象コードブランチ: `4.0.0` ／ 正式進捗: **13/41（I1完了保留）**

## 1. 責務分離と将来拡張境界（Socket → 連続メッシュ対応）
```text
ModelSnapshot (元モデル・骨格取得)
  └─ BodyRegionMatcher (身体領域・関節対応解析 / 解剖名・人型判定なし)
       └─ CommonBodyRigBuilder (共通Rig再構築 + MeshRebuildStrategy境界)
            ├─ [INTEGRATION] SOCKETED_RIGID_HINGE (現行・66/66 UV継承)
            └─ [QUALITY.3]   CONTINUOUS_MESH / LBS / DQS (差替候補・未実装)
                 └─ retargetPose() (3動作共通Rigへのリターゲティング)
                      └─ 適合性・安全性ゲート (FULL_BODYのみ候補化、他はPENDING)
```
- **Socket方式固有の前提（`delta = min(halfWidth, 0.5*segLen)` 等）は `CommonBodyRigBuilder` 内部の `SOCKETED_RIGID_HINGE` 実装に閉じ込め**、対応解析・リターゲティング・戦闘処理・同期APIへ漏出させない。
- 過剰な抽象化や未使用のstubクラスは導入しない。

## 2. 本番接続設計（承認後実装対象・現時点では未接続）
| 項目 | 設計方針 |
|---|---|
| 汎用Armature・Patch生成/登録 | 既存専用Patch・Native EF Entityは `PROTECTED` として絶対不介入。未登録対象のみ、detached検査済み `RebuiltArtifact`（同一 `rigFp`/`meshFp`）が成立した場合に限りインスタンス単位で供給候補化する（型mapの無断上書き禁止）。管理Root（Entity座標）と視覚Root（`efpi:motion-root`、`RootTransferMode`で回転のみ/非拡大視覚オフセットを分離）を明確に区別し、二重移動および全身スケール比による移動量増幅を防止。 |
| 既存Patch競合防止 | 既知の所有権（`RuntimeMeshOwnership` / `EntityPatchRegistryEvent` / `CUSTOM_CAPABILITIES`）を先に照合し、所有済み・競合あり・データ不明は `PROTECTED`/`PENDING` で安全停止。 |
| 非人型を含む自動互換入口 | `BodyRegionMatcher` は関節名・Mob ID・人型判定を持たないため、非人型（Silverfish等）・交差腕等の可視状態競合（Illusioner等）を同一入口で受け、`VARIANT_CONFLICT_PENDING` / `NON_HOMOLOGOUS_PENDING` として安全保留できる。 |
| 3動作の事前技術適格性判定 | `GUARD_BREAK` / `EXECUTION` / `ASSASSINATION` の全3動作が**同一 `commonRigFingerprint`・同一 `commonMeshFingerprint`** で完走することを入門条件とする。片側成立・一部Clipのみ成功は `PENDING`。 |
| Client・Server整合性 | Serverは権威ある登録状態・世代・digest・実行可否のみを保持（Mesh/UV/描画資産はClient専用）。Clientが未知/不一致の `rigFp`/`meshFp` を持つ場合は描画・実行採用を拒否しバニラ表示を維持。 |
| 初期化失敗時の安全拒否・ロールバック | 1工程でも `PENDING`・例外・予算超過・Fingerprint不一致が出たら派生資産を破棄し、元Renderer・元AI・通常戦闘へ無変更で復帰。半端なPatch/Meshを公開しない。 |
| 派生資産の所有権・キャッシュ・ライフサイクル | キー = `(entityType/variant, sourceMeshFp, targetMeshFp, strategy, generation)`。Resource reload・切断・死亡・ワールド移動で旧世代 lease を破棄。毎tickの重い解析を禁止。 |
| 既存互換機能への回帰防止 | 既存のガードブレイク・ダメージ保証・操作解除・イベント・再生時刻・音声・3.5.0由来経路は変更しない。統合診断フラグ `-Defpi.runtimeDiagnostics=true` で実採用/描画/拒否を区別観測。 |

## 3. I2–I5 循環依存の整理
- **I1（基盤）**: `RegisteredActionReader` / `BodyRegionMatcher` / `CommonBodyRigBuilder` の純処理・契約・未公開準備検証を完了（本番Patch未接続）。
- **I2（描画/Lease）**: I1の `RebuiltArtifact` と `MeshRebuildStrategy` 境界を受け取り、派生Meshのlease・復元・既存接地維持を接続。
- **I3（EF Guard Break）/ I4（CE Execution・Assassination）**: I1の共通3動作適格性証明とI2の描画leaseを前提に、各実resolver・event・damage・地形契約を接続。
- **I5（共通3動作Admission/HUD）**: I3/I4の実証拠が揃った構成のみ新規admissionを有効化し、既存専用非退行を確認。
- **I6（Server権威/同期）/ I7（Cache/世代/ライフサイクル）**: 既存Server権威境界の上で世代・digest・一時拒否・reload復元を接続。

## 4. QUALITY工程へ移管する研究課題（再開時の起点記録）
以下は `INTEGRATION` の機能的成立を阻害しない高度な変形品質改善として `QUALITY`（特に `QUALITY.3`）へ移管する。

| 移管課題 | 既存成果・再利用可能資産 | 未解決事項・QUALITY接続要件 |
|---|---|---|
| 連続メッシュの高度スキニング | `RegionSurfaceTransfer` / `LocalMeshSubdivision` | C⁰不連続での共有リング反転解消、LBS/DQS比較、連続面と剛体面のハイブリッド化 |
| 適応的メッシュ細分化 | `LocalMeshSubdivision`（最大8 band・feature cuts） | 屈曲集中部のみの局所細分化、面法線対向ゼロ保証、描画負荷上限管理 |
| Skin Weight高度最適化 | `RegionSurfaceTransfer` のsimplex座標降下fit | 全Clip横断での共通weight最適化、補助関節の重み自動配分 |
| 補助関節による形状補正 | `RegionMotionDecomposition`（`Elbow`等 `HELPER_TRANSLATION` 0.065–0.331 blocksを定量特定） | EF native肘/膝スライドの幾何再現、CE微小対角Scale（`≤3e-5`〜`7.8e-4`）との分離保持 |
| 剛体/連続/混合の自動選択 | `CommonBodyRigBuilder.MeshRebuildStrategy` 境界 | 曲率・相対角・頂点誤差に基づく戦略自動選択と品質比較基準 |
| 異種/交差腕モデルの品質向上 | `BodyRegionMatcher`（Illusioner `r0/4:arms` 競合検出済み） | 可視状態別の状態切替・ローブと脚の干渉解消・Silverfish多節体対応 |

## 5. 正式完了前に残存する検証項目（省略不可）
- Forge・NeoForge 両ローダーの関連JUnitテスト（最新HEAD）
- NeoForge 実Client診断（Forge ClientはWindowsローカルで成功・Capture/Replay 14/14一致済み）
- 最新候補SHAでの正式 FULL CI・Client CI（通常Pushのskipは不合格）
- ユーザーによるローカル目視確認（`.efpi-local/preview/index.html`）
- 処理時間・heap・GPU負荷実測
- 新規本番Patch/Renderer/HUD/CE/ダメージ/ネットワーク接続は**別承認後**に実施。
