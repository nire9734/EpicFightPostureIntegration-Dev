# FOUNDATION.7 — 対象固有mesh・局所分割・CPU skinning

## 固定範囲
- 開始 `bf7098d26483ab6c3bdf2e6993db6b0eea7b6ddb`、コード `2d059fa5507dbe919aaa4e31e3ef3e2d1ea17701`。DESIGN.5b–c・VALIDATIONの有限pure Java17基盤。新規 `MeshSkinner`, `CpuSkinner`, 2 test suites、JUnit XML gate更新。旧実行/renderer/GPU/登録/依存/外部資産変更なし。

## 入力・失敗契約
- `MeshSkinner.build(original, augmentation)` はF4 SUCCESSの同一原本snapshot、source frame/mesh、全元joint identity/role/根拠/ model bind、元edgeに対するvirtual位置・fraction・basis・順序と全元親階層、F4 `SegmentGeometry.witness` のowner・閉凸component面集合を再照合。元snapshot・meshを変更せず、拡張rigを使う新規immutable Meshを一括生成。source fingerprint（世代含む）・target rig digest・output face→original face、appended vertex→先行vertex edge/fractionのlineage・metricsを保存。PENDING/REJECTED/BUDGET時は部分mesh/metricsなし。
- 実観測owner、有限位置、convex planar nondegenerate face loop、index/skin joint/総weightを検査。UNKNOWN ownership/skin/geometry・不一致rig・未取得mesh/frame・loose vertex・矛盾rigid owner・非凸/非平面/未解決短辺・不明属性の混在は保留/拒否。zero normal/退化面・不正値・未知jointは拒否。未知UV/normal/color等は未知のまま（属性の存在を捏造しない）。入力/出力最大200k vertices, 100k faces, 1m corners, polygon最大256 corners。数値EPS=1e-8（比較対象のスケールを考慮）、品質基準ではない。
- 有効な原weightsは変更しない（単位float丸め残差許容はF1既存1e-6）。明示UNSKINNED＋唯一の観測ownerのみrigid=1を生成。UNKNOWNは埋めない。virtual witness内の既存multiweightを勝手に再配分せず保留。関係ないbody/layer/material/texture/weightは変更しない。

## 局所分割とウェイト
- virtualは閉凸geometry witness componentの面のみを対象にする。元edgeのowner端点から正規化軸投影 t を計算。ownerから並ぶvirtualをknotとし、各virtual fractionを中心に前後の隣接joint間隔の小さい側×0.25の半幅を使う局所線形transition。直前owner/virtualから次virtualへ、中心50/50、外側plateauは単一rigid。最大2 influence（新規生成のみ）。元ownerがchildの場合は軸・順序を反転。異なるbody jointへのbleedなし。複数virtualは同じ閉component/同じ元edgeの順序が確定した場合のみ、重複witness/異component競合は保留。これは初期の局所変形方式であり自然さ/体積維持の認定ではない。
- weight勾配の開始/中心/終了面を横切るpolygonだけを局所split。既にその区間に収まる面は分割なし、全original vertexは順序・位置・属性を保持し末尾に追加vertexのみを置く。元index共有はcut cache、UV seamは物理端点の決定的順序＋別corner属性を保持。owner境界での変更vertex共有/同ownerの不一致coincident seamは保留。元face winding・元面積vectorの和を照合、材質/texture/ownerの観測値は複製保持。新vertexのnormal/全UV set/colorは元edge上で線形補間、既知/未知混在やUV set数不一致は保留、未知同士は未知。normalの長さは補間時に捨てない。全体remesh/UV atlas再構成/頂点溶接なし。
- `CpuSkinner.deform(mesh, pose)` は同一rig instance、完全canonical Poseに対して `sum_j w_j M_j(t) inverse(B_j) p / sum_j w_j`。元weight値は保持し、評価のみ丸め残差を正規化。normalは各matrixの逆転置をweight blend後に方向正規化＋元normal長さ保持、0/数値異常は拒否。未知/absentはそのまま。変形位置・normalのみを返し、面/UV等は入力のimmutable meshを参照。CPU上のbind全頂点/normal比較、weight合計残差・最大influence・面積差・変形量を数値化。normalはweight勾配を含む厳密微分面法線ではない。DQS/volume/collision/GPU制約は未実装。

