# INTEGRATION.1 — 独立Armature/実Mob入口・限定実装（完了保留）
開始 `8fb99449e4175caa1687db76132bbc56e769ad89`、候補 `4e19f68124d8371214278c1951781b96cb36125f`。対象はDev 4.0.0のみ。3.5.0/公開repo/外部原資産は変更なし。FOUNDATION完了承認後に着手。**I1は未完了、進捗13/41のまま。I2へ進まない。**

## 実装
- C animation/registry/GenericArmatureAdapter：generic EF Armature concrete class、EF専用のidentity管理Root index=0、core ID→決定的連続ID/nameの対応表。既存core forest/元joint/座標そのまま、EF matrix列規約へのfloat境界、実EF FK（bind・skin）・inverse・hierarchy/name/ID照合。EFクラスインスタンスは新規・独立、元native Armatureは変更なし。元骨格や人型クラスに依存しない。物理Root移動/実ClipのRoot作用は未確定。
- F4根拠付き augmentationのみF7 mesh witnessを再検査して受入。未知bind/証拠なしvirtual/不成立augmentation/非有限・過大rigを拒否。nativePoseはF6の逆Quaternion規約とBind後deltaを使用し、入力canonical Poseの実EF FK照合を実行。EF Animator登録/再生は未実装。
- C compat/humanoid/client/GenericModelPreparation：静的renderer bake実入力、ModelPart（HierarchicalModel、HumanoidModelの実public部位root forest）、Gecko/Lionfish optional provider、既存EF登録Armature entryのread-only索引。元snapshot・座標frame/variant未知・全4 digest・世代・owner・結果/理由。512 model・100万vertex累計、raw snapshot 512 joint/20万vertex/10万face上限。初期予算であり性能認定値ではない。静的資産の観測でありper-entity variant/material/texture等は未確定。
- F VanillaHumanoidClientCompat.onAddPatchedRenderers → SourceModelPreparation.captureForDiscovery、N NeoForgeHumanoidRendererRegistration.onAddRenderers → NeoForgeSourceModelPreparation.captureForDiscovery。既存人型/Spider判定前、config/安全除外、optional APIはModList＋分離classで遅延。Native/legacy/外部/不明所有権は読取のみ、実registryを書換えない。各loader既存provider ownership probeを再利用。新規PREPAREDはdetached Armature数値成立のみ。再load beginで旧snapshotを消去。instantiateはgeneration/fingerprint/currentOwnerの一致が必要、実ゲームPatchへの接続ではない。
- C GenericLiveObservation：両loader ClientPostureEventsの実client tickから、近傍実Entityのdispatcher renderer選択と既にattachedのLivingEntityPatchの実Armatureをread-only capture。診断flagのみ、20tick間隔、近傍最大32件/回・同世代128タイプ上限、world unload/logout/reload解放。MODEL行（静的bake）とLIVE行（実Entityでの観測）を出力。Geckoのlive variantは未取得、静的resource解決の観測であり実描画/アニメーション認証ではない。
- 既存Patch/Renderer/体幹/HUD/CE/既存資産の登録・選択・動作はそのまま。既存EFPI Patchを新generic骨格に差し替えず、新規Patch登録もしていない。共通main/testはNeoForge既存明示includeに含まれる、XML gate拡張。

## I1bの重要な阻害契約
実JAR PREPARE既取得bytecodeのLivingEntityPatch.onConstructedはArmatures.getArmatureFor→Animator初期化/postInitを行う。onJoinWorldはWEIGHT属性が0の場合に動作で書換え、Neo preTick/Forge tickも状態や姿勢を扱う。追加限定照合：両JARのArmatures.getArmatureForはENTITY_TYPE_ARMATURE_MAPPERをgetOriginal().getType()で検索しAccessor.get→deepCopy（entity variant/世代の別キーなし、未登録時の独立fallbackなし）。型registryへの単純登録や既存Armature差替えは「何もしていないPatch」と同義でない。現行EFPI旧PatchはBIPED/Spider/Golemの既存契約に結合、server側の旧3分類reportは新Rig/mesh/variant証明を持たない。未確認のclient-only登録は専用server/他Mod所有権・Animator/CE/既存戦闘の不整合を起こし得る。現在の安全策は候補生成まで独立し、**実Patchへの選択・接続・反映は意図的に未実装**。I1の必須条件を満たしたとは扱わない。限定実機観測後に、所有権・初期化・client/server同一構成・不活性状態の回帰を証明できる最小Patch接続方式を確定する。I6の同期全体を先取りしない。必要な工程順変更は別承認。

## 有限テスト
GenericArmatureIntegrationTest: 10件、実Minecraftクラス（Vanilla Spider/Enderman/IronGolem/Humanoid）baked constructor＋GenericModelPreparation.captureModel、実EF generic Armature/FK/inverse/deepCopy、非対称baked forest、明示合成anchorによるF4–7とF5/F6 Pose、ambiguous/不明/予算の拒否、generation・owner保護と元snapshot不変。Loader event/実Entity初期化/実機到達はCIでは未確認。F2 Gecko/Lionfish実API合成入力テストは維持、外部Mod実Mobのrenderer/variantなし。
初回CI 52178356409：初版 `c09be1ce4cf6600247343ed15b91d9da778fc344`、Forge 791/791、NeoForge 766/766、新規各8/8。最終候補CIと区別。

## 限定的実機確認手順（I1の未確認事項）
対象は上記固定候補の両CI JAR、必須EF/CEと依存。別テストワールド、JVM引数 `-Defpi.runtimeDiagnostics=true`。起動→ワールド内でSpider/Enderman/Iron Golem/人型Mob（Zombie等）を近距離に配置し数秒待つ。可能なら既存環境のGecko/Lionfish実Mobも観測、必須ではない。戦闘再生試験/専用server試験は今回は不要。新規HUD/patch登録を意図していない。latest.logの `EFPI I1 static`、`EFPI I1 MODEL`、`EFPI I1 LIVE`、例外を確認。実receiver/renderer選択、native patch type/Armature、PENDING理由、旧機能を変更しないことの有限確認。ログによりI1a実到達を判定し、I1bの最小所有権接続を引き続き開発する。実ログ原本はrepoに保存しない。

