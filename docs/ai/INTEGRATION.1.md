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
