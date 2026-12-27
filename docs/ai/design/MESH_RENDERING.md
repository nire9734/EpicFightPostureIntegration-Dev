# DESIGN.5a–5d — Armature・mesh・weight・描画（承認済み）
## 5a 汎用Armature
対象固有の最終不変rigからEF Armatureを生成するadapterを設ける。BIPED・HumanoidArmatureや既存人型主要関節を前提にしない。EFの管理root、joint ID、bind/inverse bind、pose key、required joint/armatureクラスの実仕様を両版で確認し、通常patchとEFPI所有汎用patchを区別。既存EF/外部所有Armatureを変更せず、可変なEF instanceは必要に応じ独立生成。commonのJava17ロジックとloader-specific APIを分ける。CEの人型gateは所有・検証済みの汎用経路だけ狭く拡張し、後続のcast・joint参照・タスク・death mapを実証する（DESIGN.6e）。判定を全trueにするだけでは不可。

## 5b mesh生成
- raw snapshotの実モデル形状とgeometry所有、facet/UV/normal/material/texture layerを維持。元形状をbind poseで再現、全身を汎用人型meshに置換しない。
- 仮想関節周辺に分割が必要な場合のみ局所的に既存面/edgeを分割。bindで面を移動せず、winding・頂点属性・UV補間・normal・material境界とseamの整合を維持。既存面が十分なら不要。元モデルに存在しない部分は作らない。
- 装備/装飾/別layerなどは所有geometryと変形意図に応じる。対象外geometry・外部renderer layerを勝手に削除しない。全面remesh/高密度化・物理形状最適化は行わない。mesh出力は元model/最終rig/generationに紐付ける。

## 5c weight付与
- Linear Blend Skinning: v'(t) = sum_j w_j * M_j(t) * inverse(B_j) * v_bind。元モデルの有効なskin weightを優先。ModelPart/cube等はまず既存所有jointにrigid weight=1。仮想joint周囲のみsource/target対応segmentの軸投影と区間を使った隣接2関節の線形blendを初期案とする。
- 既存の関係ないweightを維持、他身体部位へのbleedを禁止。分割したedgeのweight/UVを整合、w>=0、sum w=1、joint参照とEF実装のweight上限を確認。装備はrigidにすべき根拠がある場合だけ固定。元のbind姿勢の位置と表面を復元するテスト。
- 伸び・潰れ等は診断。DQS・体積保存・厳密な衝突判定は基盤後。mesh品質が低いことと不正meshを区別。

## 5d 描画統合
- 通常時は元のrenderer・モデル・AI/能力・patch所有を尊重。3動作の実際の再生確認後だけ、そのsession向けの描画leaseを取得。guard→通常/暗殺で共通mesh/rigを使い、別rendererを恒久奪取しない。補助描画は元のtexture、スケール、light、hurt、visibility、equipmentやlayer、shadow、HUD等の既存契約を維持するか検証する。
- EFの実時計・補間/リンクに可能な限り接続。元の実再生と変換pose表示を別管理。既存MIN.3で採用した腕除外最低点・Root Y平滑化の範囲と安全gateを維持し、高度補正は再導入しない。旧MIN.3の具体条件（元BIPED/異fingerprint/所有対象/対応動作、腕側weight>=50%の頂点除外、時定数.045s・最大10 blocks/s・終端0包絡、平坦full-block支持/空間/loaded chunk/XZ不変/budget、描画Root Yのみ）は旧固定HANDOFF §2を参照し退行比較する。汎用骨格への適用範囲を無根拠に広げない。座標/物理/イベントを表示だけで変更しない。
- session/actor/clip/digest/generation/ownership一致を確認。死亡時の有効なnative deathアニメを守り、中断・死亡・切断・entity unload・追跡解除・world変更・reload・例外で自分のleaseのみ解除し元を復元。PoseStack等は例外でも復元。
- 不一致/描画障害は安全なnative表示、次いで元rendererへfallback。server taskやダメージ結果を変えない。fallbackを新規対応資格の証拠にしない。通常描画復帰/二重描画/特殊layerを両loader実機で検証。
