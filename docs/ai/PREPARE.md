# PREPARE — 4.0.0 基準・API・移行台帳
2026-12-27 JST。DESIGN.0–8dの変更なし。PREPARE.0–3の限定調査。コード基準 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`、版更新HEAD `bcbf0d20327cc420111f95ce4437087b95e5b7d8`。CI最終状態は[HANDOFF](../../HANDOFF.md)を正とする。実機認定ではない。

## 0/1 固定・版更新
- 3.5.0 HEADは引継ぎと一致。CI [52040831504](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52040831504) のhead_sha一致、Forge Java17/NeoForge Java21/Windows全3成功、両build/test・jar verification・compatibility report比較成功。旧実機証拠は旧固定HANDOFF §4（7c認証修正のForge限定、7d非人型実登録なし）。
- 3.4.1基準 `1dc486f53a14292dfb1801abdad904df3c7ceab1`、MIN.3 `15a9f8be003c771b04b3f313ca55d44d0a8be91d`、CLEANUP.2 `4656e0f62d7af62a3693d8f84ee987a25260f4e8` を継承（旧固定HANDOFF §1–2）。新基盤完成時の比較HEADは別途固定。
- 4.0.0は上記3.5.0から新規作成。比較 ahead=2/behind=0、変更は両loaderのgradle.propertiesでmod_versionのみ3.5.0→4.0.0。build.gradleのversion、archivesName、リソース展開、Forge manifestは同プロパティを使用。期待release名 epicfight-posture-integration-forge-1.20.1-4.0.0.jar / epicfight-posture-integration-neoforge-1.21.1-4.0.0.jar。既存CIの数値版branch globと成果物選別を維持、依存/Mixin/テスト変更なし。固定CI [52070439294](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52070439294)。
- 旧枝と公開repoには書き込まない。mainは文書のみ。

## 2 外部APIの限定実物調査
旧固定[HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/HANDOFF.md) §3a–gの既証明（guard 3種 constructor、CE stock pair、resolver優先順、alias、7d exact Golem契約）を再利用。今回既提供の4 JARをLibraryからローカルに取得し、JDK21 javap -p -c により追加根を確認（外部JAR/資産/逆アセンブル本文は保存しない）。
| 実JAR | SHA-256 |
|---|---|
| epic-fight-20.15.5-mc1.20.1-forge.jar | 5d57c01ca676bcede98421e2c5cdd11027d4924e5fe9b5b5fcba23ce6084ef9e |
| epic-fight-21.18.0-mc1.21.1-neoforge.jar | b6437157657c6f2b1152acd5ea002b2324960156f6e55e157ff6aa53fe2578dd |
| CombatEvolution-2.3.8.1-Forge-1.20.1.jar | 2200b19f3d95a46a70106be02fe3f16931d6040b7b407fafa88a1ced0e7f3c7d |
| CombatEvolution-2.3.8-NeoForge-1.21.1.jar | 2ead4bb2ce522bc8427d58676d873b5b694601488f5fc8848b0a4d6bf0b9617c |

| ID | 両版での実確認・技術判断 | 実装時の必須検証/未確定 |
|---|---|---|
| API-01 EF rig | api.model.Armatureは具体クラス、public (String,int,Joint,Map)。Joint(String,int,OpenMatrix4f)、addSubJoints、bakeOriginMatrices、searchJointByName/Id、getPoseAsTransformMatrix(Pose,boolean)がある。FKは名前でPoseを引きIDで行列配列に格納、オプションでtoOriginを乗算。deepCopyは階層複製、origin初期化、実クラスのpublic constructorを反射呼出。 | 汎用rig生成はAPI上可能。unique name/ID、連続な範囲内ID、単一管理root、整合map、bind/inverse bind、独立instance、実copy/build/testをINTEGRATION.1で実証。外部armatureを変更しない。 |
| API-02 EF 実動作 | ActionAnimation.correctRootJoint/correctRawZCoord/getSkippedHeightは明示的にRoot名を参照（source track/target rig）。LivingEntityPatch.getArmatureはbase型、getHitAnimation(StunType)はAssetAccessor。onJoinWorldはForge event、Neo level+boolean。既存7aのCE guard同一性契約は維持。 | 人型判定は不要だがRootはnative動作契約。物理座標用Root/trackと対象本来の骨格を分離し、必要なら最小管理関節を対応付ける。Root不明・名前衝突・リンク/移動不適合はpending/reject。別時計禁止。 |
| API-03 mesh | SkinnedMesh(Map<String,Number[]>,Map<MeshPartDefinition,List<VertexBuilder>>,SkinnedMesh,RenderProperties) は両版同形、weights/vcounts/vindicesを取得、getMaxJointCount/affectingJointIndices/weights等とdraw(...,Armature,OpenMatrix4f[])・destroyあり。VertexBuilder(int,int,int)。PatchedEntityRenderer.setArmaturePoseは実Animator.getPose→setJointTransforms→Armature.setPose。 | 対象固有meshと汎用Armatureを結ぶ入口あり。GPU/CPU・compute shaderの最大影響数・joint容量、面属性、bind同一性、所有破棄/thread、通常/追加layerは実装時に検証。既存MIN.3 scopeを拡張しない。 |
| API-04 model capture | EF rebake.VanillaPartCapture.capture(RawMesh,ModelPart,String,int,LiveSource[,PartPose])あり。ただしMeshCapture.captureHumanoid、ModelRebaker.bakeUncached(HumanoidModel)はHumanoidArmatureへのcastあり。EFPIのModelPart/Gecko/Lionfish SourceRigAdapterの実入力はそれぞれHierarchicalModel/BakedGeoModel/AdvancedEntityModel、snapshotと元ノード参照（ModelPartはcubeも）を返す。 | EF標準humanoid rebakeを汎用入口にはしない。既存取得処理の検証済み部分を抽出、実geometry属性/scaleを新snapshotへ。任意rendererを対応済みとはしない。任意Mod追加JARは各adapterの未確認APIだけ必要になった時に要求。 |
| API-05 EF asset | AnimationManager.getAnimations(Predicate)、byKey/byId、AnimationBuilder.nextAccessor(String,Function)が両版に存在。nextAccessorはグローバルmapsにID/name/asset登録。NeoのみtrasientAccessorが見える（Forge同名APIなし）。 | inventoryとC方式は検討可能、Bの動的登録は同期/ID整合/reload/登録thread/破棄契約が未証明。起動時登録を安易にruntimeへ流用しない。共通基盤は片版のみAPIに依存しない。 |
| API-06 CE pair | Typeの2 constructor（death mapあり/なし）、executionAnimation/executedAnimation、offset/rotationOffset/totalTick/getDeathAnimation(Armature)を確認。death lookupはArmature.toStringからResourceLocationを解決するため新rig名で旧死亡資産が自動継承されるとは限らない。ExecutionHandler/ExecutionTask・ExecutionHit/AttackAnimationの限定class内でHumanoidArmature型検査はHandler.isTargetSupportedに観測、他の任意providerや呼出先の全契約の証明ではない。ExecutionHitAnimationのconstructorはArmature accessor一般型、Attack側はJoint/Colliderを持つ。 | CE native Type/task維持のC優先。isTargetSupportedの狭い所有・3action証明付き接続、後続root/関節/リンク/死亡map、各clip/class/metadata/event/actor/地形/実際のstartとdamageを実証。C不成立時のみB、派生Typeは独立登録かつnative選択、契約不明候補は除外。 |
| API-07 dedicated authority | Forge HumanoidDiscoveryServer.handleUpload、Neo NeoForgeRendererDiscoveryServer.acceptReportはdedicated限定・権限・発行nonce・chunk・consume→共通ReportProcessor。現行データは環境fingerprintと4種ID集合（inspected/vanilla/extended/spider）、既存型分類の登録・競合・差分refresh。 | 現行OP reportは汎用rig/mesh readinessの証明ではない。新schema/モデルvariant/graph/証拠generation/サイズ/range/rate/失効をINTEGRATION.6で設計検証。serverが証明不足ならpending、通常clientはadmit不可。client依存classを専用serverに持ち込まない。 |

技術可否：共通数学/rig/mesh/clipのFOUNDATIONを開始できる根は確認済み。汎用Mobのnative実再生成立・全provider互換は未証明。追加の必須EF/CE JAR要求なし。optional Gecko/Lionfishの当該版で未確認rootが必要なら限定取得（3.5.0 Gradle依存を固定、任意modを必須にしない）。B方式の登録寿命、GPU上限、専用server証拠信頼経路は実接続前のblockerであって安全gateの免除ではない。

## 3 移行分類台帳（実在ソース/テスト確認）
C/F/N は[SOURCE_MAP](SOURCE_MAP.md)のpackage root。T は common/src/test/java/dev/nire9734/epicfightposture/。以下は移行単位/責務であり、個々の全行を削除・移植する承認ではない。実編集時に該当実ソース・caller・testsを読むこと。
| 分類 | 確認済み実ソース/経路 | 基盤側境界・回帰テスト（T） |
|---|---|---|
| KEEP | C PostureEngine、ExecutionDamageTracker、ExecutionTaskState、ExecutionVictimProtectionのtask/damage/解除/actor ownership。両loader ExecutionRangeMixin系の入力、既存方向・地形/移動・強制処刑契約。 | PostureEngineTest、ExecutionDamagePolicyTest、ExecutionVictimWindowTest、NeutralizeWatchdogTest、PvpPostureEngineTest、ExecutionRangePolicyTest。既存native/専用patchと3.4.1動作の退行禁止。 |
| KEEP | C animation/registry/RuntimeMinimumContact（MIN.3） | RuntimeMinimumContactTest：腕除外、全頂点移動、平滑/終端、footprint、renderer frame。旧補正復活なし。 |
| ADAPT | C PostureExecutionEligibility.evaluate/inspect、animation/registry/RuntimeAnimationRegistry（nativeAutoHumanoidCoverage/autoHumanoidGuard/selectResolvedAutoPair）、NativeActionCoverage、F/N LightweightHumanoidPatch、F mixin/ExecutionRangeMixin / N neoforge/mixin/NeoForgeExecutionRangeMixin。 | 新規definitionだけ3独立action共通rigでadmit、native/専用例外保持。NativeActionCoverageTest／PostureExecutionEligibilityTest。旧exact/legacy優先と新rig判定の証拠を混同しない。 |
| ADAPT | C ExecutionVictimProtection.visualBinding/realClipMatch、F/N RuntimeAnimationRendererMixin、C compat/humanoid/client/RuntimeMeshOwnership、F PreparedHumanoidModel / N NeoForgePreparedRig | sessionのactual actor/victim/digest/alias、描画lease/元復帰、実時計、所有権。ExecutionVisualBindingTest、IsolatedLayerPoseTest。MIN.3の既存範囲維持。 |
| ADAPT | C compat/humanoid/RendererDiscoveryReportProcessor/Runtime、F HumanoidDiscoveryServer、N NeoForgeRendererDiscoveryServer、NeoForgeAutoCompatibility（ready/ownership/generation） | OP/nonce/chunk/conflict/失効・原子公開を維持、3分類payloadから新証拠へ。RendererDiscoveryReportProcessorTest／RendererDiscoverySessionsTest／RendererDiscoveryRuntimeTest。 |
| EXTRACT | C compat/humanoid/rig/SourceNodeSnapshot/SourceRigSnapshot、client/ModelPartSourceRigAdapter/GeckoSourceRigAdapter/LionfishSourceRigAdapter。C animation/registry/EpicFightSkeletonReader, EpicFightClipAdapter, PoseRetargeterの検証済み抽出/変換の純粋部。 | snapshotはunique ID・親欠落/循環検証、bind model/boundsを持つが全geometryではない。EF readerはroot walk。変換は同一basis/局所TRS等の検証部のみ、旧preview statusを実再生証明にしない。RigFixtureCaptureTest、EpicFightClipAdapterTest、PoseRetargeterTest、SkeletonMatcherTest。 |
| REPLACE | C compat/humanoid/runtime/epicfight/HumanoidArmatureFactory、rig/HumanoidSkeletonResolver/ConservativeHumanoidSemanticAnalyzer、RendererDiscoveryRuntime.Kind、F HumanoidClientDiscovery/SourceModelPreparation、N NeoForgeSourceModelPreparation等の人型admission。 | BIPED固定/必須部位/3分類を入口にしない。モデル抽出→対象固有rig/geometry→rank→共通rig→実admissionへ。既存renderer復元/外部patch保護はADAPT。旧比率拒否・rank選択ロジックは新経路に持ち込まずGuardRetargetPlanTest等の安全要求を新仕様へ移植。 |
| REPLACE | C animation/registry/AnimationAssetRegistry/RuntimeAnimationRegistryの旧候補機構・GuardRetargetPlan等の旧固有対応（旧資産契約・証拠境界はADAPT） | provider/role/reuse contract付きinventory、action独立候補＋backtrack/共通rig、C優先/B限定。Skeletal matching/clip safety/actor native/root preservedの回帰（SkeletonMatcherTest、GuardRetargetPlanTest、NativeActionCoverageTest）。 |
| REMOVE（条件付き） | 上記REPLACE後の未使用の旧汎用経路・重複cache/Mixin/Gradle参照、legacy比較経路 | INTEGRATION.9で実接続/回帰成立後のみ。現段階削除0。専用Golem資産・native/外部patch・安全な元renderer fallbackは別契約なので無断削除しない。旧テストはGit保全、新仕様で旧契約検証を移植。 |

### core接続計画
1. FOUNDATION.1からcommonの独立Java17純粋型（rig/math/mesh/pose/evidence、仮の責務名。実パッケージは作成時SOURCE_MAPに記録）。loader/EF/CE/Minecraft/renderer/thread型をcoreに入れない。
2. capture adapterがraw immutable snapshotを作り、canonical→matching/rank→augmentation→pose/clip→mesh→asset共通rig検証へ。sourceとtargetのaxis/単位境界はFOUNDATION.1–2で明記・identity fixture。source joint nameと対象unique node IDを混同しない。EFのRoot/ID等は接続層契約として分離する。
3. FOUNDATION.8でaction別候補と共通rigをpure validation、9で合成統合。技術不成立は明示失敗、未知/予算はpending。rank/視覚比だけでrejectしない。
4. INTEGRATION.1–7でEF所有patch/adapter・描画・actual guard/CE resolver・admission・authority/sync/lifecycleへ段階接続。nativeパスと新規所有定義は別。一時比較で二重所有不可。INTEGRATION.8–9実機と退行検証後のみ旧経路整理。
5. NeoForge build.gradleのmain/test明示includeを新規型追加と同じコミットで調整、Forge common自動source set。両loader CI＋テスト（VERIFICATION参照）。新規fixtureは合成、第三者資産を共有repoへ保存しない。

### 残存・判定
- PREPAREは実APIの存在・既存回帰と接続計画の固定であり、FOUNDATION以降の実装・実機証明ではない。旧7dの限定Golem実割当とEndersent stretch拒否は改善済み扱いにしない。
- 追加のAPI契約・GPU範囲・common rig pose/mesh実証・OP形状schemaは該当工程で安全に解決。成立しない場合は停止/pending、設計変更が必要なら承認。初期段階では高度IK・ペア接触最適化・既存専用Golem削除をしない。
- 段階境界承認後、FOUNDATION.1のみから開始。[REQUIREMENTS](design/REQUIREMENTS.md)、[RIG](design/RIG.md)と[RETARGETING](design/RETARGETING.md)の該当型・座標節を読む。過去の全JAR、全ソース、全ログの再取得はしない。
