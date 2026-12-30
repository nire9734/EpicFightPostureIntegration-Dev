# 現行開発方針・工程

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../../../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。現行コードを要約。リンク先は固定ソースであり変更時は最新版を確認する。

公開3.4.1を実用基盤として改良する。4.0.0の完全自動認識研究とは分離し、既存対応を狭めないこと、自然なアニメーションを増やすこと、ゲーム内安全性を優先する。版番号および正式な全工程数は未定。

| 工程 | 目的と進め方 | 完了判断の根拠 | 状態 |
| --- | --- | --- | --- |
| BASE | 3.4.1の実装・試験・Capture/Replay・プレビューの基準化 | 実Clip/Mesh/CPU出力の照合、観測範囲の明記 | BASE.1–7調査済み、実戦/NeoForge等は未検証 |
| MULTIPART | 独立Partを持つ親の安全互換。Netherite Monstrosityを初期例 | 子Patch拒否、親の所有権/初期化、動作別のPart同期・ダメージ・復帰 | Forge診断まで。実ゲーム許可は別承認 |
| DETECT | 人型・拡張人型の認識を拡張 | 既存陽性・負例維持、新対象の対応根拠と実Patch/Renderer | 優先、正式実装は別判断 |
| RETARGET | 現行人型の動きの自然さを改善 | Coral Golem等で対応・Pivot/軸/Weightを分離し、正常対照の品質を維持。視覚/数値・実機の証拠 | 優先、正式実装は別判断 |
| SELECT | 基準骨格/登録アニメーションの適切な選択 | Guard/Execution/Assassination別の資産・実行契約、既存専用経路保全 | 後続、方式未確定 |
| QUALITY | 高度な接地・支持・ペア調整・連続メッシュ | 改善効果・副作用、ゲーム内整合、適合外の扱い | 後続、範囲は別承認 |
| VERIFY | 各工程の回帰と正式統合確認 | 両loader、実機、専用server、固定SHA、発動/終了/異常時 | 横断工程 |
| RELEASE | 監査・配布準備・利用者向け変更記録 | 正式候補の確認、開発者の公開承認 | 未着手 |

MULTIPARTはDETECT/RETARGETと独立した安全課題。すべてのMultipart Mobを無条件に認定する目標ではない。実際の承認範囲・次の作業は [HANDOFF](../../../HANDOFF.md) を正とする。

[4.0.0の旧工程](../ROADMAP.md) は保全するが、旧13/41を現行の進捗率として利用しない。
