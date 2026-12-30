# ソース索引 — 4.0.0移行

> 現行コードのソース索引は [現行仕様の目次](current/ARCHITECTURE.md) から担当分冊内の固定ソースリンクを参照。この文書のパス・実行経路には旧3.5.0/4.0.0の研究固有や削除済みのものを含む。現行の事実として利用しない。
FOUNDATION.1の純粋共通データ基盤・FOUNDATION.2の独立raw capture/fingerprint・FOUNDATION.3の対応/評価/順位付け・FOUNDATION.4の骨格補完・FOUNDATION.5の単一Pose変換・FOUNDATION.6の純粋clip生成・FOUNDATION.7の対象固有mesh/CPU skinning・FOUNDATION.8の資産索引/3動作純処理組合せ・FOUNDATION.9の横断統合/構造化診断は有限検証済み。PREPARE.3の確認済み移行台帳・外部API根は[PREPARE](PREPARE.md)。以下の旧索引にはCLEANUP.2以前の削除済み名も含むため、未確認名の存在を前提にしない。新規パスは作成時に追加。

## PREPAREで確認した実パス（3.5.0固定HEAD 8fb94a73、4.0.0で同一ソース）
C/F/N/Rは後述。全ソース再取得不要。対象変更時に本文・caller・テストを読む。
| 接続点 | 実パス（.java省略） |
|---|---|
| model capture | C compat/humanoid/client/{ModelPart,Gecko,Lionfish}SourceRigAdapter; C compat/humanoid/rig/SourceNodeSnapshot, SourceRigSnapshot; F compat/humanoid/client/SourceModelPreparation; N neoforge/compat/models/NeoForgeSourceModelPreparation |
| renderer入口 | F compat/humanoid/client/HumanoidClientDiscovery, PreparedHumanoidModel; N neoforge/client/NeoForgeRendererDiscoveryClient, NeoForgePreparedRig; F mixin/client/RuntimeAnimationRendererMixin; N neoforge/mixin/RuntimeAnimationRendererMixin; C compat/humanoid/client/RuntimeMeshOwnership |
| rig/patch | C compat/humanoid/runtime/epicfight/HumanoidArmatureFactory; C compat/humanoid/rig/HumanoidSkeletonResolver, ConservativeHumanoidSemanticAnalyzer; F compat/humanoid/LightweightHumanoidPatch; N neoforge/compat/NeoForgeLightweightHumanoidPatch, NeoForgeAutoCompatibility |
| authority | F compat/humanoid/HumanoidDiscoveryServer; N neoforge/discovery/NeoForgeRendererDiscoveryServer; C compat/humanoid/RendererDiscoveryRuntime, RendererDiscoveryReportProcessor |
| admission/実割当 | C PostureExecutionEligibility; R RuntimeAnimationRegistry, NativeActionCoverage, AnimationAssetRegistry; F mixin/ExecutionRangeMixin; N neoforge/mixin/NeoForgeExecutionRangeMixin |
| clip/姿勢/接地 | R EpicFightSkeletonReader, EpicFightClipAdapter, PoseRetargeter, GuardRetargetPlan, RuntimeMinimumContact; C ExecutionVictimProtection（realClipMatch/visualBinding） |
| 継承契約 | C PostureEngine, ExecutionDamageTracker, ExecutionTaskState |

PREPARE台帳に実在テスト名・KEEP/ADAPT/EXTRACT/REPLACE/REMOVE条件あり。新規coreの実パス・契約は以下。
## FOUNDATION.1 確認済み新規core（49861e11）
- C + `animation/core/`：`Vec3`, `Quaternion`, `AffineTransform`, `Trs`, `CoordinateFrame`（座標・数値）、`Rig`, `Pose`（bind・FK）、`Mesh`, `Evidence`, `ModelSnapshot`（geometry・観測・取得根拠）、`package-info.java`。純Java17、EF/CE/MC非依存。契約・数値許容・未実装範囲は[FOUNDATION.1](FOUNDATION.1.md)。
- `common/src/test/java/dev/nire9734/epicfightposture/animation/core/`：`CoreMathTest`, `CoreRigPoseTest`, `CoreMeshEvidenceTest`。NeoForge `build.gradle` のmain/test双方に `animation/core/**` を明示include。`.github/workflows/build-neoforge-port.yml` と `tools/verify_foundation_core_tests.py` が両loaderの実JUnit XMLを検査。
- FOUNDATION.2入口：上記model capture（既存3adapter/SourceNodeSnapshot/SourceRigSnapshot/各loader preparation）と新規 `CoordinateFrame`, `Rig`, `Mesh`, `Evidence`, `ModelSnapshot`。既存原本情報・軸・単位・geometry・根拠を照合し、必要箇所だけ取得。fingerprintと実入力fixtureはF2で実装。

