# HANDOFF — EFPI 3.4.1基準（Dev main）

- 統合済み実装基準: 4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60。公開3.4.1: e45ab97f302014ed0befeac5654a4663c9977b82。新release版未定。文書再編のみ、本体/ビルド/診断コード無変更、新規試験なし。実HEADはGitで確認。
- [DEVELOPMENT](docs/DEVELOPMENT.md) に実測・再現・未確認を集約。基準Forge 10体観測、9体27clip/6,975frame、CPU draw差最大7.73e-7 block/UV差0。暗殺4件は診断のみ。FULL CI、NeoForge実Client、専用Server、実戦同期・GPUは未確認。既存ローカル .efpi-local を保持。
- 次期開発は [feature/body-profile-compatibility](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/feature/body-profile-compatibility) のHANDOFFを参照。ARCH・DETECTとNetherite MonstrosityのMultipart安全対応。mainへの未承認統合は不可。独自蜘蛛型拡張は後続。
- [RESEARCH](docs/RESEARCH.md) に旧研究原本・固定SHA・保全タグ予定を集約。タグは未作成、旧枝削除なし。文書原本は文書再編前のmainの祖先に保持。次期作業者は必要箇所だけ読み、詳細工程は担当者判断。
