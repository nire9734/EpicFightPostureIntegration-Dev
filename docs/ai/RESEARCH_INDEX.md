# 旧研究資産の索引 — EFPI

現行は3.4.1基準のDev main。旧4.0.0は全面汎用化の研究であり、正式13/41・INTEGRATION.1保留、本番未接続のまま終了した。**現行の仕様や完了判定ではない。** 既存機能を保全し、必要な知見を小さく独立検証して取り入れる。研究・方式選定の際はこの表を先に読み、該当報告・ソースのみ確認する。

## 固定点（旧コードをmainへ混入させない）

| 対象 | 固定コミット・資料 | 用途 |
| --- | --- | --- |
| 旧3.5.0 | [8fb94a7](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a) | 旧開発成果。現行基点ではない |
| 旧4.0.0コード | [b684291](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/b6842911435082b4080937c6b0bcb6de527cba9a) | 実験ソース・テスト・ツール |
| 旧4.0.0終了時資料 | [a6d6dcd](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/a6d6dcdfb0ed6befaefc0ed31ec430498ce6e272/HANDOFF.md) | 正式進捗・検証境界・各成果の原本 |
| 3.4.1基準実装 | [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60) | 現行mainの統合前コード、元READMEもここ |
| 統合前の文書main | [8282a7a](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/8282a7a900819621c55e7bc7c752692b3092e93d) | 旧管理文書履歴 |

固定SHAとタグ/枝を照合して保持する。未統合の枝は保全タグが確認できるまで削除しない。旧コード参照は固定SHAを使用し、枝名の存続に依存しない。第三者JAR、キャプチャ・テクスチャ・生成HTMLはローカル専用で、Git履歴だけから復元できない。

## 再利用判断

| 領域 | 確認した知見・限界 | 現行への利用候補 / 原本 |
| --- | --- | --- |
| モデル取得 | ModelPartのinitial/current poseの区別、Lionfishの到達木（Ignis 53部品 vs getAllParts 23）、Dragonの手続き描画を首5節・尾12節へ展開。実モデルの世代・可視性・所有関係が重要。 | DETECTの取得・診断。[ModelPartSnapshotAdapter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartSnapshotAdapter.java) / [LionfishSnapshotAdapter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LionfishSnapshotAdapter.java) / [EnderDragonProceduralSnapshotProvider.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/EnderDragonProceduralSnapshotProvider.java)。Dragonの全運動成立は未確認。 |
| 身体認識・対応 | 形状、名称、階層、運動は補助証拠。形状の最小費用割当は既存89対応の74件と一致（正解率ではない）。名称でScylla改善、武器・蛇の誤対応も残存。OBB・平面付属器官・有向親子順序の有用性と限界。 | DETECTで既知身体型ごとの証拠を強化。[構造研究](I1_STRUCTURE_RESEARCH.md) / [交差検証](CROSS_RIG_MATRIX.md) / [BodyRegionMatcher.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/animation/core/BodyRegionMatcher.java) / [RegionGraphExperiment.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/RegionGraphExperiment.java)。全面自動対応は不採用。 |
| 元運動・可視性 | 5体の704観測姿勢を取得。観測時期で蛇の識別が0/18→18/18に変化。反復主要肢と同型付属枝は観測不足時に曖昧。 | 判断不能を保持、複数状態で検証。[対象観測](I1_TARGET_OBSERVATION.md) / [枝研究](I1_BRANCH_RESEARCH.md) / [部分構造](I1_ORDERED_SURFACES.md)。 |
| 基準骨格フィット | 対象の元形状・UVを保持し、局所並進デルタ・コア領域比・空Pivotの保存で大きな分離を改善。平面翼のBind基底差を補正。独立追加枝の受動保持は独立運動の再現ではない。 | RETARGETの対照候補。[ReferenceRigFitter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/common/src/main/java/dev/nire9734/epicfightposture/animation/core/ReferenceRigFitter.java) / [A/B比較](RIG_STRATEGY_AB_COMPARISON.md) / [I1開発記録](INTEGRATION.1.md)。本番置換は未承認。 |
| Pivotと共有メッシュ | Scylla独立左腕で遠位Pivot復元が局所.813→.235、全身.813→.259 block。共有部位では同操作が逆効果の場合がある。局所Weight最適化は厳格条件で全変更なし。 | 原因分離と独立比較。[部分構造](I1_ORDERED_SURFACES.md) / [Pivot](I1_PIVOT_REBUILD.md) / [局所Weight](I1_LOCAL_WEIGHTS.md) / [AuthoredPivotExperiment.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/AuthoredPivotExperiment.java)。一律適用は不採用。 |
| 取付・従属物 | JOINTで従属追従補正採択0。ATTACHで198接続中133が最近面と階層で異なる（誤認識率ではない）、74は安定候補複数。3体とも身体本体を改善する一方で従属部位が悪化。 | 同種局所最適化の反復を避ける。固定・表面取付・複数支持・独立運動・不明を区別。[JOINT](I1_JOINT.md) / [ATTACH](I1_ATTACH.md)。新方式不採用。 |
| 品質診断 | Bind/UV、軌跡、局所運動、辺・面積、接続、動的交差を分離。ATTACHの合成14検査は成功、完全包含・共面重複・標本間貫通・意味的正しさは未判定。 | プレビューと独立数値試験を組合せ、離隔の単独最小化を避ける。[MotionQualityReport.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/integration-test/common/dev/nire9734/epicfightposture/integration/MotionQualityReport.java) / [ATTACH](I1_ATTACH.md)。 |
| プレビュー・再現基盤 | 7基準×11対象、14厳格成立・58保留、診断含む19再生・21,934フレーム（全77組の内訳）。旧4.0.0のオフライン評価であり実ゲームでの許可証拠ではない。 | 3.4.1の[現行検証](current/VALIDATION.md)を優先し、必要時のみ旧コード参照。[PreviewExporter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/PreviewExporter.java) / [CataclysmABPreviewExporter.java](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/preview/CataclysmABPreviewExporter.java) / [dev.py](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/b6842911435082b4080937c6b0bcb6de527cba9a/tools/dev.py) / [旧ローカル手順](LOCAL_DEVELOPMENT.md)。 |

## 詳細設計・旧工程

[旧設計索引](DESIGN.md) ／ [旧ソース索引](SOURCE_MAP.md) ／ [旧工程](ROADMAP.md) ／ [旧検証](VERIFICATION.md) ／ [旧本番接続案（未承認）](INTEGRATION.1_CONNECTION_DESIGN.md)

## 現行での使い方

- [現行アーキテクチャ](current/ARCHITECTURE.md)・[現行工程](current/ROADMAP.md)を優先。認識・リターゲティング・実行安全を分離する。
- 研究の数値は固定入力・評価条件の結果で、未知Mobへの保証ではない。再利用では3.4.1基準、既存対応、負例、プレビュー、実行安全の回帰を別々に確認する。
- 採用された実装だけ現行仕様へ反映し、未採用の実験は根拠をこの索引から辿れるようにする。詳細文書の重複作成や全履歴再読は不要。