## FOUNDATION.2 確認済み新規入口（73d8a1e3）
- C + `animation/core/SnapshotCapture.java`, `SnapshotFingerprint.java`：source model affine→canonical rig/mesh、根拠、SHA-256 rig/mesh/model/instance。F3はこれとF1 `Rig`, `Mesh`, `ModelSnapshot` を入口にする。
- C + `compat/humanoid/client/ModelPartSnapshotAdapter.java`, `LionfishSnapshotAdapter.java`, `RawCubeGeometry.java`, `GeckoBindPoseCore.captureSnapshot`。F + `compat/humanoid/client/GeckoBindPoseTransforms.captureSnapshot`、N + `neoforge/compat/models/GeckoBindPoseTransforms.captureSnapshot`。旧rendererや人型選択のcallerには未接続。
- common test `animation/core/{SnapshotCaptureTest,ModelPartSnapshotInputTest,ProviderSnapshotInputTest}.java`（7+2+2件）。実vanilla Spider・baked Cubeと実optional providerクラス合成fixture、両loader同一。GradleのtestImplementationに既存Gecko/Lionfish版のみ追加、既存main/test includeで対象。正式CIのXMLゲートを拡張。
- 実source frame/指紋契約/未認定入力は[FOUNDATION.2](FOUNDATION.2.md)。rendererのscale/材質/追加layer、非単位ModelPart live scale、Lionfish不明offset/child scale、Gecko初期snapshotなしは未認定/unknown/reject。F3は比較を実装し、既存API根を再調査しない。

## FOUNDATION.3 確認済み新規入口（c97db769）
- C + `animation/core/{RigMatcher,BranchAssignment,RigMatch,RigRanker}.java`：immutable ModelSnapshot→局所最大weight対応、不明/曖昧/確定/未対応、4成分/total、exact優先・共通scale別tier順位。F4は `RigMatch.mapping()` / `sourceNodes()` / `targetNodes()` とF1 `Rig`, `Mesh`, `ModelSnapshot` を入口にする。F3結果は実行/clip作用の認証ではない。
- common test `animation/core/{RigMatcherTest,RigMatchInputTest}.java`（18+3件）、実Vanilla Spider・Enderman・BIPED基準をF2 adapterから比較。両loader共通CIゲートに追加。既存main/test includeで対象、依存変更なし。
- 式・初期数値/予算・未評価規約・実比較結果：[FOUNDATION.3](FOUNDATION.3.md)。旧人型経路/実際のrendererやEF/CE caller未接続。F4はbind不変の追加関節/共通rigに限定し、未確定mappingを勝手に補わない。

## FOUNDATION.4 確認済み新規入口 (333b46ad)
- C + `animation/core/{RigAugmenter,SegmentGeometry}.java`：F3確定anchorと明示必要joint/slot要求→arclength投影・観測形状検証・最小virtual・不変原本と拡張Rig。3 action要求統合、元bind再評価、PENDING/CONFLICT/REJECTEDでは部分Rigなし。回転basis/clip作用は未認定。
- common test `animation/core/{RigAugmenterTest,RigAugmentInputTest}.java`（13+2）、実Vanilla Spiderと実Minecraft baked合成箱。NeoForge既存main/test include対象、XML gate追加、既存実行/描画/依存/資産未変更。
- [FOUNDATION.4](FOUNDATION.4.md)に固定HEAD/CI/数値契約/残存事項。F5は `RigAugmenter.Result.rig()` / `original()` / `bindings()` / `virtuals()`、F1 Pose/Rig/AffineTransform/TRS、F3 RigMatchを入口にする。非零欠落chainの自動anchor確定・実clip要求はF8で検証、未知軸を恣意的に固定しない。

## FOUNDATION.5 確認済み新規入口 (0a4cbd1d)
- C + `animation/core/PoseRetargeter.java`：`prepare(request,common,passiveIds)`→immutable Plan（F4確定根拠、virtual basis、元/対象Rig、mapping）。`transform(plan,sourcePose)`→target absolute-local Pose＋Metricsまたは安全停止、`continuity(previous,next)`→同一rigの隣接pose差。F1 Pose/FK/TRS/AffineTransform、F3 RigMatch、F4 RigAugmenter/SegmentGeometry再利用。物理root/EF規約/clip時間なし。
- common test `animation/core/{PoseRetargeterTest,PoseRetargetInputTest}.java`（17+2件）。実Minecraft Spider/Enderman/BIPED出典のrig＋合成Pose。既存main/test include・JUnit XML gateを使用、旧実行コード/依存/資産未変更。
- [FOUNDATION.5](FOUNDATION.5.md)に固定HEAD/CI/式・数値残差・限定事項。F6はこの単一Pose変換と旧clip reader入口を使う。F5は実clip作用/時間/EF再生認証ではない。raw方向/位置残差を品質合格にしない。

## FOUNDATION.6 確認済み新規入口 (bf7098d2)
- C + `animation/core/{PoseClip,ClipRetargeter}.java`：immutable source/target clip、秒時間/左右key/SLERP-NLERP-STEP・event metadata、絶対local/Bind後delta規約、F5 Planで前計算、grid+元key+event union、midpoint/任意probe誤差、budget、digest。 `SnapshotFingerprint.rigOf` はF2既存rig hashを再利用。runtime cache/物理root/実行・同期未接続。
- R `EpicFightCoreClipReader.java`：実EF標準Joint/AnimationClip/TransformSheet→canonical PoseClip、明示source frame/ID/時間契約とnative階層・delta/bound matrixを照合。native inverse quaternion/NLERP・bind後delta適用。既存R `EpicFightClipAdapter.plain` のaux-entry拒否のみ再利用。raw-only・実登録/modifyPose/link/event完全性未認定。
- common test `animation/core/{PoseClipTest,PoseClipInputTest,EpicFightCoreClipReaderTest}.java`（13+2+2）、実Minecraft rig＋合成clip、実EF class合成track。両loader既存main/test include・JUnit XML gateを使用。30/60/120Hz比較、実JAR内JSON原本の限定読み取り照合、数値と残存契約：[FOUNDATION.6](FOUNDATION.6.md)。
- F7はF1 Mesh/Rig/Pose、F2 SnapshotCapture・実geometry/所有関係、F4 RigAugmenter.Result（元/拡張rig/virtual/形状witness）を入口にし、F5/F6 canonical transformed poseを検証入力にする。実描画/GPU/EF登録、外部実Mobや特殊scaleの認定を先取りしない。

