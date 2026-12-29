# I1 近遠位順・面所有・共有部位の比較（2026-12-30、c4e3822）

[前回の枝識別](I1_BRANCH_RESEARCH.md)と同じ5体704姿勢、既存Replayとdense60を再利用。開発途中のローカル診断。tools/preview限定。13/41維持、I1完了保留。

## 部分構造対応

OrderedExperimentは未割当費用からの節約量を得点とする部分木DP。各親で子部分木を矩形最小費用割当し、対応なし、片側の中間節省略、根の対応を比較。選択後に重複・祖先関係の逆転・別枝の直列化を検査する。ORDERは順序制約、OWNは面所有補助だけ、PARTIALは両方。EXPANDは分岐数が合わないとき少ない側の子1つを省略し、孫2～8個を同じ段に出す候補も比較する。全て前回COMBINEDの除外候補を抑制。一般の多対多解法ではない。

面の直接所有者から次の観測可動点まで祖先に支持を伝える。除外枝で停止。支持なし+0.18、可動で支持あり−0.08。空の可動Pivotを許し、証拠の弱い枝は未決定にできる。係数は仮説。基準側の視線役割名は従来通り使用。

主要対応一致数は対象名称なし/あり。CataclysmはTest B、SpiderとVexは現行対応と比較。いずれも真の正解率ではない。

|対象|前回HOLD|ORDER|OWN|PARTIAL|EXPAND|
|---|---:|---:|---:|---:|---:|
|Ignis /6|4/4|4/4|4/4|3/4|3/4|
|Maledictus /6|6/2|5/3|6/2|5/3|6/4|
|Scylla /6|3/6|6/6|2/6|6/6|6/6|
|Spider /11|7/7|6/6|7/7|6/6|6/6|
|Vex /6|4/4|2/2|4/4|1/2|3/3|

Scyllaの左右脚・胸・頭・左右腕と腕先が順序整合、32時刻では蛇への誤割当0。ただし膝→脚装甲が残る。Maledictusは名称ありで上下脚の逆転が解消され、EXPANDで落ちた片脚を回復。肩と腕の対応粒度はTest Bと異なる。Ignisで所有補助による悪化、Spiderの根の欠落、Vexの胸・翼欠落があり一律採用しない。

9クリップ×3体×2名称条件×2方式=108試行。最大connectionGrowthBlocksはPARTIALとEXPANDで同値。名称なし/ありでIgnis .881/.881、Maledictus 1.251/.524、Scylla .813/.813。前回HOLDは順に .881/.881、1.183/1.339、.703/.490。対象の対応集合が変わるため単独順位にしない。

## Scylla左腕の独立試験

SharedSurfaceExperimentは診断引数で選んだArm_L、Hand_Lについて各方式内の対応・形状・クリップを固定。9クリップ2895フレーム。Pivot変更は他の全関節のモデルBindを維持、対象の平行移動だけ元部位のPivotへ置換。Weight変更は選択面の2関節LBSだけを再計算。遠位応答は遠位側頂点に対する3軸30度回転の理論RMS（block）。辺変化は各面の辺長比と1との差の最大絶対値。

NAME_HOLDはl_armを2関節で分割。各26頂点、Bindで一致する境界24頂点36組。元Pivotとの差は近位.113516、遠位.116535。以下は全一致組の最大離隔増分。

|変更|離隔|辺変化|遠位応答|
|---|---:|---:|---:|
|元|.490244|0|.107156|
|近位Pivot|.490244|0|.107156|
|遠位Pivot|.628356|0|.116137|
|全て近位に剛体化|0|0|0|
|境界のみ50%ずつ|0|7.973688|.083595|
|遠位Pivot＋境界50%|0|11.622573|.091736|

剛体化は遠位運動消失、均等混合は局所伸縮が大きい。ゼロ離隔は合格を意味しない。

NAME_EXPANDはl_armとl_arm2を別に割当。26/48頂点、Bind最近接距離.081913、Pivot差.063368/.458125。最近接の固定ペアの離隔増分は元と近位変更で.812906、遠位のみと両側変更で.234501。遠位応答.179137→.169041。異なる部位間で共有時と測定ペアは異なる。

遠位のみ変更した追加全身試行でMotionQualityReportの9クリップ×103領域=927ピークをNAME_EXPANDと比較。1e-6超の変化はef:17のみ、悪化0。全身最大.812906→.259290（ef:5）。軌跡RMSは.41183→.41262、ゲイン.78452→.82987。改善は当該入力・離隔指標に限定。指定箇所での反実仮想で、自動Pivot選定は未実装。共有時には逆に悪化する。

## 観測窓と反復主肢の誤除外

状態ごとに同じ半開区間を切り出し、中立先頭、時間差、可視性と応答を再計算。閾値は固定。Scyllaの反復器官節数（代理ホルダー除外）とEXPANDの蛇への誤割当は名称有無で同じ。

|区間|反復器官節数|蛇への誤割当|
|---|---:|---:|
|0–16|0|2|
|8–24|12|1|
|16–32|18|0|
|0–24|12|1|
|8–32|18|0|
|0–32|18|0|

いずれも主要6一致。短区間でも開始時刻に依存。重複窓は独立標本ではない。他4体の反復器官除外は0、主要一致数は各方式で窓間不変。

RepeatedLimbCheckは合成4主肢×2節、16/24/32時刻、運動・面所有の入力を直接与える分類単体試験。兄弟構造、待機反復なしは0/8。各脚に独立した静止マウントを入れると同軸・交互直交軸とも8/8誤除外。親を直近の可動祖先または根まで辿るHOST対照で0/8に戻り、Scyllaの検出数は6窓とも不変。可動マウントのみは0/8だが可動マウントに別の静止子を加えた分岐では対照も8/8誤除外。全長で同じ傾向。HOSTは診断比較のみ、割当マスクは未変更。反復だけで独立追加器官と断定できない。

## 再現・次の課題

前回のpreview全Javaコンパイルと変数・反射名TSVを利用。出力はローカル限定。今回のディレクトリは .efpi-local/ordered-final。PowerShell例。

~~~powershell
java -cp $cp "${pkg}BranchExperimentCheck"
java -cp $cp "${pkg}RepeatedLimbCheck"
$opts=@('-Defpi.branchExperiment=true','-Defpi.ordered=true')
java @opts '-Defpi.windows=true' -cp $cp "${pkg}ObservationExperiment" .efpi-local/dense60 $obs
java -Xmx1g @opts '-Defpi.windows=true' "-Defpi.observations=$obs" '-Defpi.motionQuality=true' '-Defpi.sharedProbe=scylla,Arm_L,Hand_L' -cp $cp "${pkg}CataclysmABPreviewExporter" "$d/check.html" .efpi-local/dense60 .efpi-local/textures $f
~~~

WINDOW、HOST、ORDER、TRIAL、SURFACEとordered_motion_quality.jsonl、distal_trial.jsonlを比較。既存7×11は14成立・58保留・診断込み19再生・21934フレーム、旧HTML SHA256一致。Illusioner/Silverfish各2入力保留。BranchExperimentCheckも通過。正式FULL/Client CI、実ゲーム、新規MOD未検証。

次は非共有時のPivot候補を自動比較し、隣接部・軌跡・運動欠落を同時評価。共有時の切断境界・重み分布は別課題。複数窓の一致と参照側の主肢分岐を合わせて保護し、可動マウント分岐の負例、Vex、Spiderを含めて検証する。
