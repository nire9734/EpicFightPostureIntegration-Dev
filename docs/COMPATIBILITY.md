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
  - **実個体観測・診断接続・安全性修正（M-01〜M-08 対応）**:
    - `MultipartParentObserver`: `(clientSide, levelGeneration, levelKey, parentUuid)` 単位で **厳密な連続 tick**（`tick == lastTick + 1`）のみ安定カウントを進め、間隔・巻き戻り・トポロジ変化でリセット（M-01/M-02）。
    - `ForgeExistingPatchRefresh.refreshSingle(Mob, Level)`: `resolveReflection()` 初期化済みで Server/Client 双方から呼出可能（M-03/M-06）。`AttributeMap.supplier` が `EpicFightAttributeSupplier` でない場合にのみ **Epic Fight 正規の `new EpicFightAttributeSupplier(previousSupplier)`** でラップ（`AttributeMap` の `AttributeSupplier` / `Map` / `Set` はいずれも単一で official/SRG 両対応）。`LivingEntityPatch.onConstructed` / `onJoinWorld` バイトコード確認済み（`EntityPatch.onConstructed` は `this.original` のみ、`HurtableEntityPatch` は未オーバーライド、`LivingEntityPatch.onConstructed` は候補 Patch の `armature`/`animator` のみ、`LivingEntityPatch.onJoinWorld` は `WEIGHT` が `0` の時のみ `attributes` 挿入・`baseValue` 更新・`dirtyAttributes` 追加を行う。`createSyncedEntityData` は `MixinLivingEntity.epicfight$defineSynchedData` により無条件定義）。全失敗経路で `AttributeSnapshot.restore` が `supplier`・`WEIGHT` インスタンス/基底値・`dirtyAttributes` を非破壊に復元し、他属性・Modifier を保護（M-07R、`ForgeExistingPatchRefreshTest` 3件で意図的失敗復元を検証済み）。
    - `ForgeMultipartParentBridge`: `-Defpi.diagnosticMultipartParent=true` 限定。対象は `LightweightHumanoidPatch` のみ（`VanillaHumanoidCompat.isRegisteredSpider` は拒否し蜘蛛型 multipart 拡張なし）。`FAILED_ATTACH` / `QUARANTINED` を `TrackKey` で統一（M-05）。一過性 `HOLD_STABILIZING` は `POST_ATTACH_HOLD` ログのみで維持し、終端 `REJECT_*` 時のみ `QUARANTINED` 追加＋`quarantineCleanup` で既存機構（Server: `PostureManager.forgetState(mob, true)`・`PostureSyncEvents.removeNow(mob)`・`ExecutionVictimProtection.onLeave(mob)`、Client: `ClientPostureStore.remove`・`ClientExecutionProtection.receive(..., false)`、両側: `animator.stopPlaying(Animations.BIPED_COMMON_NEUTRALIZED)`）を呼び出し、`PostureManager.isBlacklisted` と `LightweightHumanoidPatch.compatibilityEnabled()` を `false` 化して実停止（M-04R2）。Server 動的装着直後に `PostureSyncEvents.syncInitialNow(mob)` で pristine HUD を即時同期（M-08）。**本番既定は無変更で `STRUCTURAL_MULTIPART` を拒否。**
  - **汎用処刑配置（M-09）・汎用 Part-関節バインダ（M-10〜M-12）・診断限定 Part 追従**:
    - `ExecutionRange.usesDiagnosticMultipartPlacement`: `-Defpi.diagnosticMultipartParent=true` 限定に加え、fail-closed な `diagnosticMultipartAdmitted` 述語を `ForgeMultipartParentBridge.isDiagnosticExecutionPlacementAllowed` へ接続（M-09）。`ADMITTED` かつ非 `QUARANTINED`・`OWNED`・`LightweightHumanoidPatch` 個体のみ許可し、既存対応 Multipart や他 MOD 所有 Patch への誤適用を遮断。地形・衝突（対象自身含む）・移動上限 `8.0` は維持。本番既定は無変更。
    - `MultipartJointBinder`: Mob ID・Part 名・固定倍率・固定関節フォールバックを持たない純幾何バインダ。任意 `meshOwnerHints` との不一致時は `unmapped` 保留（M-10）。全 3×3 回転行列の直交性・行列式 `≈ +1` 検証（`ORTHO_EPSILON=5.0E-3`: EF 実 `BIPED` `Tool_R`/`Tool_L` の float32 丸め `0.9988` を許容しつつ拡大縮小・せん断・反転・退化を拒否）、重複関節 ID の両メソッド拒否、`(partEntityId, instanceToken)` による同一 ID 再生成検知、`skeletonGeneration` 検証を実装（M-11）。`MultipartJointBinderTest` は M-12 に従い同語反復ダメージテストを廃し、上記全不変条件を検証する合成 5 テストへ置換。
    - 診断限定 Part 追従（M-13〜M-16 対応）: `-Defpi.diagnosticMultipartFollow=true`（かつ `-Defpi.diagnosticMultipartParent=true`）限定。
      - **M-13（native 復帰契約）**: 特殊状態開始時の古いワールド座標保存・復元を廃止。終了・中断・死亡・隔離・再生成時は追従停止のみで元 MOD の最新 native `tick()` 結果を優先。
      - **M-14（根拠区分明示）**: Server 側は client `SkinnedMesh` の所有権ヒントを持たないため、自動バインド時に `evidence=PROXIMITY_ONLY_DIAGNOSTIC` を明示ログ（意味的/メッシュ証明と誤認させない）。
      - **M-15（中立基準姿勢確認）**: `|xRot| <= 5°`・`|wrapDegrees(yHeadRot - yBodyRot)| <= 10°`・水平速度² `<= 0.01` かつ Part の entity-local オフセットが 2 連続 tick（`drift <= 0.15m`）安定した後にのみ Bind 姿勢と対応付け。
      - **M-16（ライフサイクル・厳密識別・原子的復元）**: `identityHashCode` 依存を廃止し `WeakHashMap` + `AtomicLong` による衝突なし単調増加トークン（`tokenOf`）へ置換。複数 Part 更新途中の例外時は同 tick で既に変更した Part のみを直前座標へ原子的ロールバックして停止。M-09 の `ADMITTED_ENTITIES` も `WeakReference<Mob>` で実体一致・生存・未削除を再検証。
    - **ARCH / DETECT 改善**: `ModelPartSourceRigAdapter.captureRoot(ModelPart, SkeletonKey)` を抽出（`ModelPartHumanoidClientCompat` は非 `HierarchicalModel` の安全な共通 Root 取得契約が未確定のため現状 `HierarchicalModel` 限定を維持し、推測 reflection は未導入）。`LionfishSourceRigAdapter` の非有限値・循環親・共有子・null・空名フォールバック・分離ルートを `LionfishSourceRigAdapterTest` 4 件で検証済み（`forge-1.20.1/build.gradle` に `testImplementation` 追加）。
  - **Forge 1.20.1 実戦検証プローブ結果（`-PefpiCombatProbe=true`, `forge-combat-mp-20261230-111228-403`）**:
    - **中立バインド & post-tick 追従**: Server/Client とも `FOLLOW BOUND (evidence=PROXIMITY_ONLY_DIAGNOSTIC) mapped=1 unmapped=0 neutralTicks=2`。`GUARD_BREAK_10`（Server/Client）・`GUARD_BREAK_25`（Server）・`EXECUTION_30`（Server/Client）すべて **`dist=0.758m`**。終了後は古い座標復元なく死亡時 `partOffset=(0.04, 3.65, -1.80) d=4.07` で native `setHeadPart()` 復帰を確認。
    - **通常処刑（M-09 実体照合）・同期・復帰**: `diagPlacement=true`, `tryExecuteStarted=true`, `execDurationTicks=128`, `execEndedCleanly=true`。M-08 初期 HUD `48.44/48.44`、`1.644` 比率（1.5 倍転送・装甲含む）、`getAttackState()==4` ブロック、`canAssassinate=false`/`tryAssassinate=false`、死亡復帰 `POST_DEATH prot=false posture=null`・`clientClearedAfterDeath=true`。
    - **未検証・制約**: `playerAttack(25.0f)` 2 tick 間隔 × 100 回は Cataclysm `dpsCap=20.0` で自然体幹枯渇未達（`41.68/48.44`、`debugBreak` フォールバック）。ローカル実 multipart MOD は Cataclysm 3.31 のみのため、他実 MOD 検証には別 MOD 導入が必要（例: Ice and Fire / Bosses of Mass Destruction / Twilight Forest 等の 1.20.1 対応版で多 Part・非人型・別倍率転送を確認。合成テストとは区別）。処刑途中の異常隔離、途中参加/再接続/Chunk 再読込、専用 Server、NeoForge 実機、固定 HEAD 両 loader FULL CI は未実施。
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