## 正式CI（最終候補）
[Run 52178714378](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52178714378) head_sha `4e19f68124d8371214278c1951781b96cb36125f` 一致、Forge Java17 125 suites/793 tests、NeoForge Java21 121 suites/768 tests、failure/error/skip各0、新規各10/10、Foundation累積157+I1 10。Windows Gradle 8.8/9.2.1 bootstrap 成功。両JAR verification・artifact upload・互換report比較成功。両loader I1_ACTUAL 6行（以下）一致。初回CIも全3成功。

| 実入力 | core joint | EF joint | vertex | bind max | inverse max |
|---|---:|---:|---:|---:|---:|
| Spider | 12 | 13 | 264 | 0 | 0 |
| Enderman | 7 | 8 | 168 | 0 | 0 |
| Iron Golem | 7 | 8 | 192 | 0 | 0 |
| Humanoid | 7 | 8 | 168 | 0 | 0 |
| 合成非対称forest | 2 | 3 | 48 | 0 | 0 |
| 合成virtual witness | 4 | 5 | — | 0 | 0 |

差分2 commits/15 files（追加4、変更11、削除0）；詳細は[SOURCE_MAP](SOURCE_MAP.md)。JAR artifact Forge 18002818425、NeoForge 18002434424。CIはゲーム内新規Patchの到達・描画・実再生を証明しない。


## 限定実機観測1（Forge、承認済み継続・完了保留）
提出ログ latest(20261227-222506).log（SHA256 f286fada20d7d81105d13e4f675bb6d3466392bdb0b9ad614a29ace62cfd1c36、原本はrepo非保存）。MC1.20.1/Forge47.4.32、EF20.15.5、CE2.3.8.1、Gecko4.8.6、Lionfish3.0、EFPI 4.0.0 JAR名。JAR SHAはログで未確認、前候補の診断形式と一致。世代1、静的497対象（native asset含む）、25456頂点、PREPARED 47、PROTECTED 39、PENDING 411、予算省略0。PREPAREDは全UNOWNED、bind max 3.638599950894865e-7、inverse max 5.469425528633543e-7、detachedのみ。投射物等も含むため47体の戦闘Mob認定ではない。PROTECTED PENDING 54、UNOWNED PENDING 357。主要PENDING内訳：静的renderer非対応243、ModelPart schema116、rootなし41、Lionfish default pose未確定7、null/duplicate2、EF非affine2。実ゲームの新静的発見event到達・一部実rendererからSnapshot→独立Armature数値検証の到達証拠。

| 実Entity | owner・attached EF Patch | ModelPart | native Armature |
|---|---|---|---|
| minecraft:zombie | PROTECTED ZombiePatch | PENDING schema | PENDING non-affine |
| minecraft:iron_golem | PROTECTED IronGolemPatch | PENDING schema | OBSERVED 15 joints、native asset rig digest一致 |
| minecraft:spider | PROTECTED SpiderPatch | PENDING schema | OBSERVED 11 joints、同一致 |
| minecraft:enderman | PROTECTED EndermanPatch | PENDING schema | OBSERVED 21 joints、同一致 |

LIVE実Entity到達4件、全PROTECTED。新規UNOWNED LIVEなし、renderer/modelの実クラス名は旧診断では未出力。静的準備は実Entity側variant/owner一致・Patch付与を証明しない。例：cataclysm:coral_golem PREPARED 19 EF joints、bind 5.9604644775390625e-8、inverse 1.2644054553268208e-7、rig f35588947244de254372663d80e5b35dee26c0fac02ca98e9ab235c3abd4c50c。cataclysm:ender_golem 14 EF joints、両誤差0。4主体の既存Patchを観測しただけで新規Patch反映なし。

### 限定修正候補 c3fb7cbdc92ea7f60f12ae257ceb75741f852694
既取得EF20.15.5/21.18.0 JARのMETA-INF/accesstransformer.cfgおよびVanillaModelTransformer$SimpleTransformer/$AnimatedVertex bytecodeを局所照合。ModelPart cubes/f_104212_、children/f_104213_、Cube polygons/f_104341_、Polygon vertices/f_104359_・normal/f_104360_、Vertex pos/f_104371_・u/f_104372_・v/f_104373_の実参照を確認。RawCubeGeometry/ModelPartSnapshotAdapterを型だけによる曖昧探索から名称＋型検証へ変更（alias競合/欠落は拒否、UV不明の既存扱い維持）。追加field混入・SRG・双方alias競合fixtureとbaked ModelPart UVを既存I1検証に追記。実ログのschema例外の直接原因は旧メッセージから特定不能、修正後実機再検証必須。GenericArmatureAdapterのnative非affine拒否を緩和せず、joint/phaseと実行列第4行を出力。LIVEにdispatcher renderer class、LivingEntityRenderer model class、同世代静的fingerprint比較を追加。Geckoのper-entity model/variantは依然UNKNOWN。両loader tick呼出しの診断のみ変更、Patch/Renderer/戦闘/HUD変更なし。正式FULL CI [Run 52181275396](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52181275396) はForge 793/793・NeoForge 768/768・Windows 全成功（6行 I1_ACTUAL 両loader・前候補一致、I1正式完了認定はしない）。

### 接続設計の境界と次の限定観測
両loaderの既存genericCaptureOwnerは静的type providerと外部/datapack/EFPI識別を確認するが実Entityのattached有無/生成世代の証明ではない。既存登録は型単位Armatures.registerEntityTypeArmatureとprovider factoryの組合せ（Forge supplier/Neo factory）。新規経路は、実LivingEntity・既存安全除外・Native/既存EFPI/外部/datapack不在を登録直前とfactory内で再確認し、同一typeの全対象variantに等価なRigが根拠付きで確定した場合のみ、型単位で固定fingerprintと世代を両論理側で共有して初期化する案を優先。異なるRigのvariantを型mapperで切替えない。事前のArmature/providerの既存所有権と登録/失敗時の復元、initializer/Animator・属性変更・tickの非侵襲性、既存Entity再attachをしないことが未証明。現状static client captureはserver初期化前の同一データ根拠を満たさないため登録保留（I6全同期は先取りしない）。登録を強行せず実Entityの観測証拠を取得して次の最小案を判定する。
次のForge限定確認は新CI成功後のJAR、同JVM flag、同テストワールドでSpider/Zombieと、静的PREPAREDだったcataclysm:coral_golem（またはender_golem）を近傍配置。旧Native保護とschema/非affine診断、UNOWNEDのLIVE owner/attached Patch/renderer/model/静的digestを照合する。戦闘不要。旧legacy/外部所有へ変化していれば上書きせず別の実LivingEntityを選ぶ。新ログを取得しても3動作適格/HUD/実Patch接続を認定しない。Neo実機の要否はこの結果後に判断。I1未完・I2禁止。


