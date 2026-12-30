# EFPI 現行アーキテクチャ — 3.4.1基準

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../../../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。本文はこの時点の実装とBASE/MULTIPARTの実測を整理したもの。実装・診断・未検証・提案を区別する。リンクは確認時の固定ソースで、変更時は最新HEADの該当メソッドも読む。

## まず理解すること

EFPIはEpic Fight（EF）の体幹・スタン機構とCombat Evolution（CE）の処刑・暗殺を結び付けるアドオン。独自の汎用アニメーションエンジンを全面的に作るのではなく、既存Modの戦闘・通常描画を尊重し、必要な動作に限ってEFの骨格・Animator・Rendererを使用する。

- **EF**: Patch、Armature、Animator、スタン、アニメーション同期。
- **CE**: 処刑・暗殺の対象/タイプ選択、実行タスク、両者のアニメーション、元の攻撃イベント。
- **EFPI**: 自動互換、Posture計算・表示、実行条件補助、特別な描画と状態同期、行動・ダメージ・復帰の安全契約。
- **元MobのMod**: 通常AI・攻撃・当たり判定・描画・固有状態。EFPIはこれらを全面置換しない。

## 全体フロー（自動互換Mob）

```mermaid
flowchart TD
 A["Renderer・モデル取得"] --> B{"人型・拡張人型・蜘蛛型？"}
 B -->|非対応・不明| Z["元の処理のまま"]
 B -->|候補| C["骨格・Mesh・Weight・描画準備"]
 C --> D{"型登録・外部所有・設定"}
 D -->|不可| Z
 D -->|成立| E{"個体Patch生成安全判定"}
 E -->|Multipart等で拒否| Z
 E -->|許可| F{"Posture事前適格性"}
 F -->|不可・保留| Z
 F -->|成立| G["体幹管理・HUD同期"]
 G --> H["攻撃・パリィ・ガードで体幹減少"]
 H --> I{"体幹0・NEUTRALIZE確認"}
 I -->|拒否| R["回復"]
 I -->|確認| J["BROKEN・特別描画・行動保護"]
 J --> K["通常処刑の実行時判定"]
 G --> L["背後暗殺の実行時判定"]
 K --> M["CEタスク登録と両側同期再生"]
 L --> M
 M --> N["確定 EXECUTING・保護継続"]
 J -->|再生終了・異常| R
 N -->|終了・中断・期限| R
 R --> G
```

図は自動互換の主要正常経路。独立した外部実行・ネイティブPatch・死亡・失敗時の扱いは詳細仕様を参照。ネイティブEF/他Mod所有のPatchは自動Patchに置き換えず、固有の実行契約を維持する。

## 現在の機能と状態

| 領域 | 現行実装 | 今後 |
| --- | --- | --- |
| Mob認識 | 人型・拡張人型・蜘蛛型、外部所有保護 | DETECT: 取りこぼす人型を改善 |
| 変形 | BIPED型の関節配置・Weight再構築、専用Spider/Golem等 | RETARGET: 自然さ改善 |
| Multipart | 子と独自実装を安全拒否。More Hitboxesの通常Mob例外 | MULTIPART: 親の実行安全性を検証 |
| 動作選択 | EFのNEUTRALIZE、CEのType選択、既存専用経路 | SELECT: 将来の候補比較、未実装 |
| 戦闘安全 | Posture、実行確認、AI抑制、ダメージ・同期・終了監視 | 既存機能を退行させない |
| 研究 | ローカルCapture/Replay、比較プレビュー | 実戦・両loader・専用serverの確認へ |

## 仕様書・読む順番

| 知りたいこと | 現行仕様 | 代表的な検証記録 |
| --- | --- | --- |
| 対応Mob、Patch、Multipart、専用server | [COMPATIBILITY](COMPATIBILITY.md) | [MULTIPART](../MULTIPART.md) |
| モデル、関節、メッシュ、変形 | [RETARGETING](RETARGETING.md) | [BASE_341](../BASE_341.md) |
| 体幹・処刑・暗殺の条件、再生・終了 | [ANIMATION_RUNTIME](ANIMATION_RUNTIME.md) | [BASE_341](../BASE_341.md) |
| 元AI・ダメージ・位置・エフェクト保護 | [COMBAT_SAFETY](COMBAT_SAFETY.md) | 仕様内の関連テスト |
| 開発順序と終了条件 | [ROADMAP](ROADMAP.md) | [HANDOFF](../../../HANDOFF.md) |
| 検証とプレビュー・ローカル環境 | [VALIDATION](VALIDATION.md) | [BASE_341](../BASE_341.md) |

### 判断の境界

「モデル準備成功」「型登録」「実Patch初期化」「Posture資格」「動作選択」「実行開始」「実描画」「自然さ」「Part/ダメージ安全」は別段階。前段成功を後段成功とみなさない。プレビューで動いてもゲーム内許可とは異なる。

## ブランチと文書の正本

- Dev main: 現行コード・規約・最新状態・現行仕様・研究記録の正本。公開3.4.1から継続し、リリース版は未定。
- 短命作業ブランチ: feature/*、fix/*、research/* 等。統合と保全はAGENTSに従う。
- 旧4.0.0/3.5.0: [研究索引](../RESEARCH_INDEX.md) の固定SHAで参照。4.0.0進捗13/41は現行工程へ引き継がない。
- 公開リポジトリ/CurseForge: 別承認で公開。

[旧4.0.0設計](../DESIGN.md)、[旧工程](../ROADMAP.md)、[旧ソース索引](../SOURCE_MAP.md) は研究履歴。現行仕様・作業指示ではない。
