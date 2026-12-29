# FOUNDATION.9 — 汎用アニメーション基盤の統合検証

## 固定範囲
- 開始 `2e02acda768eb7418aaccd67bd6e35d7e6c904de`、検証対象 `8fb99449e4175caa1687db76132bbc56e769ad89`（1 commit・5 files、追加3/変更2/削除0）。コードはDev 4.0.0、文書はDev mainのみ。旧runtime/renderer/patch/登録/HUD/ネットワーク/依存/原資産変更なし。3.5.0/公開repo不変。
- [正式FULL CI 52165639320](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52165639320)：Forge Java17 124 suites/783件、NeoForge Java21 120 suites/758件、failure/error/skip各0、Windows Gradle 8.8/9.2.1 bootstrap全3成功、両JAR検査・artifact upload成功。Java17共通core、NeoForge既存main/test explicit include、XML gate追加。
- FOUNDATION.1–8は有限純処理基盤として検証。これはDESIGN.8cのINTEGRATION.9基盤完成HEADとは異なる。実ゲーム経路への接続・到達・結果反映・実機は後続。

## 独立検証と成否
新規 `FoundationIntegrationTest` 11件、`FoundationIntegrationInputTest` 2件（各13件、累積F1–9各157件）。既存F1–8各144件維持。両loaderのF9ログ比較：F9の14行を時刻と順序を除いて完全一致。

| 要求 | 経路と結果 |
|---|---|
| 同一Rig・決定性 | 合成非対称箱capture→F8索引・F3順位→F4/F7/F5/F6 CPU→診断、1組合せ/9,801 vertex samples、bind誤差0。入力逆順・詳細あり/なしの3clip digest一致、元model・source clip fingerprint不変。同一Rig objectを3clipとmeshが参照。 |
| 異Rig・候補競合 | 3 source rig（比率差）→共通target、最初の共有slot競合を記録、2組合せ目成立、9,801 vertex samples。仮想関節不要。 |
| 仮想関節・明示合成アンカー | F2 capture→明示synthetic anchor certificate→F4三要求→F7→F5/F6 3異clip（異角度・event）→CPU。virtual1、binding3、27→51 vertices、4 faces分割、369 pose probes/18,819 vertex samples、bind誤差0、最大変形0.6878121744823877 blocks。元model/clip fingerprint維持。F3自動探索・F8自動選択の成功証拠ではない。 |
| 仮想関節・自動アンカー不足 | F8の実rank/searchで非零中間関節例はF4 PENDING、distal anchor不足、partialなし。F3の未確定を強制上書きしていない。 |
| 非人型 | 実Vanilla Spider model capture、3合成clip、95,832 vertex samples、264 vertices、bind誤差0。実資産や実描画でない。 |
| 動作欠落・契約未知 | SELECTION PENDING / CONTRACT PENDING を区別、DEATH fact UNKNOWN を明示。未知skin/clip補間もPENDING、部分公開なし。 |
| 不正Geometry/Weight/Clip/Time | 重複face位置→MESH REJECTED、負/不正合計/非有限weight・非有限key/event範囲外は構築境界拒否（旧テストを含む）。animated scale未認定→CLIP PENDING（meshが一度内部成立していても部分公開なし）。 |
| 予算 | 候補数INDEX、組合せSEARCH、clip sample/values CLIP 2種、CPU vertex×probe の5種類をBUDGET、部分公開なし。 |
| 世代・native保護 | publish後旧結果/index不使用、旧policy GENERATION PENDING、native PROTECTEDで探索0・構成なし。 |
| 実登録inventory | 実RegisteredActionReaderをそのまま渡し、EF未取得/CE未解決のままPENDING。合成資産差替えなし。実ログ：assets=0 / pendingPairs=8 / complete=false / INDEX PENDING。 |
| 診断 | 9 sectionすべて、失敗stage/候補/attempt/statusと理由、詳細cap0/2/512、omitted件数・不変結果、通常searchとの同一clip digest。 |

