# HANDOFF — 現在地（更新: 2026-12-26 JST）

## 1. 開発再開
- 本リポジトリ: `nire9734/EpicFightPostureIntegration-Dev`（非公開）。文書はmain、コードは3.5.0。コードブランチの移行完了。移行時の3.5.0は旧repo同一SHA・元のGit履歴を保持。移行後の開発はDevのみ。以後はDevのコードHEADを照合して作業する。
- 公開用: `nire9734/EpicFightPostureIntegration`（書込禁止、公開時のみ個別承認）。
- 3.4.1継承基準: `1dc486f53a14292dfb1801abdad904df3c7ceab1`（未リリース、公開方式未定）。
- **現在コードHEAD: `4184a11ca4d9c857c70649ffbf9b6b7fd50317e2`**（RUNTIME.6c描画経路接続修正）。Dev [CI 51963970904](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/51963970904) 待機中、実機未検証。旧6c初回HEAD `3c9e24fb7a5561a77cc46b76092b134d048d8c7f` CI 51962634405 全3成功、Forge/NeoForge artifacts 17918091363/17918225517、実機接地補正未適用（下記）。6b固定HEAD `c9cb2c8a1d8eb2c8eab27c5cb870a1e3dd804f0f` CI 51959325549 全3成功。
- 実機観測・旧CIの固定コード基準: `c14a304f51fb27754b5c981a9e0ace9b9cebe504`。旧repoの3.5.0 HEADを確認済み。CI [51933707619](https://github.com/nire9734/EpicFightPostureIntegration/actions/runs/51933707619) Forge/NeoForge/Windows 全成功。同一SHAをDevへ移行した（Devの初回CIについては次項）。これはその固定SHAの証拠でありDev側の将来HEADには流用不可。
- Dev初回CI [51935314404](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/51935314404)（同コードSHA、push）：Forge/NeoForgeのbuild/test・JAR内容検証、NeoForgeの互換report形式比較は成功。両JAR uploadのみ `Artifact storage quota has been hit` で失敗。Windows bootstrapも成功。CI全成功とは扱わない。予算/保存枠の対処後に必要なら再実行。不要なソース変更や旧成果物削除はしない。
- 旧RUNTIME.6基準の比較用には旧run 51933707619の同一ソースSHA・アップロード成功済み成果物を利用可（6a新診断は含まない）（Forge artifact 17907065004、NeoForge 17906421841）。旧runのJAR SHA256: Forge `dd95c3aa2adad615f116d69ea0f5429482a3586d4794e58f34880782f9ccad26`、NeoForge `678fc07cbc86011d05b6ebb1f2e0be9920cfab516a535b0dec878788e2647778`。Dev生成JARはForgeのみSHA差あり（`288685f2db160985b0952a68bd20ae215008eff64bac5be410e7ef6a05604c9d`）、同一バイナリとは扱わない。NeoForge SHA一致。Devの成果物は未取得・未アップロード。
- Forge 1.20.1 / Java17: EF20.15.5 + CE2.3.8.1。NeoForge 1.21.1 / Java21: EF21.18.0 + CE2.3.8。MEA等は任意。

## 2. 直近の実装
- RUNTIME.1A/B: EFPI自動互換人型のguard描画、関節ローカル並進補正・サイズ修正・Yaw震え修正。回転軸の異なる骨格やフルIKは未統合。
- RUNTIME.2A/B: 実際のnative task/clip/digest/UUIDによる処刑・暗殺ペア描画補正、独自関節メッシュ分割、実行者側のアニメ終了後操作解除。対象外/未知はnativeへ。
- RUNTIME.3: 実メッシュの支持部位を評価して限定的な垂直表示補正。Foot Lock/汎用IKは未統合。
- RUNTIME.4: 実行者の描画済み姿勢と単一collider jointをproxyにした小幅な上半身ペア表示補正。武器先端/実接触保証ではない。
- RUNTIME.5: EFPI所有自動人型の体幹管理/HUDを3種類のnative資産適合で実際に制御。stock CEペアのwitnessのみで、汎用選択/任意の既存パッチの新判定ではない。512件LRU、サーバー権威。
- **RUNTIME.6:** CE標準ペア・平坦な接地対象、元のnative配置→地形/配置経路チェック→最大13角度代替を選択。元クリップの根座標は予測のみ。未知の位置や外部/custom/空中等はnative維持。危険な配置は拒否、予測単独では拒否しない。動的全経路・途中中断は未統合。統合診断を追加。初CI失敗はHookGuard.reportのアクセス制約のみ。修正済み・再CI全成功。

- **RUNTIME.6a**: `docs/3.5.0/RUNTIME.6a-field-investigation.md` に制約・診断・平面実機結果を記録。既存paired補正はRoot/回転保持、並進合計.05、接地.035かつ下降禁止、onGround必須。診断によりEndersent処刑のserver digest拒否（KEY_BUDGET:8672）を確定。今回、4 production Javaの処刑共同予算を8192→32768に分離（guard従来通り8192、一般変換200000以内）、server両actor proof/client両actor digest/paired planを統一。合成境界回帰test追加。識別・全キーdigest・安全補正限界・位置・角度・同期・ダメージは変更せず。当該HEADのCI success。Forge実機で両actor proof成立・victim draw確認、主要骨格ratio制限とGROUND_GATE拒否を特定。詳細は下記。

- **RUNTIME.6b 初回修正候補**: 手元提供JAR EF Forge20.15.5/Neo21.18.0、CE2.3.8.1/2.3.8、Dawn Day20.15.1.22.0の関連バイトコードだけ照合。CEは開始時モデルyawを設定し同期。EF PlayerPatch tick/preTickは turningLockedかつモデルyaw無効時に entity yawを再採用する。CPModifyEntityModelYRotは受信値でpatch更新・その値を別途trackerへ再送する。AttackAnimation既定ENTITY_YROT_PROVIDER=MOB_ATTACK_TARGET_LOOKはプレイヤーについてpatch yawを返し、ActionAnimation.getCoordVectorでsetYRot（同期付き）。上書きwriterの実機帰属は未確定。初期限定（server確認済みtask+clip、0–2 tick、client elapsed 0–.15s）、CE exact executor、既定provider、turnLocked、SYNC_CAMERAなし、有限yawの場合だけtickの自動再設定を保存yawへ置換し、serverの異なる/解除yaw packetを全handler前で拒否・既存EF同期で復元。カメラ・custom provider・通常攻撃・他clip・初期窓外・native root movementには介入しない。 `EFPI HEADING`（motion diagnostics有効時、同actor同tick最大1）と `EFPI MOVE_REQUEST`（実移動直前のEF座標要求、client/server、1tick1・240上限、before/velocity/yaw）を追加。EFのActionAnimation.moveはplayer clientで実変位を適用し位置同期を送る。両loaderのEF server側位置同期handlerはtrackerへ中継するだけでserver entityの座標を書かない（通常のMinecraft移動同期は別）。Dawn Day light_greatswordのbuild lambdaにはFIXED_MOVE_DISTANCE=true、既定yaw providerの上書きなし。EF getCoordVectorは固定距離の場合RAW_COORDを用い、毎tickのTRACE_TARGET_DISTANCEを選ばない。当該武器で距離追従を原因と即断しない。スライドの発生元はまだ確定せず、移動量上限/停止/位置固定を導入しない。合成policy test追加、CI全成功。6b実機でpacket拒否の実行を確認（下記）。外部JAR/ログはrepoに保存しない。

- **RUNTIME.6c初回**: ClientRuntimeContact/RuntimeSupportCorrection/ClientGuardBreakRetargetと両SpecialStateHumanoidRenderer。両EF JARのrender順序（mulPoseStack→setArmaturePose）を限定確認。実際のrender前後PoseStack相対行列をscope内で取得（vanilla renderer追加scale含む、回転/拡大/翻訳を含む）。ゼロ外部render offset、upright affine、成人、安定Y、流体/乗客/重力なし等除外。onGround真は必須にしないが、各posed mesh vertexのworld座標→整数水平面・水平包絡の全列full block支持/上方collision空・loaded chunk確認。1tick1024 cell/128列/24高さ・4096 vertices・既存work cap。source bind floor検査は維持、target bind floorはworld支持の代替にしない。source同一material point・連続候補・active対応regionとglobal最低位が一致する場合にのみsigned補正。持続.20s以上でheight*.45かつ最大2.5、短い支持は.10、既にpair fitが成立したframeは.035。下降で新規貫通不可、相反する支持部位の全身補正拒否、native FK/skinでworld移動量・全region・XZ不変を再確認。pair fit後に接地を評価。登録clip、実体座標、移動、ダメージ、Root回転、見た目以外は変更なし。ログWORLD_SUPPORT draw/RENDER_FRAME_UNVERIFIED/GROUND_MOTION_UNVERIFIED/FLAT_FOOTPRINT_UNVERIFIED/WORLD_SUPPORT_NO_FIT。純粋policy回帰test追加。大きな骨格区間比/局所姿勢/手足同時接地は未修正、実測矛盾が残れば6c後続で局所支持/貫通を解く。単なる上限緩和ではない。段差/傾き/動的・sub-block plane、player側描画、全ペア相互接触は未認定。

- **RUNTIME.6c描画経路修正**: 前候補はSpecialStateHumanoidRenderer両loaderだけworld frame scopeを提供、別のSpecialStateGeckoRenderer/SpecialStateLionfishRenderer/NeoForgeRiggedSpecialRendererの直接setArmaturePose経路に未接続。今回各経路の実body PoseStackとbaseの組を一回のEF pose sample直前に渡す。Lionfish/NeoForge modelpartはsource model準備後のbody-only scale適用時に一回sampleし、既存layer/attachment drawは維持。他のNeoForge rigged backendも同様に接続。zero外部描画offset・upright affine・平面支持等既存安全gate継続。frame拒否理由をNO_RENDER_SCOPE/EXTERNAL_RENDER_OFFSET/FRAME_NOT_CAPTURED/FRAME_MATRIX_UNSUPPORTED等に分離、source解析結果・支持候補なし/窓外時も診断有効なら実mesh heightを半秒1回/既存上限で観測、root/shift検証拒否も記録。純粋matrix回帰test追加。接地補正の数値・位置・方向・アニメ資産は変更しない。実機未認定。

## 3. 実機根拠（以前のビルド、最終候補の認定ではない）
- Forge: WoM武器の問題が解決、Dawn Day 9種すべて対応をユーザー確認。右クリック連打問題改善。古代の騎士等の関節メッシュ分割、Haunted Knight等のサイズ変化、guard Yaw震え修正を確認。
- Forge log latest(20261226-074453) でCitadel Keeperの支持補正描画、Resurrection tachi及びDawn Day Night Ritus Daggerのnative pair retargetを観測。最新RUNTIME.5/6の実機検証は未完。NeoForge実機、専用サーバー、remote観測、21.18.0パリィも未認定。
- `-Defpi.runtimeDiagnostics=true` と `-Defpi.executionMotionDiagnostics=true`（必要時）のログを要求。相関は時刻・actor ID・clip ID、draw confirmed と START/FINISH の違いに注意。

- RUNTIME.6実機観測（Forge、2026-12-26 JST、ユーザー報告：被処刑Mobの浮き・プレイヤーの方向ずれ・接地異常）：Iron Golem通常処刑2件（CE sword＋専用victim clip）、Endersent 7件（Dawn Day light_greatsword）。地形9/9 `NATIVE_SCOPE`、代替・拒否0。Endersentの外部typeは明示scope外、Golemの個別除外理由は現ログで未確定。全9 taskの観測中victim `onGround=false`、両者の各task内Y座標一定（物理支持・描画浮きの証明ではない）。開始時player entityYawと対象方向差最大約136°、patchYawは別。途中の相対距離・方向には原クリップの意図もあるため即異常と断定しない。Endersent guardはThigh_R/Lのみ描画補正、接地 `unverified bind floor` で拒否（ClientRuntimeContact.geometry: |floor|>.15または高さ範囲外）、処刑ペアretarget/contact/pair draw証拠なし。RUNTIME.6有効性未検証、品質問題未解決。ログ本体・個人情報はrepoに保存しない。

- 同日追加の動画・ユーザー報告：Endersentが特に顕著、平坦でも発生、転倒時に全身が浮く。guardは問題なし、標準Zombie等は発生しない（ユーザー報告）。動画10.5–12.5秒付近で横転姿勢の胴体・四肢が地面より大幅に上にある描画を確認。ただし撮影場所には段差があり、平坦再現と旧ログの同一task相関は未証明。三人称playerモデルの初期向き不一致がマウス無操作でも発生（動画では再現なし）。次は自動人型の処刑時モデル基準・Root移動・支持部位・visual bindingを調査し、標準人型と比較。guardの不要な変更は避ける。動画そのものはrepoに保存しない。

- 動画撮影時ログ追加照合：同日20:00:17〜23のEndersent通常処刑1 task（Dawn Day light_greatsword_execute/executed、20:00:25 pause）。動画と同一セッションで時系列整合するが録画開始の絶対時刻は未確定。開始/終了含む133記録で両者Y=72一定、victim onGround=false全記録、SUMMARY 131中131。地形NATIVE_SCOPE、guard draw確認、contact source候補5のみ（今回bind拒否のログなし）、execution pair retarget/contact/pair drawログなし。処刑補正が描画に到達した証拠なし。動画の浮きと同セッションの実座標不変から、描画・アニメーション基準と支持判定を優先調査。ログ本体は保存しない。

- 6a最新実機ログ：20:28:30/45のEndersent通常処刑2件、同じDawn Day pair。双方開始時server `VICTIM_DIGEST_UNAVAILABLE`、client `NO_VISUAL_BINDING`、地形 `NATIVE_SCOPE`。FINISH後 `TASK_NOT_CONFIRMED` は終了後観測で開始拒否とは別。guard時bind floor=-0.178600654、top=6.0、|floor|>.15で拒否と確定。1回目player Y71/victim Y70、2回目共に70、各task中一定。player非接地128/131・131/131、victim各131/131。ユーザー報告：背中が地面に接しない、playerも浮く。実際の支持高さ未測定、原因を同一と断定しない。追加診断はdigestキャッシュに拒否詳細（予算/inspect failure/rig欠落等）・実際の通常render最終poseのRoot並進/回転・model matrix並進・entityY/yawを半秒bucket、最大128件で記録（proof非依存、renderer通過時のみ、world supportではない）。挙動は変更なし。

- 6a平面実機ログ latest(20261226-113853): 20:38:17/29のEndersent Dawn Day light_greatsword 2 task、両actor Y=-60固定、server VICTIM_DIGEST_UNAVAILABLE:KEY_BUDGET:8672（上限超過時点の累計、全キー数ではない）、client NO_VISUAL_BINDING、NATIVE_SCOPE。victim非接地131/131×2、executor116/131・125/131。Root観測はvictim局所Y最小約-.6583、executor約-.2929、model matrix並進0（world mesh支持高ではない）。Zombie比較なし。旧player浮きは段差上のY固定により下方1ブロック空間が生じたとユーザー説明。平面の描画品質・方向・物理支持は別に検証。ログ本体保存なし。

- 6a予算分離後実機 latest(20261226-114626): Endersent/Dawn Day light_greatsword 2 task 20:45:45/59。server proof両方成立（actorProof=true）、client AUTO_VISUAL・draw confirmed Thigh_L/R（ratio約1.318）。Torso 9.062、Hand/Elbow 8.727、Leg/Knee 4.587、Tool 9.595はRATIO_LIMIT、Root native。他はNO_MEANINGFUL_TRANSLATION。GROUND_GATE（onGround=false、Y=-60、velocityY=-.078375、noGravity=false等）でcontact拒否。guard bind floor=-.178600654の拒否は従来通り。actor draw/matched live pairログなし（補正未証明）。FINISH後TASK_NOT_CONFIRMEDは別。両task victim非接地131/131、executor 0/131・127/131、Y=-60。executor最大水平変位7.484/2.499、victim2.615両方、ユーザー確認：浮きは改善を感じない、操作していないのにスライドした。両taskの全131tickサンプルでplayer水平速度0、Y=-60、patchYaw=38.658463一定（entity/bodyYawは変化）。同一相対配置・クリップ・patchYawでも実座標の経路差あり。tick間の速度/直接移動/位置パケットの寄与は未分離。地形NATIVE_SCOPE。実機で予算分離の機能確認、接地・方向品質未認定。ログ本体保存なし。

- 追試 latest(20261226-120303) + 画像2枚: 平面Endersent guardで足の浮き・片腕先端の埋まり（以前guard問題なしの報告を訂正）。guard Thigh_L/Rのみdraw、bind floor拒否。処刑でも全身浮き画像、GROUND_GATE。START正しいpatchYaw38.658463がoffset1で-14.637466に変化（-53.295929°、turnLocked=true）しFINISHまで固定、ユーザーは開始時方向ずれを再現。writer未確定、6bは初回tick/同期を優先。6cはguardも対象、全体Y移動のみでなく複数支持部位・姿勢と貫通を評価。詳細は原因監査doc。画像・ログ本体保存なし。

- 6b実機 latest(20261226-143146): Forge Endersent 7 task開始（Dawn Day light_greatsword 6、CE dagger assassination 1）、6完了・最終1途中まで。全7観測のSTART→初回TICKおよび以後観測patchYaw変動0。1回目offset1でEFPI HEADING PACKET_YAWが44.77383を拒否し38.658463保持と確認。完了した大剣5件最大水平変位2.4982–2.4994、短剣0.69055、MOVE_REQUEST client875件。ユーザー方向正常、スライド再発なし（過去ほぼ1件のみ）。6b方向修正を実機確認、スライド原因未確定・診断維持で6cへ。Zombie対照なし、NeoForge実機なし、接地不良は別。ログ本体非保存。

- 6c初回実機 latest(20261226-144843) + 画像23:47:08: Endersent転倒時の全身浮きをユーザー再報告。接地診断74件全てRENDER_FRAME_UNVERIFIED（Endersent14、Deepling Brute14、Elite Draugr18、Haunted Guard14、Citadel Keeper14）、WORLD_SUPPORT draw 0、実mesh高さ不明。6c補正未適用を確定。従来の一般人型rendererにだけframe接続していたのに対し、別経路に接続が欠けていたことをソース照合で確認。7 task開始、5完了、完了大剣最大移動2.4947–2.4995、victim非接地各131/131。画像・ログ本体repo非保存。描画経路修正後に実測を再取得。

## 4. 次の作業
- 原因候補の有限監査: `docs/ai/RUNTIME.6b-c-cause-audit.md`（Dev main）。手元5ログ14 Endersent taskを横断比較、開始patchYaw差最大0.000006°、victim非接地1834/1834、13/14 executor最大変位約2.5、例外はFINISH含め7.538、全tick水平速度0・grounded状態が他と異なる。client最終方位/移動writer/実支持面は未確定。ソース非変更。
1. **RUNTIME.6c描画経路修正の実機確認**：6a予算・6b開始headingは限定確認済み。6c描画経路修正CI後、Endersent平面でguard・Dawn Day大剣処刑・可能ならCE暗殺、Zombie対照。WORLD_SUPPORT draw有無、前後world最低点・元support regions、RENDER_FRAME_UNVERIFIED等の理由を実機確認。浮き/貫通が相反する箇所は局所骨格区間の意味に基づく補正、源poseの支持期間、複数支持とペア接触の両立が必要。大きな骨格比の単純解除をしない。6d外部ペア地形、RUNTIME.6効果確認は別。スライド再発時のみ既存MOVE_REQUESTとserver座標の因果確認。
2. **RUNTIME.7**（ユーザーの承認後）: 資産の汎用選択・実際の割当・3種類必須判定を連結。外部パッチ由来の別Mob利用を視野。設計/未確定根拠は `docs/ai/ROADMAP.md` と `SOURCE_MAP.md` の該当節。
3. RUNTIME.8 同期/cache/性能、QUALITY.1 品質改善、FINAL.1 総合実機、FINAL.2 独立監査。動的経路補正の未完了も追跡。公開・main統合は未承認。

過去の工程詳細はコードブランチ `docs/3.5.0/`。全件再読不要。新規開発時にこのファイルを上書き更新し、新旧状態の重複を防ぐ。