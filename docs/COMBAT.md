# Posture・アニメーション実行・戦闘安全

[全体像](ARCHITECTURE.md) ｜ [開発状況](../HANDOFF.md)

確認基準: 3.4.1基準実装 [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。固定リンクはこの確認時点のソース。変更時は対象HEADの実装を確認する。今回の文書再編にコード変更・再試験なし。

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
- 正常再生中も追加Layer・テクスチャ・描画失敗/復元の扱いが必要。[COMPATIBILITY](COMPATIBILITY.md) 参照。

## 6. 終了と復帰

[PostureEngine](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureEngine.java#L281-L408) の状態は NORMAL / BROKEN / EXECUTING / RECOVERING。確定した実行中は体幹0を維持、追加Postureダメージを保護。CE Taskの有無・同一性と再生の進行を監視する。タスク終了後も非致死の被害者Clipが残る場合の有限待機があり、古いUUIDや停止Clipで永久ロックしない。死亡・除外・離脱等では既存の例外を考慮して状態を解除。復帰した時点で元Renderer・元行動へ戻す。

関連テスト: [PostureExecutionEligibilityTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/PostureExecutionEligibilityTest.java)、[PostureEngineTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/PostureEngineTest.java)、[ExecutionInputPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionInputPolicyTest.java)、[ExecutionRangePolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionRangePolicyTest.java)、[ExecutionStartObservationTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionStartObservationTest.java)。既存の安全処理は下記。

## 戦闘中の行動抑制・ダメージ・復帰の安全契約

### 要点

元MobのAIは通常時も特別動作中も全面停止しない。既存の軽量Patch・CEのタスク所有権を基準に、必要な攻撃、移動、エフェクトを選択的に抑制する。Multipart対応を追加しても、この仕組みを原則再利用する。

### 1. 保護の発行・失効

[ExecutionVictimProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionVictimProtection.java#L119-L145) のguardBreakConfirmedはサーバースレッド、生存、対象、世代、確定したPostureの所有・再生証拠を確認してLeaseを作る。処刑用LeaseはCE実行開始の確定時に発行。[ExecutionVictimProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionVictimProtection.java#L215-L268)。切替はサーバースレッドで原子的に行い、ガードブレイクから処刑への移行で不必要に保護を解除しない。

active()は対象同一性、Level、世代、Task同一性、期限、再生継続等を再検証し、条件が失われれば解除。[ExecutionVictimProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionVictimProtection.java#L279-L318)。[GuardBreakControlWindow](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/GuardBreakControlWindow.java) / [ExecutionVictimWindow](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionVictimWindow.java) の有限窓を用い、離脱や失敗時の保護残留を防ぐ。クライアントは別のサーバー保護通知を利用。

### 2. 抑制対象と限界

| 対象 | 実装と境界 |
| --- | --- |
| 標準AI | Forge [ExecutionVictimAiMixin](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/mixin/ExecutionVictimAiMixin.java) / NeoForge同等。Mob.serverAiStepの選択された呼出しをフック |
| 移動 | Navigation、MoveControl、JumpControlを抑制、AI入力をクリア。全位置更新のキャンセルではない |
| 近接・遠距離Goal | [ExecutionVictimProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionVictimProtection.java#L377-L459)。標準攻撃Goalを抑制、登録済み限定カスタム規則で新規開始を拒否。未知のカスタムGoalの状態管理を一律停止しない |
| 攻撃ダメージ | [ExecutionVictimProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionVictimProtection.java#L354-L375)。攻撃元LivingEntity、必要時はProjectile ownerを特定して保護中の元Mob攻撃を遮断。正確に確認したCE strike等の契約を保持 |
| 飛翔体 | [ExecutionVictimProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionVictimProtection.java#L467-L477)。所有者・既知攻撃Goal・生成経路を確認。ロード済みや未知の独自phaseは一律キャンセルしない |
| 独自加速、衝撃 | [ExecutionIndependentActions](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionIndependentActions.java#L21-L85)。当該Mobのtickに限定したorigin確認で新たな自己加速等を抑制。重力・減衰・CEの移動を一律削除しない |
| 音、パーティクル、生成、騎乗、テレポート | [ExecutionIndependentActions](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionIndependentActions.java) の各origin/policy。発生源と相互作用を確認して対象を限定。他Mobや正規CEイベントを誤抑制しない |
| Yaw・位置 | [ExecutionYawProtection](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionYawProtection.java)、[ExecutionRideSafety](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionRideSafety.java)、ExecutionRange系。既存パッチ・CEペア位置決め・固有配置を尊重 |

保護の適用は実行時Leaseと呼出し元の証拠に依存する。あらゆる未知Modのカスタム攻撃・固有効果を完全遮断する保証ではない。元Mobのtick、状態遷移、Part更新を丸ごと停止して解決しない。

### 3. 処刑ダメージ・体幹状態の保護

- [ExecutionDamageTracker](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionDamageTracker.java) はnative CE/EF strike呼出し・hurt・HP/イベントの観測を関連付ける。
- [ExecutionNativeDefenseAdapter](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionNativeDefenseAdapter.java) と [ExecutionDefenseAuthorization](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/ExecutionDefenseAuthorization.java) は確認済み処刑のnative呼出し・由来・契約に応じた限定的防御判断。任意の攻撃を強制的に通さない。元の外部Mod防御・ダメージ契約を尊重する。
- [PostureEngine](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/PostureEngine.java#L75-L99) は確定したEXECUTING、実行中CE task、確認された独立実行等で追加Postureダメージを防止。処刑中に再び体幹0からガードブレイクさせない。
- 起動失敗・状態の消失・再生終了は有限監視と回復へ。上記「終了と復帰」参照。CI・ログ・実際のHP/エフェクト・描画時系列を区別。

### 4. Multipart固有で追加検証が必要なもの

現行の保護は主に親LivingEntity/Mobの個体同一性と攻撃元に基づく。独立した子Partの当たり判定・位置同期・ダメージ転送や、Part自身が由来となる独自効果を全て扱えると確認したわけではない。

- 保護中も元の必要なPart更新と独自状態遷移が実行されるか。
- EF描画と各Partの当たり判定が同じワールド座標・時刻で整合するか。
- 子から親への転送、倍率、弱点、無敵、ダメージイベント、体幹が重複せず維持されるか。
- Guard、通常処刑、暗殺、終了・中断・死亡・再追跡・リロードで検証。

既存拒否を削除する前に契約を検証する。詳細は [COMPATIBILITY](COMPATIBILITY.md) と [MULTIPART](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/MULTIPART.md)。

関連テスト: [ExecutionVictimDamagePolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionVictimDamagePolicyTest.java)、[ExecutionVictimWindowTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionVictimWindowTest.java)、[ExecutionNativeAiScopeTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionNativeAiScopeTest.java)、[ExecutionGoalStartPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionGoalStartPolicyTest.java)、[ExecutionVelocityPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionVelocityPolicyTest.java)、[ExecutionDefenseAuthorizationTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionDefenseAuthorizationTest.java)、[ExecutionYawLeaseTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionYawLeaseTest.java)。今回の文書化では新規テスト実行なし。
