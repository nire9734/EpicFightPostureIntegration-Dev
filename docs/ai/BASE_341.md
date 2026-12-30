# 3.4.1基準 BASE

> 現在の処理仕様・ソース入口は [現行アーキテクチャ](current/ARCHITECTURE.md) を参照。この文書は3.4.1基準の実測・再現記録として管理する。

## BASE.1 固定点

公開3.4.1は `e45ab97f302014ed0befeac5654a4663c9977b82`。旧 Dev `base-3.4.1` はこのコミットの直系。現行 Dev main はこの実装を統合したもの。新しいリリース版は未定。Forge 1.20.1 / 47.4.10 / Java 17 / Gradle 8.8、NeoForge 1.21.1 / 21.1.264 / Java 21 / Gradle 9.2.1。EF/CEのCurseMaven file IDはForge 10509594/10130990、NeoForge 10567689/10081971。実観測はForge、Cataclysm 3.31・Lionfish 3.0・Curios 5.14.1+1.20.1。4.0.0はコード `b6842911435082b4080937c6b0bcb6de527cba9a`、管理文書 `a6d6dcd`、旧進捗13/41。[研究終了時のHANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/a6d6dcdfb0ed6befaefc0ed31ec430498ce6e272/HANDOFF.md) ／ [ATTACH.1–6](I1_ATTACH.md)

## BASE.2 実装とデータ経路

| 段階 | 3.4.1の経路 | 研究成果の用途 |
| --- | --- | --- |
| Renderer・分類 | Forge `HumanoidClientDiscovery.scan` がDispatcherのLiving rendererを調査。Vanilla `HumanoidModel`、`SpiderModel`、`HumanoidBackendRegistry.scan` の拡張型を分類。外部Patch・除外・複数候補を処理。NeoForgeは `NeoForgeRendererDiscoveryClient`／`NeoForgeHumanoidRendererRegistration`。 | 入力世代と所有権を観測。既存の除外・競合保留を維持。 |
| モデル取得 | ModelPart／LionfishアダプタがBind・階層・面境界を取得。Lionfishはリフレクション名が補助。Geckoはbaked geoとBind操作、実個体のモデル準備を使用。 | 面所有・可視状態・元運動・独立器官を判定仮説に使う。 |
| 意味・Descriptor | 拡張型は `ConservativeHumanoidSemanticAnalyzer` と `HumanoidGeometryInference` を経由し、`HumanoidSkeletonResolver` が `HumanoidSkeletonDescriptor` を完成。元ノードと推定値を記録し、途中関節を補完。 | 部分構造や分岐を比較し、名称や形状スコア単独の誤判定を検証。 |
| Pivot・軸 | `HumanoidArmatureFactory.create` はBIPEDのID・階層・モデル空間軸を保持し、Descriptorの位置にPivotを移して親相対Bindと逆Bindを再生成。 | 元Pivot、軸、局所運動、頂点への伝達を分けて測る。 |
| Mesh・Weight | `*HumanoidMeshAdapter` が位置・法線・UVを変換。 `HumanoidSkinWeightResolver` が意味的所有部位と面上の位置から剛体・補間Weightを生成。 `SkinningSubdivision` が境界を分割。 | 生成面と元面の対応、境界離隔、せん断、局所Weightを計測。 |
| 装備・可視性 | `ModelPartAlternateGeometry` が排他的な代替部位を常時Meshから除く。 `ModelPartAttachmentPlan`／`ModelPartDynamicAttachmentRenderer`／`GeckoAttachmentCore` が別途描画。 `SourceModelPreparation` と `LivingRenderLayerBridge` が元状態・防具Layerを扱い、 `LayerPoseOverrideContext` で状態を復元。 | 4.0.0の武器・従属面の誤保護を反証として保存。既存のLayerと可視判定を維持。 |
| 登録・個体 | Forge `VanillaHumanoidClientCompat.onAddPatchedRenderers` → `HumanoidBackendRegistry.registerRenderers` → `VanillaHumanoidCompat.registerDiscoveredAtRuntime`。個体factoryで `AutomaticPatchSafety.attachmentDecision` と設定を評価。NeoForgeは `NeoForgeAutoCompatibility` と対応Renderer登録。 | type登録・実Patch・Armature・Renderer選択を個別観測。multipart vetoと外部所有を維持。 |
| 動作 | ガードブレイクはPosture処理から `getHitAnimation(NEUTRALIZE)` と既存Fallback。CEは処刑を `ExecutionHandler.getExecutionType`、暗殺を `ExecutionTypeManager.getAssassinationType` で選ぶ。 `ExecutionTask` の被害側再生は `Type.executedAnimation()`。Spider・Golemは既存サポートで調整。 | 選択Accessorと実PatchのArmature・実メッシュを関連付ける。 |
| 同期・切替 | Forge `BridgeNetwork`／`HumanoidDiscoveryServer`、NeoForge `NeoForgePostureNetworking`／`NeoForgeRendererDiscoveryServer` が要求・報告の権限とセッションを検証。EF／CEがAnimatorを同期。 `HumanoidRenderState`／`NeoForgeHumanoidRenderGate` は状態でRendererを切替。 | 既存の同期・権限・状態解除・Yaw・Renderer切替を維持。専用サーバーと隔離Clientの証拠を区別。 |

