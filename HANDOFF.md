# HANDOFF — 現在地（2026-12-27 JST）

## 1. 再開条件
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。文書main・コード3.5.0。mainのAGENTS.mdを読んでコードHEADを照合、変更対象と差分のみ取得。公開用 `nire9734/EpicFightPostureIntegration` への書込・統合・リリースは別途承認必須。
- 3.4.1継承基準 `1dc486f53a14292dfb1801abdad904df3c7ceab1`。整理前MIN.3 `15a9f8be003c771b04b3f313ca55d44d0a8be91d`、[CI 51974915675](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/51974915675) 全3成功、実機未確認。
- CLEANUP.2基準 `4656e0f62d7af62a3693d8f84ee987a25260f4e8`、[CI 52019798879](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52019798879) Forge/NeoForge/Windows 全3成功、実機未確認。初回import漏れ修正済み。
- **現在コードHEAD: `ebb52136cea32712558ce7633af6dfe18a617baa`（RUNTIME.7c 限定実装・provider実選択対応）**。[CI 52024851134](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52024851134) Forge in_progress、Windows in_progress、NeoForge success、実機未確認。初回7c `30fe84567cb0828646e288f707d9d8bc8159a52b` [CI 52024575163](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52024575163)。7b `49a70e00c2bfab190c599d1fc05ef135bb6d65e9` [CI 52023171423](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52023171423) 全3成功、7a `b6c7d4047cf3aaa153ea521dd2517fe5c9ef223f` [CI 52021857610](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52021857610) 全3成功。Forge 1.20.1 / Java17 EF20.15.5 CE2.3.8.1、NeoForge 1.21.1 / Java21 EF21.18.0 CE2.3.8。
- Git履歴に旧コード・全旧テスト・詳細な旧HANDOFFを保全（mainの直前版、blob `b6e75b9176c74b077f19aea97d06b017f0f4eaa0`）。過去のログ/画像/外部JAR自体はrepoに保存しない。説明文書は `docs/ai/CLEANUP.1-runtime-effect-audit.md`、`docs/ai/RUNTIME.6b-c-cause-audit.md`、コード枝 `docs/3.5.0/`（歴史記録、現行の起動引数と混同しない）。

## 2. 現行方針とCLEANUP.2
- ユーザー承認：異なるMob用アニメの自動探索・選択・割当は実装し、未接続機能を残さない。開発プレビューは削除。大規模な新規補正は避ける。採用接地は腕を除外したメッシュ最下点の平滑化のみ。
- CLEANUP.1の14ログでは地形代替0（42/42 scope外）、ペア表示補正0、guard retarget draw19/paired retarget draw15、eligibility supported30（9Mob）、heading8。未観測≠常に不作動だが、ユーザー承認に基づき非採用機能を削除。
- CLEANUP.2：整理前比較61ファイル（削除42、Mixin rename2）、初回+128/-5330行、修正import+1。実行者/被処刑者の相互表示合わせ（RUNTIME.4）、最大13角度代替探索、未接続の動的経路/terrain/session/heading mirror研究、全身IK/旧source支持分析/旧接地補正/比較モード、開発用preview/trial/コマンドを撤去。旧方式専用テストも旧固定SHAに保全し稼働コードから除去、採用方式のfootprint・renderer frameテスト2件を移植。既存テストを無効化する目的の変更ではない。
- 保持：CE native placement + 既存汎用travel上限、実際の実行者初期yaw上書き防止（6b）、実行者tail解除、RUNTIME.1/2の局所並進retarget/実際のnative task・clip・digest・UUIDによる被処刑者描画、RUNTIME.5のstock資産適合/体幹/HUD資格とsync、将来の一般候補索引/選択/割当用基盤。ペアの**アニメ自体**の適合は削除対象ではない。AnimationPreviewRendererMixinは本番renderのためRuntimeAnimationRendererMixinに変更、CombatPoseSampleMixin維持。
- MIN.3のみ：source BIPED・異なるfingerprint・EFPI所有対象・guard/処刑/暗殺の既存scopeで、実renderer frame/全頂点を測定。腕側skin weight>=50%の頂点除外、非腕最下点を目標にRootのworld Yだけ補正。animation秒dt時定数.045s、最大10 blocks/s、clip終端0へ戻る包絡、同actor/clip/mesh/role履歴。平坦full-block支持/空間/loaded chunk/一様Y/XZ不変/budgetの検証を維持。安全gate拒否/中断はnativeへ即復帰することがあり、実機で滑らかさ未認定。従来の同rig旧支持補正とpairFit後fallbackは廃止。実位置・通信・登録clipは変更しない。
- 新診断は `-Defpi.runtimeDiagnostics=true` のみ。旧disableRuntimeContact/disableRuntimeFullBodyIk/runtimeContactMode/disableRuntimeTerrain/disableRuntimePairCorrection、個別guard・execution retarget/yaw/contact/motion/input関連比較・診断flags、disableExecutorTailReleaseを廃止。3.4以前の既存診断は維持。MOVE_REQUEST各tick/ROOT半秒ログ削除、motion START/FINISH/SUMMARYと重要gate/draw/heading/eligibilityを保持。統合フラグの通常ログ量は実機確認待ち。
- 削除後参照は3.4.1→MIN.3の変更ファイルpatch・実編集本文で照合、両Mixin JSON parse合格。正式CI・実機の成立とは区別する。