## FOUNDATION.7 確認済み新規入口 (2d059fa5)
- C + `animation/core/{MeshSkinner,CpuSkinner}.java`：F2 original snapshot/mesh＋同一原本F4 SUCCESS→検証済み拡張Rig接続、元owner/weights・witness閉凸component・virtual chain再照合、局所transition/split/edge UV・normal・color補間、元face/vertex lineage・bind再現・source/generation/rig digest・budget/安全停止。CPU LBS（正準Pose、bind inverse、weight blend、normal逆転置）、元shape・表面属性保持。renderer/GPU/EF登録未接続。
- common test `animation/core/{MeshSkinnerTest,MeshSkinnerInputTest}.java`（14+2）、合成非対称・複数virtual・既分割不要・F5/F6生成pose/clip・実Minecraft Spider/実baked ModelPart geometry。既存NeoForge明示include、XML gate拡張。契約・数値・限定範囲：[FOUNDATION.7](FOUNDATION.7.md)。
- F8はF2 source model/rig/mesh/generation、F3 RigMatcher/RigMatch/RigRanker、F4共通Rig、F5 Plan、F6 PoseClip/ClipRetargeter/EpicFightCoreClipReader、F7 MeshSkinner/CpuSkinnerを入口に、既存資産索引・3動作探索を限定確認。実登録/CE task/renderer/GPUは後続、previewをadmission証拠としない。

## FOUNDATION.8 確認済み新規入口 (2e02acda)
- C + `animation/core/{ActionAssetIndex,CommonActionPlanner}.java`：immutable登録ID/namespace、raw/canonical digest、観測role/実行Fact、未解決type、世代/契約証拠、native保護/CE許可集合、F3個別順位→F4共通要求→F7 mesh→F5/F6 3clip→CPU knot/mid/jump検査、atomic結果/失敗根拠・組合せbudget。実admission/再生ではない。
- R + `RegisteredActionReader.java`：EF AnimationManager.getAnimations/byKey/Accessor・EpicFightSkeletonReader/EpicFightClipAdapter/Digest、F6正準reader（明示binding）。既存EF/EFPI宣言、実観測patch NEUTRALIZE、CE ExecutionTypeManager両key set/Type getter/原armature death lookup。登録namespace≠作者、raw/canonical/実行契約を区別。未登録探索・名前推測・resolver callback/登録変更なし。
- common test `animation/core/{CommonActionPlannerTest,RegisteredActionInputTest}.java`（15+3）、既存NeoForge main/test include、XML gate追加。実CE 8 keys/6通常/2暗殺全pending、8 timing、EF keys 0（headless）。実Spider＋合成3clip、異rig、競合・budget・世代等。詳細：[FOUNDATION.8](FOUNDATION.8.md)。
- F9入口：F1〜8純処理とdiagnostic evidenceを横断確認。F3 nonzero missing chain anchor未確定、実登録済clip/CE選択/実描画・実行統合は未認定。後続工程で実証。

## FOUNDATION.9 確認済み新規入口 (8fb99449)
- C + `animation/core/FoundationDiagnostics.java`、`CommonActionPlanner.inspect`：同一search経路のopt-in immutable Report/Entry（schema efpi.foundation.v1、9 section・stage/attempt/key/scalar fields・詳細cap/omitted）。通常Result/Failureは維持、実行時ログ接続なし。部分Rig/Mesh/Clipをdiagnosticに公開しない。結果TECHNICAL_SUCCESS≠runtime admission。
- common test `animation/core/{FoundationIntegrationTest,FoundationIntegrationInputTest}.java`（11+2）、実Minecraft Spider＋合成3clip、実registered inventory PENDING（合成置換なし）、異rig/競合、明示合成anchorの3clip/virtual/mesh CPU、F3自動不足PENDING、異常/予算/世代/不変性。既存NeoForge main/test include、XML gate追加。
- **[FOUNDATION.9接続台帳](FOUNDATION.9.md)**：I1a–I9の本番接続先・到達/反映/実機証拠。F9時点はすべて新規本番未接続。I1a/I1bの現状は台帳とINTEGRATION.1参照。既存調査入口は上のPREPARE表・下の旧索引を限定利用し実ソースを確認。CI/純処理成功を実動作成功としない。