## 診断スキーマ
`FoundationDiagnostics` / `CommonActionPlanner.inspect(index,target,policy,budget,detailLimit)` は従来searchと同一評価経路。通常searchはtraceなし・従来のResult/Failureのみ。inspectはInspection(Result, Report)。Reportはschema `efpi.foundation.v1`、asset/selection/model generation（それぞれ独立）、target fingerprint、最終status、組合せ数、CPU vertex samples、通常Failure、詳細Entryリスト、omitted。cap 0–4096 rows（0=summaryのみ、超過は切捨て数を保持）。Entry=section, stage, state, attempt, candidates, 安定順のscalar fields。traceにはRig/Mesh/Clip本体を入れず、失敗試行のscalar証拠のみ。ログ出力なし。通常失敗理由と詳細収集を分離。実行時ログ・cache ownership・レート制限はINTEGRATION.6–7。

| Section | 記録 |
|---|---|
| MODEL | provider/model/generation、frame/mesh観測状態、joint数、全fingerprint |
| ASSET | inventory counts、complete、issues数、pending type/timing/参照、choice role・missing facts・raw/canonical digest、許可集合除外 |
| MATCH | 実候補順位、exact/scale/score、対応数・曖昧/未知数 |
| AUGMENT | 要求数、binding/virtual数、F4 outcome/reason、競合attempt |
| CLIP | source/target digest、clock/duration/event件数、knots/jumps、midpoint位置/回転、segment drift、変換失敗段階 |
| MESH | 頂点数・分割・最大influence・weight/bind/法線/面積誤差、CPU probe/変形量 |
| ADMISSION | TECHNICAL_SUCCESS/PROTECTED/PENDING/REJECTED/BUDGET、atomic compositionの有無、runtimeEligibility=false |
| BUDGET | 候補/組合せ/CPU/clip sample/value/hz限界、使用量、超過stage |
| GENERATION | asset/selection/model世代、stale selection理由。Catalogによる失効検査は別途必須 |

UNKNOWNは取得根拠の不足を示す詳細状態、PENDINGは探索保留、REJECTEDは技術拒否、BUDGETは資源上限。PROTECTEDは既存経路の保護。PASSは当該純処理段階のみ。例（合成箱）: MESH BUILD PASS attempt=1 vertices=27 sourceVertices=27 splitFaces=0 maxInfluences=1 weightError=0 bindPositionError=0; ADMISSION FINAL TECHNICAL_SUCCESS compositionPublished=true runtimeEligibility=false。自動欠落chain: AUGMENT RIG PENDING missing or ambiguous distal anchor for mid。実機成功を装わない。

## INTEGRATION接続台帳（必須引継ぎ、管理起点F9）
状態は独立5列。純処理証拠 V=有限検証済、L=限定（実登録/自動補完等未確定）、—=未対象。以下の本番接続/到達/結果反映/実機は**新規4.0.0経路のみ**。F9固定時点は全項目未接続/未確認、I1a/I1bを下記の限定結果へ更新。旧3.5.0本番経路の実績を移し替えない。各行の既存ソースはSOURCE_MAP/PREPAREで確認済み調査入口（実装前にcallerとloader別差異を確認；新規接続を意味しない）。更新時は対象SHA、loader、テスト/実ログ、実データID/digest/世代、否定例を行に付す。コード存在やCIだけで達成にしない。