## 3. RUNTIME.7a — ガードブレイクの限定実割当
- ユーザーがRUNTIME.7開始を明示承認。8ファイル変更、既存テスト維持・NativeActionCoverageTestに2件追加。両loaderのEFPI所有LightweightHumanoidPatchの実getHitAnimation(NEUTRALIZE)を固定BIPEDからRuntimeAnimationRegistry.autoHumanoidGuardへ接続。既存ネイティブpatch/golem/spiderは変更しない。
- EF Forge20.15.5/Neo21.18.0のBIPED_COMMON_NEUTRALIZED、ENDERMAN_NEUTRALIZED、VEX_NEUTRALIZEDは登録時にplain LongHitAnimation constructorのみ（各JARのbuild bootstrap/lambdaを限定照合）。別Mob固有コールバックを追加していないこの3種のみ新しい実割当の対象。登録identity・実clipのtrack/rig検証、代替はexact class/20秒/8192key上限。候補選択は同名親子/同軸の既存native-compatible契約、exact bind優先、非exactは既存SkeletonMatcherの構造/体格スコア＋scale差・相対骨長伸縮の制約（.5–2/最大2）、同点はlegacy優先。条件を満たさなければ既存BIPED。一般の観測候補はまだ実割当しない。
- サーバーにて3種の既存stock witness適合を満たす場合のみ代替ガードを選択。選択結果はfingerprint×世代の512件LRU、既存admissionは実割当されたガードのidentityを判定。CE両版isTargetGuardBreakは再生中accessor==patch.getHitAnimation(NEUTRALIZE)を判定することを実bytecodeで確認。クライアントは自分で代替を決めず、EFが同期した実再生中の reviewed guard をローカルrigで確認し認識。描画retarget/yawも実getHitAnimationに接続。採用MIN.3は非BIPEDの選択済みguardにも対応、pairedの源制約は維持。
- 診断 `[EFPI-RUNTIME-GUARD] playback` は成功stun後、実animator real clipが割当と一致した場合のみ出力。`[EFPI-RUNTIME-ELIGIBILITY]` selectedと区別する。既存接地・CEペア・ダメージ・位置・イベント・元のclipは変更しない。動的経路・IK・開発プレビューは復活しない。
- **限界**：EF Endermanは21joint（Head_Top追加）、Vexは17joint（翼・尾）、BIPED20joint。両版のguard clipには各専用jointのtrackが存在。Enderman/BIPED共有jointのbind basis差も確認済み。標準BIPED系の自動rigでは新ガードが拒否される可能性が高く、EndersentでEndermanが採用されたとは言えない。一般の異軸/不足関節を含む安全retargetの実接続は7b以降。全ユーザー環境で別アニメが再生できる証明はない。
- 処刑/暗殺の一般選択は未接続。CE両版Typeはattacker/victim accessor・offset・rotationOffset・totalTickに加えdeathAnimationsByArmatureを保持、item/entity/category resolverはprovider callbackを呼ぶ。観測ペアや類似度だけの置換は禁止。7b以降はRetargetPlan/PoseRetargeterの実接続と候補ごとの経路を限定検証。実行者clip・イベント時計・座標・死亡資産を保持し、確かな再利用契約のある登録pairのみ。元の武器/専用Mob native選択を優先、未確認なら既存処理を維持。