## 7dの入口ボトルネック（旧HANDOFF §3gで確認）
- commonの `compat/humanoid/runtime/epicfight/HumanoidArmatureFactory.java` はBIPED基準の命名/階層/軸、`HumanoidSkeletonResolver` / `ConservativeHumanoidSemanticAnalyzer` は人型アンカー要求。
- `RendererDiscoveryRuntime.Kind` はVANILLA_HUMANOID/EXTENDED_HUMANOID/VANILLA_SPIDER。入口: `HumanoidClientDiscovery` / `NeoForgeSourceModelPreparation` / 各backend、`SourceRigSnapshot`、renderer/所有権/専用server report。実パス/呼出しを変更前に確認。
- 実選択: RuntimeAnimationRegistry / NativeActionCoverage、両loader CE resolver Wrap、既存GolemAnimations / GolemExecutionSupport。CE `isTargetSupported` はCustomExecuteEntity以外HumanoidArmature型要求（調査済み版）。後続呼出し契約を確認。
- 詳細な旧調査: [固定HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/HANDOFF.md) §3a–g。実装時に全履歴を読み直さない。
## 後続責務と設計索引（未実装部分）
rig/model extraction → RIG、matching/retarget/augmentation/clip → RETARGETING、mesh/Armature/renderer → MESH_RENDERING、asset/EF/CE → ASSET_INTEGRATION、validation → VALIDATION、runtime/cache/network/diagnostics → RUNTIME、依存/移行 → ARCHITECTURE（[索引](DESIGN.md)）。
## 旧ソース索引（調査入口）
コードブランチ内の実物で確認する。頻繁な「全リポジトリ取得」を避けるための入口。以下のC/F/NはJavaパッケージルート：
- C = `common/src/main/java/dev/nire9734/epicfightposture/`
- F = `forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/`
- N = `neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/`
- R = C + `animation/registry/`
- 履歴文書 D = コードブランチ `docs/3.5.0/`

| 領域 | 最初に読むクラス（.java省略） | Dの詳細 |
|---|---|---|
| 体幹管理/admission | C PostureEngine, PostureExecutionEligibility; F PostureManager; N NeoForgePostureServerEvents; R NativeActionCoverage | RUNTIME.5 |
| 自動パッチ/骨格 | F compat/humanoid/VanillaHumanoidCompat, LightweightHumanoidPatch; N neoforge/compat/NeoForgeAutoCompatibility, NeoForgeLightweightHumanoidPatch, NeoForgeRigContract; R EpicFightSkeletonReader, SkeletonProfile, SkeletonFeatures | MATCH.1, RUNTIME.1A/B |
| 資産登録と探索 | R RuntimeAnimationRegistry, AnimationAssetRegistry, SkeletonMatcher, SkeletonMatchIndex, AnimationCandidateIndex, ClipRequirements | REGISTRY.1, MATCH.1–2 |
| 汎用対応判定 | R AnimationEligibility, AnimationEligibilityCache, AnimationEligibilitySync, AnimationEvidenceDigest | ELIGIBILITY-CACHE-SYNC |
| リターゲティング | R RetargetPlan, PoseRetargeter, EpicFightClipAdapter, GuardBreakVisualPlan, ClientGuardBreakRetarget, ClientGuardBreakYaw | RETARGET.1–2, RUNTIME.1A/B |
| 支持/接地 | R SupportContactAnalyzer, ContactPoseOverlay, ContactCorrection, RuntimeSupportCorrection, ClientRuntimeContact | CONTACT.1–2, RUNTIME.3 |
| ペア・同期 | R ExecutionVisualBinding, PairMotionPlanner, RuntimePairCorrection, ClientPairVisualCorrection; C ExecutionTaskState, ExecutionVictimProtection, client/ClientExecutionProtection; F network/ExecutionProtectionPacket; N neoforge/network/ExecutionProtectionPayload | PAIR.1, RUNTIME.2B-native-pair-binding, RUNTIME.4 |
| CE処刑・地形 | F mixin/ExecutionRangeMixin; N neoforge/mixin/NeoForgeExecutionRangeMixin; C ExecutionRange, ExecutionRangePolicy; R RuntimeTerrainPlacement, NativeTerrainChoice, MinecraftTerrainProbe, TerrainPathValidator, PairTerrainSearch | TERRAIN.1–3-YAW, RUNTIME.6 |
| 実行ライフサイクル | F/N mixin/ExecutionTaskStartMixin（Nはneoforge/下）; C ExecutionStartObservation, ExecutionTaskState, ExecutionExecutorTailRelease, ExecutionRideSafety, ExecutionDamageTracker, ExecutionVictimProtection; R PairExecutionSession; C ExecutionSessionObservation | RUNTIME.2B-executor-tail-release, TERRAIN.3-YAW |
| 入力/方向/アドオン | C client/ExecutionInputRouter, ExecutionInputAuthority, ExecutionInputPolicy, ExecutionPlayerHeading, ExecutionYawProtection, ExecutionYawLease; C compat/golem/GolemExecutionSupport | INPUT.1-3, INPUT.4, GOLEM-ADDON.1–2, GOLEM-YAW.1 |
| 診断 | R AnimationAuditCommand, RuntimeAnimationRegistry; C PostureCoverageReport, ExecutionMotionTrace; F sync/ForgePostureCoverage; N neoforge/NeoForgePostureCoverage | RUNTIME.5–6, FINAL.1-TEST-PLAN |
| 依存・CI | forge-1.20.1/build.gradle, neoforge-1.21.1/build.gradle, .github/workflows/build-neoforge-port.yml | EF-DEPENDENCY.1, FINAL.CLEANUP |