## BASE.3–6 ローカル再現

下のコマンドを現行Dev main（またはその作業ブランチ）のルートで実行する。`-Mods` に上記3つの既存JARがあるフォルダを渡す。`-Gradle` で既存8.8の `bin/gradle.bat` を指定できる。隔離Clientは専用ワールドを作成し、取得後に終了する。project cacheと出力は実行単位で分離する。

```powershell
py -3 -m unittest discover -s tools/base -v
powershell -File tools/base/run_forge.ps1 -Mods '<local mods folder>'
py -3 tools/base/replay.py '.efpi-local/<run>/capture' '.efpi-local/<run>/preview'
Start-Process (Resolve-Path '.efpi-local/<run>/preview/index.html')
```

`inventory.json` にRenderer、実Patch所有者、分類、拒否、拡張Descriptorとアクション選択。個体別JSONに実Armature、Bind、UV、法線、Weight、実Animator姿勢、60Hzの登録Clip評価と元Rendererのベーステクスチャ頂点。オフラインCPU SkinningはEFの頂点APIとCPU drawの座標・UVを照合する。プレビューはBind、骨格、Wireframe、地面、シーク、元Renderer表示を備える。生データは `.efpi-local` に残す。

`quality.json` は親子のBind近傍点ペアの離隔増分、局所回転軸、面積・辺・角度変化、Root位置、モデル地面からの高さ、4Hzの新規交差候補を出力。交差候補はBind上の既存交差を差し引く。共面、接触、混合Weight面、同一支配関節内、時間サンプル間は評価外。既知の正解方向や意図した振幅は今後の比較入力。モデル原点の高さとワールド接地を区別する。細い面の比率は元の面サイズに敏感。

採取したClipは実際の被害側Accessorを実Patchのモデル空間で評価する。ゲーム内でのイベント・ブレンド・ワールド移動、武器等の別Layerの時系列可視性、GPUシェーダーの一致、NeoForgeの実Client取得は未確認。鉄剣を持つ隔離シナリオの選択であり、対戦条件全体は対象外。

## BASE.7 後続工程

| 優先 | 工程 | 作業と検証 |
| --- | --- | --- |
| 1 | DETECT | 身体領域の解釈とmultipart安全条件を分ける。3.4.1陽性、曖昧モデル負例、外部所有を両loaderで維持。Netherite Monstrosityは人型認識の陽性で、multipart互換を別途検証する対象。 |
| 1 | RETARGET | Coral Golemで局所軸・Pivot・Weight・従属面を分離比較。Enderman・Iron Golemの実キャプチャを4.0.0の参考データと比較し、正常例の品質を保つ。 |
| 2 | SELECT | 3動作の基準骨格・Animator・Mesh契約と安全な保留を設計。 |
| 3 | QUALITY | ワールド接地、身体支持、装備・追加器官、ペア接触を実行時状態ごとに評価。 |
| 各工程 | VERIFY | 回帰、安全負例、両loader、専用サーバー、イベントと中断・リロードを確認し、固定SHAで正式検証。 |

4.0.0研究の扱い

- 再利用可能 — CPU Skinning、数値検証、診断キャプチャの境界とローカル再現手順。
- 3.4.1向けの変更が必要 — 実Armature／SkinnedMesh／可視状態の取得、部分構造と面所有を既存Resolverの証拠へ接続する実験。
- 診断限定 — 参照骨格Fit、仮説ランキング、Pivot隔離試験、B/C比較。
- 設計上の知見 — 形状・名前・離隔単独の誤判定、独立器官の誤保護、共有部位のPivotとWeightの相互作用。
- 不採用 — 4.0.0の一括置換、ATTACHの回転付き多面追従など悪化または保留が確認された補正の自動採用。

## Forge対応範囲の観測

