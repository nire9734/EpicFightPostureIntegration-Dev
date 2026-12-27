# FOUNDATION.5 — Bind相対・モデル空間単一Pose変換

## 固定範囲
- 開始 `333b46adbd251f3571f6f2effc72e7b30b979154`、コード `0a4cbd1d2d54f649a3cac2750e7656c7c36299c9`。1 commit / 4 files（追加3、変更1、削除0）。純Java17 `PoseRetargeter`、単一pose検証2 suite、新規JUnit XML gate。F4共通Rig/原本とF1 Pose/FKを再利用、既存runtime/clip/renderer/依存/資産変更なし。
- DESIGN.3c–dの有限基盤。入力はF1の正準・絶対local affine Pose。EF/CE固有のdelta規約・時間・補間・物理root motion・登録は後続。

## 計画・根拠
- `prepare(request, commonAugmentation, passiveSourceIds)` → immutable PlanまたはPENDING/REJECTED。F4の単独要求再検証（fingerprint/相互確定pair/要求）と共通Rigのbinding・元edge・original model bind/階層・virtual実形状witnessを照合。全F3確定pairと当該actionのF4 bindingを一意に統合、最寄りmapped祖先関係を一致させる。対象の非対応枝はbind localで追従。source_only/管理rootは明示passive集合にあり、当該poseがbindのままの場合のみ省略。曖昧/未知を強制確定しない。passive集合はclip全体の省略証明ではない。
- 方向/行列根拠を持つmapped joint、positive uniform static scale（各local/model TRS）だけ初期認定。非uniform/shear/反射/animated scale・不正/非可逆・非有限値は安全に停止。F1 Rig/Poseの完全joint set・逆行列検査を継承。zero長anchorは比較不能とし、方向を捏造しない。
- 仮想jointでは、一意distal source anchor方向と元target edge方向からtangentを決定。AUTHORED source joint/target geometry ownerの基底の対応列を各tangentへ射影し、F4の実閉凸面witnessから取った法線と一致する横軸候補を検査。右手直交frameを構成、複数の候補が同じtransport回転を表す場合だけ採用。根拠なし/異なるcandidate transportはPENDING。元Rigの暫定bind basisを書換えず、作用をsemantic frameへ変換する。これは幾何的な座標転送根拠であり関節の生体的可動域の証明ではない。

## 数値変換
- source FKのモデル回転を Qs(t)、bindを Qsb、target bindを Qtb とすると D=Qs(t)*inverse(Qsb)、通常関節のnominal world rotation=D*Qtb（列ベクトル、local bind軸差を補正）。同一完全mapping/同一rigは元localを保持するidentity経路、source bind時はtarget bindに戻す。
- virtual: Bs/Btから H=Bt*inverse(Bs)。最寄り確定source祖先のDを Da、対応target祖先のnominal deltaを Ta とし、virtual delta = Ta*H*(inverse(Da)*D)*inverse(H)。既に親が表現した回転を二重に転送しない。virtual固有作用だけtransportする。
- mapped祖先→次mapped子のsource bind chord U、pose chord P、target bind chord V。source FKにより P を得て、parent-only予測 D*U からPへの最短swing Aで補正、目標方向は normalize(A*D*V)（virtualの場合は上記の祖先相対transport）。完全反対向きで一意swing軸が不明ならpending。sourceの非root local translationはFK方向へ反映し、radial stretchをtargetの寸法に持ち込まない。
- 分岐親では最長のtarget anchor chord（等長時は安定ID）を基準としてnominal rotationに最短swing補正を一度適用、その他の枝は同じ親rotationを使用して方向残差を測る。個別枝の独立移動や全身IKをしない。これは初期の決定的優先方法で、全枝最適化や品質認定ではない。
- target parent-firstで local rotation = inverse(parent world rotation)*desired world rotation。local translationとscaleはtarget bindを維持。mapped component rootのvisual translationのみsourceのモデル空間移動差に同componentのtarget/source bind chord総長比を適用（比不明時pending）。管理root関節の実物理移動は未接続。target FK再検証、全物理edge（管理root直下は除く）の長さ変化が1e-8*max(1,bind長)を超えればpending。identityでもradial stretchは許可しない。
- Metrics: 比較可能方向/位置のsample数、raw source/target方向平均角(rad)、transport済み目標方向残差平均角(rad)、component root相対位置を各bind chord総長で正規化したRMS、target segment最大長変化(block)、最大swing補正角(rad)、source translation変更数/segment最大長変化(block)。sample 0は比較不能（数値0単独で成功・品質判定をしない）。`continuity(previous,next)` は同一target Rigの最大model位置差(block)/model・local回転差(rad)、時間・速度の証明ではない。

## 有限検証
- `PoseRetargeterTest` 17：identity、体格比、異bind軸、bind復元、親階層差、source passiveと作用拒否、非対称、8脚、virtual作用・異軸で親回転二重適用防止・未知transverse拒否、root移動/非root方向、分岐残差、scale、不正値/誤Rig/未知frame、連続サンプル。実Minecraft入力2：Spider独立bake自己比較とEnderman/BIPED（合成Pose、実clipなし）。
- 両loaderログ一致：Spider自己11方向/11位置、raw/transport方向差0、正規化位置RMS 0、最大segment変化1.1102230246251565e-16 blocks。Enderman→BIPED 4方向/7位置、raw方向差2.080284043325714 rad、transport目標差0、正規化位置RMS 0.3035106346749247、最大segment変化1.1102230246251565e-16 blocks。大きなraw残差は体格・bind方向/対応差を示し、全身シルエット自然さの認定ではない。合成virtual 2方向/2位置、両方向差/位置RMS/長さ変化0。隣接サンプル0.30→0.31radの最大位置差0.019999916666771318 blocks、model/local回転差0.010000000000000323 rad。
- [正式CI 52106498739](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52106498739) head_sha一致、Forge Java17 115 suites/719件、NeoForge Java21 111 suites/694件、failure/error/skip各0、Windows Gradle 8.8 / 9.2.1 bootstrap、全3成功。累積F1–5各93/93、新規各19/19、NeoForge main/testの既存 `animation/core/**` 明示include確認。両JAR検査・互換report・artifact upload。
- 実装4ファイルのGitHub再読一致。3.5.0・公開repo未変更。F6は別承認。

## 残存
- F3非零中間欠落chainの一般自動anchor、非凸/open geometry、仮想軸の一意根拠が得られない資産は未認定。targetの自然な全身姿勢最適化、複雑なbranchの折衷、厳密な接触・IK、省略可能clip作用、軸変換の実EF/CE規約とscale/shearは保留。
- 単一poseの数値基準と品質評価値は別。源の角・位置・方向は対象形態差によって残差がある。root visual translationを実物理移動に使用しない。F6でclip sampling/補間・duration/event contract、F7 mesh、F8資産、以降統合。実再生/GPU/専用server/外部Mob実資産は未検証。