テストは `common/src/test/java/dev/nire9734/epicfightposture/` と各loaderのtest。animation/registryの同名Test優先。NeoForgeは明示includeのため追加クラス/テストがコンパイル対象か確認。既存テストの削除・回避は禁止。

ログが添付された場合は対象時間帯・entityId・実行者/被実行者clip・診断接頭辞で絞る。依存JARのバイナリ確認は対象APIを限定してjavap等を使用し、既取得の版と同じ根の再調査は不要。

## INTEGRATION.1 限定実装（4e19f681、完了保留）
- C animation/registry/GenericArmatureAdapter.java、animation/core/SnapshotCapture.java（raw予算）、compat/humanoid/client/{GenericModelPreparation,GenericLiveObservation,ModelPartSnapshotAdapter}.java。独立EF Armature、native capture、Bind・inverse・nativePose、静的snapshot/世代/owner、診断。汎用Patch登録は未実装。
- F compat/humanoid/client/{VanillaHumanoidClientCompat,SourceModelPreparation}.java、compat/humanoid/VanillaHumanoidCompat.java、client/ClientPostureEvents.java；N neoforge/client/{NeoForgeHumanoidRendererRegistration,NeoForgePostureClientEvents}.java、neoforge/compat/models/NeoForgeSourceModelPreparation.java、neoforge/compat/NeoForgeAutoCompatibility.java。旧人型gate前とopt-in実Entity選択、既存ownership probe読取のみ。Forge実Event到達（限定実機ログ1）、Neo実機未確認。
- C test animation/core/GenericArmatureIntegrationTest.java 10 tests、tools/verify_foundation_core_tests.py。既存NeoForge includeで対象、実Minecraft baked class/実EF Armature・FK・negative。I1_ACTUAL 6行両loader一致。実機/本番Patch未認定。[INTEGRATION.1](INTEGRATION.1.md)、[接続台帳](FOUNDATION.9.md)。

- I1継続 `c3fb7cbdc92ea7f60f12ae257ceb75741f852694`：C RawCubeGeometry/ModelPartSnapshotAdapter（確認済Mojang/SRG schema）、GenericArmatureAdapter（非affine phase/row診断）、GenericLiveObservation（renderer/model/静的fingerprint比較）、F/N client tick callers、既存 GenericArmatureIntegrationTest 10件内のUV/alias/非affine否定例追加。新規Patch未接続。正式CI 52181275396 Forge 793/793・NeoForge 768/768・Windows全成功。[I1](INTEGRATION.1.md)。

- I1継続 `347d8b0220f8704e6f252116775bd227f5591707`：C GenericArmatureAdapter.captureNativeのinverse限定1 ULP読取・残差照合、既存 GenericArmatureIntegrationTest内の実EF行列肯定否定検証。Forge限定実機2でModelPart schema解消、5 LIVE Snapshot成功、Coral旧Patch所有への遷移を観測。新規Patch未接続。FULL CI 52182610711 Forge 793/793・NeoForge 768/768・Windows全3成功。[I1](INTEGRATION.1.md)。

- I1観測3（347d8b02診断形式）：Silverfish/Blaze実LIVE UNOWNED・attached none・native ABSENT。同世代static一致。Zombie/Coral逆Bind読取成功。追加探索終了。今回コード差分なし。
- 最小Patch接続調査の確認済根（PREPARE既提供EF JAR）：両loader LivingEntityPatch.onConstructed/initAnimator/onJoinWorld、Armatures.getArmatureFor/registerEntityTypeArmature、AssetAccessor、ClientAnimator.postInit、Animations.EMPTY_ANIMATION。Forge EntityPatchProvider/CAPABILITIES/CUSTOM_CAPABILITIES、CapabilityEvents.attachEntityCapability、LivingEntityPatch.tick。Neo CommonEntityPatchProvider/capabilities/datapackCapabilities、AttachmentEntityPatchProvider、VanillaEntityEventHooks.onConstruct、LivingEntityPatch.preTick。既存RendererDiscoveryReportProcessorはRig証明を提供しない。詳細・未確定の安全な初期化境界・I6-pre提案は[I1](INTEGRATION.1.md)。これらは接続済みコードではない。

- I6-pre有限実装 `a0080ac3d3d7e7b1a9e8c50fceeceb9379d80530`：C animation/core/LocalRigAdmission.java、test animation/core/LocalRigAdmissionTest.java（10件）、tools/verify_foundation_core_tests.py。descriptorとserver boundaryの有限pre-registration check、実Silverfish bake/EF detached Armatureテスト。Neo既存glob対象。Minecraft runtime boundary/provider/mapper/patch未接続。I1文書にEF実APIの初期化/戦闘イベント阻害と代替案記録。