| ID / 工程 | 純処理または本番責務 → 接続候補入口 | 純処理 | 本番接続 | 実行到達 | 結果反映 | 実機 | 成立証拠/ゲート |
|---|---|---|---|---|---|---|---|
| I1a / INTEGRATION.1 | ModelSnapshot/ModelPartSnapshotAdapter/Gecko/Lionfish → 各loader SourceModelPreparation・renderer discovery | V（実baked class） | 接続済（静的取得・LIVE診断入口） | Forge静的event/実Entity到達、観測3 Silverfish・Blaze含む4/4、Neo実機未確認 | 同世代静的/live model digest一致、131 detached準備（投射物含む） | Forge限定取得確認済、全variant未確認 | 347d8b02診断形式/世代1、497対象、ModelPart schema障害解消。[I1](INTEGRATION.1.md) |
| I1b / INTEGRATION.1 | Rig/RigAugmenter/PoseRetargeter → GenericArmatureAdapter・EFPI汎用Patch/所有権 | L（実EF Armature/FK/Bind/virtual、I6-pre有限candidate、detached Animator/イベント監査） | 独立生成接続済、実Patch未接続 | Forge LIVE Silverfish/Blaze UNOWNED、登録後到達未確認 | Silverfish detached 12 joints、I6-pre有限実bake/独立EF Armature一致、実Patch反映なし | Forge限定観測済、新規Patch未確認 | c591ccfd：両loader detached Animator有限postInit/実EFイベント・初期化境界監査。A早期登録非介入不成立、B未公開準備のみ。LocalRigAdmission runtime boundary、server source/variant、private lifecycle、原子公開/rollback未成立。d7c7baf1：Patch不要の本番OP資産監査入口を追加、実機到達未確認。CE task/selectionが両Patchを要求する循環を確認、型map無変更per-instance供給案・I2〜5/I6-pre限定準備先行は承認済（正式工程順維持）。60baecba：既存Patch再利用とper-instance候補比較、native source証拠・診断強化、実公開禁止。[I1](INTEGRATION.1.md) |
| I2 / INTEGRATION.2 | MeshSkinner/CpuSkinner → RuntimeMeshOwnership・両RuntimeAnimationRendererMixin・prepared model | V（I1内既存renderer所有権/復元設計照合） | 未接続 | 未確認 | 未確認 | 未確認 | 実SkinnedMesh/Renderer bind・weight・GPU制約と実変形描画、通常表示/lease復元、旧採用接地非退行 |
| I3 / INTEGRATION.3 | RegisteredActionReader/PoseClip/ClipRetargeter guard → RuntimeAnimationRegistry・NEUTRALIZE実割当/patch | L（I1内native source/identity/診断、登録未解決） | OP読取診断のみ、割当未接続 | 未確認 | 未確認 | 未確認 | EF登録完了後に実Clipを取得、raw→canonical正準化、実選択accessorの同一性/実NEUTRALIZE再生到達・時間/停止/解除 |
| I4a / INTEGRATION.4 | ActionAssetIndex/ClipRetargeter 通常処刑 → ExecutionRangeMixin/NeoForgeExecutionRangeMixin、CE実Type/resolver、ExecutionTaskStartMixin | L（実Type6 pending、timing取得） | OP読取診断のみ、Task未接続 | 未確認 | 未確認 | 未確認 | 実登録asset・武器別resolver・native Type/actor/victim identity、通常Task開始とclip同期、event/damage/death/方向/地形契約 |
| I4b / INTEGRATION.4 | 同上 背後暗殺 → 両loader CE暗殺resolver/task・ExecutionVictimProtection | L（実Type2 pending、timing取得） | OP読取診断のみ、Task未接続 | 未確認 | 未確認 | 未確認 | 実暗殺Type/武器・背後判定・両clip、task/死亡/音・効果・damage・地形/解除、通常と混同しない |
| I5 / INTEGRATION.5 | CommonActionPlanner・3 action共通rig/mesh → PostureExecutionEligibility/PostureEngine/各loader HUD入口・NativeActionCoverage | V（I1内provider scope不明→実索引＋実baked Rig PENDING、構成なし） | 未接続 | 未確認 | 未確認 | 未確認 | 実選択契約全3成立時だけ新規適格/体幹表示、欠落/未知/予算は非適格/保留。既存native/固有対応保護。実状態反映 |
| I6 / INTEGRATION.6 | server権威/同期・実clip認証 → RendererDiscoveryReportProcessor/AnimationEligibilitySync/各loader protection network | L（I6-pre有限判定のみ、独立server source/private boundary未成立） | 未接続 | 未確認 | 未確認 | 未確認 | server判定、client rig/clip digest一致、専用server・追跡者、generation/所有権、local fallbackはserver成功を書換えない |
| I7a / INTEGRATION.7 | ActionAssetIndex.Catalog・SnapshotFingerprint・budget → RuntimeAnimationRegistry/AnimationEligibilityCache・reload/lifecycle | V | 未接続 | 未確認 | 未確認 | 未確認 | 実reload後旧index/plan/mesh/clipに到達しない、所有権/lease解放、一時拒否、毎tick変換しない |
| I7b / INTEGRATION.7 | FoundationDiagnostics → AnimationAuditCommand/ExecutionMotionTrace/PostureCoverageReport・runtimeDiagnostics統合 | V | 未接続 | 未確認 | 未確認 | 未確認 | 候補→実割当→実task→実描画→完了/解除の段階証拠、頻度制限。純処理PASS≠実行成功 |
| I8 / INTEGRATION.8 | 新規非人型/既存対照/Golem三方式、実機比較・切替 → 実ゲーム環境・回帰マトリクス | — | 未接続 | 未確認 | 未確認 | 未確認 | 両loader実Mob/実登録3動作/表示/体幹/実行/解除・専用server/追跡・旧機能回帰、動画/log/CI SHA |
| I9 / INTEGRATION.9 | legacy汎用経路・不要処理整理、統合固定baseline → 全上記台帳 | — | 未接続 | 未確認 | 未確認 | 未確認 | 全新経路接続・到達・結果反映・実機証拠とCI。旧専用/native・採用補正保護、不要旧汎用のみ安全移行・削除承認、固定baseline HEAD |

