# CLEANUP.1 — 実機効果の限定監査（2026-12-27 JST）

固定コード: `undefined`。ユーザー方針: 大規模追加開発を避け、現行MIN.3を維持し、実際に有益な機能に絞る。コード変更なし。以下は今回の限定調査であり、全参照監査・削除承認ではない。

## 実測根拠
手元の14ログ（latest(20261226-105108)〜latest(20261226-155852)、存在するファイル14本）を診断接頭辞だけ抽出。過去の各ビルドの観測で、最新MIN.3の実機証明ではない。ログ本体は保存しない。
- 43 distinct MOTION START task。RUNTIME-TERRAIN 42 unique records: NATIVE_SCOPE 42、NATIVE/ALTERNATIVE/REJECTED 0。Dawn Day light_greatsword 40件、CE sword 2件。残りCE dagger 1 taskはこのterrainログなし。
- RUNTIME-PAIR prefix 0（executor draw sampled / matched live pair / draw confirmed 各0）。RUNTIME-ROOT EXECUTOR 165, VICTIM 357。診断は間引きなのでフレーム率ではない。
- GUARD-RETARGET draw confirmed 19、PAIR-RETARGET draw confirmed 15、RUNTIME-CONTACT draw confirmed 63（複数過去方式合算）、HEADING 8。RUNTIME-ELIGIBILITY supported=true 30件、9 Mob種。これはstock witness判定であり汎用アニメ割当の証明ではない。

## 重点機能
| 機能 | ソース上の到達性・発動制約 | 実機・判断 |
| --- | --- | --- |
| RUNTIME.4 ペア表示補正 | ClientGuardBreakRetarget.render L239–248 → ClientPairVisualCorrection.observe/apply。登録exact CE ExecutionAttackAnimation、標準biped source、単一collider、preDelay/contact間だけ、通常rendererの同tick・同partialのexecutor描画済snapshot、UUID/ID/clip/digest一致、target frame、近接・一意anchor、水平のみ。RuntimePairCorrection MAX_SHIFT=.025、最小error .012、最大error .18、元距離 .20未満。 | executor snapshotの記録すら0。実機効果未確認。ペアretargetとは別機能。さらにapplyが別Poseを返すとpairedFit=trueとなりClientRuntimeContact L223で採用予定MIN.3が外れる。優先停止/除去候補。 |
| RUNTIME.6 13角度代替 | Forge/NeoForge ExecutionRangeMixin efpi$placement → RuntimeTerrainPlacement.choose。ServerPlayer、CE built-in type identity 8種、双方grounded、非custom、登録exact CE classes。native不十分時も同高平面、loaded chunk、CE canStandHere、元配置から3 blocks以内等。通常13候補、暗殺は±15/30/45の6候補。root投影はadvisoryのみ。 | 42/42 scope外、代替0。外部Dawn Day typeは明示範囲外、CE sword2件は集約gateのため個別原因不明。デフォルト停止/除去候補。元CE配置と既存generic travel制限は維持。 |
| PairTerrainSearch | detached traceのshift/rotate/shorten/bend/alternativeの純粋探索。確認したlive terrainはNativeTerrainChoiceを独立使用。 | 合成testはあるが今回確認範囲にlive接続証拠なし。全branch参照の確認後、未接続なら研究保全/製品除外。 |
| RUNTIME.1/2 リターゲット | ClientGuardBreakRetargetの描画scope、native pair proof | draw記録あり、維持。 |
| RUNTIME.5 3動作適合 | RuntimeAnimationRegistry.nativeAutoHumanoidCoverage/NativeActionCoverage stock witness | 実判定記録あり、維持。ただし全汎用選択ではない。 |
| 旧接地/IK | default minimumは異種rig・未成立pairFitで早期return、旧IKと時間平滑化はdefaultから到達不能、比較モードのみ。旧supportはfootprintと別分岐に残る。 | MIN.3採用方針につき比較コードは分離/削除候補。共用地形検証を誤削除しない。 |
| RUNTIME.7/8基盤 | RuntimeAnimationRegistry.discover/assess、AnimationEligibility / Cache / Sync、previewコマンド等。ROADMAPに汎用選択/同期の未接続が明記。 | 既存stock判定と別。3.5.0で実装範囲を増やさず延期する提案、ユーザー判断が必要。 |

## 次の判断
既存JVM flags `-Defpi.disableRuntimePairCorrection=true`、`-Defpi.disableRuntimeTerrain=true` で両追加処理だけ停止可能（generic travel baseline、通常CE判定、リターゲティング、接地等は維持）。必要なら短いA/B対照。代替が効いていないからといって制約の全面撤廃/大改修は行わない。停止・削除の正式承認後、実参照・Mixin・両ロード経路・任意Modを個別確認し、回帰試験。新規機能追加は保留。既存テストの回避・削除禁止、研究コードは履歴で保全。NeoForge実機とMIN.3実機は未認定。