鉄剣を持つプレイヤーを使用。Guard、処刑、暗殺の列は被害側Clipの採取結果を示す。診断のみはSelectorがAccessorを返したが、当該実体の暗殺適格性がfalseだったケース。

| 対象 | 元Renderer／モデル | Patch所有・実体 | Guard | 処刑 | 暗殺 |
| --- | --- | --- | --- | --- | --- |
| Zombie | ZombieRenderer／ZombieModel | Epic Fight、BIPED | BIPED | CE共通 | CE共通 |
| Skeleton | SkeletonRenderer／SkeletonModel | Epic Fight、BIPED | BIPED | CE共通 | CE共通 |
| Enderman | EndermanRenderer／EndermanModel | Epic Fight専用 | 専用 | CE共通 | CE共通 |
| Iron Golem | IronGolemRenderer／IronGolemModel | Epic Fight専用 | EFPI専用 | EFPI専用 | EFPI専用 |
| Spider | SpiderRenderer／SpiderModel | Epic Fight専用 | 専用 | EFPI専用 | 診断のみ |
| Ignis | Ignis_Renderer／Lionfish | EFPI拡張人型、実Patchと生成メッシュ | BIPED | CE共通 | 診断のみ |
| Maledictus | Maledictus_Renderer／ModelPart | EFPI拡張人型、実Patchと生成メッシュ | BIPED | CE共通 | 診断のみ |
| Scylla | Scylla_Renderer／ModelPart | EFPI拡張人型、実Patchと生成メッシュ | BIPED | CE共通 | 診断のみ |
| Coral Golem | Coral_Golem_Renderer／Lionfish | EFPI拡張人型、実Patchと生成メッシュ | BIPED | CE共通 | CE共通 |
| Netherite Monstrosity | New_Netherite_Monstrosity_Renderer／ModelPart | 拡張人型としてtype登録済み、実Patchなし | — | — | — |

Netherite Monstrosityは既存外部Patchなし。モデル取得・Descriptor・拡張Renderer登録は成功。Forgeの実体factoryで `STRUCTURAL_MULTIPART allowed=false`。親の `isMultipartEntity/getParts` の独自実装と実測 `isMultipartEntity=true` を確認。子Partは `NOT_LIVING`。現在の停止箇所は人型判定後の実体安全判定。

### 数値ベースライン

9体×3動作、計6,975フレーム。別途135クリップ時刻と18 Bind／Animator姿勢でEF CPU drawを比較。CPU replayのネイティブ頂点API最大残差は約 `6.14e-7`、CPU draw位置最大残差は約 `7.73e-7` block、UV差は0。カメラ・GPU・追加Layerの画面一致は範囲外。

Coral Golemの最大離隔増分はGuard 0.595（1.467秒、Arm_R/Chestの支配頂点ペア）、処刑0.766、暗殺0.808 block。GuardではRoot移動0.214、モデル地面より下の最大距離1.257 block、4Hz新規交差候補のピーク915ペア。面数、元の重なり、装備、モデル変換に依存するため異常確定には使わない。Ignisの処刑・暗殺では交差候補の計算上限に達したフレームが各5・6件。Enderman／Iron GolemのGuard最大離隔増分は0.259／0.238 block。4.0.0の別骨格・別Meshで得たスコアとは直接の合格比較を行わない。

同期補足。専用Forgeの探索報告は権限2、サーバー発行nonce、分割報告の完了、環境指紋、カテゴリの整合を検証する。承認後は既存個体の状態を尊重して `ForgeExistingPatchRefresh` を呼ぶ。ガードブレイクや処刑中の表示は追跡中のクライアントへのPosture・処刑保護パケットとEFのAnimator同期に依存。CEタスクは `ExecutionTaskStartMixin` が攻撃側・被害側の再生呼び出しを観測し、確定後にYaw・被害側保護を適用する。診断プレビューの再生はこの同期経路自体の実行証明と区別する。

Chromeのヘッドレス実ブラウザで、10体の選択、Coral Golemのテクスチャと処刑タイムライン、Bind・骨格・Wireframeの切替、Netherite Monstrosityの元Rendererだけの表示を確認。JavaScript例外0。

比較画面の左は各登録ClipのArmatureに対応するEF標準Mesh（BIPED・Enderman・Iron Golem・Spider）、中央は実個体の3.4.1メッシュ。左は同じ登録Clipの元Poseを、中央は既存のRenderer補正後のPoseを、共通の採取時刻で表示する。右の元Rendererは比較表示時のみY軸で180°回転する。
