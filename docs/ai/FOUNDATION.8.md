# FOUNDATION.8 — 資産索引・3動作探索・共通Rig候補組合せ

## 固定範囲
- 開始 `2d059fa5507dbe919aaa4e31e3ef3e2d1ea17701`、最終 `2e02acda768eb7418aaccd67bd6e35d7e6c904de`（2 commits、6 files、追加5/変更1/削除0）。
- 対象はDev 4.0.0の独立純処理とread-only外部境界。旧runtime、既存専用Mob、renderer、EF/CE資産、依存、3.5.0、公開repoは変更なし。NeoForgeは既存の明示core/registry include（main/test）を使用。
- [正式CI 52149837025](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52149837025)（対象最終SHA）。Forge Java17 122 suites/770件、NeoForge Java21 118 suites/745件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap成功（全3 jobs）。両JAR検査・成果物upload成功。

## 索引・根拠・世代
- `ActionAssetIndex`：登録namespace/IDの組で識別（実作者/由来ファイルの断定ではない）。登録情報、raw rig/clip digest、正準ModelSnapshot/PoseClip、role、actor/victim、CE typed offset XYZ/yaw/ticks、実行契約各Fact、joint demands/passiveを分離。不明属性はUNKNOWN、未解決CE登録typeは`PendingChoice`でID/role/取得可能な参照とtiming/理由を保持。登録の存在は転用適格性ではない。
- `RegisteredActionReader.capture`：EF AnimationManager.getAnimations/byKeyで登録Accessor同一性を確認し、EpicFightSkeletonReader/EpicFightClipAdapter/AnimationEvidenceDigestで取得できるraw digest。明示のEF neutralize宣言6件、EFPI Golem宣言とcallerが実際に観測したpatch NEUTRALIZE参照のみguard role。CE getExecutionTypeKeys/getAssassinationTypeKeys とgetExecutionType/getAssassinationTypeで区別し重複は暗殺に帰属。提供元namespaceを保持し任意addon/datapackの解決済み登録を列挙対象に含める。未登録ファイル探索や名前推測なし。Typeの原victim armature death lookupは追加参考情報で、全死亡契約ではない。実Resolver callbackは呼ばない。
- 正準bindingは明示したraw rig/clip fingerprint・source frame・joint mapping・time契約が必要で、F6 readerが実bind/channelを再検証。登録だけの契約はUNKNOWN（役割・participant/timingの観測とは区別）。`withContract`は同一索引の観測済みChoiceを基にcallerの明示証拠を付与、既観測Factを上書きしない。世代更新はCatalogの単調publish＋同一索引instanceで旧結果失効。実際の再読込フックは未接続。
- 索引上限：EF 4096 entries、CE 合計1024 keys（重複除去前）。未初期化・取得失敗は記録、安全停止。captureは登録後に所有スレッドから呼ぶ契約。完全なイベント/条件/死亡/方向/物理root/実際の選択は登録のみから確定しない。

## 探索・共通構成
- `CommonActionPlanner`：generation付きPolicy、既存native/専用はPROTECTED（旧経路に変更なし）。CE pairは実選択権威からの明示許可集合に限定。未許可を骨格類似度で置換しない。3 action別候補、F3 exact優先・比較可能な同一scale/evidence区分内総合score降順・安定ID、異区分を同じscoreで比較しない。低scoreによる一律除外なし。未知contractはPENDING。
- 全候補組合せを安定順の入れ子で有限探索、F4全requirementsの統合、F7単一meshのbind検査、同一拡張RigにF5 Plan/F6 Clip生成を各actionで再検証、clip time契約等値、CPU LBSで生成knots・中点・jump両側を検査。3動作すべて成功した場合のみatomic TECHNICAL_SUCCESS、他はpartialを返さない。競合なら次組合せ、未知/拒否/budgetとstage/key/reasonを記録。実行適格性・描画・再生成功ではない。
- 初期予算：候補256（pending込み）、組合せ128、CPU vertex×probe総数1000万、F6 default 60Hz・20,000 samples/2,000,000 values。超過はBUDGET。実行時負荷や最適値の認定ではない。3動作とも同一Rig object、Mesh/Clip接続を検査。結果は索引instance、target fingerprint、元Choice、F3 match、F6 identity/report、F7 metrics、CPU変形量を保持。

## 有限検証
- 新規 CommonActionPlannerTest 15、RegisteredActionInputTest 3、累積F1–8 各144。両loaderログ数値比較。F8_NUMERIC/F8_ACTUAL/F8_NATIVEログ6行が両loaderで完全一致。
- 合成同一rig 3 action：1組合せ、9,801 vertex samples、bind最大誤差0。別々の3 source rig（body ratio差、同一構造）：単一target、9,801 vertex samples、virtual 0。共有slot競合で候補変更（2組合せ）、順序反転で同じ失敗理由/clip identity、exact優先、提供元分離・fingerprint差、動作欠落・契約UNKNOWN・pair scope違い、native保護、3種budget、reload、未解決要求・登録pending保持・既観測Fact上書き拒否を検証。
- 実Vanilla Spider由来Rig/Mesh 264 vertices ＋3合成clip：95,832 vertex samples、bind最大誤差0。実資産のclip再生試験ではない。
- 実CE登録APIのheadless読み取り：EF registered keys 0、CE execution key set 8（assassination set 2を内包）、通常6/暗殺2、8件すべてType timing取得、全件participant未解決のためpendingに保存、ready 0。API key set不変。実CE Typeの別合成fixture XYZ(.5,1,-2)/yaw15/ticks40 getter確認。実EF clipの登録済み状態でのpositive経路・実CE resolver/武器選択は未検証。実登録済みクリップを読み込んだとは表現しない。
- F3 nonzero欠落chainの自動anchor確定は未保証。今回の合成中間関節例はF4 distal anchor不足でPENDING、仮想関節を強制作成しない。F4–7の明示anchorによるvirtual/mesh動作の既存検証は維持。F8の異rig成功例はvirtual不要ケースであり、任意の不足関節を自動補完できる証明ではない。

## 残存・次
- FOUNDATION.9：純処理統合、fixture/不正/複数資産ケース・診断・両loader CI。F8の索引〜構成のpositive/negative境界を再確認。登録済み実clip canonical binding、CE実Resolver/選択/条件/イベント/死亡の完全契約・実runtime接続はINTEGRATIONで実証。EF/CE実行・派生登録・Armature/mesh renderer/GPU/server/体幹HUDの成立は未認定。F3の自動anchor制約、品質/接触、weight/法線、性能は対応工程へ継承。
- ユーザー実機要求なし。外部JAR・アニメーション資産の複製/変更なし。承認前にFOUNDATION.9へ進まない。
