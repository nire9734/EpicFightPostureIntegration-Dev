# FOUNDATION.4 — 対象骨格補完・3動作共通Rig

## 固定範囲
- 開始 `c97db769a0d274af45f78d0525db30d39ad1704f`、実装 `333b46adbd251f3571f6f2effc72e7b30b979154`、ahead 1 / behind 0、5 files（追加4、変更1、削除0）。Dev 4.0.0のみコード変更。既存renderer/EF/CE/clip/資産/依存/実行資格は変更なし。
- DESIGN.3b・F1/F2/F3の契約を継承。F4は必要関節の要求が与えられた場合の純Java17補完処理で、資産選択や実行認定ではない。

## 実装・数値契約
- `RigAugmenter.augment(target, requests)`。action（guard break/execution/assassination）、候補ID、source snapshot、F3形式のRigMatch、必要source IDと共通slotを入力。1 actionにつき1候補、部分集合の計画も可能だが全3動作の実行資格ではない。結果は元snapshot、拡張Rig、要求別binding、virtual ID/元edge/位置/geometry owner・face index。SUCCESS以外は拡張Rig/binding/virtualを返さない（PENDING/CONFLICT/REJECTED）。
- source/target fingerprint（generation含む）・node全集合・相互一意確定pair・祖先関係を検査。曖昧/未知/管理rootを補完対象とせず、source_onlyで既存確定上端と一意の確定下端の間だけ許容。source bind chainのarclength比 f = L(upper→required)/L(upper→lower) を対象chainのarclengthに投影し、元edgeの内部位置を計算。未知frame、未知bind、zero/endpoints、既存関節と未解決の一致、分岐anchor不足はpending。
- `SegmentGeometry` は対象edge端点所有のAUTHORED face/vertexから正確な座標接続で閉じた凸面componentを抽出し、平面性・全辺2面・内部点の半空間・頂点順序を検証。AABBのみを根拠にしない。閉じない/非凸/非manifold/不明所有/点が形状外ならpending。geometryを生成・変更しない。
- 同一slotの位置矛盾はCONFLICT（平均なし）。同一edgeで位置と比の双方が1e-8以内の要求は重複統合、複数の等価候補/非推移や一候補内の別関節の同一化は拒否。別slotかつ別位置はsource祖先整合を保持できる場合のみ同一edge上に順序挿入。action/source ID順で決定的に代表を選択、IDは元edgeと厳密fraction由来、衝突拒否。slot同一性は呼出側の明示要求で名前推測しない。
- 既存joint ID/name/role/元snapshotを保持、挿入edgeの子localを inverse(newParentGlobal)*oldGlobal に更新。元pivotのモデル空間点を新parent-localへ変換。他枝のlocal・元mesh/skin/寸法は不変。全元jointおよび追加jointの12 affine成分を相対/絶対1e-8（初期数値許容）で再評価し、既存Rigの逆行列・階層・非有限検査を再使用。仮想bindの線形部分は元target親の既知basisを保持する暫定構成で、回転軸/作用の認証ではない。F5でDESIGN.3cのbasis根拠を確立、未解決なら拒否。
- 元meshは元Rig所有のまま。F7の新mesh/skin再構築まで拡張Rigには接続しない。

## 検証
- 新規 `RigAugmenterTest` 13、`RigAugmentInputTest` 2。挿入・元bind/mesh/非対称枝保持、3 action重複統合、順序、slot競合、形状外・open/mesh不明、曖昧、架空の枝、zero/endpoints、stale fingerprint、重複候補/要求、既存対応、複数distal anchor。
- 実Minecraft Vanilla Spiderの独立bakeをF3で比較し、12関節維持・36 bindings・仮想0。別のMinecraft実クラスからbakeした合成ModelPart箱（実geometry 6面）で挿入位置 (-0.5,1.5,0) blocks、全既存bind保持。後者は明示的な合成anchor対応であり外部実Mob/実clipやF3の自動欠落関節検出の証拠ではない。両loader同じログ。
- [正式CI Run 52103896345](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52103896345) 対象SHA一致。Forge 113 suites/700件、NeoForge 109 suites/675件、failure/error/skip各0。新規各15/15、累積F1–4各74/74の実JUnit XML検査。NeoForge main/testの既存 `animation/core/**` 明示includeでコンパイル。Windows結果: 成功（Gradle 8.8 / 9.2.1 bootstrap）。
- 既存回帰テスト削除なし。両JAR成果物生成・upload、既存CI検査成功。

## 残存事項
- F3の自動対応は非零中間欠落chainの両端が常に確定するわけではない。F4は確定されたanchorに限定し、未確定ならpending。F8の実資産要求収集と候補比較時に必要ならF3の対応根拠を追加検証（強制確定禁止）。現在の合成anchor試験は自動matchingの成立を保証しない。
- 閉じた凸component以外、材質/特殊scale・形状不明、既存jointと投影が一致するが対応不明な場合の一般化は未認定。slot定義、clipの作用・不要関節判定、回転basis、F5 pose変換、F6 clip、F7 mesh、F8資産、EF/CE実行・GPU・専用server・外部Mob実入力/実機は後続工程。
- 3.5.0と公開repo未変更。次工程はFOUNDATION.5、別承認後開始。
