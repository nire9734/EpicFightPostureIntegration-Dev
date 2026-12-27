# FOUNDATION.1 — 純粋共通データ基盤
開始基準 bcbf0d20327cc420111f95ce4437087b95e5b7d8（承認済みPREPARE）。コードHEAD 49861e110300de7ba07d80b19365f117838fccbd。工程のCI・最終状態は[HANDOFF](../../HANDOFF.md)。DESIGN.0–8d変更なし。

## 実装境界
- C = common/src/main/java/dev/nire9734/epicfightposture/animation/core/、T = common/src/test/java/dev/nire9734/epicfightposture/animation/core/。本番11 Java（package-info含む）、JUnit test3、NeoForge Gradle include、CI workflowと検証スクリプト。既存Java/テスト改変なし。
- Coreにjava.*以外のimportなし。Forgeは既存common source/test、NeoForgeは明示main/test両方にanimation/core/**を追加。両版の実register/renderer/CE/EF/MC依存はまだ接続しない。
- 座標規約：double精度、blocks実寸、右手XYZ（+Y up、+Zをモデル基準forwardとする正準方針、実adapterの対応はF2で証明）。AffineTransformはrow-major保持・column-vector作用、暗黙最終行(0,0,0,1)。M_child=M_parent * L_child、L_child=inverse(M_parent)*M_child、TRS=T*R*S。normalはinverse-transpose、winding反転やtexture UV変換はadapter責務。
- CoordinateFrameは明示signed cardinal permutation・正のblocksPerUnit・sourceOrigin、handednessを保持。local basis変換はB * L * inverse(B)、model/rootのみ原点差を一度適用。非cardinal basis等はadapter実証に応じ拡張（現段階で未対応入力を推定しない）。
- Quaternionはxyzw・unit化、q/-qは同じ回転（符号のfingerprint正準化はF2）。AffineTransformはshear/reflectionを保持、Trs.fromMatrixはshearが数値誤差を超えれば拒否、反転は負X scaleへ正準分配、元のaffineを再現する。局所TRSからglobal affineでshearが生じても無条件にTRS化しない。
- 技術数値基準（新しく実装で選んだ初期値、体格/視覚品質の閾値ではない）：逆行列scaled partial pivot relative 1e-12、両方向線形identity残差1e-8、TRS basis直交/handedness 1e-10、skin sum=1の丸め誤差1e-6（weightは再正規化・間引きしない）。非有限・ゼロ方向/Quaternion、特異/逆行列が有限に表せない・数値不成立を例外で拒否。有限な特異affine自体は数値データとして表現できるがrig/poseの必要な逆変換を通過できない。数値許容は後続合成/実入力検証で根拠に従い見直す。

## データ契約
| 型 | 意味・検査 |
|---|---|
| Vec3 / Quaternion / AffineTransform / Trs / CoordinateFrame | 上記座標・有限数値・変換・逆変換。可変配列を外へ出さない。 |
| Rig.Joint / Rig | source stable String ID（名前非一意可）、parent optional、根の意味(管理/実成分/未知等)、local bind、親local pivot証拠、由来。入力順のroot/sibling、親先行順、global bind/inverse bind。空・重複・欠落親・自分参照・循環(独立cycle含む)・逆変換不能を拒否。forestは保持し、実行可能な単一管理rootをここで捏造しない。 |
| Pose | rigに結び付いた完全absolute-local affine mapとFK結果。欠損/余分なIDを拒否。bind pose、fromModelで逆階層変換。時間/再生可変状態は含まない。 |
| Mesh | rigに紐付くcanonical bind model position、normal・複数UV・color観測、順序付きpolygon index、ownerJoint/material/textureLayer観測、skin（weighted/rigid/unskinned/unknown）。非有限・不正index・未知owner/weight joint・重複weight joint・負weight/合計異常を拒否。未知値は観測状態で保全、空mesh/absent/unknownを区別。GPU上限/三角形化/自動skin/geometry分割を未実装。 |
| Evidence.Observation / ModelSnapshot | provenance authored/inferred/virtual/unknown と present/absent/unknownを独立。provider, modelId, variant, generation, sourceFrame, rig, mesh観測。meshのrig参照整合、generation>=0。Observationの値はimmutableを契約とし、Mesh.VertexのUV listを含めcoreが持つcollectionは防御コピー。fingerprint/実取得/未取得理由の統合診断はF2以降。 |

## 検証
- CoreMathTest 10: vector/quat・回転順、signed scale/shear、inverse安全、normal、座標/原点・300固定seed TRS round-trip。
- CoreRigPoseTest 10: 非人型同名・左右非対称・zero-length補助・forest・root役割・bind identity・FK/local逆変換・非一様親shear・破損graph・不変性・2000node反復。
- CoreMeshEvidenceTest 7: geometry/UV/skin保存とbind identity、unknown/absent/empty、rigid、weight/参照/index不正、GPU制限を仮定しない、コピーと証拠整合。
- tools/verify_foundation_core_tests.py: 各loaderの実Gradle JUnit XMLに対象3suite最低10/10/7件、skip/error/failureなしを要求し、全suite数・集計をログ化。ローカルの合成XMLで成功/skip/欠損拒否を確認。正式CI 52072101298の両loaderで各27/27、Forge全653・NeoForge全628、failure/error/skip各0。詳細はHANDOFF。
- ローカルJDK21 compiler -source 17 -target 17でclass major61、標準JDK importのみを確認。JUnit engineがローカルになく、簡易assertion shimによる27件smoke（正式CIでは本物のJUnit）。shimはrepo未保存。

## 未着手・次工程
F2で既存model captureからraw snapshot全取得・正準化（原本の軸/bind/pose semanticsの照合、geometry属性/variant/出典、未知値・必要inverseの理由付け）、決定的fingerprint/schemaと実入力fixture。現canonical型で不足する原本情報/多様な座標basisは実APIに基づく拡張。実unknownを成功扱いしない。F3以降のmatching、F4仮想関節、F5 retarget、F6 clip、F7 mesh生成、F8資産、INTEGRATIONの実再生/描画/CE/権威は未着手。既存3.5.0の制約は解消済みとしない。F2開始はユーザー承認後。
