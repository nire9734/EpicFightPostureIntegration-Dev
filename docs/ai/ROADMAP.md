# 4.0.0 — 開発工程・完了条件

> 現行工程は [現行ROADMAP](current/ROADMAP.md) を参照。旧13/41の進捗を現行に持ち込まない。

現行方針・BASE.1–7と後続工程は [BASE_341](BASE_341.md) を参照。以下は保全した4.0.0研究の工程表。
進捗/固定SHA/CIはHANDOFFを正とする。DESIGN.0–8d承認済み。下記41工程を順に進める。段階内の承認済み通常作業・内部研究は継続し、主要段階の境界・正式仕様/安全契約変更・重要機能削除・本番接続/公開は別承認。CI成功と実機は別。詳細設計は[DESIGN](DESIGN.md)。
開発支援基盤改善・I1内部研究は41工程に加算しない。反復検証の運用は[LOCAL_DEVELOPMENT](LOCAL_DEVELOPMENT.md)（正式合格基準は不変）。
## PREPARE (4)
| 工程 | 成果・完了条件 |
|---|---|
| PREPARE.0 | 最新3.5.0 HEADとCI、3.4.1比較基準、採用修正、既知の実機制限を固定 |
| PREPARE.1 | 固定3.5.0から新規4.0.0、Forge/NeoForge版・成果物設定更新。旧枝不変 |
| PREPARE.2 | EF/CE/抽出・描画・専用server APIの限定実物確認、技術可否/不足JAR/契約の整理。既存根再調査なし |
| PREPARE.3 | KEEP/ADAPT/EXTRACT/REPLACE/REMOVE台帳、既存テスト/回帰基準と新規core境界確定、CI |
## FOUNDATION (9)
| 工程 | 成果・完了条件 |
|---|---|
| FOUNDATION.1 | immutable共通rig/mesh/pose/証拠・座標規約と数値基礎 |
| FOUNDATION.2 | 汎用骨格/geometry抽出adapterとsnapshot/fingerprint、合成fixture/実入力確認 |
| FOUNDATION.3 | 4成分rank、root起点mapping、曖昧性、非対称テスト |
| FOUNDATION.4 | 対象骨格補完・共通rig生成、bind不変/競合検証 |
| FOUNDATION.5 | bind相対およびモデル空間FK pose変換、遠目姿勢の指標・identity |
| FOUNDATION.6 | sample/clip生成、元時間・補間・端点・関連契約 |
| FOUNDATION.7 | 対象固有mesh、局所分割/weight、bind再現 |
| FOUNDATION.8 | 資産索引・3動作探索・共通rig候補組合せと厳格技術検証 |
| FOUNDATION.9 | 純処理統合、fixture/不正/複数資産ケース、診断、両loader CI |
## INTEGRATION (9)
| 工程 | 成果・完了条件 |
|---|---|
| INTEGRATION.1 | EF汎用Armature/ownership patch・非人型入口を接続 |
| INTEGRATION.2 | renderer/mesh/lease、通常表示と復元、既存採用接地維持 |
| INTEGRATION.3 | EF NEUTRALIZE実割当・再生・認証・解除 |
| INTEGRATION.4 | CE通常処刑/背後暗殺、実resolver/Type、両clip・event/damage・地形契約 |
| INTEGRATION.5 | 新規3動作共通rig admissionと体幹/HUD、既存専用非退行 |
| INTEGRATION.6 | server権威・client同期・認証・専用server/追跡 |
| INTEGRATION.7 | cache/世代/資源/lifecycle、診断・一時拒否 |
| INTEGRATION.8 | 実機比較・新規非人型Mod Mob・Golem三方式・既存回帰、切替 |
| INTEGRATION.9 | legacy汎用経路・不要コード整理、全基盤実接続/CI/実機証拠、固定baseline HEAD（基盤完成判定） |
## QUALITY (7; 基盤完成後に範囲承認)
| 工程 | 成果・完了条件候補 |
|---|---|
| QUALITY.1 | baseline実機品質の分類・改善範囲承認 |
| QUALITY.2 | mapping/pose再現の改善 |
| QUALITY.3 | 仮想関節周辺mesh/weightの改善 |
| QUALITY.4 | 接地・支持品質の改善 |
| QUALITY.5 | 武器到達/入り込み・接触品質 |
| QUALITY.6 | player-Mobペア位置/接触・協調品質 |
| QUALITY.7 | 品質比較と3.4.1/基盤回帰 |
高度補正・IK・厳密衝突等を無条件で実装する承認ではない。基盤側の安全契約はQUALITYへ延期しない。
## OPTIMIZATION (6)
| 工程 | 成果・完了条件 |
|---|---|
| OPTIMIZATION.1 | 正確性/品質baselineと実測性能（初回/定常・1/10/100等） |
| OPTIMIZATION.2 | 骨格取得・検索/mapping効率化 |
| OPTIMIZATION.3 | clip生成・補間・格納効率化 |
| OPTIMIZATION.4 | mesh/描画/weight処理の効率化 |
| OPTIMIZATION.5 | cache/scheduling/network、メモリ/世代 |
| OPTIMIZATION.6 | baseline同等性と測定比較・回帰 |
## RELEASE (6)
| 工程 | 成果・完了条件 |
|---|---|
| RELEASE.1 | 全体独立監査、契約/不要コード/所有権 |
| RELEASE.2 | 原因付き修正と再監査 |
| RELEASE.3 | 固定HEAD正式両loader CI/Windows・成果物 |
| RELEASE.4 | 両loader実機・専用server/追跡・長時間/異常系検証 |
| RELEASE.5 | 版、jar命名、配布・説明文書、既知制限整理 |
| RELEASE.6 | 明示承認後のみ公開repo同期・統合/タグ/配布 |
工程単体の成功を全Mobへの適用・全品質の認定にしない。3.5.0の旧[ROADMAP](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/docs/ai/ROADMAP.md)は歴史資料、旧工程は継続指示ではない。