I3/I4の実登録clip検証は必須。実機のみ可能な阻害契約は限定実機検証、総合はI8。次段階ではこの表の各行を更新し、未接続コードを完成扱いにしない。F9ではユーザー実機を要求しない。

## 残存
- 実登録済みEF Clip 0（headless）；CE Type 6通常/2暗殺のタイミング取得済、resolver/武器/条件/イベント/死亡/物理rootは未確定。実game登録後の取得・正準化をI3/I4で確認。
- F3中間関節の自動端点確定不足、F4の閉凸witness制限、F5/F6特殊scale/補間/clock、F7複雑geometry/weight・描画品質を安全停止で維持。自動補完成功の根拠なし。実Mobの形状・実行契約を観測後に必要最小の欠陥修正、品質/性能は承認済み担当工程。
- 専用server/sync/GPU/描画/実再生/体幹HUD未接続、ユーザー実機要求なし。INTEGRATION.1開始承認後の限定結果は上記更新行およびINTEGRATION.1参照。

I1限定先行更新（60baecbae119eacf684519c7ff626dd22d83b88f / CI 52191717657）：I3/I4はOP inventory詳細の本番コード接続のみ、実game command到達/実Clip/実割当/Task未確認。I5はテストPENDING、I2設計照合のみ、I6-pre独立server根拠未成立。正式工程完了数・実公開/結果反映は変化なし。[I1詳細](INTEGRATION.1.md)。

I1自動Minecraft更新（`2de686ed6cc51c84916ca879869ab87e4f2a6207` / FULL CI 52194197637 / Minecraft CI 52194197808）：I3/I4 **Forge実GameTestServer read-only生産監査到達**、登録350、guard7/CE通常6/背後2実Identity、15 raw source（正準Bindあり、正準Clipなし）、実割当/Task/描画/実機未確認。Neo起動時既存Mixin不整合により未到達。I5 Silverfish PENDING（本server planner未実行）、I1a/I1bは既存Forge client観測/汎用Patch未公開のまま、I2/I6/I7以降本番接続進捗変更なし。純処理・実資産読み取り・実行結果を区別。接続台帳の既存完了条件維持。詳細[I1](INTEGRATION.1.md)。

I1限定復旧・raw監査更新（`f53e8c02459e82a3b84aa5622129a915b0b8f548` / FULL CI 52196304045 / Minecraft CI 52196304056）：Forge/Neo両実GameTestServerで本番read-only監査到達、350/363登録・SOURCE15行一致。I3/I4実Clipのraw geometry15/15、独立resource14/15、完全runtime Clip0（unsupported；時間/event/death/reuse/scope未知）。I1既存Neo Yaw Mixin実変換到達、実packet未確認。I5 Silverfish PENDING（実planner未実施）。I1a/b本番汎用Patch未公開、I2/I6–9状態変更なし。判定条件変更なし。[I1詳細](INTEGRATION.1.md)。