- I1継続 `c591ccfdb9a7b56a4c04bedaf4124561f460669e`：C test animation/core/GenericPatchContractTest.java（10件、actual EF ASM/実Silverfish・detached Animator）、F/N test animation/core/DetachedGenericPatchFixture.java、tools/verify_foundation_core_tests.py。変更はtestのみ。EF確認済限定根：Forge EntityEvents.attackEvent/hurtEvent、Neo VanillaEntityEventHooks.onDamageIncomes/onCalculateDamagePre；両 LivingEntityPatch.tryHurt/getModifiedBaseDamage/applyStun/onDeath/onJoinWorld、HurtableEntityPatch.setStunReductionOnHit、Animator.playDeathAnimation、BIPED_DEATH fallback、ClientAnimator.postInit、既確認provider/mapper初期化境界。実Entity戦闘非介入・原子公開/復元・server境界は未成立。A早期登録不採用、B未公開段階のみ。詳細[I1](INTEGRATION.1.md)。

- I1公開境界再設計 `d7c7baf11e88a06f9eac85f281e9594d45438310`：R RegisteredActionReader.captureForPreparation/preparationSummary（実登録のread-only、有界participant clip、未確定契約）、RuntimeAnimationRegistry.auditPrepublication（active/generation）、AnimationAuditCommand.register（OP明示inventory入口、server thread、既存target維持）、test RegisteredActionInputTest +3、tools/verify_foundation_core_tests.py。既取得CE ExecutionHandler.tryExecute/tryAssassinate/entityForceExecute両overload/getExecutionType/isTargetSupported、ExecutionTask（両Patchを実取得/playAnimationSynchronized）、両loader provider GLOBAL_STUN fallbackと初期化境界、既存両ExecutionRangeMixin resolver returnを限定照合。実Patch未接続。型map無変更per-instance供給は設計候補のみ。循環・限定先行承認提案[I1](INTEGRATION.1.md)。

- I1限定先行承認・実装 `60baecbae119eacf684519c7ff626dd22d83b88f`：R RegisteredActionReader.PreparationEvidence/NativeSource/capturePreparationEvidence/inspectNativeSource/preparationDetails（元native bind capture・raw seconds/tracks/keys・世代/asset digest拘束・未知contract保持・cap128）、RuntimeAnimationRegistry.auditPrepublication（OP既存入口、詳細64件）、RegisteredActionInputTest +3、CI gate各9。I5 assessWithoutAuthority→CommonActionPlanner（全3明示空allowlist、PENDING/PROTECTED；テストのみ）。既存 EF AnimationManager.getAnimations/byKey/prepare/apply/loadAnimationClip/getAnimationResourceManager、CE Type.getDeathAnimation は既取得bytecodeの該当箇所のみ再利用、JARリソース名確認。実登録Clip/独立scope未取得。I2準備照合：C compat/humanoid/client/RuntimeMeshOwnership、R ClientGuardBreakRetarget、両 RuntimeAnimationRendererMixin、F HumanoidRenderState/N NeoForgeHumanoidRenderGate。Patch比較：F LightweightHumanoidPatch/N NeoForgeLightweightHumanoidPatch、C PatchInitialization、N NeoForgeRigContract.Proof、実EF onConstructedの型map呼出し境界（局所per-instance候補、未実装）。両Gradle server run設定あり、ロード後自動監査の次候補（未試験）。詳細[I1](INTEGRATION.1.md)末尾。I2–5/I6の正式開始/完了なし、実Patch未公開。

- I1自動Minecraft `2de686ed6cc51c84916ca879869ab87e4f2a6207`：.github/workflows/minecraft-integration.yml、tools/run_minecraft_integration.py、integration-test/trigger.txt、integration-test/{common,forge,neoforge}/dev/nire9734/epicfightposture/integration/{RegisteredAssetsProbe,RegisteredAssetsGameTest}.java（common probe/loader各GameTest）、両build.gradle opt-in。production RuntimeAnimationRegistry.auditPrepublicationの実server thread到達をForgeで確認。Neo既存 neoforge/mixin/ExecutionStartupYawPacketMixin target interface不整合で起動停止、変更なし。再利用監査追加根：C PostureExecutionEligibility, ExecutionTaskState, ExecutionVictimProtection, ExecutionDamageTracker, RendererDiscoveryReportProcessor、F/N ExecutionRangeMixin。詳細・CI・次の限定承認は[I1](INTEGRATION.1.md)末尾。

- I1 Yaw修復 `a08c91b065f2a780bbf24691590658e41d86aefe`：N neoforge/mixin/ExecutionStartupYawPacketMixin（interface + lambda descriptor/require1/allow1）、C ExecutionPlayerHeadingTest +2、integration-test/Neo RegisteredAssetsGameTest.startupYawMixin（実変換handlerとnull gate）。C ExecutionPlayerHeading/ExecutionTaskState confirmedExecutorStartup無変更、Forge Mixin無変更。EF実21.18.0/21.17.3.1 target/callback静的照合、実CIは21.18.0。実パケット未検証。I1 raw監査 `f53e8c02459e82a3b84aa5622129a915b0b8f548`：R EpicFightCoreClipReader.inspectRawChannels（unsupported PoseClip）、test EpicFightCoreClipReaderTest +1、integration-test/common RawChannelProbe/RegisteredAssetsProbe（登録clip / 同一location detached resource、原本digest・世代検査）。両EF JsonAssetLoader.loadClipForAnimation/loadAnimationClip(Armature)、StaticAnimation.loadAnimation/AnimationClip.bakeKeyframes、CE Type.getDeathAnimation/ExecutionTask.onStartを限定確認。詳細[I1](INTEGRATION.1.md)末尾。

