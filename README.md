# Epic Fight Posture Integration — Development Hub

EFPIのAI駆動開発用リポジトリ。ここでは設計・開発・検証を管理する。利用者向けソースは [EpicFightPostureIntegration](https://github.com/nire9734/EpicFightPostureIntegration)、配布は [CurseForge](https://www.curseforge.com/minecraft/mc-mods/epicfight-posture-integration)。公開は別承認。

## 現在の開発

**3.4.1を実用基盤とし、対応Mobの拡張・アニメーションの自然化を優先。** 4.0.0の研究成果を保全し、必要な知見・検証基盤を活用する。

| ブランチ | 用途 |
| --- | --- |
| `main` | 現行コード・管理文書・AI開発の正本 |
| `feature/*` / `fix/*` / `research/*` | 必要時だけ作る短命作業ブランチ |
| 固定SHA・保全ref | [旧研究・旧開発成果](docs/ai/RESEARCH_INDEX.md)（現行実装ではない） |

進捗・最新コード・承認範囲は [HANDOFF](HANDOFF.md) で確認。

## 仕様を確認する

| 文書 | 内容 |
| --- | --- |
| [現行アーキテクチャ](docs/ai/current/ARCHITECTURE.md) | 全体フロー図、EF・CE・EFPI・元MODの役割 |
| [自動互換](docs/ai/current/COMPATIBILITY.md) | Mob判定・Patch・Multipart |
| [モデルと変形](docs/ai/current/RETARGETING.md) | 身体領域、骨格、Pivot、メッシュ、Weight |
| [アニメーション実行](docs/ai/current/ANIMATION_RUNTIME.md) | 体幹・ガードブレイク・処刑・暗殺・同期・終了 |
| [戦闘安全](docs/ai/current/COMBAT_SAFETY.md) | 元Mobの行動抑制、ダメージ、保護 |
| [開発工程](docs/ai/current/ROADMAP.md) | 今後の優先順位、完了条件 |
| [検証手順](docs/ai/current/VALIDATION.md) | Capture/Replay、プレビュー、実機、CI |

実測・再現手順: [3.4.1基準調査](docs/ai/BASE_341.md) ／ [Multipart調査](docs/ai/MULTIPART.md)。
過去の研究資料: [研究索引（4.0.0等）](docs/ai/RESEARCH_INDEX.md) — 知見・不採用理由・実装・再現手順への入口。

## AI開発の開始

新規チャットでは、次の短い指示で引き継げる。

> Dev mainのAGENTS.mdとHANDOFF.mdを読み、対象コードHEADを照合する。現在の承認範囲を守り、担当する現行仕様書、研究・方式変更時はRESEARCH_INDEXの該当項目、変更箇所のソース・関連テストのみを確認して作業を継続する。過去チャットや全ソースの再調査は不要。

[AGENTS.md](AGENTS.md) を開発規約とする。仕様変更時は関連仕様書・HANDOFFを更新し、GitHubを共有状態の正本にする。人間向け閲覧はこのREADMEから、AI向け作業はAGENTS/HANDOFFから。