I1限定実Client更新（d9f38d6c719960fe1208ef4b205214a8fe849113 / Client CI 52200280534, GameTest CI 52198368714）：I1a **両物理Clientの既存renderer scan実起動到達**、Silverfishの11関節・240頂点60面実baked layerをtest-only取得（live renderer/variant/server proofなし）。I3/I4 Client実登録raw15/15、CE8 identity、全身5 actor・dagger有限等価、runtime Clip/実配信/Taskは未接続。I5実入力によるplanner PENDING/組合せなし、14 F4 PENDING/Spider F5 REJECTED、F7 Bind再現のみ確認、実CPU pose変形なし。I1b汎用Patch未公開、I2/I6–9本番状態変更なし。完了条件維持。[I1詳細](INTEGRATION.1.md)。


I1実入力限定診断 56e39cfa175ad24704428df1e4a0d670b2d7b064 / Client 52232493866：I1a static model/owner観測 Pillager/Vindicator PROTECTED、Illusioner UNOWNED/PREPARED、live variant/server権威未確認。I3/I4 raw Track動作観測・元Root strict TRS拒否（単一castで説明不能）、I5 3動作PENDING/許可集合空、実CPU動作未到達。I1b/I2/I6–9本番接続・実機・反映は変更なし。Silverfish否定例、Illusioner優先調査候補、既存Patch解除なし。完了保留。[I1](INTEGRATION.1.md)。

I1 affine限定 63b871da493eea5172b15c44de0ab3eb682ec3e8 / Client 52234967811 / Server 52234489880 (85c2911)：I1a 実Client静的取得＋Serverの実Illusioner constructor後のEF Patch NONE確認（spawn前、join/variant/Server権威未証明）。I3/I4 read-only実raw source Bind後FK/skinの0秒等価・限定affine plan、動的scaleで停止、実再生・契約未認定。I5 Illusioner/Silverfish PENDING/allowlist空、Pillager PROTECTED。F3誤対応・F4末端アンカー不足、F7動的CPU未到達。I1b汎用Patch未公開、I2/I6–9本番接続/到達/反映/実機状態変更なし。純処理・実API読取検証と実戦闘を区別。13/41維持、別設計承認待ち。[I1](INTEGRATION.1.md)。

I1限定F3/F4 f964ddb0bee1b0b4f25fc6974cb3997f1a1a0f25 / Client 52238275514 / FULL 52238275516：I1a 実静的モデルの既報取得・所有権読取を維持、F3全域候補でIllusioner誤確定0・候補6/6・確定Rootのみ。F4末端候補2独立未認定、実virtual0、合成生成・局所skinのみV。I2/F7 実identity Bind再現のみ、実動的CPU/GPU未成立。I3/I4 実raw Scale17時刻・native source FK/skin感度読取、runtime Clip/実行契約未認定。I5 15候補全てPENDING/共通構成なし、CE許可集合空、Pillager PROTECTED/Silverfish PENDING。I1b実Patch未公開、I6–9の本番状態変更なし。I1完了保留13/41。[I1](INTEGRATION.1.md)。

I1追加 529f61b784aece1264287cb4a381ddf2ab331028 / FULL 52243791238 / Client 52243791308：I1a 実静的取得/比較を維持、F3全域組合せ有限探索・合成4確定、実Illusioner rootのみ確定、独立source mesh不足。F4偏心→実末端4候補/独立0・virtual0。I2/F7 実Silverfish targetCPU数値17時刻/3 knots、Bind/segment長良好だがroot-motion異常のため実動作認定不可。I3/I4 raw source/Dragon登録19の読取到達のみ、全実行契約未認定。I5 共通構成なし・許可集合空、Illusioner/Silverfish PENDING、Pillager PROTECTED。I1b/I6–9本番公開・到達・反映/実機状態変更なし。正式13/41、別承認までI2未着手。[I1](INTEGRATION.1.md)。

I1 Root/元mesh更新 `4d3a25aef82ea63ebbcd0a64d036c5978466a60a` / FULL 52295795503 / Client 52295795454：I1a source実登録mesh取得（2 built-in accessor pairs, test-only、実renderer variant未証明）。I2/F7 実Silverfish CPU79時刻比較、非identity通常root motion UNKNOWN PENDING、旧/新body診断の最大頂点9.563/4.296 blocks、意味/実移動未認定。I3/I4 EF raw Root/coord/実移動・CE pair別契約の静的根拠、実再生・provider死亡/event未確認。I5 source実mesh独立F3比較・圧縮chain0、Illusioner/Silverfish PENDING、許可集合空、Pillager PROTECTED。I1b/I2/I6–9本番接続/結果反映/実機状態変更なし。正式13/41維持、I1完了保留・I2未承認。[I1](INTEGRATION.1.md)。

