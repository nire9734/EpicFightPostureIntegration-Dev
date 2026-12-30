# 自動互換・Patch・Multipart

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../../../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。本文はこの時点の実装とBASE/MULTIPARTの実測を整理したもの。実装・診断・未検証・提案を区別する。リンクは確認時の固定ソースで、変更時は最新HEADの該当メソッドも読む。

## 全体像

Rendererの種類から対応候補を見つける処理と、実個体にPatchを安全に付ける処理は別。Multipartは身体形状の分類ではなく、独立したEntity/当たり判定の実行契約である。

### 1. 型の検出と準備

| 段階 | 条件・実装 |
| --- | --- |
| Renderer走査 | Forge [HumanoidClientDiscovery](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/HumanoidClientDiscovery.java#L35) の scan。Living renderer、Vanilla HumanoidModel/SpiderModel、拡張backendを区別。外部Patch、除外、候補競合を処理 |
| 拡張backend | [HumanoidBackendRegistry](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/HumanoidBackendRegistry.java)。ModelPart、Lionfish、GeckoLib。身体領域の解析については [RETARGETING](RETARGETING.md) |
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

## Netherite Monstrosityの現在地（観測）

Cataclysm 3.31 / Forge。拡張人型、Descriptor、Mesh、Renderer、型登録が成立。親個体の STRUCTURAL_MULTIPART、子の NOT_LIVING で停止。人型判定の不足ではない。隔離ガードブレイク121フレームで描画を取得し、ユーザーは身体構造の破綻なしと判断（自然さの改善は別）。

親自身の native head更新経路はEFの描画関節と同一ではない。子の被ダメージを1.5倍して親へ転送する元契約を観測した。ID確定直後にAABBが未初期化、後続tickで両側一致。診断Head変位最大3.287 blockはモデル空間の値であり、実Partとの離隔ではない。

## MULTIPART の次の設計候補（未実装・未承認のゲーム内許可）

1. 早期factoryの子拒否・外部所有保護は維持する。
2. 生成後に親子の個体ID/UUID・Level・所有・有限AABB・初期化/追加消滅を観測し、必要な場合に既存の安全な登録後経路を評価する。
3. 部位の意味・native Part更新責務・描画関節との対応を根拠付きで確定。再生時にnative Partと見た目が一致する、または安全なサーバー権威の連動が可能か検証する。
4. Guard/Execution/Assassinationを独立評価。元の弱点倍率・ダメージ転送・重複禁止・部位同期・復帰を維持する。[COMBAT_SAFETY](COMBAT_SAFETY.md) の既存抑制を再利用。
5. 不明な構造は保留。Mob ID固定許可や一律なPart位置上書きは避ける。必要に応じ共通契約＋loader/provider差分を設計。

実測詳細・再現: [MULTIPART](../MULTIPART.md)。実装テスト入口: [AutomaticPatchSafetyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/AutomaticPatchSafetyTest.java)、[AutomaticPatchPreparationPolicyTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/AutomaticPatchPreparationPolicyTest.java)、[RendererDiscoveryReportProcessorTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/RendererDiscoveryReportProcessorTest.java)。コード上の登録後更新・初期化と実機成功は区別し、専用server/NeoForge Clientは別検証する。