## 3b. RUNTIME.7b — 既存retargetの限定実接続
- ユーザー承認、実機は7a/7bまとめて実施。6ファイル、+198/-21行。既存GuardBreakVisualPlanの同軸経路を維持。新GuardRetargetPlanはreviewed LongHitAnimationの実TRS trackを共有名・親子一致で検査し、欠落を許すのはHead直下の末端Head_Topだけ（source/targetの双方、他の欠損・別名・枝差を拒否）。該当する源の補助trackは変換コピーから除く。構造・体格（scale .5–2、相対stretch最大2）・bind basis・非近似scale・全track変換成立・20秒/8192key上限を要求する。
- 既存RetargetPlan/PoseRetargeterでbind-relative TRSを変換。サーバーの候補rank/guard witnessとクライアントの実同期guard認識が共通のguardCompatibleを使用、3種stock witnessの要求とexact/legacy優先を維持。CE pairの適合契約は変えない。
- 実描画scopeのモデルcacheに変換済みdetached AnimationClipを保持、当該guardのraw pose sampleで同一時刻の変換poseを補間（既存weight包絡で端点native）、元の登録clip・再生時計・ダメージ・CE pair・座標・root motion制御を変更しない。既存MIN.3の腕除外/平滑化は維持。新しい起動引数なし。診断は従来統合flag、[EFPI-GUARD-RETARGET] result=BIND_RETARGET・draw confirmedの実観測と[EFPI-RUNTIME-GUARD] playbackの実割当を区別。
- 両版ActionAnimationのリンク生成はpose map keysのunion、LongHitAnimationはSTOP_MOVEMENT/REMOVE_DELTA_MOVEMENTを設定するがActionAnimationはnative root移動機構を持つ（STOP_MOVEMENTだけでtick移動が無効になるわけではない）。この工程ではnative root coordinate/移動とリンク自体を改変しない。異なるガードのnative移動・リンク境界/実描画は要実機確認。Head_Top以外を欠くVex→BIPED等は今回の新経路の対象外。EndersentでEndermanが実際に選択されるか、変換条件を満たすかは未確認。
- 追加テスト4件：変換/補助関節・拒否/未reviewed・実候補rankとpair独立・runtime sample補間非破壊。既存テスト削除なし。Forge/NeoForgeの正式CI成功（NeoForgeのregistry/** source/test include照合）、Windows success。実機のEndersent/Deepling/Zombieで7a/7bまとめて検証。

## 3c. RUNTIME.7c — nativeペアの異軸retarget・実選択gate（限定実装）
- ユーザーが7a/b実機検証と並行して7c開始を承認。9ファイル、初回+239/-28行・追補2ファイル+14/-4行。CEの実際に選択されたstock通常処刑/暗殺の被実行者clip（EXECUTED_FULL/FULL2/ASSASSINATION）に既存bind変換を接続。各CE版のTypeとstock登録の限定bytecode照合：通常6typeでは被実行者はFULL/FULL2、暗殺2typeはASSASSINATION、すべてBIPED。攻撃側、武器、offset・rotationOffset・totalTick・死亡資産と一体の契約。任意の登録pairを構造類似のみで交換できる根拠なし。EFPI所有golem3clipは別階層（BIPED20joint、golem15joint）、専用+0.4 longitudinal既存契約。一般auto-humanoidへ無理に流用しない。
- GuardRetargetPlan.preparePairedは32,768key/20秒・同名親子・source全関節（欠落禁止、targetのみ末端Head_Top許可）・root bind軸同一・構造/寸法/非近似scale検証を要求。既存局所並進総上限0.05を全非Root keyの最大差の合計に適用、Root trackを変換コピーから外して実描画で元のRootをそのまま保持。実登録clip、CE native Type/actor/イベント/死亡/配置・物理root/yawは変更しない。既存タスク/UUID/digest確認後のraw samplingに接続。従来の同軸描画を維持。追補で実際に成立したprovider native pair（exact CE ExecutionHitAnimation、confirmed digest一致）も同じ異軸描画変換を許可。MIN.3採用接地のまま。
- server nativeCoverageではreviewed stock被実行者だけ全track変換による適合を追加、actorは従来条件・3 action独立要求。実tryExecute/tryAssassinateのCE resolver結果を両loaderの既存WrapOperationで確認。旧stock witnessが成立するactionは既存経路を維持、新規異軸admissionだけ実Typeの実actor/target適合を要求。stock witness以外は実native resolver結果に限り、登録identity・exact CE actor/victim class・bounded digest・実rigの変換成立を要求し、その場だけ確認（別Mob向けの再利用候補/静的admission witnessには昇格させない）。不適合は既存placement wrapperでstart event前に拒否（Typeをnullにしない、強制処刑・既存専用patch変更なし）。stock assets/candidates cacheはregistry reload時にclear。診断 [EFPI-RUNTIME-PAIR] resolved accepted= は新経路の実選択gate、[EFPI-PAIR-RETARGET] result=BIND_RETARGET/draw confirmed は実描画。追加テスト3件、既存テスト維持。Dawn Dayの登録型も限定照合：独自の武器別pair・一部のdeath mapが存在するので実native選択を維持、Typeの推測交換はしない。
- **限界・残作業**：今回の成果はnative pairの適合拡大・変換・実選択gate。別Mob用の通常処刑/暗殺アニメーションを新規選択してTypeを差し替える一般化は未完了（標準CEには異rigの代替ペアなし、未知providerの利用条件・イベント・death mapを推測しない）。7cは限定実装であり全体の自動探索/割当の完了ではない。7a/b実機の結果を受けて7c検証と残候補の再利用契約を判断。大規模な新規補正や未接続候補selectorは追加しない。

## 4. 実機検証の現状
- 旧6bでEndersent 7taskの開始時patchYaw保持（packet拒否1回観測）、ユーザー「向き正常」「スライド未再発」だがスライドは元からほぼ1回で原因未確定。平坦でもEndersent guardの脚浮き/腕埋没、処刑転倒時の全身浮き。Deepling Bruteは比較的自然、標準Zombieは問題なし（ユーザー報告）。自動適応骨格差が有力。段差に伴うplayerのY固定/下方空間の症状は別。
- MIN.1最下点実機評価「悪くないかも」→腕除外希望、MIN.2「当面これでいい」→上下変化を平滑化する希望でMIN.3採用。MIN.3・CLEANUP.2の実機は未認定。
- 次回実機：Endersent平面guard・Dawn Day大剣処刑・暗殺、Deepling・Zombie対照。開始/終了、接地、腕埋没、急な上下、プレイヤー方向/スライド、既存装備・専用Mob回帰。必要なら `-Defpi.runtimeDiagnostics=true` とlatest.log。NeoForge/専用サーバー/remote/21.18.0パリィ未認定。

## 5. 次の工程（承認済み）
1. RUNTIME.7b CI全3成功。ユーザーはCLEANUP.2/7a/bの実機検証中、7cを並行開始済み。最新CI 52024851134結果確認後、実機ログに応じて7cの実際のペア適合/描画/拒否理由も検証。
2. **RUNTIME.7c残作業・7d 自動探索・選択・実割当**：7a/bは限定guard、7cはnative pair適合/描画/実選択gateまで。別Mob用の登録pairを転用する安全な契約がある場合だけ実装。既存候補index/registry/retarget/eligibility/syncと実際のguard/通常処刑/暗殺経路を照合し、異なるMob向け候補を安全に発見/決定/割当する。3種類すべて適用できる場合のみ自動体幹/HUD。実候補の再生とCE pair/event/damage/同期契約を守る。単に候補スコアを計算するだけでは完了としない。既存機能へ実接続できない研究コードは最終段階で除去。過剰な新規機能や不採用補正の復活なし。設計参照 `docs/ai/ROADMAP.md` `docs/ai/SOURCE_MAP.md` の該当箇所のみ。安全な割当が確認できない候補は無理に再生しない。
3. RUNTIME.8 同期/cache/性能、必要最小限のQUALITY・FINAL：両loader CI/実際の割当証拠/既存回帰/未接続コード監査。最終リリースは別途承認。HANDOFFを各工程で上書き更新。
