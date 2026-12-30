# 自動互換・モデル・身体型・変形・Patch

[全体像](ARCHITECTURE.md) ｜ [開発状況](../HANDOFF.md)

確認基準: 3.4.1基準実装 [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。固定リンクはこの確認時点のソース。変更時は対象HEADの実装を確認する。今回の文書再編にコード変更・再試験なし。

## 全体像

Rendererの種類から対応候補を見つける処理と、実個体にPatchを安全に付ける処理は別。Multipartは身体形状の分類ではなく、独立したEntity/当たり判定の実行契約である。

### 1. 型の検出と準備

| 段階 | 条件・実装 |
| --- | --- |
| Renderer走査 | Forge [HumanoidClientDiscovery](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/HumanoidClientDiscovery.java#L35) の scan。Living renderer、Vanilla HumanoidModel/SpiderModel、拡張backendを区別。外部Patch、除外、候補競合を処理 |
| 拡張backend | [HumanoidBackendRegistry](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/HumanoidBackendRegistry.java)。ModelPart、Lionfish、GeckoLib。身体領域の解析については 後述のモデル取得・身体判定・変形伝達 |
| NeoForge | [NeoForgeRendererDiscoveryClient](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/client/NeoForgeRendererDiscoveryClient.java)、[NeoForgeHumanoidRendererRegistration](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/client/NeoForgeHumanoidRendererRegistration.java) |
| 所有権・登録 | Forge [VanillaHumanoidCompat](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/VanillaHumanoidCompat.java#L79)、[EpicFightPatchOwnership](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/EpicFightPatchOwnership.java)。ネイティブ/外部所有は保護。候補の型登録と実Patchを区別 |
| 個体Patch | Forge [LightweightHumanoidPatch](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/LightweightHumanoidPatch.java) / [LightweightSpiderPatch](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/spider/LightweightSpiderPatch.java)、NeoForge [NeoForgeAutoCompatibility](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/compat/NeoForgeAutoCompatibility.java)。人型ではLivingEntityPatch系の軽量ブリッジを使用。通常AIをEpic FightのMobPatchに置き換えない |

### 2. 専用サーバーと同期

クライアントがモデルを持つためRenderer探索はクライアント側。サーバーへの探索報告は権限2、nonce、環境指紋、分割報告完了、カテゴリ整合などの既存検査が必要。単なる任意クライアントの申告でPatchを許可しない。

- Forge [HumanoidDiscoveryServer](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/HumanoidDiscoveryServer.java)、共通 [RendererDiscoveryReportProcessor](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/RendererDiscoveryReportProcessor.java) / [RendererDiscoveryRuntime](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/RendererDiscoveryRuntime.java)。
- NeoForge [NeoForgeRendererDiscoveryServer](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/discovery/NeoForgeRendererDiscoveryServer.java)。
- Forge [ForgeExistingPatchRefresh](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/ForgeExistingPatchRefresh.java#L109-L178) に既存個体への登録後更新経路がある。現在のproviderからEFPI自身の軽量Patchを取得し、構築/結合・初期化を確認、失敗時は元capability構成を復元。Multipartの早期拒否を自動的に迂回する機能ではない。
- 既存クライアント登録の復旧・再調整も存在する。安全性を損なう一律な再装着は行わない。

### 3. 個体の安全判定（実装済み）

[AutomaticPatchSafety](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/AutomaticPatchSafety.java#L24-L101) は isMultipartEntity/getParts の実装元を調べる。コンストラクタ途中の仮想メソッドがfalseを返す場合もあるため、構造的に独自実装があれば先に拒否する。Forgeの標準PartEntityには親と同じEntityTypeがあるため、型によるPatch factory選択だけでは危険。

| 理由 | 判定 |
| --- | --- |
| NOT_LIVING | 非Livingの子などを先に拒否 |
| STRUCTURAL_MULTIPART | 独自Multipart契約を検出、実行時probeを呼ばず拒否 |
| MISSING_PROBE | 安全確認用probeなし |
| RUNTIME_MULTIPART | 実行時にmultipartと判明 |
| PROBE_FAILED | probe失敗 |
| ALLOWED | この安全判定を通過。別途設定・所有・初期化等が必要 |

呼出し: Forge [VanillaHumanoidCompat](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/VanillaHumanoidCompat.java#L511-L538) の guardedHumanoidFactory/guardedSpiderFactory/canPreparePatch。NeoForge [NeoForgeAutoCompatibility](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/compat/NeoForgeAutoCompatibility.java#L556-L570) の isSafePatchTarget。Forge未許可は null Patchを返すSupplier。

### 4. More Hitboxesの既存例外

[MoreHitboxesMultipartCompatibility](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/MoreHitboxesMultipartCompatibility.java#L38-L43) は任意Modのmarker interfaceと共有Mobクラスへの既知Mixin由来の両メソッドを確認する。markerを実装しない通常Mobに限る限定例外。単なるMod存在、名前一致、実行時falseでは許可しない。真のPart所有Mobは従来どおり拒否する。

### 5. 身体型・取得backend分離とMultipart親安全契約（`feature/body-profile-compatibility`）

- **ARCH / DETECT**: `common` の `compat.profile`（`ModelBackendKind` / `BodyProfileKind` / `CompatClassification` / `BodyProfileContracts` / `BodyProfileDetector` / `HumanoidBodyProfileDetector` / `BodyProfilePipeline`）で、モデル実装方式ごとの `SourceRigSnapshot` 取得と、身体型ごとの認識・骨格Descriptor生成を分離。**実処理経路（`ModelPartHumanoidMeshAdapter.analyseAndBake` / `GeckoResolvedHumanoidRig.resolve` / `LionfishHumanoidMeshAdapter.analyseAndBake`）の 3 箇所すべてを `BodyProfilePipeline.evaluate()` へ直接接続済み（二重解析なし・Forge/NeoForge 双方で自動反映）。** `HumanoidBodyProfileDetector` は既存 3.4.1 の `ConservativeHumanoidSemanticAnalyzer`・`HumanoidSkeletonResolver` を再利用。複数身体型一致時は `rejected:ambiguous_profiles` で保留。`BodyProfilePipeline.uniqueBackend` を Forge `HumanoidBackendRegistry`・NeoForge `NeoForgeBackendSelection` の双方に接続。既存カテゴリ（`VANILLA_HUMANOID` / `EXTENDED_HUMANOID` / `VANILLA_SPIDER`）およびバニラ蜘蛛専用契約を維持。
- **Lionfish到達木取得**: `LionfishSourceRigAdapter.capture` が `model.root()` および `getAllParts()` の祖先走査から到達可能ルートを収集（推測姿勢なし・既存の `reflectedPartNames` 維持）。
- **MULTIPART**: `common` の `MultipartParentPolicy`（`evaluateParent` / `AdmissionMode` / `DamageForwardingGuard`）で以下を契約化。
  - 非Living・外部所有・非アクティブ・非有限の親座標/Part AABB・負/変化した世代・空/重複/自己所有/所有者不一致Part・範囲外オフセット・トポロジ変化を拒否。
  - 連続安定tick（既定 `DEFAULT_MIN_STABLE_TICKS = 2`）を満たすまで `HOLD_STABILIZING`。
  - `AdmissionMode.PRODUCTION`（`generalProdApproved` のみで `ALLOWED_PRODUCTION`、既定 `HOLD_PRODUCTION_DISABLED`）と `AdmissionMode.DIAGNOSTIC`（`-Defpi.diagnosticMultipartParent=true` のみで `ALLOWED_DIAGNOSTIC_ONLY`、既定 `HOLD_DIAGNOSTIC_DISABLED`）を厳格に分離。
  - **実個体観測・診断接続・残存安全性修正（M-01〜M-07 対応）**:
    - `MultipartParentObserver`: `(clientSide, levelGeneration, levelKey, parentUuid)` 単位で **厳密な連続 tick**（`tick == lastTick + 1`）のみ安定カウントを進め、間隔・巻き戻り・トポロジ変化でリセット（M-01/M-02）。
    - `ForgeExistingPatchRefresh.refreshSingle(Mob, Level)`: `resolveReflection()` 初期化済みで Server/Client 双方から呼出可能（M-03/M-06）。`AttributeMap.supplier` が `EpicFightAttributeSupplier` でない場合にのみ **Epic Fight 正規の `new EpicFightAttributeSupplier(previousSupplier)`** でラップし、既存属性値を100%保持しつつ `LivingEntityPatch.onJoinWorld` 等が要求する EF 既定属性を供給（`AttributeMap` 上の `AttributeSupplier` / `Map` フィールドはいずれも単一で official/SRG 両対応）。失敗時（`onConstructed`・capability 挿入・lookup 確認・`onJoinWorld` の全経路）に `CapabilityDispatcher` / `providers` と `AttributeMap.supplier` / 新規 `WEIGHT` インスタンスをアトミックに復元（M-07）。
    - `ForgeMultipartParentBridge`: `-Defpi.diagnosticMultipartParent=true` 限定。`FAILED_ATTACH` と `QUARANTINED` を `(clientSide, levelGeneration, levelKey, parentUuid)` の `TrackKey` で統一（M-05）。装着後の一過性 `HOLD_STABILIZING`（Client `gameTime` 同期ズレ等）は `POST_ATTACH_HOLD` ログのみで恒久隔離せず、終端 `REJECT_*` 異常時のみ `QUARANTINED` へ追加し `LightweightHumanoidPatch.compatibilityEnabled()` を `false` に落として `applyStun` / `getHitAnimation` / `overrideRender` を実停止（OBSERVER エントリは維持し再安定化ループを防止、M-04R）。**本番既定は無変更で `STRUCTURAL_MULTIPART` を拒否。**
  - **Forge 1.20.1 実機診断結果（`-PefpiDiagnosticMultipart=true`, `forge-diag-mp-20261230-101348-151`）**:
    - **`epicfight:weight` 欠落の原因と解消**: `EpicFightAttributes.entityAttributeModificationEvent` はバニラ対象のみ追加し、他 MOD Mob は `MixinLivingEntity` コンストラクタ時点で Patch 済みの場合のみ `EpicFightAttributeSupplier` でラップされる。構築時に拒否されていた `cataclysm:netherite_monstrosity` は同ラップが未実行だったため `onJoinWorld` で欠落していた。上記正規ラッパー適用により解消。
    - **両側実 Patch 装着・動作選択成立**: `cataclysm:netherite_monstrosity` で Client（tick 119）・Server（tick 118）双方に `LightweightHumanoidPatch` と `SpecialStateLionfishRenderer` が実装着。`inventory.json` で `result=native_pair_captured`、`executionTarget=true`、`assassinationEligible=false`（`ignis`/`maledictus`/`scylla` と同様のボス規則）、`guard_break=selected_sampled`（121フレーム）・`execution=selected_sampled`（321フレーム）・`assassination=diagnostic_selected_sampled`（337フレーム）を確認。既存9体の結果も維持。
    - **一過性 HOLD と終了時隔離の実観測**: Client tick 139 で `POST_ATTACH_HOLD`（`owner=OWNED`, `partOffset=(0.00, 3.65, 1.65) d=4.01`, `decision=HOLD_STABILIZING`）を恒久隔離せず維持。シャットダウン時 Server tick 340 で `EntityPatchProvider.clear()` に伴う `owner=MISSING` を検知し、`REJECT_EXTERNAL_OWNER` で `QUARANTINED` へ安全停止。子 Part `Netherite_Monstrosity_Part` は `NOT_LIVING allowed=false` で拒否継続。
    - **座標注記**: `bind Head` `(0.0, 4.152, -1.082)` はモデル空間、`headPart` `partOffset` `(0.00, 3.65, 1.65)`（Client 装着時 `(-0.08, 3.65, 1.65)`）は entity yaw 未正規化のワールド空間値のため、直接差分を真の離隔距離とは扱わない。実戦での被弾・1.5倍転送・無敵・Posture バー・専用 Server・NeoForge 実 Client 検証は未実施。
  - **重複ダメージ監査結果（実経路）**: `Netherite_Monstrosity_Part` は非Livingの `PartEntity` であり Forge `LivingAttackEvent`/`LivingDamageEvent` が発火しない。`hurt` は同一 `DamageSource` 参照を `1.5f` 倍して `parent.attackEntityFromPart` → `parent.hurt`（親1回のみ）へ転送し、`CommonEvents.onLivingDamage` / `PostureManager.flushPreviousDamage` は親の実際のHP差分を処理する。そのため **現行 `CommonEvents` / `PostureManager` 経路では Part 転送による重複 Posture 計算は発生せず、`DamageForwardingGuard` の本番強制接続は行っていない。**
  - **ModelPart 取得範囲の明記**: 現在の `ModelPartSourceRigAdapter` は `HierarchicalModel` の公開 `root()` を対象とする。非 `HierarchicalModel` の無制限 reflection や推測姿勢補完は行わない。
  - **評価段階の区別**: アニメーション資産の取得成功（例: `minecraft:spider` 暗殺の診断用 Accessor 取得）は、実機能の対応適格性・実戦再生の成立を意味しない。
  - NeoForge `build.gradle` の明示 source/test set へ追加済み。**一般本番許可は未実施・別承認。**

## Netherite Monstrosityの現在地（観測）

Cataclysm 3.31 / Forge。拡張人型、Descriptor、Mesh、Renderer、型登録が成立。親個体の STRUCTURAL_MULTIPART、子の NOT_LIVING で停止。人型判定の不足ではない。隔離ガードブレイク121フレームで描画を取得し、ユーザーは身体構造の破綻なしと判断（自然さの改善は別）。

親自身の native head更新経路はEFの描画関節と同一ではない。子の被ダメージを1.5倍して親へ転送する元契約を観測した。ID確定直後にAABBが未初期化、後続tickで両側一致。診断Head変位最大3.287 blockはモデル空間の値であり、実Partとの離隔ではない。


Multipartの新規許可は未成立。今後の条件は [ROADMAP](ROADMAP.md)、実測値と再現手順は [DEVELOPMENT](DEVELOPMENT.md) を参照。実測原文: [Multipart調査](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/MULTIPART.md)。実装テスト入口: [AutomaticPatchSafetyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/AutomaticPatchSafetyTest.java)、[AutomaticPatchPreparationPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/AutomaticPatchPreparationPolicyTest.java)、[RendererDiscoveryReportProcessorTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/RendererDiscoveryReportProcessorTest.java)。コード上の登録後更新・初期化と実機成功は区別し、専用server/NeoForge Clientは別検証する。

## モデル取得・身体判定・変形伝達

### 現在の方式

3.4.1は人型という構造的前提を利用し、対象Mobの形状・部位にEF BIPED骨格を合わせて、既存アニメーションを動かす。4.0.0で研究した完全汎用の参照骨格Fit・自動候補探索は本番に組み込まれていない。ネイティブEFのEnderman、Iron Golem等は別の既存契約を持つ。

| 工程 | 現行処理 |
| --- | --- |
| 元モデル | [ModelPartSourceRigAdapter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartSourceRigAdapter.java)、[LionfishSourceRigAdapter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LionfishSourceRigAdapter.java)、[GeckoSourceRigAdapter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/GeckoSourceRigAdapter.java) が元階層とBind・位置/幾何を共通のSourceRigSnapshotへ。LionfishはboxNameが空ならフィールド名を補助。Geckoではbaked geometry・実個体の準備を使う |
| 身体認識 | [ConservativeHumanoidSemanticAnalyzer](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/ConservativeHumanoidSemanticAnalyzer.java#L85) が名称、経路、主要分岐、形状を使って対応を付ける。明確な人型アンカーを要求し曖昧な構造を保留 |
| 幾何補助 | [HumanoidGeometryInference](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidGeometryInference.java) のown/subtree境界、軸端・遠位中心等で部位を推定。[SourceNodeHeuristics](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/SourceNodeHeuristics.java) の付属物候補情報を利用 |
| 骨格Descriptor | [HumanoidSkeletonResolver](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidSkeletonResolver.java#L34)。実Sourceと推定/仮想関節を区別。collapsed jointを回復、途中関節を補う、階層・左右・長さを検査 |
| EF用Armature | [HumanoidArmatureFactory](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/runtime/epicfight/HumanoidArmatureFactory.java#L28-L60)。BIPEDの名前・ID・階層・モデル空間軸を保持し、対象のDescriptor位置へPivotを移す。親相対Bindとinverse Bindを再生成 |
| メッシュ | [ModelPartHumanoidMeshAdapter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartHumanoidMeshAdapter.java)、[LionfishHumanoidMeshAdapter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LionfishHumanoidMeshAdapter.java)、[GeckoHumanoidMeshAdapter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/GeckoHumanoidMeshAdapter.java)。元形状・UV等をEF用Meshへ変換 |
| Weight | [HumanoidSkinWeightResolver](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/HumanoidSkinWeightResolver.java#L83)。nearestSemanticOwnerで祖先の対応を継承、明示的に分かれた部位は主に剛体、共有部位は位置に応じて関節間を補間。胴体もRoot/Chest間の処理を持つ |
| 分割 | [SkinningSubdivision](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/SkinningSubdivision.java)。Weightが異なる境界の面を細分化して変形を表現 |
| 補助部位 | [SecondaryDeformationPolicy](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/SecondaryDeformationPolicy.java) の剛体・分節・変形判断。元部位の相対関係を維持する |

身体認識結果が正しくても、関節位置・回転基底・Weight・共有メッシュの境界・装飾の追従は別問題。逆に変形品質の悪さだけで認識が誤っていると決めつけない。

### 装飾、装備、状態依存の描画

- [ModelPartAlternateGeometry](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartAlternateGeometry.java): 交差腕などの代替形状を永続Meshから除外する限定処理。単なるAABB重複による一律除外ではない。
- [ModelPartAttachmentPlan](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartAttachmentPlan.java)、[GeckoAttachmentCore](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/GeckoAttachmentCore.java)、Forge [ModelPartDynamicAttachmentRenderer](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartDynamicAttachmentRenderer.java): 装飾/武器等の別描画経路。
- Forge [SourceModelPreparation](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/SourceModelPreparation.java)、[LivingRenderLayerBridge](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LivingRenderLayerBridge.java)、共通 [LayerPoseOverrideContext](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LayerPoseOverrideContext.java): 元の状態・装備Layerと姿勢を扱う。通常状態へ復元。
- 特別描画中の元モデルとアニメーションアセットの全Layer時系列一致はBASEで未検証。


関連テスト: [ConservativeHumanoidSemanticAnalyzerTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/rig/ConservativeHumanoidSemanticAnalyzerTest.java)、[HumanoidGeometryInferenceTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidGeometryInferenceTest.java)、[HumanoidSkeletonResolverTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidSkeletonResolverTest.java)、[HumanoidSkinWeightResolverTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/HumanoidSkinWeightResolverTest.java)。実験の完走やBind一致のみではアニメーション中の自然さを保証しない。
