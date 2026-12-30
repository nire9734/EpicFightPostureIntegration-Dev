# HANDOFF — EFPI 3.4.1基準（Dev main）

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
- 後続は [現行ROADMAP](docs/ai/current/ROADMAP.md) 参照。DETECT・RETARGETを優先し、MULTIPARTを独立した安全互換課題として扱う。Netherite Monstrosityの隔離プレビューはユーザー目視で身体構造の破綻なし（不自然さはRETARGETの検討対象）。Multipartの実行安全条件、Coral GolemのPivot／局所軸／Weightを分けた比較を検討する。正式実装・ゲーム内許可は別判断。
