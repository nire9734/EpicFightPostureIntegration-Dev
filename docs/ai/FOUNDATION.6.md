# FOUNDATION.6 — アニメーションクリップ生成・時間サンプリング

## 固定範囲
- 開始 `0a4cbd1d2d54f649a3cac2750e7656c7c36299c9`、コード `bf7098d26483ab6c3bdf2e6993db6b0eea7b6ddb`（2 commit・8 files、追加6/変更2/削除0）。pure Java17の `PoseClip`, `ClipRetargeter`, F2 fingerprint抽出再利用、境界 `EpicFightCoreClipReader`、共通test 3 suite、XML gate。旧clip/renderer/実行制御/資産/依存に変更なし。新規coreはEF/CE/MC非依存。
- DESIGN.3e有限実装。F5単一Pose変換を全時間軸へ適用するが、登録・実行・描画・物理root・視覚品質の認定はしない。

## データ・時間・変換
- `PoseClip` はrig、source identity、座標規約 ABSOLUTE_LOCAL / BIND_POST_DELTA / UNKNOWN、missing track BIND / UNKNOWN、秒単位TimeContract（duration/時計authority/start/end/repeat/eventの順序・ID・opaque契約/確立フラグ）、joint別不変Trackを保持。キーは時刻・左極限・右値・区間補間を明示。単調増加、重複/非有限/負値/範囲外/不明joint/zero-crossing scaleを拒否。開始前や終了後をsampleしない。クリップ内track端は明示clamp；repeatやeventは実行しない。STEPは次キー左値が直前右値と一致する場合のみ、未知補間/時刻規約/必要trackはpending。SLERPは最短arc（符号整列）、NLERPはnative source用、translation/scaleは線形、STEPの不連続は左右別に保存。
- Source canonical Pose = absolute local値、または `B_local * Delta(t)`。全joint FKはF1、F5 plan/仮想軸/未対応契約を再利用。passive sourceは全authored keyの左右をbind照合、変換途中の不明/異常は全体停止（部分clipなし）。Targetはabsolute localで各jointに新規TRS track、回転符号整列SLERP、移動/scale線形、jump左右別。元time contract同一、源のキー時刻/開始終了/event時刻の全てをunionに含め、整数k/Hzによるgridを追加、近接キーも丸めない。物理edgeのlocal translationが区間内で変化しdimension保持を証明できない場合はpending。F5既知scale等制約も継承。
- `Options.defaults(hz)` で30/60/120Hzを比較可能、初期60Hzは候補で固定仕様/品質合格値ではない。全区間中点で独立F5と生成補間を比較、外部probeにも対応。max model位置(block)/model・local回転(rad)/segment drift(block)、連続サンプル差とjump差は区別。有限サンプルであり全連続区間の姿勢誤差上限を保証しない。上限20,000 sample、2,000,000 joint×sample、入力100万キー、Hz1–240。超過はBUDGET。
- cache接続：length-delimited SHA-256（schema・source identity/rig/全track/時間/イベント/補間・target rig・F5 planのmapping/passive/virtual basis証拠・Hz）。source/target/planを個別識別、F2 rig fingerprintの既存hash byte順を維持。世代・server同期・cache eviction・実資産同一性の供給は後続。