- I1実Client/実幾何監査 d9f38d6c719960fe1208ef4b205214a8fe849113：.github/workflows/minecraft-client-integration.yml、tools/run_minecraft_integration.py (--client)、両build.gradle opt-in、integration-test/{common,forge,neoforge}/.../{ClientAssetsProbe,ClientAssetsEvents,RawChannelProbe,TemporalProbe,ProviderProbe,GeometricProbe}.java。EF client reload listener・TransformSheet.getInterpolationInfo/createInterpolated/AnimationClip.bakeKeyframes・CE Type.getDeathAnimation限定照合。実GameTest 52198368714、実Client 52200280534両loader成功。実Silverfish baked layer、F3→F4/5/7の15診断、14 PENDING/Spider F5 REJECTED、Bind mesh誤差0。次は Trs.fromMatrix/PoseRetargeter.prepare/GenericArmatureAdapter.captureNative/ModelPartSnapshotAdapter の直交性残差と拒否joint限定測定。実契約・共通3動作公開未成立。[I1](INTEGRATION.1.md)。

- I1 56e39cfa175ad24704428df1e4a0d670b2d7b064：integration-test/common/.../{BindResidualProbe,GeometricProbe,ClientAssetsProbe}.java＋client-trigger、実Bind列長/dot/det/近似誤差/1ULP interval、raw key action・既存static owner候補探索。C animation/core/{Trs,PoseRetargeter,Rig,SnapshotCapture}、R GenericArmatureAdapter、C compat/humanoid/client/{ModelPartSnapshotAdapter,GenericModelPreparation}限定照合。本番差分なし。Pillager/Vindicator protected、Illusioner priority PENDING、Spider Root TRS拒否原因はsource local非直交、単一cast否定、補正未承認。[I1](INTEGRATION.1.md)。

- I1 63b871da493eea5172b15c44de0ab3eb682ec3e8：C animation/core/{AffineBindMotion,PoseRetargeter}（strict維持、source-only near-similarity polar orientationのopt-in、raw animated scale拒否）、C test PoseRetargeterTest新規4、tools/verify_foundation_core_tests.py。integration-test/common/.../{GeometricProbe,SegmentProbe,ClientAssetsProbe,RegisteredAssetsProbe}、両trigger。F3 RigMatcherのGroup/confirm/edge/特徴共通性/祖先閉塞を限定照合（変更なし）。実Clientのnative FK/skin比較・scale回復差・Illusioner/Pillager/Silverfish、実Serverのdetached Illusioner owner。新規本番callerなし。設計阻害・対応方針とCIは[I1](INTEGRATION.1.md)。

- I1限定F3/F4 f964ddb0bee1b0b4f25fc6974cb3997f1a1a0f25：C animation/core/{RigMatcher（深さ差限定全域仮説）,TerminalGeometry（新規末端witness）,RigAugmenter（augmentTerminal opt-in）,MeshSkinner（末端局所weight）,PoseRetargeter（末端基底PENDING）}、C test {RigMatcherTest,MeshSkinnerTest} +4、tools/verify_foundation_core_tests.py。integration-test/common/.../{SegmentProbe,GeometricProbe,ScaleSensitivityProbe（新規）}＋client-trigger。実EF TransformSheet.getInterpolatedTransform/JointTransform.toMatrix/Armature.getPoseAsTransformMatrix（full/nativeとrotation-only対照）、実Illusioner/Silverfish baked layer。従来F3/F4/F5厳密経路維持、末端経路は診断/テストのみ、本番公開なし。全文と制限は[I1](INTEGRATION.1.md)末尾。

- I1追加 529f61b784aece1264287cb4a381ddf2ab331028：C animation/core/{RigMatch, RigMatcher（bounded global graph/独立owned mesh certificate）, TerminalGeometry（component/偏心）, AffineBindMotion, PoseRetargeter（measured opt-in）}、C test {RigMatcherTest,MeshSkinnerTest,PoseRetargeterTest}各+1、tools/verify_foundation_core_tests.py。integration-test/common/.../{ClientAssetsProbe（動的armature identity/dragon inventory）,GeometricProbe,ScaleSensitivityProbe（実target比較）}＋client-trigger。全域候補の旧gate、既存local/exact、通常strict/旧affine/F6/公開経路維持。Root motion現行PoseRetargeter.build/solveのspan比率（src2.529→target13.419）をログから独立照合。次はsource実mesh/役割、root motion、表示状態/末端、provider契約。[I1](INTEGRATION.1.md)。

- I1 Root/元mesh `4d3a25aef82ea63ebbcd0a64d036c5978466a60a`：C animation/core/PoseRetargeter（RootPolicy, BodyFrame, RootComparison, carriedBodyCenter／通常UNKNOWN root平行移動PENDING／旧span診断隔離）、C test PoseRetargeterTest +2、integration-test/common/.../{GeometricProbe,ScaleSensitivityProbe（79時刻・比較）,NativeMeshProbe（実SkinnedMesh/Armature, F3 read-only, sourceSkipped raw keys）}、client-trigger。EF LongHitAnimation/ActionAnimation.modifyPose/correctRootJoint/getCoordVector/move、Armatures/Meshes登録・PSpiderRenderer.getDefaultMesh・SpiderPatch.getHitAnimation、CE ExecutionHandler/ExecutionTask.onStart限定照合。既存実行経路未変更、汎用mesh索引未接続。詳細[I1](INTEGRATION.1.md)。

