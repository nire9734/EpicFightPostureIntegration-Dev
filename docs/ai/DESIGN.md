# EFPI 4.0.0 — 承認済み基本設計（DESIGN.0–8d）

> この文書は保全した4.0.0研究の設計。現行3.4.1系の設計・実装は [現行アーキテクチャ](current/ARCHITECTURE.md) を参照。旧承認は現行での実装承認ではない。
承認済み・未実装。2026-12-27 JST。3.5.0 RUNTIME.7dの限定経路から新規汎用基盤へ変更する。基盤の信頼性/精度を最優先し、品質・性能の追加改善は段階分離。工程進捗は[HANDOFF](../../HANDOFF.md)、開発規約は[AGENTS](../../AGENTS.md)、工程は[ROADMAP](ROADMAP.md)、検証は[VERIFICATION](VERIFICATION.md)、実ソース索引は[SOURCE_MAP](SOURCE_MAP.md)。

| 設計 | 分冊 | 内容 |
|---|---|---|
| DESIGN.0 | [REQUIREMENTS](design/REQUIREMENTS.md) | REQ-01–12、範囲/完了条件 |
| DESIGN.1–2 | [RIG](design/RIG.md) | 汎用抽出と適合度 |
| DESIGN.3a–3e | [RETARGETING](design/RETARGETING.md) | 対応/補完/bind/モデル空間/clip |
| DESIGN.4 | [VALIDATION](design/VALIDATION.md) | 技術安全/緩やかな品質判定 |
| DESIGN.5a–5d | [MESH_RENDERING](design/MESH_RENDERING.md) | Armature/mesh/weight/描画 |
| DESIGN.6a–6e | [ASSET_INTEGRATION](design/ASSET_INTEGRATION.md) | 資産/選択/共通rig/EF/CE |
| DESIGN.7a–7d | [RUNTIME](design/RUNTIME.md) | 同期/cache/性能/診断 |
| DESIGN.8a–8d | [ARCHITECTURE](design/ARCHITECTURE.md) | 新基盤/移行/工程/文書 |

基本流れ: 対象モデル抽出 + 登録資産の骨格解析 → 対応付け・rank → 3動作候補・共通rig補完 → 対象meshとpose clip変換 → 技術/実行契約検証 → serverの3動作admission → EF/CE実選択・再生 → client実描画。人型分類ゲートなし、対象骨格優先、他Mod資産も契約に従って扱う。既存native/専用patchは保護。

## 未確定（設計選択とは区別）
- PREPARE: 両版EF/CE API、Armature型制約・resolver/Type/death map・renderer model capture、登録/同期の実現可能性。既存3.5の確定調査を再利用し必要な根だけ追加確認。
- FOUNDATION: 座標規約の境界変換・比較成分の具体式/未知扱い、仮想関節basis、局所weight境界、clipサンプル/補間/予算の実測とテスト。設計と異なる変更が必要なら承認。
- INTEGRATION: serverモデル証拠と信頼経路、実行/描画実証・両loader実機。QUALITY範囲と専用Golem資産削除は基盤後の判断。方式の承認は実行API・性能・品質を証明したものではない。

旧3.5.0の[固定HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/HANDOFF.md)・[旧ROADMAP](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/docs/ai/ROADMAP.md)は歴史資料。3.5.0の続行や旧補正復活を指示するものではない。新規実装はまだ開始しない。