### 継続候補 正式FULL CI結果
Run 52181275396、対象 `c3fb7cbdc92ea7f60f12ae257ceb75741f852694`。Forge 125 suites/793 tests、NeoForge 121 suites/768 tests、失敗/error/skip各0、I1各10/10、Windows Gradle 8.8/9.2.1 bootstrap成功。両JAR検査・upload成功、I1_ACTUAL 6行は両loader・前候補一致。Forge artifact 18005001451、NeoForge 18005195273。継続開始から1 commit/7 modified files、削除・追加なし。3.5.0 HEAD 8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a unchanged確認。公開repo/外部原資産は書込みなし。修正のゲーム内到達は再観測待ちでありI1完了ではない。


## 限定実機観測2（Forge、ModelPart修正後）
提出 latest(20261227-223805).log、SHA256 4f26e34cb203e6057f5d83e17251017107236501099ed1f3e0fcc85417083643（原本非保存、JAR SHAログ未確認、c3fb7cbdの診断形式と一致）。世代1/497対象、87376 vertices、PREPARED131（全UNOWNED、投射物含む）、PROTECTED71、PENDING295、budget omission0。PREPARED bind max 7.152557381928659e-7、inverse max 1.4952363034520716e-6。ModelPart schema PENDING116→0、PREPARED47→131、vertex25456→87376。PENDING内訳：renderer非対応243、ModelPart rootなし41、Lionfish default pose未確定7、null/duplicate2、native inverse row2。実ゲームのModelPart修正成立を確認（全対象/variant保証ではない）。

| 実Entity | renderer modelClass | owner | snapshot joints/vertices | static match | attached native rig |
|---|---|---|---|---|---|
| Iron Golem | IronGolemModel | PROTECTED | 7/192 | SAME_STATIC_CAPTURE | 15 joints、前回digest一致 |
| Enderman | EndermanModel | PROTECTED | 7/168 | SAME_STATIC_CAPTURE | 21 joints、前回digest一致 |
| Spider | SpiderModel | PROTECTED | 12/264 | SAME_STATIC_CAPTURE | 11 joints、前回digest一致 |
| Zombie | ZombieModel | PROTECTED | 7/168 | SAME_STATIC_CAPTURE | PENDING ef:18 inverse |
| Coral Golem | Coral_Golem_Model (Cataclysm) | LEGACY_EFPI | 18/672 | SAME_STATIC_CAPTURE | PENDING ef:13 inverse |

5/5 LIVE snapshot取得、全5同世代static digest一致。実ゲームで選択されたrenderer/modelClass実名の証拠（Vanilla標準、CoralはCataclysm Coral_Golem_Renderer）。Coral instance d9951fbed6b07db1cc31f9ffa8785d1c283f8241be4599d2dc59b154c73b744d、静的UNOWNED PREPARED→PATCH TRACE REGISTERED EXTENDED_HUMANOID→実Entity LEGACY_EFPI LightweightHumanoidPatch。Ender Golemも同じ登録TRACEあり。静的ownerを実登録の根拠にできないことが実証された。新規UNOWNED LIVEなし、既存Patchを変更しない。Native inverse拒否の実値はZombie、Coral、登録BIPED/piglin全て row=[-0.0,0.0,-0.0,0.99999994]、余分なperspective成分なし。JARのgetToOrigin()は内部行列参照を返す（両EF版bytecode確認）。

### 継続候補 347d8b0220f8704e6f252116775bd227f5591707
GenericArmatureAdapter.captureNativeの既存Native inverse検証に限定し、m33の1との差がMath.ulp(1.0f)以下、perspective成分3つが厳密0、finiteのときだけ3×4係数を読取（外部行列の変更なし）。モデル空間bind独立逆算との既存残差checkは必須。local/FK/pose/新規Armature読取の厳密な行列条件は変更なし。GenericArmatureIntegrationTest既存10件内に実EF joint matrixの観測値、非改変、過大誤差、非ゼロperspective、inverse残差、不正数値の否定例を追加。実機再検証前の有限修正。正式FULL CI [52182610711](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52182610711) Forge 793/793・NeoForge 768/768・Windows全3成功。差分1 commit/2 modified files、Patch/Renderer/HUD登録変更なし。

### 次の限定証拠・接続判断
最新ログのPATCH TRACE登録53件に含まれず、静的UNOWNED PREPAREDの実戦闘Mob候補：minecraft:blaze（15 EF joints、bind/inverse 5.9604644775390625e-8、rig 4acca2b88cee3c8a37ac3768cea73d806661861b837abc94769bd8f951fe9b7e）、minecraft:silverfish（12 EF joints、両誤差0、rig 7554f765136c9fa92b1eedd7ece5da805c78853da7c834d0a8e550b1b1188e83）。TRACEにないことは未所有の証明ではない。新JARでZombie（inverse読取）、BlazeとSilverfish（LIVE owner/attached/同世代static照合）を限定観測、戦闘不要。Native/legacy/external/unknownなら保護、未所有でも両論理側の同一rig・型variant・初期化/登録/rollback契約が未証明なら登録保留。Neo実機未実施。I1未完、I2未着手、13/41。現在の阻害は実Entity取得ではなく、新規Patch所有・初期化・反映および両論理側の構成契約。

### 正式CI完了
Run 52182610711、head 347d8b0220f8704e6f252116775bd227f5591707、Forge 125 suites/793 tests、NeoForge 121 suites/768 tests、各failure/error/skip 0、I1既存10/10、I1_ACTUAL6行同一、Windows Gradle8.8/9.2.1成功、JAR検査/成果物成功。Forge artifact 18005082010、NeoForge 18005660267。3.5.0 HEAD unchanged照合、公開repo/外部資産変更なし。I1実機新規Patch反映未達のため正式完了保留。


