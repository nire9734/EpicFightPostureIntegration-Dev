# EFPI 現行アーキテクチャ — 3.4.1基準

[開発状況](../HANDOFF.md)

確認基準: 3.4.1基準実装 [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。固定リンクはこの確認時点のソース。変更時は対象HEADの実装を確認する。今回の文書再編にコード変更・再試験なし。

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

## BIND / RETARGET 共通入出力契約（評価層・本番未接続）

`feature/animation-quality` では、`compat.humanoid.retarget` に **BIND**（身体パーツ割当・骨格・Skin Weight・細分化）と **RETARGET**（姿勢変換）を論理的に分離する共通契約（`RigQualityContracts` / `AffineMat3x4`）を定義している。既存 EF/CE の本番再生・同期・移動・戦闘イベントは変更しない。

```mermaid
flowchart LR
  S["Source Rig + Clip Pose"] --> R["RETARGET (PoseRetargeter)"]
  B["BIND (BindRig + Mesh/Weights)"] --> R
  O["RetargetOptions (RootMode / Scale / BindAlign)"] --> R
  R --> P["RetargetPose (model[], skin[], polarDiagnostics)"]
```

| 方式 | BIND | RETARGET | 実装 |
| --- | --- | --- | --- |
| A（現行基準） | 現行 3.4.1（`e4c7f60` 以降） | 現行ローカル差分適用 | `PoseRetargeting.CURRENT` |
| B（RETARGET 単独） | 現行 3.4.1 | 極分解回転＋非Root比例並進＋非拡大Root変位 | `PoseRetargeting.REFERENCE_FIT` |
| C（BIND 単独） | `HumanoidBindRefiner`＋`SkinningSubdivision` | 現行ローカル差分適用 | opt-in 評価経路 |
| D（統合版） | `HumanoidBindRefiner`＋`SkinningSubdivision` | `PoseRetargeting.REFERENCE_FIT` | 両方組合せ |

## 仕様書の分担

| 文書 | 現在の責務 |
| --- | --- |
| [COMPATIBILITY](COMPATIBILITY.md) | モデル・身体認識・骨格・Mesh・Weight・Patch・Multipart |
| [COMBAT](COMBAT.md) | Posture・発動・同期・行動/ダメージ保護・終了 |
| [DEVELOPMENT](DEVELOPMENT.md) | 開発環境・テスト・実機・Capture/Replay・公開手順と基準証拠 |
| [ROADMAP](ROADMAP.md) | 未完了の目標・完了条件（実装済み仕様ではない） |
| [RESEARCH](RESEARCH.md) | 旧研究・廃止仕様・歴史記録への固定SHA索引 |

モデル準備、型登録、個体Patch初期化、適格性、動作選択、開始、描画、自然さ、Part/ダメージ安全は別段階。前段成功を後段成功とみなさない。プレビューは実行許可の証拠ではない。

