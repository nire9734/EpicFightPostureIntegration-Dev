# DESIGN.8a–8d — 新基盤・移行・開発工程・文書（承認済み）
## 8a 責務分割
新規独立の汎用基盤を作る。既存人型処理を無理に拡張・残存させない。既存の安定したゲーム仕様は再実装せず契約を維持。次の名はパッケージ/型の仮称、実パスはSOURCE_MAPへ追加。
- core: immutable math/rig/model mesh/evidence、adapter入力。matching: 特徴・mapping・rank。retarget: augmentation/transform/FK/clip。mesh: local subdivision/weights。asset: action inventory/契約/選択。validation: 共通判定/理由。runtime: definition/所有権/session/cache/generation。diagnostics: stage証拠/出力。
- loader integration: model capture、EF Armature/clip/patch/renderer、CE Type resolver/task、posture/HUD、network/生命周期。coreにゲームオブジェクト/thread/loader型を持ち込まず境界adapterで実仕様を吸収。依存循環・同じ判定の重複・不要な抽象化を避ける。common Java17、NeoForge explicit source/test include等を確認。
- まず最小の一貫経路を高精度で成立させる。候補だけ/描画だけの未接続研究コードを完成扱いにしない。改善点を理由別に診断可能にする。

## 8b 移行
PREPARE.3で既存コードとテストを実物確認し分類台帳を作る。
| 分類 | 方針 |
|---|---|
| KEEP | Posture/ダメージ/parry/PvP/入力・武器・方向・地形安全、task確認/終了/死亡、固有patch/AI/ボス/既存採用補正 |
| ADAPT | HUD資格・体幹admission、EF/CE hooks、実clip認証、同期/所有権、既存3.5.0採用修正 |
| EXTRACT | 検証されたmath・clip解析・model capture等の純粋処理を必要な範囲で再利用 |
| REPLACE | 人型必須の入口/骨格生成、BIPED固定、renderer分類だけによるadmission、過剰な一律比率gate、旧候補探索/変換を新規基盤へ |
| REMOVE | 新経路へ移管・回帰検証後の未使用/重複旧汎用コードと専用テストの適切な移行、旧設定/Mixin/登録/Gradle参照の整理 |
- 新旧の暫定比較は隔離・期限付き。同一entityを双方が所有しない。不具合を覆い隠す恒久旧汎用fallbackを残さない。native専用/他Modパッチ・安全な元描画fallbackは別で維持。既存テストを不当に削除/無効化せず、旧仕様の検証を移植する。旧コードはGit履歴保全。
- Iron Golem専用アニメはBIPED retargetだけで代替できるかを比較し、資産削除は証拠と別承認待ち。3.5.0は保全、4.0.0はPREPAREで新設、mainは文書専用。公開repoに作業を移さない。

## 8c 工程
ROADMAPの41サブ工程を順に実行（PREPARE 4、FOUNDATION 9、INTEGRATION 9、QUALITY 7、OPTIMIZATION 6、RELEASE 6）。
PREPAREで実APIと既存比較基準を固定。FOUNDATIONでゲームに依存しない純処理を検証。INTEGRATIONで両loaderの実接続・専用/旧回帰・新規非人型経路・legacy整理まで達成して基盤完成とする。QUALITYの高度補正の採否・範囲は基盤完成後ユーザーと決める。品質baselineを確保してからOPTIMIZATION、正式監査/検証後RELEASE。工程内の通常実装・修正は進め、主要段階の境界、設計変更、既存重要機能削除、公開は承認を得る。
検証の固定比較: 3.4.1継承基準（既存HANDOFF記録）、3.5.0最新検証済みHEADをPREPARE.0で固定、4.0.0基盤完成HEADをINTEGRATION.9で固定。CIと実機の結果を別記。VERIFICATION参照。

## 8d 文書・引継ぎ契約
Dev mainのAGENTS/HANDOFFのみ初回必読、DESIGN.mdは設計索引、ROADMAPは工程、SOURCE_MAPは実ソース索引、VERIFICATIONは検証。分冊はREQUIREMENTS/RIG/RETARGETING/VALIDATION/MESH_RENDERING/ASSET_INTEGRATION/RUNTIME/ARCHITECTUREの8本。各工程に関係する章だけ読む。承認済み仕様、技術未確定、実装済み/CI成功/実機確認を混ぜない。新規チャットが過去全会話・全repoを読む必要をなくす。
- 各工程終了時HANDOFFを簡潔に更新（固定HEAD、CI head_sha/run、証拠、未確認、次の工程、参照箇所）。詳細な進捗は履歴と必要な限定章へ。新規の実クラス・テストパスはSOURCE_MAPへ。設計を変更するときは承認を記録し関連文書を同期。3.5.0の旧進捗は文書固定コミットで保全。公開用repoに内部台帳を置かない。