## EF限定根拠
- 提供済みEF 20.15.5 / 21.18.0 の該当bytecodeのみを確認：`TransformSheet.getInterpolationInfo/getInterpolatedTransform`, `JointTransform.interpolateTransform/toMatrix/getAnimationBoundMatrix`, `MathUtils.lerpQuaternion`, `AnimationTransformEntry.getResult`, `OpenMatrix4f.fromQuaternion/mul`, `AnimationClip.getPoseInTime`, `Armature.getPoseTransform`, `DynamicAnimation.getRawPose/getPoseByTime`。raw時刻seconds、translation/scale線形、native rotationは符号整列NLERP。EF matrixはm30/31/32 translation、m01=2(xy-zw), m10=2(xy+zw) なので正準active quaternionへ共役、source frameのhandednessも変換。dot符号と補間を維持。局所T*R*S、plain native parent*bind*delta。実native行列との有限比較でdeltaとbind後を検査。
- `EpicFightCoreClipReader.read` はcaller提供のsource snapshot/frame/完全native名→core ID対応/確立TimeContractと実Joint階層を照合。native標準class/平坦channel（旧readerのauxiliary entry検査再利用）のみ、時刻0～native durationを覆う2キー以上の標準sheet、全keyのnative toMatrix/bound matrix一致を2e-5*max(1,norm)で確認、positive scale/user metadata。別class/不明frame/曖昧名・階層/余分entry/未知clock/不正値は拒否。読み取り専用、登録・bake・既存native変更なし。EFの負時刻wrapや実行時modifyPose/link/速度/event/CEタスク契約は未実証、raw readerの成功は再生認証でない。
- 提供JAR内の登録前JSON原本 `assets/epicfight/animmodels/animations/enderman/death.json` を読み取り専用照合、両版同一SHA-256 `b8bc8cd4a31fa2db3023c4dbef9fe2f0a9cb4d91d44f028414727b9f4bbab1a6`、17 tracks・34 keys・時刻0–2s、全track厳密増加・有限、transform配列件数一致。原本・行列値・逆アセンブル本文は保存しない。ここでの実asset検証はraw JSONの構造/一致のみ；登録済み実クリップのnative loader後作用やevent完全性の検証ではない。
- 初回CI 52108541596 はnative boundの符号規約の差を検出して失敗。両JAR `fromQuaternion` の行列要素を再照合、正準変換の共役と境界理由を修正。誤った変換を通すための許容誤差緩和なし。

## 有限テストと数値
- `PoseClipTest` 13：identity、異体格/密度、native NLERPとSLERP差、179→181°符号、端点・元key・同時刻event order、STEP/jump、重複/無効時刻、未知補間/track、scale、budget/digest決定性、passive、virtual。 `PoseClipInputTest` 2：実Minecraft Spider自己・Enderman/BIPED由来rig＋合成clip。 `EpicFightCoreClipReaderTest` 2：実EF native class合成raw track（回転/非零bind translation・非可換bind、7時刻比較）/不整合拒否。外部実Mob asset・実登録clipではない。
- 480共通独立probe（source NLERP、target SLERP、異体格chain）：
| Hz | max position blocks | max model rotation rad | max segment drift blocks |
|---|---:|---:|---:|
| 30 | 0.001529107191830068 | 0.0005097024027942229 | 1.7763568394002505e-15 |
| 60 | 0.0003779714588908406 | 0.00012599048638046407 | 1.7763568394002505e-15 |
| 120 | 0.00008999419696228884 | 0.000029998065655304625 | 1.7763568394002505e-15 |
- 60Hz実モデル由来rig＋合成clip中点：Spider自己 1.2418356741526393e-4 blocks / 1.2798986863259135e-4 rad / 9.992007221626409e-16 blocks drift、Enderman/BIPED 9.718819140916707e-5 blocks / 1.2798986863270237e-4 rad / 5.551115123125783e-16 blocks drift。これらはF5のexact変換を参照した補間誤差であり、元sourceとの姿勢形状差・視覚品質・接触/物理移動の合格値ではない。
- 実EF native NLERP 7時刻の最大行列要素残差は両loaderとも `2.58374535988537e-7`。初回CIで両loader各1件失敗→修正後全件成功。

## 正式CI・保存検証
- [正式CI 52108832792](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52108832792) 対象SHA一致、Forge Java17 118 suites/736件、NeoForge Java21 114 suites/711件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap全3成功。両JAR検査・互換report比較・artifact upload成功。新規3 suite各17/17（13+2+2）、F1–6累積各110/110。両loaderの数値ログ一致。NeoForge既存main/test `animation/core/**` / `animation/registry/**` 明示includeを確認。
- コード8ファイルをGitHub再取得して作業内容一致、Dev 3.5.0固定 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a` 不変、公開repo書込なし。設計変更なし。

## 残存・次工程
- 60Hzは初期候補。任意source clipの曲率/誤差や視覚品質に対する適応密度、runtimeのcache・資産世代/同期、event/start/end/speed等の実EF/CE契約、実asset native loader後の作用、特殊補間や未裏付け軸・scale・外部実Mobは未認定。変換不能の場合は安全に停止し、実行可としない。
- F5の元sourceとの方向/位置残差、virtual軸、branch選択、接触/支持/ペア・IK品質は継続課題。F7で元mesh/局所分割/weight/bind再現、F8実資産探索、後続でArmature・描画・EF/CE登録/実行・GPU・専用server証明を行う。F7は別承認。
