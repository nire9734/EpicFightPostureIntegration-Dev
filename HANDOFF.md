# HANDOFF — EFPI 4.0.0（2026-12-27 JST）
## 現在地
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用。**DESIGN.0–8d承認済み、実装未開始。次はPREPARE.0。** 新規コード枝 `4.0.0` は未作成（PREPARE.1で作成）。3.5.0・公開repoへの変更禁止、公開/統合/タグ/CurseForgeは別承認。
- 比較元3.5.0最新HEAD `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`（限定RUNTIME.7d）。[CI 52040831504](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52040831504) の同SHA Forge Java17/NeoForge Java21/Windows全3成功を確認。実機未検証。PREPARE.0で最新状態を再照合し固定する。
- 3.4.1継承基準（旧台帳記録）`1dc486f53a14292dfb1801abdad904df3c7ceab1`。採用MIN.3 `15a9f8be003c771b04b3f313ca55d44d0a8be91d`、CLEANUP.2 `4656e0f62d7af62a3693d8f84ee987a25260f4e8`。版/実機/CIの詳細は[旧HANDOFF固定版](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/HANDOFF.md)（必要節だけ）。既存調査版: Forge EF20.15.5 / CE2.3.8.1、NeoForge EF21.18.0 / CE2.3.8。7c認証修正 `cc8b4b3e1c113f9aedbd47f99f0d99afb27f8f3b` のForge実機限定確認あり。NeoForge実機/新規異骨格対応は未認定。
- 旧3.5.0の残作業をそのまま継続しない。7dは限定Golem骨格への既存CE実割当まで、renderer入口は人型/蜘蛛分類・BIPED factoryに依存し新規Golem型Mobの実登録なし。Endersent→Endermanのstretch 4.78061（旧上限2）拒否も確認済み。単なる閾値緩和でなく4.0.0新基盤へ。

## 承認済み方針
- 対象/資産の汎用骨格抽出、全取得可能モデル情報、骨格適合rank、対象骨格+仮想関節、モデル空間ポーズ変換、固有meshと一つの固定rig。全身の姿勢が遠目で似ることを目標。左右非対称対応。人型必須判定を外し、技術安全とは別に視覚評価を寛容に扱う。
- EF/CE/他Modの登録資産（契約を証明できるもの）を3動作個別に選択し、同一rigで全3動作が実行可能の場合のみ新規体幹/HUD。既存native/専用patch、CE実選択/イベント/damage/同期/方向/地形/終了、3.4.1回帰・採用3.5.0補正を保護。
- 初期はMob側だけ。高度な接地/IK/衝突・武器到達/入り込み/接触点・ペア協調品質は基盤完成後に範囲決定。専用Golem資産は代替可能性を比較、無断削除なし。精度優先、最適化は後。
- 全承認仕様は [DESIGN](docs/ai/DESIGN.md) および8分冊。技術未確定を推測して実装しない。

## 次の作業
1. PREPARE.0: AGENTSとこの文書を読み、対象HEAD/CI/既存比較基準を確定。前回との差分だけ調べる。
2. PREPARE.1: 3.5.0固定HEADから `4.0.0` を新規作成、両loader版更新。コードは新枝のみ。
3. PREPARE.2: EF/CE/モデルadapterの実APIを限定調査。旧台帳の証拠を再利用、JAR必要なら名称・版・確認対象・目的を依頼。
4. PREPARE.3: KEEP/ADAPT/EXTRACT/REPLACE/REMOVE分類、既存回帰基準と新基盤の接続計画、CI確認。PREPARE完了を報告・次段階承認。
読む範囲: [ROADMAP](docs/ai/ROADMAP.md) PREPARE、[DESIGN](docs/ai/DESIGN.md) の必要分冊（まずREQUIREMENTS/ARCHITECTURE、必要箇所のみASSET_INTEGRATION/MESH_RENDERING/RUNTIME）、[SOURCE_MAP](docs/ai/SOURCE_MAP.md)、[VERIFICATION](docs/ai/VERIFICATION.md) 該当節。全ファイル・全JAR・旧ログの一括読込不要。