## 有限テスト
- `MeshSkinnerTest` 14件：identity/元ウェイトの解析解/局所split属性とlineage・材質/UV/法線・面積/既分割不要/同位置seamと別所有非対称/実F5＋F6生成clipのCPU変形と連続性/複数virtual/未知skin・owner/明示unskinned/負・NaN・合計不正・未知joint/退化・非有限/偽witness・別rig/既存multiweight保護/未知UV混在。 `MeshSkinnerInputTest` 2件：実Minecraft Vanilla Spider独立leg変形、およびbaked ModelPart合成箱＋F4明示合成anchorの局所分割/実UV・法線。外部実Mob資産やlive rendererではない。
- 合成非対称箱（別owner三角面含む）：27→51 vertices、7→19 faces、対象4 facesのみ分割、12元vertexのweight変更、追加中心50/50 weight 8 vertices、新規最大2 influence、bind位置/normal、area vector、weight合計最大誤差いずれも0。既分割fixtureは追加0。元mesh fingerprint不変。全27元vertexのposition/normal/UV/color完全一致、全19 output faceの元owner/material/layer完全一致。追加24 vertex×2 UV set×2成分（96照合）でedge線形補間の各成分絶対残差≤1e-12、normal/positionのedge補間各成分≤1e-8。F5直接変換とF6の同時刻clipサンプルのCPU全vertex比較成功、最大変形 `0.6365700066839046` blocks、0.0001s隣接サンプル最大vertex差 `3.015692282141942e-4` blocks。視覚品質の証明ではない。
- 実Minecraft Spider：264→264 vertices、66→66 faces、分割・weight変更0、新規influenceなし（全rigid 1）。脚24 vertices変形・他240固定、CPU最大変形0.4649121305820172 blocks。実Minecraft baked ModelPart合成箱＋合成anchor：24→48 vertices、6→18 faces、4 faces分割・12元vertexのweight変更、新規最大2 influences、実UV/normal全頂点保持、CPU最大変形0.25501816405060157 blocks。両fixtureともbind位置・normal・area・weight総和最大誤差0。両loader F7数値4行完全一致。
 
## 正式CI・保存検証
- [CI 52111114965](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52111114965) 対象SHA一致、Forge Java17 120 suites/752件、NeoForge Java21 116 suites/727件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap全3成功。両JAR検査・互換report比較・artifact upload成功。新規各16/16（14+2）、F1–7累積各126/126。既存NeoForge main/test `animation/core/**` 明示include、JUnit XMLゲートで新規suiteの実行保証。以前のテスト削除なし。
- F6から1 commit、5 files（追加4・変更1・削除0）。`CpuSkinner.java`, `MeshSkinner.java`, `MeshSkinnerTest.java`, `MeshSkinnerInputTest.java`, `tools/verify_foundation_core_tests.py`。実装5ファイルのGitHub再取得・内容一致。3.5.0固定HEAD `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a` 不変、公開repo書き込みなし。

## 残存
- 有限対象は観測済み凸平面polygon・閉凸witness、同一edge同一componentのvirtual。未知geometry/owner/skin・非凸/非平面・狭すぎるtransition・競合component・virtual領域の既存multiweight・境界seam不整合は安全に保留/拒否。高度なweight再配分、cross-component継ぎ目、体積維持/DQS・極端Pose時の面伸縮/反転と法線品質は後続。現段階のCPU normalは近似（weight勾配を含む厳密deformed surface法線ではない）。局所transition幅は初期設計選択であり品質閾値でない。
- GPU/API上限・EF SkinnedMesh・Armature生成・描画所有権/renderer・CE task・実外部Mob/実clip/専用serverは未検証。F8は資産索引/3動作候補探索・共通rig/mesh組合せ・技術検証、F9/INTEGRATION以降の責務はロードマップに従う。別承認を待つ。
