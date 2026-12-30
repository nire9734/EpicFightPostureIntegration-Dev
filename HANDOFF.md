# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`。3.4.1基準コード 4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60（公開基点 e45ab97f302014ed0befeac5654a4663c9977b82）。mainの文書再編を反映。実装・新規テスト未着手、実HEADはGitで確認。
- 承認範囲: [ROADMAPの今回の開発範囲](docs/ROADMAP.md#今回の開発範囲)（ARCH・DETECT・Netherite MonstrosityのMULTIPART実装と限定検証）。詳細な工程分割・順序・実装方法・通常テストは担当者に委任。一般のMultipart本番許可、安全条件の緩和・対象外機能、main統合/公開は別承認。既存バニラ蜘蛛を維持、独自蜘蛛型拡張・新身体型・汎用選択・高度変形は後続。
- まずAGENTS、当文書、ROADMAP、ARCHITECTURE、RESEARCHの該当項目を読み、必要な担当仕様・コード・テストだけ照合。ローカルを優先し、完了条件または具体的阻害要因まで継続、証拠・残課題を本ブランチへcommit/push。
- [COMPATIBILITY](docs/COMPATIBILITY.md) と [DEVELOPMENT](docs/DEVELOPMENT.md) に現行認識・拒否理由・実測・再現・検証境界を集約。Netherite Monstrosityは拡張人型準備/type登録済み、親個体のSTRUCTURAL_MULTIPARTで拒否。隔離121frameは実Part追従/実再生許可の証拠ではない。旧基準のForge実観測と既存ローカル .efpi-local を維持。FULL CI、NeoForge実Client、専用Server、実戦同期・GPUは未確認。
- [RESEARCH](docs/RESEARCH.md) の原本・固定SHAを用いる。保全タグは未作成。旧枝を削除しない。旧研究の全面再調査・移植は不要。