## 限定実機観測3（Forge）— 対象探索終了
提出 latest(20261227-225132).log SHA256 4c1ca43719bd5443317686756726dbbd57089857b9cb76a5b25ef68ee36e0b54（原本はrepo非保存、JAR SHAはログ未記録、347d8b02の診断形式と整合）。世代1、497対象/87376 vertices、PREPARED131、PROTECTED73、PENDING293、budget omission0。全4 LIVEのmodel digestは同世代静的取得と一致。

| Entity | 実Model | owner / attached | Source joints/vertices | 独立EF joints / bind・inverse最大誤差 |
|---|---|---|---|---|
| Silverfish | SilverfishModel | UNOWNED / none、native ABSENT | 11/240 | 12 / 0・0 |
| Blaze | BlazeModel | UNOWNED / none、native ABSENT | 14/312 | 15 / 5.9604644775390625e-8・同値 |
| Zombie | ZombieModel | PROTECTED / ZombiePatch | 7/168 | attached native 20、取得成功 |
| Coral Golem | Coral_Golem_Model | LEGACY_EFPI / LightweightHumanoidPatch | 18/672 | attached native 20、取得成功 |

Silverfish model digest e08388fe820687aa33c93728bc737741df9d50d800fbc5e8d8e000850e47e692、detached rig 7554f765136c9fa92b1eedd7ece5da805c78853da7c834d0a8e550b1b1188e83。Blaze model digest 4e1b673d6168df80487299f7d7b016f3bbc917ae497c44a9a39e8de37a2dc70d、detached rig 4acca2b88cee3c8a37ac3768cea73d806661861b837abc94769bd8f951fe9b7e。登録BIPED/piglin native captureも成功（20/22 joints）。前回inverse拒否解消の実機証拠。新規実Entityは未所有であることを client LIVE観測で確定したが、server ownership/新規Patch適用は未確認。ユーザー指示により追加対象探索を終了。Silverfishを第一検証対象（小骨格、残差0）、Blazeを既観測予備とする。IDは検証対象の選択であって製品の固定対応表ではない。497件全成功・その他のモデル取得拡張はI1のゲートにしない。

## 最小Patch接続案（I1継続、実装前）
PREPAREで取得済のEF Forge20.15.5/NeoForge21.18.0 JARから、今回の阻害契約に限り以下のクラスを照合。外部JAR/逆アセンブル本文はrepo非保存。

| 契約 | 照合した実API・必要条件 |
|---|---|
| Armature | Armatures.getArmatureFor は型単位mapperのAssetAccessor.get→deepCopy。registerEntityTypeArmatureはputで、公開removeなし。型mapper・Patch provider双方の所有権を別に検査。既存owner/不明を拒否し、元Armatureは変更しない。 |
| Forge | EntityPatchProviderはCUSTOM_CAPABILITIESをCAPABILITIESより優先。CapabilityEvents.attachEntityCapabilityはprovider選択後のonConstructedをfactory例外処理の外で実行してからaddCapabilityする。factory内部だけのtry/catchでは初期化失敗を処理できない。 |
| NeoForge | CommonEntityPatchProviderはdatapackCapabilities優先。AttachmentEntityPatchProviderがPatchを保持しVanillaEntityEventHooks.onConstructが後で初期化する。Forgeと同じ時点でfactoryから初期化してよいと仮定しない。 |
| Animator | LivingEntityPatch.onConstructed→型Armature取得→Animator生成→initAnimator→postInit。ClientAnimator.postInitは既定motion/layerを使用するため空mapを安全とみなさない。Animations.EMPTY_ANIMATIONは実APIの空Clip候補だがIDLE/DEATH・postInit・外部イベントとの互換性は自動検証必須。BIPED Clip流用禁止。 |
| 属性・Tick | onJoinWorldはWEIGHTが0なら書込。Forge tick、Neo preTickはstun/death/Animator処理を含む。通常AI・HP・weight・位置・攻撃・death等を変えない検証用の独立inactive LivingEntityPatchを選ぶ。MobPatchのAI追加なし、描画overrideなし、stun/通常再生なし。初期化済状態・必要属性・damage hook/EFイベントの実契約を否定例含め検証し、単にsuperを省略して安全扱いしない。 |
| 既存fallback | EF global-stun fallbackをprovider追加が抑止する可能性あり。既存gamerule・外部providerを保護。安全なfallback維持または非適用条件を検証できないなら登録しない。 |

選択案：既存Native/専用/他Mod provider・mapperを変更しない、独立inactive bridge（後続のアニメーション実行はまだ行わない）。事前検証済不変descriptorから独立Armatureを組み立て、型単位で単一Rigを取り扱える対象だけを許可。型内variant不明/複数矛盾は保留。登録は生成開始前の安全な境界で、両mapが空であることを再確認→自分のArmature accessor→自分のproviderを登録→双方identity照合→生成許可。登録失敗・例外・世代変更時は自分のidentityのみ比較撤去、第三者の後発登録に触れない。既存Entityを付け替えず、稼働中世代を無条件で交換しない。Forge/NeoそれぞれEF実初期化境界で、失敗しても半初期化Patchを公開/保持しない仕組みが必要（実際の安全なhook選定・テストは未完）。通常イベントがinactive Patchを戦闘対応と誤認する場合には入口で防止し、回帰を検証するまで適用しない。3動作適格、体幹/HUD、Clip/CE/Rendererは未接続。

## 承認依頼：I6-pre（I1に必要な同一Rig前提のみ）
現行GenericModelPreparationは物理client専用、RendererDiscoveryReportProcessorの既存OP報告は主に型集合・環境hashであり、同一Rig内容のserver証明ではない。片側だけの型登録は安全でないため、次の最小前提の先行を提案する（**まだ実装・承認されていない**）。
- Java17 commonの不変Rig descriptor（型、座標・joint階層/Bind、Rig fingerprint、model fingerprint、世代、検証結果、session identity）。serverが受入/凍結/commitを管理、client側は同じdescriptorと生成済EF joint/bind/identityを照合。双方不一致・世代不明・使用中variant不明なら不成立。
- 初回は明示opt-inのローカル統合serverの単一対象、同一JVM内でsession限定の受渡し・server権威のcommit gateを使用する案。クライアントだけの成功をserver認証と扱わず、別論理側の生成結果を独立観測。world start、reload、切断/終了のepoch失効、既存Entity/mapperの撤去条件を先に確定。安全な事前同期/生成境界が確立できない場合は適用しない。LAN公開やremote/dedicatedでこの試験経路が動かないことも必須、隔離できなければ実装を停止し再提案する。診断flagだけで登録を発動させない。
- full I6（remote transport、OP/tracking認証、clip証明、実再生同期）およびI2以降の機能は先取りしない。I6完了やロードマップ変更にしない。承認後のみ実装する。

