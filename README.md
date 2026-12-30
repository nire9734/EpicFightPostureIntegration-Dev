# Epic Fight Posture Integration — Development Hub

EFPIのAI駆動開発用リポジトリ。公開ソース: [EpicFightPostureIntegration](https://github.com/nire9734/EpicFightPostureIntegration) ／ 配布: [CurseForge](https://www.curseforge.com/minecraft/mc-mods/epicfight-posture-integration)。公開は別承認。

3.4.1を実用基盤とし、旧4.0.0の研究資産は必要な部分を利用する。Dev mainは統合済みコード・仕様の正本、短命作業ブランチで実装・検証を進める。現在の承認範囲と進捗は [HANDOFF.md](HANDOFF.md)。

| 文書 | 内容 |
| --- | --- |
| [ARCHITECTURE](docs/ARCHITECTURE.md) | 全体構造・処理フロー |
| [COMPATIBILITY](docs/COMPATIBILITY.md) | モデル取得・身体型・骨格・Mesh・Patch・Multipart |
| [COMBAT](docs/COMBAT.md) | Posture・アニメーション・同期・戦闘安全 |
| [DEVELOPMENT](docs/DEVELOPMENT.md) | 開発・検証・実機・公開手順 |
| [ROADMAP](docs/ROADMAP.md) | 開発目標・完了条件 |
| [RESEARCH](docs/RESEARCH.md) | 研究成果・固定SHA・旧資料の参照先 |

## AI開発の開始

> 対象ブランチの AGENTS.md と HANDOFF.md を読み、HEADと承認範囲を確認して作業する。必要な担当文書・関連ソース/テストのみ読み、研究はRESEARCHの該当項目から参照する。過去チャット全体や全ソース調査は不要。

[AGENTS.md](AGENTS.md) は共通規約。文書は現行状態へ置換・更新し、詳細な履歴はGitに保全する。
