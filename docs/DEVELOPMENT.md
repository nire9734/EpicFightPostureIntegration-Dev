# 開発環境・検証・公開手順

[全体像](ARCHITECTURE.md) ｜ [開発状況](../HANDOFF.md)

確認基準: 3.4.1基準実装 [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。固定リンクはこの確認時点のソース。変更時は対象HEADの実装を確認する。今回の文書再編にコード変更・再試験なし。

## 開発環境

- Forge 1.20.1 / 47.4.10 / Java 17 / Gradle 8.8、NeoForge 1.21.1 / 21.1.264 / Java 21 / Gradle 9.2.1。共通ロジックはJava17互換。
- 3.4.1固定ビルド依存（最新版を意味しない）: Forge EF 20.15.5 (10509594)、CE 2.3.8.1 (10130990); NeoForge EF 21.18.0 (10567689)、CE 2.3.8 (10081971)。実際の依存とCIは対象HEADのGradle/workflowを確認する。ビルドpinと実行時互換範囲は別。
- ローカルのGit worktreeを利用し、既存JAR・キャプチャ・テクスチャ・生成HTMLはローカル専用。普段のワールドに診断を導入せず隔離環境で実行。旧4.0.0の tools/dev.py は現行コマンドとしない。
- 公開3.4.1保守開発の依存・回帰項目は [保守記録](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/3.4.1-maintenance.md)。過去の候補段階の状態は現行承認とみなさない。

## 検証レベル

| レベル | 目的 | 証明しないこと |
| --- | --- | --- |
| 静的ソース監査 | コードの存在、呼出し、拒否、契約 | 実機で常に到達すること |
| 限定単体・合成テスト | 判定、安全性、数値、失敗ケース | 全MODの対応品質 |
| 実資産Capture/Replay | 実登録Clip・実Mesh/ArmatureとCPU結果の比較 | 実戦入力・CE Task・当たり判定・ネットワーク |
| ブラウザプレビュー | 自然さ・破綻・UV・骨格の目視確認 | ゲーム内の再生許可、GPU一致 |
| Forge/NeoForge実Client | 登録・Patch・描画・実機動作 | 他loader、専用server、すべての条件 |
| 専用server・実戦 | 本物の3動作の条件・同期・Part/ダメージ・解除 | 未観測のMODや状態 |
| 固定HEAD正式CI | 両loaderのビルド・テスト・成果物 | 目視品質や未テストの実機条件 |

## ローカル再現・診断

下のコマンドを現行Dev main（またはその作業ブランチ）のルートで実行する。`-Mods` にCataclysm 3.31・Lionfish 3.0・Curios 5.14.1+1.20.1の既存JARがあるフォルダを渡す。`-Gradle` で既存8.8の `bin/gradle.bat` を指定できる。隔離Clientは専用ワールドを作成し、取得後に終了する。project cacheと出力は実行単位で分離する。

```powershell
py -3 -m unittest discover -s tools/base -v
powershell -File tools/base/run_forge.ps1 -Mods '<local mods folder>'
py -3 tools/base/replay.py '.efpi-local/<run>/capture' '.efpi-local/<run>/preview'
Start-Process (Resolve-Path '.efpi-local/<run>/preview/index.html')
```

`inventory.json` にRenderer、実Patch所有者、分類、拒否、拡張Descriptorとアクション選択。個体別JSONに実Armature、Bind、UV、法線、Weight、実Animator姿勢、60Hzの登録Clip評価と元Rendererのベーステクスチャ頂点。オフラインCPU SkinningはEFの頂点APIとCPU drawの座標・UVを照合する。プレビューはBind、骨格、Wireframe、地面、シーク、元Renderer表示を備える。生データは `.efpi-local` に残す。

`quality.json` は親子のBind近傍点ペアの離隔増分、局所回転軸、面積・辺・角度変化、Root位置、モデル地面からの高さ、4Hzの新規交差候補を出力。交差候補はBind上の既存交差を差し引く。共面、接触、混合Weight面、同一支配関節内、時間サンプル間は評価外。既知の正解方向や意図した振幅は今後の比較入力。モデル原点の高さとワールド接地を区別する。細い面の比率は元の面サイズに敏感。

採取したClipは実際の被害側Accessorを実Patchのモデル空間で評価する。ゲーム内でのイベント・ブレンド・ワールド移動、武器等の別Layerの時系列可視性、GPUシェーダーの一致、NeoForgeの実Client取得は未確認。鉄剣を持つ隔離シナリオの選択であり、対戦条件全体は対象外。

### 何を比較するか

Bindの形状/UV、身体領域の割当、Pivot/軸、頂点間離隔、面積・辺・法線、運動欠落、Root移動、接地、独立部位の動き。割当と変形伝達は個別に変更して原因を切り分ける。元のAABB重複・診断交差候補をそのまま実際の貫通や認識誤りとしない。

### 回帰と正式検証

既存3.4.1対応、既存安全拒否、外部Patch保護、通常AI、Posture、CE動作、位置・方向、装備、同期、ダメージ、終了・異常ケースを維持。Guard/Execution/Assassinationの実行時条件は独立して検証。何を観測したか、固定SHA、依存版、各loader、テスト数、CI run ID、未実行項目を記録。正式FULL/Client CIのskipを成功としない。現行CIの実workflowと各loaderのGradle設定を対象HEADで確認する。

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

同期と保護の実行契約は [COMPATIBILITY](COMPATIBILITY.md) と [COMBAT](COMBAT.md) を参照。

Chromeのヘッドレス実ブラウザで、10体の選択、Coral Golemのテクスチャと処刑タイムライン、Bind・骨格・Wireframeの切替、Netherite Monstrosityの元Rendererだけの表示を確認。JavaScript例外0。

比較画面の左は各登録ClipのArmatureに対応するEF標準Mesh（BIPED・Enderman・Iron Golem・Spider）、中央は実個体の3.4.1メッシュ。左は同じ登録Clipの元Poseを、中央は既存のRenderer補正後のPoseを、共通の採取時刻で表示する。右の元Rendererは比較表示時のみY軸で180°回転する。

### Multipart隔離診断の再現と基準値

[旧診断原文](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/MULTIPART.md)。同じForge取得・Replayで `inventory.json` の multipartServerEarly / multipartServer / multipartClientEarly / multipartClient を確認。`multipartTopologyVerified` は所有・識別の一致のみでPart追従を保証しない。頭部PartはID確定直後に親相対下端Y約60.0→後続2.4 block、後続両側AABB約1.6×2.5×1.6 block。隔離ガードブレイク121フレーム、CPU draw差最大8.18e-7 block、UV差0。Head最大変位3.287 block、親子頂点離隔増分1.405 block。実Partとの誤差は未測定。元Rendererへのゲーム内許可は未証明。

上記の基準取得では両loader限定JUnit各20、Replay Lab 2件成功。Multipart診断ではAutomaticPatchSafetyTest各12件成功。FULL CI、NeoForgeの実Client、専用Server、実戦ブレンド・同期、GPU一致は未確認。これらは旧基準の実績であり、新規変更の検証結果ではない。

## 公開手順・境界

- Dev main は開発コードとAI開発台帳・規約の正本。Dev専用の文書・実験・生成物は公開repoに同期しない。公開用にコード差分を選別し、公開側のREADME・既存履歴を維持する。Dev mainを公開repoへ丸ごとmerge/pushしない。
- 公開用repoのmain・3.4.1・3.5.0の全refは移行作業で変更しない。開発中はDevのみ更新。承認済みの公開時だけ、公開repoの最新refとDevコードの祖先関係・差分・JAR/CI・ライセンスを比較し、コードのみ反映。公開先の追加変更や衝突は自動上書きしない。公開main統合、タグ、CurseForge uploadは別承認。
- 公開用の既存ソース・過去履歴は維持。履歴を書き換え、プライバシーを変える、旧repoを削除することはしない。

旧移行記録は [原文](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/PUBLISHING.md)。新規公開用のコード差分選別・CI成果物・ライセンス・公開側refの確認を行い、個別承認を得てから同期する。
