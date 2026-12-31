# 研究資産・歴史記録の索引 — EFPI

現行は3.4.1基準のDev main。旧4.0.0は全面汎用化の研究であり、正式13/41・INTEGRATION.1保留、本番未接続のまま終了した。**現行の仕様や完了判定ではない。** 既存機能を保全し、必要な知見を小さく独立検証して取り入れる。研究・方式選定の際はこの表を先に読み、該当報告・ソースのみ確認する。

## 固定点（旧コードをmainへ混入させない）

| 対象 | 固定コミット・資料 | 用途 |
| --- | --- | --- |
| 旧3.5.0 | [8fb94a7](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a) | 旧開発成果。現行基点ではない |
| 旧4.0.0コード | [b684291](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/b6842911435082b4080937c6b0bcb6de527cba9a) | 実験ソース・テスト・ツール |
| 旧4.0.0終了時資料 | [a6d6dcd](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/a6d6dcdfb0ed6befaefc0ed31ec430498ce6e272/HANDOFF.md) | 正式進捗・検証境界・各成果の原本 |
| 3.4.1基準実装 | [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60) | 現行mainの統合前コード、元READMEもここ |
| 統合前の文書main | [8282a7a](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/8282a7a900819621c55e7bc7c752692b3092e93d) | 旧管理文書履歴 |

固定SHAを参照し、旧refに依存しない。元の3.5.0・4.0.0・base-3.4.1は現時点で残存、**保全タグ4件は作成・リモートSHA照合済み**（下記参照）。旧ブランチの削除は未実施（別承認後のみ）。第三者JAR・生データ・生成HTML・期限付きCI artifactはGitだけでは復元できない。

## 再利用判断

| 領域 | 確認した知見・限界 | 現行への利用候補 / 原本 |
| --- | --- | --- |
| モデル取得 | ModelPartのinitial/current poseの区別、Lionfishの到達木（Ignis 53部品 vs getAllParts 23）、Dragonの手続き描画を首5節・尾12節へ展開。実モデルの世代・可視性・所有関係が重要。 | DETECTの取得・診断。[ModelPartSnapshotAdapter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartSnapshotAdapter.java) / [LionfishSnapshotAdapter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LionfishSnapshotAdapter.java) / [EnderDragonProceduralSnapshotProvider.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/EnderDragonProceduralSnapshotProvider.java)。Dragonの全運動成立は未確認。 |
| 身体認識・対応 | 形状、名称、階層、運動は補助証拠。形状の最小費用割当は既存89対応の74件と一致（正解率ではない）。名称でScylla改善、武器・蛇の誤対応も残存。OBB・平面付属器官・有向親子順序の有用性と限界。 | DETECTで既知身体型ごとの証拠を強化。[構造研究](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_STRUCTURE_RESEARCH.md) / [交差検証](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/CROSS_RIG_MATRIX.md) / [BodyRegionMatcher.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/animation/core/BodyRegionMatcher.java) / [RegionGraphExperiment.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/RegionGraphExperiment.java)。全面自動対応は不採用。 |
| 元運動・可視性 | 5体の704観測姿勢を取得。観測時期で蛇の識別が0/18→18/18に変化。反復主要肢と同型付属枝は観測不足時に曖昧。 | 判断不能を保持、複数状態で検証。[対象観測](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_TARGET_OBSERVATION.md) / [枝研究](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_BRANCH_RESEARCH.md) / [部分構造](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_ORDERED_SURFACES.md)。 |
| 基準骨格フィット | 対象の元形状・UVを保持し、局所並進デルタ・コア領域比・空Pivotの保存で大きな分離を改善。平面翼のBind基底差を補正。独立追加枝の受動保持は独立運動の再現ではない。 | RETARGETの対照候補。[ReferenceRigFitter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/animation/core/ReferenceRigFitter.java) / [A/B比較](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/RIG_STRATEGY_AB_COMPARISON.md) / [I1開発記録](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/INTEGRATION.1.md)。本番置換は未承認。 |
| Pivotと共有メッシュ | Scylla独立左腕で遠位Pivot復元が局所.813→.235、全身.813→.259 block。共有部位では同操作が逆効果の場合がある。局所Weight最適化は厳格条件で全変更なし。 | 原因分離と独立比較。[部分構造](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_ORDERED_SURFACES.md) / [Pivot](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_PIVOT_REBUILD.md) / [局所Weight](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_LOCAL_WEIGHTS.md) / [AuthoredPivotExperiment.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/AuthoredPivotExperiment.java)。一律適用は不採用。 |
| 取付・従属物 | JOINTで従属追従補正採択0。ATTACHで198接続中133が最近面と階層で異なる（誤認識率ではない）、74は安定候補複数。3体とも身体本体を改善する一方で従属部位が悪化。 | 同種局所最適化の反復を避ける。固定・表面取付・複数支持・独立運動・不明を区別。[JOINT](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_JOINT.md) / [ATTACH](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_ATTACH.md)。新方式不採用。 |
| 品質診断 | Bind/UV、軌跡、局所運動、辺・面積、接続、動的交差を分離。ATTACHの合成14検査は成功、完全包含・共面重複・標本間貫通・意味的正しさは未判定。 | プレビューと独立数値試験を組合せ、離隔の単独最小化を避ける。[MotionQualityReport.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/integration-test/common/dev/nire9734/epicfightposture/integration/MotionQualityReport.java) / [ATTACH](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/I1_ATTACH.md)。 |
| プレビュー・再現基盤 | 7基準×11対象、14厳格成立・58保留、診断含む19再生・21,934フレーム（全77組の内訳）。旧4.0.0のオフライン評価であり実ゲームでの許可証拠ではない。 | 3.4.1の[現行検証](DEVELOPMENT.md)を優先し、必要時のみ旧コード参照。[PreviewExporter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/PreviewExporter.java) / [CataclysmABPreviewExporter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/CataclysmABPreviewExporter.java) / [dev.py](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/dev.py) / [旧ローカル手順](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/LOCAL_DEVELOPMENT.md)。 |

