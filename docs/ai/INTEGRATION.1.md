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
