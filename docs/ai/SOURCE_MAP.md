# ソース索引 — 4.0.0移行
新規基盤は未実装。以下は3.5.0固定比較元への探索入口（旧索引基準c14a304f、CLEANUP.2以前の削除済みクラス名も含むため存在を前提にしない）。PREPARE.3で変更対象・実存パス・テストを確認して台帳化し、以後新規パスは確認できた時点で追加。
## 7dの入口ボトルネック（旧HANDOFF §3gで確認）
- commonの `compat/humanoid/runtime/epicfight/HumanoidArmatureFactory.java` はBIPED基準の命名/階層/軸、`HumanoidSkeletonResolver` / `ConservativeHumanoidSemanticAnalyzer` は人型アンカー要求。
- `RendererDiscoveryRuntime.Kind` はVANILLA_HUMANOID/EXTENDED_HUMANOID/VANILLA_SPIDER。入口: `HumanoidClientDiscovery` / `NeoForgeSourceModelPreparation` / 各backend、`SourceRigSnapshot`、renderer/所有権/専用server report。実パス/呼出しを変更前に確認。
- 実選択: RuntimeAnimationRegistry / NativeActionCoverage、両loader CE resolver Wrap、既存GolemAnimations / GolemExecutionSupport。CE `isTargetSupported` はCustomExecuteEntity以外HumanoidArmature型要求（調査済み版）。後続呼出し契約を確認。
- 詳細な旧調査: [固定HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/HANDOFF.md) §3a–g。実装時に全履歴を読み直さない。
## 新規責務と設計索引（型/パス未確定）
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