## 詳細設計・旧工程

[旧設計索引](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/DESIGN.md) ／ [旧ソース索引](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/SOURCE_MAP.md) ／ [旧工程](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/ROADMAP.md) ／ [旧検証](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/VERIFICATION.md) ／ [旧本番接続案（未承認）](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)

## 旧4.0.0からの開発方針の転換

| 観点 | 旧4.0.0研究 | 今後の方針 |
| --- | --- | --- |
| 対象 | 未知の任意の身体構造まで含む完全自動対応 | 既知の身体プロファイルに類似するMob群 |
| 骨格生成・変換 | 異種骨格間の汎用認識・対応・変換 | 基準骨格型ごとのBIND・RETARGET、共有可能な基礎処理の共通化 |
| 拡張単位 | 汎用アルゴリズム全体の高度化 | 既知型を追加し、型単位で独立検証 |
| 未対応・曖昧 | 自動解析の研究対象 | 安全に保留し、既存処理を維持 |

旧研究を否定するものではない。構造解析、Reference Rig Fitting、メッシュ細分化・数値診断等の成果は、既知型に限定した問題に必要な部分だけ再利用する。詳細な将来設計は[ARCHITECTURE](ARCHITECTURE.md#将来設計--既知の身体プロファイル単位での互換拡張)を正とする。

## 現行での使い方

- [現行アーキテクチャ](ARCHITECTURE.md)・[現行工程](ROADMAP.md)を優先。認識・リターゲティング・実行安全を分離する。
- 研究の数値は固定入力・評価条件の結果で、未知Mobへの保証ではない。再利用では3.4.1基準、既存対応、負例、プレビュー、実行安全の回帰を別々に確認する。
- 採用された実装だけ現行仕様へ反映し、未採用の実験は根拠をこの索引から辿れるようにする。詳細文書の重複作成や全履歴再読は不要。

### BIND / RETARGET における旧 4.0.0（`b684291`）の選択再利用判断

| 処理 | 判断 | 理由・制約 |
| --- | --- | --- |
| `ReferenceRigFitter.applySourcePose()` のモデル空間回転抽出・非Root比例並進差分・非拡大Root視覚オフセット・未対応付属関節の局所保持 | **選択再利用（試作）** | `PoseRetargeting.REFERENCE_FIT` として `common` に独立実装。同一骨格一致・Bind 保持・補助関節保持を単体テスト実証。**本番未接続**（Server Part 追従との姿勢整合が前提）。 |
| `AffineBindMotion.factor()` の Higham 極分解・反転/特異行列拒否 | **選択再利用（試作）** | `AffineMat3x4.factorPolar()` として最小実装。実キャプチャの float32 非剛体歪み（`guard_break: 5.4e-4` / `execution: 6.0e-4` / `assassination: 9.1e-4`）を除去しつつ反転行列を安全拒否。 |
| `BodyRegionMatcher` 全面置換・`CommonBodyRigBuilder`・`JOINT`/`ATTACH` 局所最適化・旧プレビュー基盤全面移植 | **不採用** | 3.4.1 実績経路を破壊せず、過去実験で採用 0・従属部位悪化が判明済みの最適化は反復しない。 |
| `SkinningSubdivision`（現行 3.4.1 共通ヘルパ） | **拡張利用（試作）** | Lionfish 側で既に実績あり。`ModelPartHumanoidMeshAdapter` 未呼出により `Netherite Monstrosity` の `1.81m` 脚が中間頂点 0 でせん断する主因と特定。 |

## 原文保全とref整理

文書再編前の [Dev main全体](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs)（e7623ddbcfbac1648a4543bc3d6455b6a43fa358）は新mainの祖先として残る。旧仕様・BASE・MULTIPART・研究の原文はこの固定ツリーにあり、現行ツリーから取り除いても内容は保持される。[作業準備時の承認範囲](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/913379203a14750d87d37e5efc09b6c4c33fbc3c/docs/ai/current/ROADMAP.md) も作業ブランチの祖先に残る。旧4.0.0のFOUNDATION.1–9、INTEGRATION.1、構造/取付研究、旧3.5.0の監査・保守記録は必要時のみ上記から取得。

保全タグ（作成・`git ls-remote --tags origin` 照合済み、旧ブランチ未削除）:

| 保全タグ | 固定SHA | 状態 |
| --- | --- | --- |
| archive/3.5.0-research | 8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a | 作成・一致確認済み |
| archive/4.0.0-research | b6842911435082b4080937c6b0bcb6de527cba9a | 作成・一致確認済み |
| archive/base-3.4.1 | 4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60 | 作成・一致確認済み |
| archive/pre-doc-consolidation | e7623ddbcfbac1648a4543bc3d6455b6a43fa358 | 作成・一致確認済み |

既存タグを強制変更しない。旧ブランチ削除は必要なローカル資産保全・別承認後のみ。
