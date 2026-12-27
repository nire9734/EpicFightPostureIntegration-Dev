# DESIGN.4 — 安全性・品質・適格性（承認済み）
## 判定の分離
Discovery→候補順位→mapping→補完→共通rig/mesh→clip変換→静的技術・native契約検査→3動作admission→runtime選択/地形/状態→task開始→実clip再生→実描画→完了・解除。各段階の結果を独立記録。選択・変換・プレビュー・class名・同名accessorだけで後段成功を推定しない。

### ハード検査（成立に必要）
- graph/identity/参照/循環/座標、必要な逆行列、有限TRSと有効quaternion、mappingの矛盾、必須関節・省略作用、仮想関節と共通rig整合。
- mesh: index範囲、頂点/weight/joint対応、有限値、weight非負と合計1、bind再現、登録/rendererと一致。利用APIの実上限を確認。無効な入力や安全に処理できない資源割当を通さない。
- clip: duration・時刻順序・補間/端点・全必要track・変換の有効性、元のtimeline/event/physical root契約との一致。独自重複ダメージ禁止。
- EF/CE: registered identity・真の再生経路・対象所有権、実行者側clip/Type/metadata/death map、native placement/yaw/travel/state、元イベント/音/FX/ダメージを維持。未知のprovider利用条件を勝手に解除しない。
- 3動作各1以上の実行可能候補を同一rig/meshで確認してから新規admission。既存専用native対応は保護。実行時の武器違い・段差・距離・状態等の一時拒否は、基本admissionを否定する理由にしない。
- 実際の再生・描画・終了/解除・ダメージ証拠は実機で別検証。clientのvisual fallbackはserver結果を上書きせず成功認証にも使わない。

### 視覚評価（診断、初期は寛容）
方向/正規化位置/姿勢、対象長さ・関節角・連続性、meshの伸縮/極端な変形、必要最小限の既存接地を測定。遠目でポーズが似るか目視。単一スコアや根拠なき体格比/人体関節角を硬い閾値にしない。少々不自然でも技術・機能上安全なら候補として可。明らかな構造/数値/機能破綻と視覚改善課題を区別。衝突/接触点/武器到達/全身IK/協調性の高精度評価は基盤後。既存動作安全を緩める理由にはしない。

## 結果状態・理由コード
候補個別失敗→次候補。全候補検査済みで成立なし→当該世代ineligible（どのactionか理由）。未取得/未検証/予算超過→pending、更新・再試行可能。実行時一時不成立→runtime rejection。client不一致→local fallback（server判定を全体失効させない）。
推奨共通reason: MODEL_UNAVAILABLE, INVALID_SKELETON, NO_ACTION_ASSET, JOINT_MAPPING_FAILED, AUGMENTATION_FAILED, COMMON_RIG_CONFLICT, INVALID_TRANSFORM, INVALID_CLIP, INVALID_MESH, PLAYBACK_CONTRACT_FAILED, RESOURCE_LIMIT, SYNC_MISMATCH, RENDER_FALLBACK。詳細原因、stage、provider、generation、証拠を添える。理由名は実装時統合し既存ログの意味を保持。
検証の5段階と回帰基準はVERIFICATION、診断schemaはRUNTIME。