I1 基本正例診断 `a927f105785f63ce606eb09739a2cffca25a8cf5` / FULL 52330927375 / Client 52330927386：I1a baked Zombie 8joint/168vertex、既存static PROTECTED維持（実entity未生成）。仮定未知模型はtest-only。I3/I4 元実source mesh付き raw Clip10/15、独立EF FK/skin30時刻、時間/provider/実再生未認定。I5 BIPED root1/20、Spider8/11の誤対応例、F4 PENDING/virtual0、対象F7/F5動的0、3動作PENDING/共通構成なし。I1b/I2/I6–9本番公開/到達/反映/実機状態変更なし。正式13/41、基本正例未成立、F3/F4/F5の横断設計案承認待ち。[I1](INTEGRATION.1.md)。

I1 Segment限定再設計 `80c1f0a40c36d432c4d4b308a2871a65ec112ffd` / FULL 52335090859 / Client 52335090854：F3 weighted support/chain/部分global proposal、BIPED9候補同一7領域仮説・全INFERRED、F4 independent terminal62/位置仮説20/実virtual0、F5/F9 real raw source CPU318候補検測/156単一carrier反例、意味REJECTや対象変形ではない。合成局所CPU previewのみV。I1a static evidenceのみ、I3/I4実raw Clip/提供元・時間/実行未認定、I5 PENDING/3動作共通なし、I1b/I2/I6–9本番到達/反映/実機状態変更なし。正式13/41、I1保留・I2未承認。[I1](INTEGRATION.1.md)。

I1 S1–S6 `fbcb38db948472be787fcdabf0351b9160df2f74` / FULL 52340489743 全3成功 / Client 52340489745 両成功：F3 nested競合、回収360点/9clip、F5元ablation253・branch固定2carrier反例guard左右。F4 gate20確定proximal0/実virtual0、I2/F7実target CPU0、I5 PENDING/共通構成なし。I1a実静的/元rawのみ、I1b/I2/I3/I4/I6–9本番接続/到達/結果反映/実機状態変更なし。正式13/41、I1保留、I2未承認。[I1](INTEGRATION.1.md)。


### I1 S4 接続台帳補記（4b3f9899）
- I1a/I1bおよびI2 mesh・I3/I4 clip・I5共通適格性の既存状態変更なし。独立Client診断のBranchRegionMotionが実source比較18件に到達、合成対象局所Rig/CPUのみ成立、実target仮想0/CPU0、未接続。3動作PENDING・Root/Provider契約未確認。本番実行/反映/実機確認の昇格なし。FULL 52419966972全3、Client 52419967126両成功。


### I1 S4e/f 接続台帳補記（e06d2410）
- I1a/I1b/I2 mesh・I3/I4 clip・I5共通適格性の本番接続状態変更なし。実source→対象の条件付き表面field診断18件、元source CPU/対象affine仮説のみ。近位確定0、実仮想0、実対象Pose/CPU0、分割未実装・設計案別承認。3動作PENDING、Root/Provider未解決。FULL 52424006920全3成功、Client 52424006746両成功。詳細INTEGRATION.1。

### I1 統合研究・局所分割接続台帳（a9bb73dc）
- I1a/I1b/I2/I3/I4/I5本番接続状態変更なし。実モデル由来の診断派生Rig（2 virtual/局所）+分割Mesh+weight+局所Pose+CPU成立100構成/900 sample、うち長さ保持回転FK10（guard左右×5）、近位確定0、3動作共通/完全Clip0、CE/Root/Tool契約PENDING。派生generation/fingerprint保持、公開・キャッシュなし。Client 52429320389両成功。最終FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 固定HEAD、Forge860/860・Neo835/835、SegmentGraphTest25/25、failure/error/skip0、Windows bootstrap成功・全3ジョブ成功。 詳細INTEGRATION.1。