- I1 基本正例診断 `a927f105785f63ce606eb09739a2cffca25a8cf5`：integration-test/common/.../{BasicPositiveProbe（新規）,ClientAssetsProbe（ModelLayers.ZOMBIEの独立raw snapshot/所有権観測）,NativeMeshProbe（Optional source model mesh証拠）,GeometricProbe（既存native FK比較helper共有）}＋client-trigger。実Armature/Mesh identityの既検証2 pairのみ。F3→F4→F7→F5 raw knot の独立評価、provider/Root契約・F6完全Clip未成立、3動作planner未認定。対象IDは診断fixtureのみ、本番分岐なし。新設計の阻害・案は[I1](INTEGRATION.1.md)末尾。

- I1 Segment再設計 `80c1f0a40c36d432c4d4b308a2871a65ec112ffd`：C animation/core/{SegmentGraph（weighted support/chain, bounded global partial proposal）,SegmentMotion（実CPU-derived rigid carrier counterexample/terminal anchor hypothesis/strict isolated leaf preview）}、C test SegmentGraphTest 9、integration-test/common/.../{SegmentDiagnostic, BasicPositiveProbe（最大9共通raw knot）,ClientAssetsProbe（Silverfish/Illusioner guard診断）}＋CI検査・client-trigger。旧関節F3/厳密F4/F5/F6/F7/F8/F9/本番実行経路変更なし。設計/実証/制限は[I1](INTEGRATION.1.md)末尾。

- I1 S1–S6 `fbcb38db948472be787fcdabf0351b9160df2f74`：core SegmentGraph（relationships, compareLegacy, recoveredVertices・nested競合/関連経路選択）, SegmentMotion（attribute/relative/branchFits）、SegmentGraphTest16、integration SegmentDiagnostic/BasicPositiveProbe（既存RigMatch F4 gate/元branch fit）、client-trigger/CI gate。RigAugmenter/F5/F6/F7及び本番経路未変更。[I1](INTEGRATION.1.md)。


### I1 S4 分岐局所診断（4b3f9899）
- C `animation/core/BranchRegionMotion.java`: skin支持木の役割、元weight ancestor-collapse比較、厳密な独立局所補完・元bind保持・CPU比較。既存F4/F5/F7本番契約改変なし、診断専用で公開bindingなし。
- `integration-test/common/dev/nire9734/epicfightposture/integration/SegmentDiagnostic.java`: 最大4候補/clip内でBRANCH_REGION出力。`SegmentGraphTest` +2、NeoForge core glob、`tools/verify_foundation_core_tests.py` 18最低数。実18件全PENDING。結果はINTEGRATION.1最終節。


### I1 S4e/f 異種表面診断（e06d2410）
- C `animation/core/RegionSurfaceTransfer.java`: body/局所AABB、近位/方向/支持木証拠、元表面最近傍barycentric投影、上流除去field、主/補助affine carrierの転送/調整weight、両quad対角線の実面補間・任意角位置の誤差下限。診断のみ、rig/mesh生成なし。`SegmentDiagnostic` SURFACE_TRANSFER最大4候補/clip。`SegmentGraphTest` +3（21）、NeoForge core glob、検証script最低21。実18件全PENDING。S4g局所分割設計はINTEGRATION.1最終節（未実装）。

### I1 統合研究・局所分割（a9bb73dc）
- C `animation/core/LocalMeshSubdivision.java`: 独立terminal witness、最大8区間等分/feature cut、元面seam属性保持・頂点共有拒否・Bind面積検査。派生Meshのみ。
- C `RegionSurfaceTransfer.java#refine`: 局所source支持tree、仮想Rig、固定weight fit、affine/isolated回転FK、CpuSkinner、両対角の面評価・派生fingerprint・work/時間、PENDINGのみ。旧strict/本番経路は不変。SegmentGraphTest +4（25）、NeoForge core glob・CI最低25。Client既存SURFACE_TRANSFER経路（診断）。


### 開発支援基盤（1da570de、正式工程加算なし）
- `tools/dev.py` + `tools/test_dev.py`: doctor、standalone core/test、native desktop client、local replay、run manifest。Python stdlib。既存Linux bounded runner `tools/run_minecraft_integration.py` は変更なし。
- `tools/core-lab/{settings.gradle,build.gradle}`: Forgeの検証済みbootstrapを再利用、Java17で同じcommon coreと純JUnit testの明示対象、diagnostic JavaExec replay。Minecraft pluginなし。test専用 `LocalReplayTest`。
- `integration-test/common/.../LocalReplay.java` と `SegmentDiagnostic.run`: 明示capture時のみ、実Rig/Mesh/有限sampleの上限付きローカルschema、Fingerprint照合・再読・同一診断。通常配布source set外。両loader `build.gradle` にClient診断時のcapture propertyのみ追加。
- `.github/workflows/build-neoforge-port.yml`: 4.0.0通常pushの3 job gate（既存正式step不変）。`.gitignore`: `.efpi-local/`, `*.efpireplay` 等。コード枝 AGENTS はmain正本への入口のみ。手順 [LOCAL_DEVELOPMENT](LOCAL_DEVELOPMENT.md)。
