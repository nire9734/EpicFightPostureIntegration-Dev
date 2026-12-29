# INTEGRATION.1  Pivot自動選定・共有面再構築・主肢保護（2026-12-30 JST）

4.0.0 fd343a1903989f56739efd39444c16684f4eeaa2。tools/preview 内のみ。[前回](I1_ORDERED_SURFACES.md)の観測済み5体・704姿勢と既存Replayを利用。新規収録なし。独立と共有では割当条件が異なるため、それぞれの無変更対照との差を読む。離隔は静止時からの距離増加（block）のピーク。意味的正解や貫通を保証しない。

## 独立メッシュ

NAME_EXPANDの割当を固定。PivotSelectionは直接面を持つ単独対応の非運動ルート関節について、無変更と元モデルBind位置への半分・全量移動を比較。ほかのPivotを固定し、最大離隔を最小化する単一変更を選ぶ。頂点腕長RMS比0.75～1.33、正規化軌跡RMSが元の1.05倍以内、運動倍率の1からの偏差増分0.05以内、個別離隔増分0.01以内を暫定条件とした。名称や個体IDを選定に使わない。腕長は運動量の代理指標。

Assassination 2本とGuard break 1本を10フレーム間隔、各骨格81標本で選定。全9本を密に再評価。Execution 6本はPivot選定から除外したが、既知モデルで従来のフィットは全動作を使用。未知モデルへの汎化試験ではない。

|対象|候補数と採択|Execution最大離隔 前→後|改善/悪化/総比較数（接続×クリップ）|
|---|---|---|---|
|Ignis|8 無変更|.847102→.847102|0/0/312|
|Maledictus|10 無変更|.464612→.464612|0/0/282|
|Scylla|14 左腕遠位 ef:17 全量|.812906→.259290|6/0/618|

Scyllaの選定3本でも.812339→.234263、改善3・悪化0/309。全9本の運動倍率.78452→.82987、正規化軌跡RMS .41183→.41262と微悪化。前回の手動候補を再発見できたが、他モデルで改善例がなく診断候補に留める。

## 共有メッシュ

NAME_HOLDで同じ部位に2関節が対応する11箇所（順に5/4/2、Scyllaの空の胸を除外）。SurfaceRebuildはフィット済み2領域の重心間方向へ凸面を投影し、範囲の35/50/65%で切断。位置・UV・色・法線を補間し面積を検査。剛体分離と幅50/100%の線形混合を比較。各箇所で対照＋9条件、各9本2895フレーム。切断面の同位置点の離開を測定。元形状11箇所中7箇所は比較点なしで欠測扱い。

連続Weightで再構築後の継ぎ目は全て閉じた。Scylla左腕の中央切断では元の離開.490244、剛体.450512、半幅・全幅とも0。辺長比の1からの最大絶対偏差は剛体0、半幅2.111265、全幅.783031。遠位30度の局所回転への頂点応答RMSは元.075771→全幅.062533（頂点密度も変化）。閉じても伸縮と運動低下が残る。

全身は中央・全幅に固定。面/UV頂点は564/2256、484/1936、800/3200。UV欠落なし、Bind誤差ほぼ0。通常診断は最近頂点を再選定し、Scylla悪化81件全てで静止距離も変化。FixedContactでは元の最近点を再構築面の三角形上の重心座標で追跡。同一所有者優先、同一対応部位まで許容、誤差1e-7、スナップなし。元の静止距離を使用し全点復元。全9本を集計。

|対象|通常 改善/悪化|固定点 改善/悪化/総数|最大離隔 元→通常→固定点|固定点最大増分|
|---|---|---|---|---|
|Ignis|50/60|25/53/468|.880897→.880897→.880897|.124512|
|Maledictus|28/18|28/37/423|1.338807→1.338807→1.338807|.331501|
|Scylla|18/81|18/63/927|.490244→.259290→.291709|.291709|

測定点の変化だけでは悪化を説明できない。一律再構築は不採用。次は固定点の悪化箇所を特定し、辺伸縮・運動応答を制約に部位別の重みと無変更を比較する。

## 複数区間と分岐

WindowConsensusは代理関節処理前の反復器官判定だけを[0,16), [8,24), [16,32), [0,24), [8,32)で投票。他の割当情報は全32標本。重複窓は独立標本ではない。Scyllaは2票以上で蛇3枝18関節、3票以上では12関節で肘の蛇への誤対応1件が残る。

PROTECTは共通分岐から別経路で途中に別の可動兄弟がなく、基準の単一分岐で枝数と各深さを満たせる場合に除外を解除（深さをソートして比較）。合成4肢×2節で静止マウントと静止兄弟付き可動マウントの双方が基準4×2で誤除外8→0。基準2×2または4×1では8のまま。実Scyllaでは蛇18関節の除外維持、蛇への誤割当0、Test B主要6/6、膝→装甲は残存。5体のSHAPE/NAMEとも全32標本EXPANDと同じ割当。Spider 6/11、Vex 3/6。粗い比較表に対する一致で、実例での上積みは未確認。基準主肢と同型の追加器官を誤保護する負例を次に検証する。

## 再現と回帰

前回のCore Labクラス、反射名TSV、fixtures、観測ディレクトリ、比較用JSONLを用意。PowerShellで以下を実行。生成物・第三者資産はローカル限定。

```powershell
$d='.efpi-local/selection'
$cp="$d;tools/core-lab/build/classes/java/main;tools/core-lab/build/classes/java/test"
$f=(Get-Item .efpi-local/runs/*/fixtures).FullName
$pkg='dev.nire9734.epicfightposture.integration.'
$obs=(Get-Item .efpi-local/dense-run/game/observation-4180269437796232720).FullName
javac --release 17 -encoding UTF-8 -cp $cp -sourcepath common/src/main/java -d $d (Get-ChildItem tools/preview/*.java).FullName
java -cp $cp "${pkg}BranchExperimentCheck"
java -cp $cp "${pkg}RepeatedLimbCheck"
$opts=@('-Defpi.branchExperiment=true','-Defpi.ordered=true')
java @opts '-Defpi.consensus=true' -cp $cp "${pkg}ObservationExperiment" .efpi-local/dense60 $obs
foreach ($mode in 'autoPivot','rebuild','consensus') {
  java -Xmx1g @opts "-Defpi.observations=$obs" '-Defpi.motionQuality=true' "-Defpi.$mode=true" -cp $cp "${pkg}CataclysmABPreviewExporter" "$d/check.html" .efpi-local/dense60 .efpi-local/textures $f > "$d/$mode.log"
}
Copy-Item "$d/rebuild.log" "$d/fixed.log" -Force
py -3 tools/preview/selection_summary.py .efpi-local/selection .efpi-local/ordered-final/ordered_motion_quality.jsonl .efpi-local/branches/branch_motion_quality.jsonl
```

両Check成功。11体×7基準の既存matrix再実行でHTML SHA-256は従来と一致（2DE5A4626C177D195BB796470FDA7CA57D3014D20CCD7950DD9CA00100DEB2E9）。14成立・58保留、診断込み19組21934フレーム。Illusioner・Silverfish各2件はVARIANT_CONFLICT_PENDING維持。無変更経路の回帰確認であり候補の全組採用試験ではない。正式FULL/Client CI・新規実機検証なし。13/41、I1保留、本番未接続。