次：I6-pre承認後に最小bridge・両loader登録/失敗境界を実装、実EFクラス自動テストで同一rig・独立armature・所有権優先・属性/Tick/死亡/描画/HUD非介入・初期化失敗/競合/古い世代/再登録/終了/remote拒否等を確認。正式FULL CI後にユーザー実機をまとめて1回依頼する方針（Silverfishのserver/client attached Patch、同一rig/世代、Animator、AI、HUD非表示、Native/legacy対照、終了復元）。実装で阻害契約が判明したら無理に登録せず報告。今回の観測3は新規Patch未接続・未反映、I1完了保留13/41、I2禁止。現行実装HEAD 347d8b0220f8704e6f252116775bd227f5591707/CI 52182610711 のまま、今回コード変更・新規CIなし。


## I6-pre 限定実装（承認済、I1内、完了保留）
ユーザー承認に基づきI6-pre先行機構のみ着手。開始 347d8b0220f8704e6f252116775bd227f5591707、候補 a0080ac3d3d7e7b1a9e8c50fceeceb9379d80530（1 commit/3 files、追加2・変更1・削除0）。I1の進捗13/41、I2禁止、I6全体の完了/先行はしない。対象探索は終了、Silverfish第一候補、追加モデル観測なし。

- common Java17 `LocalRigAdmission`：不変Descriptor（独立source ModelSnapshotから再計算した4 fingerprint、型/variant/world/session/generation）、server boundaryの独立取得必須、requestと同一snapshotを拒否、AUTHORED variant/骨格/geometryと予算の検査。server threadでprepare/recheck、両map owner未所有必須、独立source再取得でfingerprint確認、session/世代・private環境・競合/例外で候補失効。closedは復活不可。READYは**有限pre-registration candidate**であってEF登録権限/原子性/実機の証明ではない。boundary実装が信頼できる事実を供給することが前提で、同一参照拒否だけではクライアント由来の複製を識別できない。実Minecraft server boundary未実装・runtime callerなし。全環境で新規登録は未接続（LANやdedicatedで実装済の無効化保証と混同しない）。
- `LocalRigAdmissionTest` 10件：実Minecraft SilverfishModel.createBodyLayer().bakeRoot()を独立に2回取得、有限fixtureの明示variant、11 source joints/12 EF joints、独立EF Armature/Root、binding・captureNative fingerprint一致、bind/inverse許容内。実EF Armature検査は成立するが実Client/ServerスレッドでのEntity付着ではない。source欠落/同一参照/variant不明・相違、両owner競合とlate conflict、専用/LAN/remote/隔離未確定、epoch/type/close、wrong thread/foreign candidate、再取得差・例外、偽fingerprint・旧candidate拒否。環境とownershipはテスト境界模擬。実world/Animator/mapper rollbackの検証ではない。
- NeoForge既存main/test animation/core/** includeで新規2 class対象。verify_foundation_core_tests.pyに10件必須登録。旧コード/依存/Renderer/HUD・Patch/Map変更なし。ローカルのJava21 javac source/target17構文コンパイルと合成smoke 7条件成功（release17 boot classpathなしのため正式Java17証明はForge CIのみ）。

### 実接続停止理由（明確な不足条件）
1. **source authority / variant**：GenericModelPreparation.captureModelは物理client classで、staticVariantはUNKNOWNを明示。LIVE一致は実モデルの一観測であり型内variant全域もserver正当性も証明しない。既存OP報告はRig rootの独立取得ではない。現在ServerBoundaryをこの情報だけで実装するとユーザー承認条件違反。有限テストは独立bake入力が一致することのみ証明した。runtime READYを付与しない。
2. **public attachment / rollback**：Forge CapabilityEvents.attachEntityCapabilityはfactory catchの外でonConstructedしてaddCapability。Neo AttachmentEntityPatchProviderはentitypatchをprivate fieldに保持した後、VanillaEntityEventHooks.lambda$onConstruct$0がuninitializedならonConstructedを呼ぶ。Neo LivingEntityPatch constructorはExpandedSyncedDataを生成してAIRBORNE/ASSASSINATION_RESISTANCE/STUN_SHIELD/MAX_STUN_SHIELD等を登録、onJoinWorldはWEIGHT変更。単に登録factoryでcatchするだけでは半初期化Patch公開を防げない。未確認のprivate field書換えや型mapperの無条件removeをしない。
3. **inactive patchもEF戦闘経路を変える**：Forge EntityEventsのLivingAttackEvent・Neo VanillaEntityEventHooksの被ダメージ処理はLivingEntityPatchの存在でtryHurt分岐、nullの場合は元amountのAttackResult.success。Forge stun処理はapplyStun以前にsetStunReductionOnHitや条件付き音/particleも行う。overrideRender=falseやapplyStun=falseだけでは通常ダメージ/状態の非介入を証明できない。ClientAnimator.postInitはcurrentMotionのaccessorをBaseLayer.playAnimationInstantlyへ渡し、addLivingAnimationはcheckNullでnull/empty accessorを拒否。EMPTY_ANIMATIONの実postInit安全性未確認。BIPED流用・super単純省略はしない。
4. **local-only / lifecycle**：privateを証明するMinecraft実ライフサイクルhookなし。LAN公開後に以後のfactory呼出を拒否しても、既付着Patchや型mapperを消せない。実World/Reload/Session/公開直前の隔離と両mapのidentity-safe rollback未確定。従って本番登録を行わない。

代替案（既承認I1範囲で実証できる場合のみ）：サーバーが明示opt-in試験sessionを管理し、同一JVMで信頼済のローカルVanillaモデルfactoryから独立bake、実Renderer/variantとの照合・世代確定を実装。独立根拠を得られない型は保留。LAN公開を開始前に遮断できる局所hookと、既存Entity lifetime/mapper/providerの自己identity撤去条件を先に立証。双方のEF初期化境界で外部公開前の完了または自身のみの失敗復元を実検証し、EF戦闘イベントの非介入経路を確認する。実装範囲がEF登録機構全体やfull I6へ及ぶなら別承認。現時点で実Entityへの接続・Animator実行到達は未実装、追加実機ログ要求なし、新規実Patchを反映できるJARができるまで次の実機を依頼しない。

### 正式FULL CI
[Run 52186031589](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52186031589) push対象 a0080ac3d3d7e7b1a9e8c50fceeceb9379d80530。Forge Java17 126 suites/803 tests、NeoForge Java21 122 suites/778 tests、新規各10/10、failure/error/skip 0（実jobログ）。Windows Gradle bootstrap成功、両loader JAR検査/成果物upload成功。全3ジョブ成功。CIは純処理境界および有限実APIテストの証拠であり、実Patch未登録のまま。I1/I6-pre完了保留。3.5.0固定・公開repo変更なし。

## Patch非介入・初期化境界の追加監査（I1継続、完了保留）
開始 a0080ac3d3d7e7b1a9e8c50fceeceb9379d80530、候補 c591ccfdb9a7b56a4c04bedaf4124561f460669e（2 commit/4 files、新規test 3・検証script変更1・削除0）。Silverfish以外の対象探索、追加実機、runtime登録、I2/full I6先行なし。LocalRigAdmissionと既存戦闘/Renderer/HUD本番コードは無変更。Forge EF20.15.5 / Neo EF21.18.0 の既取得JARから今回の限局根のみを確認（原JAR/逆アセンブル非保存）。

### 実API比較・否定証拠
| 契約 | Forge | NeoForge | 判定 |
|---|---|---|---|
| 被ダメージ | EntityEvents.attackEvent: Patchがnullならsuccess(amount)、存在すればtryHurt→dealtDamage；既定状態はsuccess、EntityStateで拒否可能 | VanillaEntityEventHooks.onDamageIncomes: 同様。tryHurtはさらにTAKE_DAMAGE_INCOMEをlocal/global listenerへpost、cancelでMISSED | 同額でもイベント/状態の差。tryHurtだけpass-throughにしても非介入でない |
| 加害側base damage | getModifiedBaseDamageは入力値を返す | MODIFY_ATTACK_DAMAGEをpost、計算結果を返す | Neoではイベント副作用を別検証 |
| Stun | EntityEventsのhurt処理；HurtableEntityPatchの存在による分岐 | onCalculateDamagePreの同種処理 | 条件付音/particle、setStunReductionOnHit（stunReductionDecreases/stunTimeReduction書込）がapplyStunより先。applyStun自体も元Entityの位置関連fieldを書込。override falseだけでは戻せない |
| 死亡 | LivingEntityPatch.onDeath→Animator.playDeathAnimation | 同様 | 描画override=falseでも死亡再生命令。既定fallback BIPED_DEATHは汎用Rigへ無条件適用禁止 |
| 属性/Tick | onJoinWorldのWEIGHT=0時書込、tick・Animator・Stun・死亡処理 | 同様、preTickおよび実Entity constructorのExpandedSyncedData登録 | HP/AI/移動を含む実Entityの非介入は未証明。fixtureのno-opで代替しない |
| 初期化 | CapabilityEvents.attachEntityCapabilityでfactory catch外のonConstructed→addCapability | AttachmentEntityPatchProvider constructorがentitypatchを保持、その後onConstruct hookがonConstructed | Forge例外の伝播とNeo半初期化保持を区別。どちらも公開前の原子性を保証しない |
| 型Mapper/provider | registerEntityTypeArmatureはput、getArmatureForはdeepCopy。CUSTOM_CAPABILITIES優先 | 同様、datapackCapabilities優先 | 空確認だけでは登録競合/失敗/撤去の原子性を保証しない |

A案（限定inactive LivingEntityPatchの早期登録）：直接tryHurtの戻り値を揃えること・detached Animator初期化には有限成立範囲があるが、EFイベントがPatch存在自体で分岐するため、非介入方式として**不採用**。B案（遅延接続）：未公開のRig/Armature/契約検証は採用可能、実Entity公開後の差を解消する機構は未成立。既存Entity再Attach、広域getEntityPatch改変、無条件mapper removeは採用しない。現在はBの未公開準備までとする。

### 実装（test sourceのみ）
- 両loaderの `DetachedGenericPatchFixture` が実EF LivingEntityPatch/ClientAnimator/ServerAnimatorを使用。Silverfish実bake→GenericArmatureAdapter 12 joint、独立Armatureを供給。EF実super.initAnimatorと明示EMPTY_ANIMATIONのIDLE/DEATH、実postInitを呼ぶ。NeoはEF preview相当のfake entity/null constructor。実onConstructed/onJoinWorld・実Entity/Tick/死亡再生/registry書込みは行わない。fixtureのno-opやrecording Animatorは本番安全性の証明ではない。
- common `GenericPatchContractTest` 10件：正常有限amountとBLOCKED/MISSED、passthroughの境界float、client/server Animator、継承死亡要求（BIPED_DEATHを発行することのみ捕捉）、実EF bytecodeの被ダメージ/Stun/属性-Tick-死亡/初期化とmapper/provider検査4件。DamageSourceに依存しないstateのみの有限比較（source=null・実registry未起動、実戦イベント同等性は未認定）。Neo既存animation/core/** test対象とCI verifier必須10件を登録。
- 初回CI 52187596786：両loaderの4件失敗（DamageTypeのRegistry bootstrap未実施による3件、Stun監査1件は実setStunReductionOnHitにないgetStunArmor呼出を誤要求）。修正commit c591ccfdb9a7b56a4c04bedaf4124561f460669e でsource非依存テストにスコープ限定、実際の2 field書込を検査。許容値緩和や失敗テスト削除なし。ただし実DamageSource/実worldの検証は後続必須。
- 正式FULL CI [Run 52187939879](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52187939879) 対象 c591ccfdb9a7b56a4c04bedaf4124561f460669e、Forge 127 suites/813 tests・NeoForge 123 suites/788 tests、新規各10/10、failure/error/skip各0、両JAR検査・artifact upload成功（実jobログ）、Windows 成功、全3ジョブ成功。初回Run 52187596786はForge/Neo各4件失敗、Windows成功。

### 次の接続判断（未実装・要安全条件）
- Bを延長して、本来の3動作の技術的成立とserver権威・登録境界が満たされるまでPatchは非公開。接続後の非介入は別契約。必要ならEFの対象イベント呼出箇所に限り、EFPI自身の所有・世代・active契約で判定しinactiveの場合は元のnull/fallbackと同じ経路を通すAdapter/Mixinを設計する。全体のcapability lookupを隠すのは不可。Native/外部/専用は元経路のまま。被ダメージ/加害側/属性/Tick/死亡/Join/同期・global stun fallbackを列挙し、実Entity対照で正常・失敗・解除を検証する。未証明の全域変更は別承認。3動作成立を早期登録の前提に変える場合、I1→I2–5依存の設計変更も別承認。
- 初期化前に型mapper/provider双方を所有確認し、自己identityと世代を保持。原子境界が証明できなければ登録しない。失敗/競合時は自身が書いた値と一致する場合だけ撤去（第三者後発値を戻さない）。既存private mapに対し外部writerも含む原子性・ライフサイクルが未確認のため、擬似Mapテストだけで実復元を認定しない。Forge/Neoそれぞれ例外後に半初期化が公開されないことの実証が必要。
- Server独立sourceは未成立。LocalRigAdmissionは維持。共通のserver-safe定義から両側が独立Rigを再構築し、client実Rendererのvariant/geometryと照合する案を優先（client Renderer/ModelPartをserverにロードしない）。実Renderer同一とserver信頼根拠は別。既存の2回bakeは同一性だけを示す。
- LAN公開前の失効・既存Entity/mapper/provider撤去、または試験session公開不可の確実な境界は未成立。新規登録全環境停止中であり実隔離機能の検証と混同しない。
- 優先判断：これ以上detached成功のみを積み重ねても登録後のイベント差・atomicityを解消しない。次に局所event境界＋loader別公開/rollback境界の成立を有限検証するか、早期Patch登録を前提とする設計の再検討を行う。実行可能なJARを作れるまでは追加実機を依頼しない。I1b実Patch未接続/実行到達なし/反映なし、I1/I6-pre完了保留13/41、I2禁止。

## I1 公開境界・工程依存の再設計（承認済み調査、実公開は禁止）
開始 c591ccfdb9a7b56a4c04bedaf4124561f460669e、候補 d7c7baf11e88a06f9eac85f281e9594d45438310（1 commit/5 files、既存5変更・削除0）。A早期inactive登録は正式不採用、Bは未公開準備に限定。Silverfish第一、Blaze予備。追加Mob探索/ユーザー実機なし。13/41、I1/I6-pre完了保留、I2以降着手/工程変更なし。

### 3方式の可否（既取得依存JARの確認済根を再利用、CE呼出し順のみ限局照合）
| 方式 | 結論・根拠 |
|---|---|
| 事前準備型 | 採用。実model snapshot、独立Rig/Armature、EF登録列挙、CE Type key/actor/victim/offset/rotationOffset/totalTickは対象Patchなしで読取可能。正準binding、reuse/要求、実行契約は登録一覧と別。F8 plannerはmissing Facts、canonical、pair許可集合が全部揃うまでPENDING。 |
| 限定公開型 | 第一候補の設計、未成立。新Entityの通常EF provider/fallbackを優先し、真に未所有・適格・同一Rig/世代に限り完全初期化後に公開。型mapへの動的書込より、所有Patch専用のper-instance Armature供給と局所provider境界を優先検討（下記）。 |
| 実行時連携型 | Native/専用/外部Patchの既存経路は維持しC方式(native Type/task + Mob pose)を優先。未所有SilverfishのPatchなしnative taskは不成立：両CEのtryExecute/tryAssassinate/entityForceExecute（明示Type overload含む）は両Patchを取得しnullで終了。ExecutionTaskも自身で両Patchを取得しplayAnimationSynchronizedを使用。独自Task/時計、lookup全体の偽装、強制再Attachは行わない。 |

### 事前取得と実選択の循環
- Forge CE2.3.8.1 / Neo CE2.3.8のExecutionHandler.getExecutionType(executorPatch,targetPatch)は実main hand CapabilityItem、Item、WeaponCategory、Styleを取り、item優先→category fallback、対象EntityType/entity-specific→datapack entity、CustomExecuteEntityの条件/callbackを経てTypeを返す。tryAssassinateはExecutionTypeManager.getAssassinationType(executorPatch,targetPatch)を実行する（ForgeのInteger overload、NeoのServerPlayer overload）。isTargetSupportedはCustomExecuteEntity.canBeExecuted、さもなければHumanoidArmature。canAssassinateは実状態・effect等を参照。Type登録getterはこれらの実選択の代替でない。既存両loader ExecutionRangeMixinは実resolver returnの観測/専用・旧対応を保持。null Patchでresolverを呼ぶ、名前でTypeを割当、無関係pair置換は禁止。
- 依存: I1 model/EF Armature → I2 mesh接続、I3 actual guard accessor、I4 actual CE Type/task契約 → I5 all-three admission / HUD。旧要求では I1実Patch公開→I3/I4実選択→I5全3動作成立→I1公開許可 の循環。I6-pre server独立source/variant/epochも公開前必須。単なる登録一覧は循環解消にならない。
- **別承認提案（工程数41維持、正式完了の二重計上なし）**：I1実公開を保留したままI3/I4の読取・契約抽出とI2の純準備接続設計、I5の事前候補集合証明だけを限定先行（実Renderer切替、実Clip再生、実Task、HUDは未着手）。実行前にactor/weaponを確定できないため、DESIGN.6基本admissionとruntime gateを分ける。基本admissionには供給元が明示的に保証するselection-domain/再利用契約からの有限許可集合（実登録ID/Accessor/Type identity、条件、対象variant/世代、3clip共通rig/mesh、event/death/timing、未確定ならPENDING）を使えるか検証する。現行Fact.SELECTIONやPolicy.allowedの証拠を捏造/緩和しない。CE提供の独立根拠が取れない候補は不採用。将来の実player actionでは実resolverを従来通り1回評価し、許可済みidentityと完全一致した時だけ実行、未許可/変更時は拒否しRigを変更しない。実Type/task/damage/死亡やguard実再生の認定は公開後の別ゲート。明示許可集合で基本admissionが成立しても現在は実公開不可。I1〜5の実施依存、I1完了条件の調整が必要なら承認を得る。正式工程順・完了条件はこの変更で変更していない。

### 公開・撤去の境界（設計候補、実装/成立未認定）
既存実APIで両mapの原子的書込/撤去は保証なし。型map 2個を書換える方式を第一候補から外し、**型mapに書かないper-instance方式**を検討する。Armatures.getArmatureForの型map依存は、所有 generic Patch のLivingEntityPatch.onConstructed内部の当該呼出しだけを、事前検証済み独立Armature供給に差替える局所Adapter/Mixin候補。全体getter/他Patchは変更しない。既存Native/専用/外部 factoryが存在する、またはfallback GlobalMobPatchが生成される場合は元Patchを維持。factoryのnull返り/例外を未所有と混同しない。
- Forge: EntityPatchProvider constructorはCUSTOM→標準mapを選択、factoryがないとGLOBAL_STUN ruleでGlobalMobPatchを生成。既存CapabilityEvents.attachEntityCapabilityでonConstructedがfactory catchの外、addCapability前。自身のみ、元providerのmap/選択/fallback確認後かつCapability公開前に検証済みPatchを準備し、元初期化契約を正確に1回だけ通す境界を候補とする。例外で自身を外すだけでEntity副作用が戻るとは限らない。実Entityデータ/属性/イベント前後比較が必要。
- Neo: CommonEntityPatchProviderはdatapack→標準map優先。factoryがなければ同じGLOBAL_STUN fallback。AttachmentEntityPatchProvider ctorがgetCapability結果を保持してからonConstruct hookがonConstructedを呼ぶ。LivingEntityPatch ctorはExpandedSyncedDataを自身に生成/登録、onConstructedはArmature/Animator/postInit、EntityPatch.onJoinWorldが初期化flagを設定。保持前に初期化全体を安全に完了できる時点と、後のonConstructで二重初期化を防ぐ自己専用状態の境界を検証する（既存initialized flagを書換えない）。成立不能なら公開しない。
- 自己のper-entity準備所有・epoch pin、失敗時は未公開物を破棄。型map書込を避けられれば第三者mapの巻戻しそのものが不要になる。ただし既に公開したPatch/ExpandedData/Animator・他mod参照の原子撤去は別問題。LAN公開前に確実に終了/撤去できる境界、または承認済み試験sessionのLAN公開拒否を必要とする。Reload・World終了は新規生成/旧証拠利用を停止し、既存Entity lifetime終了・同期/参照解放の確認なしで再登録/転用しない。live detachを行わない。信頼できるserver-safe model定義と実renderer照合は未成立。I6-preは依然有限判定のみ。

### イベント差分と将来の対照条件
前回確定のtryHurt（Neo TAKE_DAMAGE_INCOME/加害側MODIFY_ATTACK_DAMAGE含む）、Stunのpre-effectsとreduction/座標、死亡要求、WEIGHT/Join、Animator/Tickを再解析せず使用。新確認はGlobal Stun fallbackとCE入口（上記）。元Patchなしと同じnormal経路を維持する候補は、EFPI所有かつ当該3動作以外の局所イベント呼出し箇所を元null相当の分岐へ通す方式。実EF/CEの正常・異常でイベント呼出回数/通知/cancel、ダメージ/HP、副作用（SE/particle、state/属性、位置・AI・Tick、死亡、global fallback）を実Entity対照で検証する。通常死亡/AI/他stun等を独自再実装しない。全Capability lookupを隠さない。任意外部ModがPatch存在自体を判定する場合の普遍的非介入は保証できず、未証明環境は保留。自己Patchに限る局所hook位置、public-before-init/rollbackの実証はまだない。新規実Patchは登録しない。

### 最小実装・正式検証
既存サーバー側RuntimeAnimationRegistry.rebuild/clearのactive/generationに連動する、OP明示コマンド `/efpi_animation_audit inventory`（既存target引数も維持）を追加。Minecraft server threadを確認し、Patch lookupやRenderer/モデル要求をせずRegisteredActionReader.captureForPreparationを呼ぶ。登録EF ID/CE Typeキー/役割/participant/timingを捕捉、解決済み3動作候補のparticipantだけ最大128 unique clipまでraw fingerprint読取（超過は全clip読取保留・incomplete）。外部の任意callbackやresolverは呼ばない、source death lookupもこの経路では延期。候補以外のassetはIDのみ、binding/選択/再利用は未付与、結果は4行の有限scalar報告でpublication=NOT_AUTHORIZEDかつruntimeSelection=NOT_EVALUATED。サーバー登録の書込み・恒久cache・自動tick呼出なし。既存F8 full captureは維持。これは本番診断コード接続であり、実機command到達/登録済EF clip取得は未観測。コマンドをユーザーに実行要求しない。
- RegisteredActionInputTestに3件（実依存登録read-onlyと未解決保持・raw cap、合成成立候補の技術Facts≠runtime選択、実Brigadier command treeで両入口保持）。Neo existing includeとCI gate更新、非付着Patchテスト追加なし。
- [正式FULL CI 52189888801](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52189888801) 対象 d7c7baf11e88a06f9eac85f281e9594d45438310、Forge 127 suites/816 tests、NeoForge 123 suites/791 tests、RegisteredActionInputTest 各6/6（増分3/3）、failure/error/skip各0、両JAR検査/artifact upload、Windows Gradle成功・全3ジョブ成功（実jobログ照合）
- 実ヘッドレスの証拠：両loaderのI1_PREP行一致：generation29、inventoryComplete=false、EF assets=0、issues=16、guard resolved/unresolved=0/0、CE execution 0/6・assassination 0/2、rawParticipants/canonicalVictims/completeFacts=全0、publication=NOT_AUTHORIZED、runtimeSelection=NOT_EVALUATED。未取得EFを登録済み資産成功とみなさない。実資産取得はロード後の実行経路で後続確認。I1b本番Patch未接続、I3/I4再生/Task未接続、I2以降の正式開始・完了はなし。3.5.0/公開repo/原資産無変更。
