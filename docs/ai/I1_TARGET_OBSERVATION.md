# I1 対象モデルの状態別観測（2026-12-30、e06fc4c）

[前回の比較](I1_STRUCTURE_RESEARCH.md)に対する追加実験。Forge 1.20.1 integration専用。正式進捗13/41、I1完了保留。診断用スコアの本番採用なし。

## 測ったもの

TargetObservationはintegrationClientかつ環境変数EFPI_OBSERVE=1でのみ起動。タイトル画面のリソース準備後、未接続のClientPacketListenerと一時的なメモリ内ClientLevelを生成する。ForgeのLevelロードやentity生成時の既存イベントは動く。Minecraft.levelへの設定、ワールド保存、サーバー接続、entityのワールド追加、Renderer描画なし。状態ごとに新しい実エンティティとモデルを作り、同一状態内で32時刻の元setupAnimを実行。入力状態の制御にのみ対象固有APIを使用。実AIによる自然発生や状態遷移の頻度は未観測。

- 中立、視線（yaw正弦）、歩行（swing=.6t、amount=.9）、攻撃、表示差。Maledictusはidle/swingとweapon 0/1、Scyllaはidle/cross_swingとeye、IgnisはSWING_ATTACKとshowShield。Spiderは中立・視線・歩行、Vexはさらにchargingを攻撃条件とした。各モデル全状態で時刻0–31、計704姿勢。待機の有無や実攻撃時間全体の網羅は保証しない。
- ModelPartは階層パス、Lionfishは子順でReplayと対応。局所Euler角・位置・scale、祖先込み有効フラグ、自己描画許可を記録。visible/skipDraw、showModelは実際の画面上の可視性とは異なる。位置・scaleは保存のみ。解析にはZYX回転の単位四元数内積から求める角度差を使用。両方で有効かつ0.02 rad超が3時刻以上なら応答あり。中立は先頭との比較、他は同時刻の中立との差。非応答の減点なし。ID集合、状態集合、時刻の完全性を照合。異なる世代の同名パスまでは検出できない。
- 2回の実Client起動で元モデルを実行、両方正常終了。初回Vexのcharging重複条件を2回目に除外。共通60条件の対応ログ一致。生の浮動小数値の一致や独立標本を意味しない。重複時刻、欠損、非有限、未知IDの4異常入力を拒否。

|対象|関節|中立内変化|視線|歩行|攻撃等|表示切替（子孫込）|
|---|---:|---:|---:|---:|---:|---:|
|Ignis|53|6|1|0|10|4|
|Maledictus|58|9|1|18|19|15|
|Scylla|123|21|1|29|29|2|
|Spider|12|0|1|8|未取得|0|
|Vex|7|4|1|0|3|0|

## 対応比較

StructureExperimentのSHAPEを固定し、各関節の歩行・攻撃応答に各−0.10、表示変化に+0.40、単独視線応答に対する基準側Headの対応に−0.65。待機単独試験は−0.10。係数は仮説。視線項のみ基準側の役割名が必要。対象側名称なしでも使える。ALLは歩行、攻撃、表示、視線の合計。表示変化がある本体もあり得るので禁止条件にしない。

既存Test Bの主要6対応とのID一致。3.4.0由来の粗い基準で、Ignisの腿装甲など基準側にも疑義がある。真の正解率ではない。

|入力|Ignis|Maledictus|Scylla|合計/18|
|---|---:|---:|---:|---:|
|形状のみ|1|2|1|4|
|＋中立内変化|1|4|3|8|
|＋歩行|1|4|1|6|
|＋攻撃|2|3|1|6|
|＋歩行と攻撃|2|4|3|9|
|＋表示|1|4|1|6|
|＋歩行・攻撃・表示|2|4|3|9|
|＋視線|3|4|2|9|
|＋ALL|4|6|3|13|
|形状＋名称|4|2|6|12|
|形状＋名称＋ALL|4|2|6|12|

