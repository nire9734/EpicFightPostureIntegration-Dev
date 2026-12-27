# HANDOFF — EFPI 4.0.0（2026-12-28 JST）
## 現在地
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード枝 `4.0.0`。**PREPARE.0–3・FOUNDATION.1–9正式完了（13/41）、INTEGRATION.1承認済・限定実装/検証中、完了保留。** DESIGN.0–8dは承認済み。純粋core・独立raw capture・比較・対象rig補完・単一Pose変換・clip前計算・対象固有mesh/CPU skinning・登録資産索引・3動作の純処理組合せ・横断検証と構造化診断まで実装済み。I1の静的モデル取得・独立EF Armature検証経路を追加。実Patch/実再生/描画/HUDは未接続。3.5.0・公開repo変更禁止、公開/統合/タグ/CurseForgeは別承認。
- 3.5.0固定比較元 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`（限定RUNTIME.7d）。[CI 52040831504](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52040831504) の同SHA・Forge Java17/NeoForge Java21/Windows全3成功。実機未検証。
- **4.0.0固定PREPARE HEAD `bcbf0d20327cc420111f95ce4437087b95e5b7d8`**。比較元からahead 2/behind 0、両loader gradle.propertiesのmod_versionだけ4.0.0へ更新。本番Java・テスト・依存変更なし。[CI 52070439294](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52070439294) head_sha一致、全3成功、両build/test・release jar verification・互換report比較・両JAR artifact upload成功。実機未検証。
- 3.4.1継承基準 `1dc486f53a14292dfb1801abdad904df3c7ceab1`、採用MIN.3 `15a9f8be003c771b04b3f313ca55d44d0a8be91d`、CLEANUP.2 `4656e0f62d7af62a3693d8f84ee987a25260f4e8`。旧実機/CI/詳細は[旧固定HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/HANDOFF.md) §1–4。7c認証修正 `cc8b4b3e1c113f9aedbd47f99f0d99afb27f8f3b` Forge実機限定確認あり。NeoForge/新規異骨格対応は未認定。7dのrenderer入口制限・Endersent stretch拒否を解決済みにしない。

## PREPARE成果
- [限定API・移行台帳](docs/ai/PREPARE.md)（PREPARE.0–3、4 JAR SHA256、API-01–07、KEEP/ADAPT/EXTRACT/REPLACE/REMOVE、実ソース/テスト、core境界）。[SOURCE_MAP](docs/ai/SOURCE_MAP.md)に確認済み入口追記。設計文書変更なし。
- Forge EF20.15.5/CE2.3.8.1、NeoForge EF21.18.0/CE2.3.8の既提供JARで追加rootを限定確認。generic Armature/Joint/SkinnedMesh・実Animator→poseのAPIあり。EF native ActionAnimationはRoot名依存、CE isTargetSupportedは人型型判定、death mapはArmature名由来。EF標準rebakeに人型castあり。独立generic adapterが必要。
- 未確定：任意providerの全契約、C方式実再生/死亡/イベント、B派生登録の同期・寿命、GPU/mesh上限、専用serverの新形状証拠schema、両loader実機。該当工程で実証し、不明ならpending/reject。必須EF/CE JARの再提出要求なし。外部JAR原本/逆アセンブル本文はrepoに保存していない。

## FOUNDATION.1成果
- **固定コードHEAD `49861e110300de7ba07d80b19365f117838fccbd`**（PREPAREから1 commit・17 files：追加15、変更2、削除0）。[契約・テスト・数値基準](docs/ai/FOUNDATION.1.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。pure Java17 core（本番11 Java）、新規JUnit3 suite/27件、NeoForge明示include、CI coverage gate。既存Java/テスト・依存・資産変更なし。
- [CI 52072101298](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52072101298) head_sha一致、Forge Java17 / NeoForge Java21 / Windows全3成功。Forge 106 suites/653 tests、NeoForge 102 suites/628 tests、failure/error/skip各0。新規各27/27（10+10+7）実JUnit XMLで確認。両JAR検査・artifact upload・互換report比較成功。
- 技術選択：blocks・右手XYZ・signed cardinal source basis、affine保持、TRSのshear拒否、数値許容は初期値。実providerの軸/単位/任意basis、geometry取得、fingerprint/証拠schemaの確定は未実施。F2で原本照合・必要なら拡張。実再生・仮想関節・matching・clip・GPU/renderer・EF/CE・専用server実証は後続。既存3.5.0制約は未解消。

## FOUNDATION.2成果
- **固定コードHEAD `73d8a1e3297bfe1342204eb7e44c329efe0cfa66`**（F1から3 commit・14 files：追加8、変更6、削除0）。[契約・検証・限定事項](docs/ai/FOUNDATION.2.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。ModelPart/Gecko/Lionfish独立raw rig/mesh抽出、source frame、根拠、不変snapshot、rig/mesh/model/instance SHA-256。旧renderer・実行・人型判定に未接続。optional providerは既存版をtestImplementationのみ再利用。
- [CI 52074093792](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52074093792) head_sha一致、Forge Java17 / NeoForge Java21 / Windows全3成功。Forge 109 suites/664 tests、NeoForge 105 suites/639 tests、failure/error/skip各0。新規各11/11（7+2+2）とF1各27/27を実JUnit XMLで確認、両JAR検査・artifact upload・互換report比較成功。
- 実vanilla Spiderとbaked ModelPart、Gecko/Lionfish実クラス合成fixtureで確認（外部Mob資産/実機rendererは未確認）。材質/texture layerは不明、未知UV mappingはunknown、ModelPart非単位live scale、Lionfish非零default offset/非継承child scale、初期姿勢未確定は拒否。provider variant・generationはcaller供給、server認証/実再生は後続。数値情報と安全性を分ける。3.5.0旧制約は未解消。

## FOUNDATION.3成果
- **固定コードHEAD `c97db769a0d274af45f78d0525db30d39ad1704f`**（F2から2 commit・7 files：追加6、変更1、削除0）。[契約・式・実モデル結果・限定事項](docs/ai/FOUNDATION.3.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。局所最大weight一対一割当・全near-optimal choice検査・不変Mapping/4成分等重み・exact優先/scale別tier順位。scopeはpure比較、未確定を成功扱いせず、スコアで適格判定しない。既存実行コード/依存/資産変更なし。
- [CI 52075807234](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52075807234) head_sha一致、Forge Java17 / NeoForge Java21 / Windows全3成功。Forge 111 suites/685 tests、NeoForge 107 suites/660 tests、failure/error/skip各0。新規21/21（18+3）・F1/F2各38/38実JUnit XML、両JAR検査/成果物/互換report比較成功。固定seed100局所割当全組合せoracle照合。
- 実Minecraft比較3行（両loader完全一致）：Spider自己12/12 S=1、Enderman/BIPED 8/8 S=0.8117678189629535、Spider/BIPED確定5/12+8・曖昧5/3 node・S未評価。実renderer/clip作用は未認定。局所特徴重み/尺度/side・予算は初期値。F2未知制約、motion root契約・仮想関節/retarget/実行/専用serverは継続未検証。

## FOUNDATION.4成果
- **固定コードHEAD `333b46adbd251f3571f6f2effc72e7b30b979154`**（F3から1 commit・5 files：追加4、変更1、削除0）。[契約・検証・限定事項](docs/ai/FOUNDATION.4.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。確定anchor間のarclength投影＋取得済み閉凸geometry確認、必要最小virtual追加、3動作要求の統合/矛盾検出、全元jointのモデル空間bind保持。元snapshot/mesh、旧実行/描画/依存/資産変更なし。
- [CI 52103896345](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52103896345) head_sha一致、Forge Java17 / NeoForge Java21 / Windows 全3成功。Forge 113 suites/700 tests、NeoForge 109 suites/675 tests、failure/error/skip各0。新規各15/15（13+2）、累積74/74実JUnit XML。両JAR成果物・検査・回帰比較成功。
- 実Vanilla Spider自己比較→12 joint維持・36 bindings、実ModelPart baked合成箱＋明示合成anchor→virtual1個、(-0.5,1.5,0)・6面。F3が非零欠落chain両端を自動確定する一般契約、外部実Mob/clip、非凸/open geometry、既存関節一致時の再対応、回転basis/作用は未認定。暫定basisは元target親の線形部分、F5で方向/basis根拠を検証し未解決なら拒否。実行/mesh変形/資産探索は後続。

## FOUNDATION.5成果
- **固定コードHEAD `0a4cbd1d2d54f649a3cac2750e7656c7c36299c9`**（F4から1 commit・4 files：追加3、変更1、削除0）。[契約・数値・限定事項](docs/ai/FOUNDATION.5.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。`PoseRetargeter` F4共通Rig・確定Mapping→不変Plan→単一canonical absolute-local Pose。source FK・bind相対回転・最短swing方向・target寸法・未対応追従、virtual geometry-supported basis/祖先相対transport、数値評価。clip/時間/EF・CE実行/mesh/依存/資産変更なし。
- [CI 52106498739](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52106498739) head_sha一致、Forge Java17 / NeoForge Java21 / Windows全3成功。Forge115 suites/719件、NeoForge111 suites/694件、failure/error/skip各0、新規各19/19（17+2）、累積各93/93。両JAR検査・成果物・互換report比較成功。
- 両loaderログ一致：Spider自己11方向/11位置、raw/transport方向差0、正規化位置RMS 0、最大segment変化1.1102230246251565e-16 blocks。Enderman→BIPED 4方向/7位置、raw方向差2.080284043325714 rad、transport目標差0、正規化位置RMS 0.3035106346749247、最大segment変化1.1102230246251565e-16 blocks。大きなraw残差は体格・bind方向/対応差を示し、全身シルエット自然さの認定ではない。合成virtual 2方向/2位置、両方向差/位置RMS/長さ変化0。隣接サンプル0.30→0.31radの最大位置差0.019999916666771318 blocks、model/local回転差0.010000000000000323 rad。
- 初期範囲：positive uniform static scale、未知軸/相互矛盾・不明passive作用・非uniform/shear/反射/animated scaleは安全に停止。分岐は最長target chordの一つのswing、その他残差を計測。非root移動は方向へ反映、radial stretchは持込なし。実clip/slot要求・軸規約、全身見た目/接触最適化、外部実Mob/GPU/serverは未検証。

## FOUNDATION.6成果
- **固定コードHEAD `bf7098d26483ab6c3bdf2e6993db6b0eea7b6ddb`**（F5から2 commit・8 files：追加6、変更2、削除0）。[契約・有限検証・残存事項](docs/ai/FOUNDATION.6.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。immutable Source/Target PoseClip・時刻契約/前計算・60Hz候補＋原key/event/端点、NLERP/SLERP/STEPと明示jump、F5変換/誤差/budget/digest。旧runtime/描画/登録/物理root/event実行/依存/資産未変更。
- [CI 52108832792](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52108832792) 対象SHA一致、Forge Java17 118 suites/736件、NeoForge Java21 114 suites/711件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap全3成功。両JAR検査・互換report比較・artifact upload成功。両loader数値一致。新規各17/17（13+2+2）、累積F1–6各110/110。実Minecraft Spider/Enderman/BIPED rig＋合成clip、実EF class合成track（native NLERP/bind後delta/正準共役、max matrix残差2.58374535988537e-7）。480共通probe異体格chainの30/60/120Hz位置誤差0.001529107/0.000377971/0.0000899942 blocks、回転誤差0.000509702/0.000125990/0.0000299981 rad、segment drift各1.7763568394002505e-15 blocks。F5 exact変換に対する補間差であり元source全身姿勢/自然さ認定でない。
- 実EF JARのraw JSON `enderman/death.json` 17 tracks/34 keys/0–2s、両版同hash・時刻列有限厳密増加を限定照合。実登録済clip、特殊sheet/aux entry/未確立clock、実際のevent完全性・modifyPose/link/root motion/CE task/外部実Mob/GPU/serverは未認定。初回CI符号不一致の修正後CIで再検証。外部資産複製なし。60Hzは初期候補、視覚品質閾値としない。

## FOUNDATION.7成果
- **固定コードHEAD `2d059fa5507dbe919aaa4e31e3ef3e2d1ea17701`**（F6から1 commit・5 files：追加4、変更1、削除0）。[契約・有限検証](docs/ai/FOUNDATION.7.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。F4 witness/元rig/拡張rig再照合、元owner/weight保持、局所軸投影transition/split・表面属性・lineage・bind再現・CPU LBS・source/rig digest/budget。実描画/SkinnedMesh/GPU/EF・CE実行/旧コード・依存・資産未変更。
- [CI 52111114965](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52111114965) 対象SHA一致、Forge Java17 120 suites/752件、NeoForge Java21 116 suites/727件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap全3成功。両JAR検査・互換report比較・artifact upload成功。新規各16/16（14+2）、累積F1–7各126/126。合成非対称箱27→51 vertices、7→19 faces（4 faces分割）、50/50追加8 vertices、既分割fixtureは分割0。実Vanilla Spider264→264 vertices/66→66 faces、脚24頂点変形/他240固定、実baked ModelPart合成箱24→48 vertices/6→18 faces（4 faces分割）、合成anchor。全fixture bind位置・法線/面積/weight合計最大誤差0、F5/F6 CPU全頂点同時刻一致。各最大変形0.4649121305820172（Spider）/0.25501816405060157（baked）/0.6365700066839046 blocks（F5/F6）、隣接0.0001s vertex最大差3.015692282141942e-4 blocks。有限数値であり視覚品質合格ではない。
- 初期transitionはvirtual周囲の隣接間隔1/4半幅、中心50/50・隣接2 influence、元weightsは優先（witness内multiweights変更保留）、未知attributes不捏造、複雑・競合geometry/未知ownerは停止。実Mob/登録済clip/GPU上限/renderer/専用server、自然なmesh/weight品質は未認定。

## FOUNDATION.8成果
- **固定コードHEAD `2e02acda768eb7418aaccd67bd6e35d7e6c904de`**（F7から2 commits・6 files：追加5、変更1、削除0）。[契約・検証・限定事項](docs/ai/FOUNDATION.8.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md)。登録namespace/ID・raw/canonical fingerprint・実行Fact/未解決候補の分離、generation/失効、F3 exact/score区分の3動作順位、CE許可集合限定、F4共通要求/F7 mesh/F5/F6 3clip/CPU probes、atomic技術成立、競合再探索・budget、既存native保護。旧実行登録/描画/HUD/依存/資産未変更。
- [CI 52149837025](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52149837025) 対象最終SHA、Forge Java17 122 suites/770件、NeoForge Java21 118 suites/745件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap全3成功。新規各18/18（15+3）、累積各144/144実JUnit XML、両JAR検査・artifact upload・互換report比較成功。
- 両loader F8ログ6行一致：合成同一rig/3 source rigで各9,801 vertex samples、実Minecraft Spider264 vertices＋3合成clip 95,832 vertex samples、bind最大誤差0（同一/Spider）。共通slot競合回避2組合せ。実CE key set 8（暗殺2含む）、通常6/暗殺2をpending保存、全8件typed timing取得、EF keys 0・canonical登録済clip 0・index incomplete。登録自体と転用を区別。実resolver/武器選択・イベント・死亡/物理root・再生/GPU/serverは未認定。非零欠落chainはF3 distal anchor不明→F4 PENDING、強制補完なし。初期budget候補256/組合せ128/CPU1000万vertex×probe、性能/視覚品質基準ではない。

## FOUNDATION.9成果
- **固定コードHEAD `8fb99449e4175caa1687db76132bbc56e769ad89`**（F8から1 commit・5 files：追加3、変更2、削除0）。[横断統合・診断・本番接続台帳](docs/ai/FOUNDATION.9.md) / [SOURCE_MAP](docs/ai/SOURCE_MAP.md) / [VERIFICATION](docs/ai/VERIFICATION.md)。CommonActionPlanner.inspect / FoundationDiagnostics（9 section, opt-in bounded detail 0–4096、通常Failure/詳細分離、scalar only、atomic、runtime eligibilityではない）。旧runtime/renderer/依存/外部資産変更なし。
- [正式CI 52165639320](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52165639320) 対象最終SHA、Forge Java17 124 suites/783件、NeoForge Java21 120 suites/758件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap全3成功。新規各13/13（11+2）、累積F1–9各157/157、両JAR検査/成果物成功。F9ログ両loader 14行一致。
- 同一rig・異3source rig/競合（2組合せ）各9,801 vertex samples、実Minecraft Spider＋合成3clip 95,832、bind誤差0。同一入力順序反転/trace有無でclip digest一致、入力不変。**明示合成アンカー限定**でF4–7の3clip統合、virtual1・binding3・27→51 vertices/4 split faces・18,819 vertex samples、bind誤差0。F8自動探索の非零欠落chainはdistal anchor不明→PENDING。実登録索引はEF0/CE8 pending/不完全のままPENDING、合成で差替えず。欠落/未知、異常mesh/clip/time/weight、5種budget、generation/native保護のatomic拒否を検証。
- [接続台帳](docs/ai/FOUNDATION.9.md) I1a–I9 12行。純処理証拠・本番接続・到達・結果反映・実機を独立記録。F9固定時点は全本番未接続/到達未確認/結果未反映/実機未確認。I1更新は台帳参照。実登録Clip/CE resolver/anchor不足、Armature/Renderer/GPU/server同期/実再生は後続検証。INTEGRATION.9基盤完成HEADとは区別。

## 継続する承認済み方針
- 対象骨格と取得可能geometryを正とし、最小仮想関節、3動作共通rig、モデル空間全身pose。人型必須判定を外し、技術安全と視覚品質を分ける。native/専用patch、ダメージ/方向/地形/同期/解除、3.4.1回帰と採用3.5.0補正を保護。
- 3動作個別の登録資産と安全な再利用契約。同一rigで全3動作成立した場合のみ新規体幹/HUD。C（native Type/task＋Mob側pose）優先、必要時のみ安全なB。基盤完成後に品質範囲と専用Golem資産の扱いを別承認。高度IK/接触最適化を先行させない。

## INTEGRATION.1 中間成果（完了保留）
- 固定候補 `4e19f68124d8371214278c1951781b96cb36125f`（F9から2 commits・15 files：追加4/変更11/削除0）、[INTEGRATION.1](docs/ai/INTEGRATION.1.md)。[正式FULL CI 52178714378](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52178714378) 同SHA、Forge 793/793、NeoForge 768/768、新規10/10、Windows 成功。両JAR検査/artifact upload成功。初回CI 52178356409全3成功。
- 両loaderのrenderer discovery→Snapshot Adapter（旧人型gate前）、独立汎用EF Armature/管理Root/Joint map・bind/inverse・F5/F6 nativePose・世代/所有者の有限検証。実Minecraft Spider/Enderman/Golem/Humanoidと合成非対称/virtual witnessのbind/inverse誤差0、6行一致。F2 Gecko/Lionfish実API合成テスト維持。初回CI時点では実Mod資産/実rendererイベント到達未確認（後続Forge限定観測は下記）。
- I1a/I1b台帳更新。Static MODELおよびopt-in実Entity/attached native armature LIVE診断を追加、**Forge実ゲームで静的event・5実Entity LIVE/model snapshot到達を観測済（詳細はI1追記）**。汎用Patchの本番登録・初期化・反映は未実装。EFの型単位Armature map・Animator/属性/Tick契約、client/server/variant/世代の一致が阻害条件。Native/外部/専用既存資産・3動作未成立HUDは保護。進捗13/41維持、I2へ進まない。

## 次の作業（I1継続、完了保留）
- **対象探索終了**。Forge限定実機観測3でSilverfish・Blazeの実EntityがUNOWNED/attached none/native ABSENT、同世代static digest一致を確認。Silverfishを第一候補、Blazeを既観測予備とする。Zombie/Coral native inverse取得成功。静的497/131 PREPARED/73 PROTECTED/293 PENDING、87376 vertices。全497取得は不要。[実機証拠と接続案](docs/ai/INTEGRATION.1.md)参照。
- 現行候補コードHEAD `c591ccfdb9a7b56a4c04bedaf4124561f460669e`（a0080ac3から2 commits/4 files、新規test3/検証script変更1、削除0）。[Run 52187939879](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52187939879) 対象 c591ccfdb9a7b56a4c04bedaf4124561f460669e、Forge 127 suites/813 tests・NeoForge 123 suites/788 tests、新規各10/10、failure/error/skip各0、両JAR検査・artifact upload成功（実jobログ）、Windows 実行中、FULL CI最終結果未確認。初回Run 52187596786はForge/Neo各4件失敗、Windows成功。I6-pre有限判定 a0080ac3（各10件/CI 52186031589成功）は維持。今回初回CI 52187596786の両loader4件失敗はRegistry未bootstrap/誤ったStun検査条件、修正済。実機観測3は347d8b02診断形式、対象探索終了。
- I1追加監査：実Silverfish 12 joint detached Patch、両実Animator/EMPTY_ANIMATION postInit、source非依存tryHurt戻り値、死亡要求および実EF bytecodeを有限検証。A早期inactive登録はEFイベントがPatch存在で戦闘分岐するため不採用、B遅延接続は未公開準備のみ。実Entity被ダメージ/Stun/死亡/Tick/属性の非介入、loader別初期化失敗原子性、型mapper/provider自己identity復元、server独立source、LAN公開境界は未成立。runtime Patch未登録・I1/I6-pre保留13/41、I2禁止。追加実機要求なし。次は所有EFPI限定のイベント境界＋公開/rollback境界を検討、または早期Patch登録の設計変更を別承認。全体capability lookup変更・既存Entity再Attach・無条件removeはしない。
- 読込は[I1](docs/ai/INTEGRATION.1.md)末尾・[SOURCE_MAP](docs/ai/SOURCE_MAP.md) I1追記・接続台帳I1a/b・必要な各loaderの実Patch hooksのみ。既提供EF依存JARの今回照合根を再調査しない。3.5.0/公開repo/原資産は変更しない。
