# HANDOFF — 身体型ベースの自動互換開発（作業ブランチ）

## 今回の作業（未着手・開発開始可）

- 作業ブランチ: `feature/body-profile-compatibility`。分岐基準 Dev main `e7623ddbcfbac1648a4543bc3d6455b6a43fa358`。準備コミットは文書のみ。本番コード・ビルド・既存研究は未変更。実HEADはGitで確認。
- 承認範囲: 共通モデル取得と身体型ベースのアーキテクチャ（ARCH）、必要な取得・人型認識の改善（DETECT）、Netherite Monstrosityの実ゲーム内自動互換を目標とするMultipart安全対応（MULTIPARTの実装・限定検証）。詳細な工程分割、順序、技術方式、通常の実装・ローカル検証は担当AIに委任する。安全条件の緩和・一般の本番許可・main統合・公開は別承認。
- 作業内容・完了条件は [現行ROADMAPの今回の開発範囲](docs/ai/current/ROADMAP.md#今回の開発範囲) を正とする。独自蜘蛛型の認識・変形拡張（SPIDER）、新身体型、汎用アニメーション選択・高度な変形改善は今回対象外。既存バニラ蜘蛛経路は維持する。
- 最初に当ブランチの規約・HANDOFF・ROADMAP、現行ARCHITECTUREとRESEARCH_INDEXの該当項目を読む。必要箇所のみソース・旧研究・実テストを照合し、ローカル環境を優先して実装・検証を進める。完了または具体的な阻害要因まで継続し、証拠・未確認事項・次の作業を当ブランチのHANDOFFに記録する。

## 保全された3.4.1基準・既存証拠

- Dev `main` をコード・文書の正本とする。今回の統合における実装基準は旧 `base-3.4.1` の `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`（本体・ビルド・診断コード無変更）。実際のHEADはGitで確認。固定基点は公開3.4.1 `e45ab97f302014ed0befeac5654a4663c9977b82`。新リリース版は未定。
- [研究索引](docs/ai/RESEARCH_INDEX.md) を追加。3.5.0・4.0.0の固定SHAから研究のソース・文書を参照し、現行には混入させない。旧ref整理はタグ保全確認後のみ。リポジトリ統合の新規ビルド/実機結果は未確認（既存の証拠を維持）。
- 4.0.0研究はATTACH.1〜6を受理し終了。コード `b6842911435082b4080937c6b0bcb6de527cba9a`、文書 `a6d6dcd`、旧進捗13/41を固定。[研究終了時のHANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/a6d6dcdfb0ed6befaefc0ed31ec430498ce6e272/HANDOFF.md)
- 現行仕様書を [ARCHITECTURE](docs/ai/current/ARCHITECTURE.md) に集約。AIは担当分冊のみ参照し、変更時に該当仕様を更新する。ユーザー向け入口は [README](README.md)。文書整備の確認基準は上記コードHEAD、実装変更・追加テストなし。
- [BASE_341](docs/ai/BASE_341.md) に3.4.1の処理フロー、起動手順、10体の対応表、評価境界、後続計画を記録。生キャプチャ・テクスチャとプレビューは旧コードworktree内（既存ローカル資産を移動・削除しない）の `.efpi-local` に保存。
- Forgeでは10体を実観測。9体の実PatchとMesh、27クリップを取得。うちSpider・Ignis・Maledictus・Scyllaの暗殺4件は診断用。Netherite Monstrosityは拡張人型として準備・type登録済みで、実体factoryの `STRUCTURAL_MULTIPART` によりPatchが付かない。
- [Multipart調査](docs/ai/MULTIPART.md)。Netherite Monstrosityは同一EntityTypeの頭部Partを持ち、元実装が別の当たり判定と被ダメージ転送を管理。両側と後続サンプルで子の構造を照合した親に限り、生成済みモデルで未装着の隔離ガードブレイクを再生。一般のゲーム内許可には動作ごとのPart追従・同期・ダメージ同値の証拠が必要。
- 比較プレビューは左EF Source・中央3.4.1・右元Renderer。左と中央は実登録27クリップ、計6,975フレームの時刻を共有。右の元Rendererを表示空間で180°補正。Chromeで同期と参照骨格切替、Netheriteの静止表示を検証。
- 6,975フレームのCPU ReplayでEF CPU draw最大差 `7.73e-7` block、UV差0。Chromeでテクスチャ、Clip選択、再生時間進行、Bind、Netheriteの元Renderer表示を例外なしで確認。
- 公開基点と比較し、`common`・Forge・NeoForgeの本番コードおよびビルド設定は同一。両loaderでコンパイルと限定JUnit各20件、独立Replay Lab 2件を確認。FULL CI、NeoForge Capture、専用サーバー、実戦ブレンド・同期、GPU描画は対象外。
- 旧基準でNetherite Monstrosityの隔離プレビューはユーザー目視で身体構造の破綻なし（不自然さはRETARGETの検討対象）。Part追従は未証明。Coral GolemのPivot／局所軸／Weightを分けた比較は後続RETARGETの候補。今回の完了条件・承認境界は上記の今回の作業とROADMAPを参照。
