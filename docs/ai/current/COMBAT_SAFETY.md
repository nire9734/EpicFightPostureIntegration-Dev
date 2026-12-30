# 戦闘中の行動抑制・ダメージ・復帰の安全契約

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../../../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。現行コードを要約。リンク先は固定ソースであり変更時は最新版を確認する。

## 要点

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
- 起動失敗・状態の消失・再生終了は有限監視と回復へ。[ANIMATION_RUNTIME](ANIMATION_RUNTIME.md) 参照。CI・ログ・実際のHP/エフェクト・描画時系列を区別。

### 4. Multipart固有で追加検証が必要なもの

現行の保護は主に親LivingEntity/Mobの個体同一性と攻撃元に基づく。独立した子Partの当たり判定・位置同期・ダメージ転送や、Part自身が由来となる独自効果を全て扱えると確認したわけではない。

- 保護中も元の必要なPart更新と独自状態遷移が実行されるか。
- EF描画と各Partの当たり判定が同じワールド座標・時刻で整合するか。
- 子から親への転送、倍率、弱点、無敵、ダメージイベント、体幹が重複せず維持されるか。
- Guard、通常処刑、暗殺、終了・中断・死亡・再追跡・リロードで検証。

既存拒否を削除する前に契約を検証する。詳細は [COMPATIBILITY](COMPATIBILITY.md) と [MULTIPART](../MULTIPART.md)。

関連テスト: [ExecutionVictimDamagePolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionVictimDamagePolicyTest.java)、[ExecutionVictimWindowTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionVictimWindowTest.java)、[ExecutionNativeAiScopeTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionNativeAiScopeTest.java)、[ExecutionGoalStartPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionGoalStartPolicyTest.java)、[ExecutionVelocityPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionVelocityPolicyTest.java)、[ExecutionDefenseAuthorizationTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionDefenseAuthorizationTest.java)、[ExecutionYawLeaseTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/ExecutionYawLeaseTest.java)。今回の文書化では新規テスト実行なし。
