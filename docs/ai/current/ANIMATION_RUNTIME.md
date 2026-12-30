# Posture・アニメーション発動・再生・復帰

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../../../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。現行コードを要約。リンク先は固定ソースであり変更時は最新版を確認する。

## 1. Postureを持てる条件

[PostureExecutionEligibility](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureExecutionEligibility.java#L25-L118) は読み取り専用の事前判定。スタンや再生を試して判定するものではない。

| 判定区分 | 内容 |
| --- | --- |
| 入口除外 | 生存/HP、プレイヤー（Mob経路）、設定/ブラックリスト、CE専有Patch、蜘蛛の処刑契約など |
| Patch | 実Patchが存在し初期化済み |
| Clip | getHitAnimation(NEUTRALIZE) が存在・有効、SHORT/LONGの通常スタンと異なる |
| 骨格 | HumanoidArmature、またはCustomExecuteEntityによる固有実行契約。既定のHumanoid/SpiderArmatureは関節階層も検査 |
| Animator | AnimatorとAnimationPlayerが使用可能 |

SUPPORTED / UNSUPPORTED / PENDING と理由を返す。事前適格性は将来のスタン成功を保証しない。Forge [PostureManager](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/PostureManager.java#L337-L370)、NeoForge [NeoForgePostureServerEvents](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/NeoForgePostureServerEvents.java#L282-L318) のisEligibleから評価。必要時は既存のデータパックNEUTRALIZE fallbackを先に適用。

HUDの表示も別判定。サーバー同期の有効な体幹情報、プレイヤーの表示設定等に依存する。[PostureHudPolicy](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/client/PostureHudPolicy.java)、[ClientPostureStore](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/client/ClientPostureStore.java)。

## 2. ガードブレイク

1. サーバー側で実HP減少を確定した攻撃、パリィ、設定で有効なガードからPostureダメージを算出。[PostureBalance](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureBalance.java) はHP・防具・強靭性に由来するEHP、実HP減少・Impact、設定倍率や抵抗を利用。[PostureEngine](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureEngine.java#L75-L143) は生存・適格性・現在の状態・処刑中等の保護を検査して受理する。
2. Postureが0：二重開始を防いでアイテム使用を停止し、PatchにapplyStun(NEUTRALIZE, 0)を要求。[PostureEngine](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureEngine.java#L145-L208)、[PostureManager](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/PostureManager.java#L421-L435)。
3. 自動人型 [LightweightHumanoidPatch](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/LightweightHumanoidPatch.java#L42-L62) は通常のスタンを拒否し、NEUTRALIZEにEF BIPED_COMMON_NEUTRALIZEDを返す。蜘蛛・Golem・外部Patchは固有の既存経路。
4. スタンが受理され、CEが現在のアニメーションをガードブレイクと認識した場合にのみBROKENを確定。拒否・例外・再生不成立なら回復。実再生を確認したのち行動保護の所有権を発行。
5. 元のアニメーション終了や進行停止を監視し、通常の回復へ。後続処刑や検証された独立外部実行を適切に区別。

## 3. 通常処刑・背後暗殺

| 条件（主要経路、全組合せの保証ではない） | 通常処刑 | 背後暗殺 |
| --- | --- | --- |
| CE動作有効・実行者状態・有効な対象Patch | 必要 | 必要 |
| ガードブレイク中 | 通常入力経路で必要 | 不要 |
| 距離・対象方向 | 必要 | 必要 |
| 背後方向 | 不要 | 必要 |
| 武器・実行Type選択、対象に対する可用性 | 必要 | 必要 |
| ペア位置・地形等の実行時判定 | 必要 | 必要 |

- 共有右クリックを使う場合、[ExecutionInputRouter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/client/ExecutionInputRouter.java#L68-L139) の normal/rear/mouse。通常処刑を優先、暗殺は同一対象の新鮮なサーバー資格応答を利用。EF戦闘モード・スキル/基本攻撃使用可否・入力時の条件を確認し、CE本来のパケットへ渡す。別キー設定ではnative経路を維持。クライアント判定だけでサーバー実行を許可しない。
- CEのisTargetSupported/canExecute/tryExecute/tryAssassinate等を補助するForge [ExecutionRangeMixin](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/mixin/ExecutionRangeMixin.java#L61-L102)。NeoForgeも対応Mixin。[ExecutionRangePolicy](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionRangePolicy.java) で有効範囲、PvP、AABB表面距離、背面方向等を扱う。Forge側 [ExecutionRangeMixin](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/mixin/ExecutionRangeMixin.java#L344-L369) では選択Typeの位置計算・汎用移動制約・Golem固有の許可を検査。
- CEが実行者の武器等に基づくTypeを選択し、Type.executionAnimation()/executedAnimation() を再生する。EFPIは専用Spider/Golem支援、互換性調整を行う。[GolemExecutionSupport](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/golem/GolemExecutionSupport.java)、[SpiderExecutionSupport](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/spider/SpiderExecutionSupport.java)、[SpiderExecutionMixin](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/mixin/SpiderExecutionMixin.java)。3.4.1は任意登録骨格から3動作を自動ランキングする方式ではない。
- CE側の全分岐をEFPI単独のソースで再定義しない。BASEの鉄剣1シナリオの選択観測は全武器・全状態の動作許可ではない。

## 4. 実行開始を確定する方法

Forge [ExecutionTaskRegistrationMixin](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/mixin/ExecutionTaskRegistrationMixin.java) / [ExecutionTaskStartMixin](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/mixin/ExecutionTaskStartMixin.java#L35-L81)（NeoForge同等）を使用。

[ExecutionStartObservation](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionStartObservation.java#L46-L86) がCE元タスクmapの新規登録を観測。元のonStartが正常復帰し、実行者と被害者のplayAnimationSynchronized呼出しが順番どおり両方戻り、登録mapの同一Taskが維持される場合だけ確定する。同一UUIDの存在だけでは新規実行の証明にならない。

確定後、Task記録、被害者の行動保護、Yaw保護、Posture EXECUTINGへ。暗殺はPostureダメージを受けていない対象にも状態を生成できる。[PostureEngine](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureEngine.java#L250-L273)。CE自身による実行タスクはEFPIのPosture適格性や描画許可とは別であり、両者の状態を監視する。

## 5. クライアント表示と同期

- Posture値・broken・EID/UUIDをサーバーから追跡クライアントへ同期。Forge [PostureSyncPacket](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/network/PostureSyncPacket.java)、NeoForge [NeoForgePostureSync](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/network/NeoForgePostureSync.java)。EF/CEの実Animator同期を利用。
- 軽量人型Patchは通常描画を原Modに委ねる。Forge [HumanoidRenderState](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/HumanoidRenderState.java) と [VanillaHumanoidClientCompat](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/VanillaHumanoidClientCompat.java#L43-L49) はクライアントbroken状態、UUID、設定・描画失敗の有無を確認。NeoForge [NeoForgeHumanoidRenderGate](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/neoforge-1.21.1/src/main/java/dev/nire9734/epicfightposture/neoforge/compat/NeoForgeHumanoidRenderGate.java#L34-L45) は所有Patch・Renderer検証状態も確認。
- [ClientExecutionProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/client/ClientExecutionProtection.java) の行動・エフェクト保護はHUD brokenと別のサーバー確認済み状態。Rendererが存在するだけでは再生許可ではない。
- 正常再生中も追加Layer・テクスチャ・描画失敗/復元の扱いが必要。[RETARGETING](RETARGETING.md) 参照。

## 6. 終了と復帰

[PostureEngine](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureEngine.java#L281-L408) の状態は NORMAL / BROKEN / EXECUTING / RECOVERING。確定した実行中は体幹0を維持、追加Postureダメージを保護。CE Taskの有無・同一性と再生の進行を監視する。タスク終了後も非致死の被害者Clipが残る場合の有限待機があり、古いUUIDや停止Clipで永久ロックしない。死亡・除外・離脱等では既存の例外を考慮して状態を解除。復帰した時点で元Renderer・元行動へ戻す。

関連テスト: [PostureExecutionEligibilityTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/PostureExecutionEligibilityTest.java)、[PostureEngineTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/PostureEngineTest.java)、[ExecutionInputPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionInputPolicyTest.java)、[ExecutionRangePolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionRangePolicyTest.java)、[ExecutionStartObservationTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionStartObservationTest.java)。既存の安全処理は [COMBAT_SAFETY](COMBAT_SAFETY.md)。