- ALLで各対象の観測ベクトルを関節間で100回シャッフル（seed 42）。平均一致は1.50/1.90/1.24、実観測以上は0/0/12回。探索的な負の対照。既知対象で調整しており統計的な汎化保証なし。
- Maledictusではメイス・弓弦への3割当が表示項のみで0に。ALLで胸、頭、両肩を回復。ただし膝→骨盤が残る。Ignisでは拳→脚の誤認が残る。Scyllaの蛇も歩行と攻撃で動き、腕に誤対応。名称追加で主領域を救えるが蛇→手は残る。
- Spider/Vexは現行BodyRegionMatcherとの一致が7/11、4/6で全条件不変。脚順や翼欠落は解決しない。ALLのシャッフル対照は平均6.28/4.00、実観測以上47/100回と100/100回。

## 実クリップと保全

前回と同じBIPED 9クリップ×3体×2候補でMotionQualityReport実行。最大connectionGrowthBlocksは以下。試行fitは独立した診断で、元モデルの観測と区別する。

|対象|SHAPE→ALL|NAME→NAME＋ALL|
|---|---:|---:|
|Ignis|1.284→.881|.881→.881|
|Maledictus|1.128→1.183|1.925→1.339|
|Scylla|.375→.460|.259→.259|

主要対応一致と動的離隔は独立。ALLの単純加算は不採用。次は視線と表示切替を独立証拠に保ち、運動相関・位相・局所軸、面支持と枝の役割を併用する。Scyllaの追加器官、Spiderの脚順、Vex翼の可動と候補欠落を反証例にする。未観測と不存在を区別する。

既存7×11再実行で14成立・58保留・診断込み19再生・21934フレーム、従来HTMLとSHA256一致。Illusioner/Silverfish各2入力も保留。開発中のローカル検証。正式FULL/Client CI、NeoForge実観測、全JUnit、未知MODでの評価は未実施。3.5.0・公開側・本番Patch/Renderer未変更。

## ローカル再現

既存の隔離されたdense-run（game/resourcesとローカル依存init script）を再利用。JDK17、前景監督、出力は第三者由来のためローカル限定。LOCAL_DEVELOPMENTのClient注意事項に従う。通常Client起動には環境変数を残さない。

~~~powershell
$r=(Resolve-Path .efpi-local/dense-run).Path
$env:JAVA_HOME=$env:EFPI_JAVA17_HOME
$env:EFPI_OBSERVE="1"
Push-Location forge-1.20.1
try {
  .\gradlew.bat --offline --daemon --max-workers=2 --console=plain -I ../.efpi-local/cataclysm.init.gradle "-PefpiIntegrationDir=$r/game" "-PefpiIntegrationResources=$r/resources" "-PefpiIntegrationClient=true" runClient
} finally {
  Pop-Location
  Remove-Item Env:EFPI_OBSERVE
}
~~~

OBSERVE session=に続く今回のディレクトリを使い、各状態完走と失敗なしを確認。前回記録のpreview全Javaコンパイル、$d、$cp、$pkg、$f、反射名TSVを使用。

~~~powershell
$obs="$r/game/observation-<session>"
java -cp $cp "${pkg}ObservationExperiment" .efpi-local/dense60 $obs
java -Xmx1g "-Defpi.observations=$obs" '-Defpi.motionQuality=true' -cp $cp "${pkg}CataclysmABPreviewExporter" "$d/check.html" .efpi-local/dense60 .efpi-local/textures $f
~~~

観測モードはHTMLを生成せず、COMPARE/TRIAL/SHUFFLEとobservation_motion_quality.jsonlを出力。動的再試行を省く場合はmotionQualityを外す。今回の初回動的出力はファイル名分離前の .efpi-local/observed/cataclysm_motion_quality.jsonl。2回目の同じ対応について動的計算の重複は省略。
