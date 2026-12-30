# モデル取得・身体判定・変形伝達

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../../../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。本文はこの時点の実装とBASE/MULTIPARTの実測を整理したもの。実装・診断・未検証・提案を区別する。リンクは確認時の固定ソースで、変更時は最新HEADの該当メソッドも読む。

## 現在の方式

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

## 装飾、装備、状態依存の描画

- [ModelPartAlternateGeometry](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartAlternateGeometry.java): 交差腕などの代替形状を永続Meshから除外する限定処理。単なるAABB重複による一律除外ではない。
- [ModelPartAttachmentPlan](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartAttachmentPlan.java)、[GeckoAttachmentCore](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/GeckoAttachmentCore.java)、Forge [ModelPartDynamicAttachmentRenderer](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/ModelPartDynamicAttachmentRenderer.java): 装飾/武器等の別描画経路。
- Forge [SourceModelPreparation](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/SourceModelPreparation.java)、[LivingRenderLayerBridge](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/forge-1.20.1/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LivingRenderLayerBridge.java)、共通 [LayerPoseOverrideContext](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/LayerPoseOverrideContext.java): 元の状態・装備Layerと姿勢を扱う。通常状態へ復元。
- 特別描画中の元モデルとアニメーションアセットの全Layer時系列一致はBASEで未検証。

## 改善の優先順位（計画）

- DETECT: 既存の名前＋階層＋形状の強みを活かして、未対応の人型を拾う。独立器官・武器・装甲・可視切替を誤認しない。旧陽性と負例を維持。
- RETARGET: Coral Golemを代表例に現行の対応を固定した試験を行い、Pivot・局所軸・Weight・従属部位を独立に比較。自然なEnderman/GolemやCataclysm既存例を退行させない。
- SELECT: 複数参照骨格の評価・選択は将来。現行のEF/CE登録済み動作および既存ネイティブ契約を保持。
- QUALITY: 高度な連続メッシュ・接地・IK・ペア調整は別判断。重大な身体分離は単なる品質延期ではなく安全性評価と分ける。

4.0.0の比較・Capture/Replay・動的計測の研究資産は診断に活用する。一律Weight補正やATTACH試験を無条件で移植しない。

## 検証入口

[BASE_341](../BASE_341.md) の10体・実クリップと数値。3.4.1の実Armature/Meshを基準にする。4.0.0の方式Bとの数値は異なる表現のため直接の合否基準にしない。

関連テスト: [ConservativeHumanoidSemanticAnalyzerTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/rig/ConservativeHumanoidSemanticAnalyzerTest.java)、[HumanoidGeometryInferenceTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidGeometryInferenceTest.java)、[HumanoidSkeletonResolverTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidSkeletonResolverTest.java)、[HumanoidSkinWeightResolverTest](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60/common/src/test/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/HumanoidSkinWeightResolverTest.java)。実験の完走やBind一致のみではアニメーション中の自然さを保証しない。
