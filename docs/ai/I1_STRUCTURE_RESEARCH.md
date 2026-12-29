# I1 R1–R5 身体構造と対応の再研究（1666bee）

2026-12-29。診断限定。開発中のローカル実験で、固定HEADの正式検証は未実施。正式進捗13/41、I1完了保留。

## R1 取得可能性

|証拠|取得経路とコスト|限界|
|---|---|---|
|頂点、面、寸法、方向、面所有、skin|ReplayのModelSnapshot。面インデックス・影響数に比例して集計可。直接所有・重み・子孫の支持を分ける|零厚の翼、重複装備、共有頂点、空の回転中心を体積や所有面数で分類できない|
|木、分岐、左右、Bind、Pivot、局所軸|RigのparentFirst、localBind、modelBind。木走査は線形、鏡像候補の全比較は二乗|平坦な兄弟、手続き的な反復描画、左右等価な枝。Bindの向きが運動軸を保証しない|
|関節・part・field名|Rig.Joint.name、既存の反射名TSV。文字列分割は軽量、反射はprovider世代単位でキャッシュ候補|無名・難読化・番号・同名・装甲の身体語。Bと名称試験に共通の情報源があり独立評価ではない|
|provider構造|ModelPartSnapshotAdapterはgetInitialPose/storePose、LionfishSnapshotAdapterはchildModels・既定姿勢・box。Dragonは専用の手続き的展開が必要|到達木と実際に描画されたインスタンスは異なる。scaleChildrenも一律に仮定できない|
|登録運動|ClientAssetsProbeのEF AnimationManager、BasicPositiveProbeのarmature/clip、Replayのsource samples、dense60。取得後の局所運動抽出は関節数×時刻数|対象Mobの元AI動作をEF登録一覧から一般に復元できる根拠なし。Replayには対象側の待機・歩行・攻撃系列なし|
|実行時運動・可視性|既存setupAnim単発試行の静止版→posed版で共通IDの局所基底変化はSpider 8/12、Vex 0/1。後者は共通ID不足。次は状態別に同一インスタンスの親相対差分・可視フラグ・実描画有無を有限サンプルで集計する案|単発・静止・不可視は独立性を否定しない。装備追従と追加器官は複数状態で残差、遅れ、相関を比較。状態遷移とvisibility履歴は未収録。観測待ちと世代管理が必要|

## R2 仮説

BodyRegionMatcherの候補抽出・空間/連鎖制約では、同じ場所の本体と装備、欠けた自由度と存在しない枝を区別しにくい。通常のBIPED→Cataclysmは3体ともVARIANT_CONFLICT_PENDING。Test Cは別の診断用貪欲割当。RegionGraphExperimentは面あり候補、上位20、幅48、部分一対一。誤った候補集合や未観測の意味は探索幅で回復できない。

- [Abermanほか](https://arxiv.org/abs/2005.05732)の共通骨格への辺縮約は中間関節数の差に有効な発想。同相を前提にできない追加器官・欠損には部分対応が必要。[Le・Deng](https://binh.graphics/papers/2012sa-ssdr/2012_SA_SSDR_preprint.pdf)の例示姿勢からの剛体・重み分解は共有面の検討候補。現在は対象側系列不足。どちらも学習・再実装はしていない。
- StructureExperimentは形状と未割当費用0.48による矩形最小費用割当SHAPE、名称補助NAME、祖先関係の不整合と一致を2回再評価するTREE、両方のFUSION。空関節には最大寸法の子孫を代理観測として許す。全体最適保証は単項費用の段階のみ。係数は実験仮説、確率ではない。無名時は語の一致加点なし。構造抽出・対応・既存fit・評価を分離。
- 現プロトタイプは領域根の部分一対一。元のfitで複数関節の同一part共有は可能。次は空Pivotを含む運動単位と面支持集合を別に保持し、1対多・多対1の鎖対応を比較。中間自由度のみ不足なら仮想関節候補、枝の不存在が確認できれば非対応、証拠不足なら保留。独立追加枝は保持し、追従を確認した場合だけ従属候補とする。必要な接触点・自由度が得られない動作は構造非互換の候補。静止形状だけで確定しない。

## R3 / R5 比較結果

7基準×11体。既存HTMLのSHA256一致、14成立・58保留・診断含む19再生・21934フレーム。成立14組の現行対応名ペア89件との一致/欠落/追加。重複名を区別できず正解率ではない。時間は単回、共通抽出とfitを除く中央値/最大ms。

|方式|一致|欠落|追加|ms|
|---|---:|---:|---:|---:|
|graph|26|63|51|1.057/18.697|
|SHAPE|74|15|21|0.192/4.117|
|TREE|68|21|21|0.745/18.327|
|NAME|64|25|31|0.503/6.265|
|FUSION|58|31|31|1.145/21.371|

Witherは新4方式とも現行5対応と一致。Vexは新4方式とも翼2つを欠落。SpiderでSHAPEは後方の脚順が現行と異なる。DragonのNAMEは後脚を前脚へ誤対応。Illusioner/Silverfish各2入力は現行保留、FUSION単体は各8/4候補を出す。候補数によるadmissionは危険。基準骨格の自動選択を保証できない。既存14組を維持するため本番変更なし。

Cataclysmは各方式各9クリップ。各セルはTest Bの6粗対応との名称ペア一致数 / 最大connectionGrowthBlocks。BもIgnisの腿を装甲へ割り当てる。行列側は生の名称、以下は既存Ignis反射名あり。

|方式|Ignis|Maledictus|Scylla|
|---|---:|---:|---:|
|B|6 / .903|6 / .522|6 / .490|
|C|3 / .925|4 / .921|2 / .614|
|graph|2 / .732|2 / 2.200|5 / .776|
|SHAPE|1 / 1.284|2 / 1.128|1 / .375|
|TREE|3 / .848|3 / 1.915|3 / .372|
|NAME|4 / .881|2 / 1.925|6 / .259|
|FUSION|4 / .881|2 / 1.925|6 / .651|

NAMEはIgnisの頭・両腕・胸を回復するが拳を脚にする。Maledictusは左右脚の近遠位が逆、武器・弓弦が手へ残る。Scyllaは6件一致でも蛇を手や肘へ割り当てる。離隔最小でgraphと新4候補から選ぶと順にgraph/SHAPE/NAME、一致2/2/6。Maledictusでは両腕にメイス。動的指標のみの選択を棄却。

MotionControlは同じBIPEDの別クリップ間で順序をシャッフルし20関節の同定を試す正対照。9×8方向、1440件。根からのBind距離846、名称先頭語追加1130、局所基底変化量追加900、両方942。双方の活動が観測された場合だけ比で加点。異動作で運動量は不安定。同一rig・同一名称の対照で、未知Mobの改善証拠ではない。

## R4 運動の切り分け

TransferAuditは対応関節の根相対変位を各Bind半径で正規化しRMS差、運動量比（出力/入力の二乗和の平方根）、局所Bind差分基底の方向弦長RMSを計測。graph→FUSIONの軌跡RMSは順に .544→.319、.628→.582、.454→.455。FUSIONの比 .825/1.005/.692。基底差は表示精度で0でも誤対応が残る。対象関節集合と分母も変わるので直接の品質順位には使えない。

Dragonは割当固定。脚内の記録済みconnectionGrowth最大（後右/後左/前右/前左、block）。前回の足先単独とは集計範囲が異なる。

- 通常 1.317/1.454/.733/.558。軌跡RMS .238、比 .763。Bind整列補正表が空なので単に無効化しても差なし。
- 一対一Pivotだけ元へ戻す 1.317/1.454/.406/.454。
- 共有6関節の重みを各共有先の先頭へ集める（416頂点）と通常と同じ脚ピーク。部分的な運動消失を否定できない。面分割の妥当性は未確定。
- Bind相対回転を元局所軸で再解釈 1.648/1.436/.757/.815。全脚一律補正は不採用。

動的貫通はBind時の既存重なりや接触を除き、非隣接面の広域判定後に三角形交差の持続時間を取る案。未実装。既知実クリップのピーク抽出は可能だが、Vex翼の開閉方向・意図的な離隔・運動欠落の自動合否閾値は未検証。

## 判断と再現

既存方式を維持。次の研究はSHAPEを比較基準に、名称と祖先関係を独立仮説として保持し、状態別の正の運動証拠と面所有で絞る。対象の系列取得を優先。既知11体のみ、Cataclysmの既知例を設計に使用し、行列結果による係数再調整なし。真の未見holdoutなし。行列試行中のJavaプロセスPeakWorkingSet観測約1.37GiB（HTML・診断込み、候補単体のメモリではない）。割当費用行列はn×(m+n)。キャッシュ再生成時の候補だが毎tick利用や実機性能は未認定。

Core Lab既存main/test出力、JDK21の--release 17、Python標準ライブラリ。以下はPowerShell。出力先に既存のignis_reflected_names.tsvをローカルコピー。raw資産は共有しない。

~~~powershell
$d=".efpi-local/research"
$cp="$d;tools/core-lab/build/classes/java/main;tools/core-lab/build/classes/java/test"
$f=(Get-Item .efpi-local/runs/*/fixtures).FullName # 今回は1 session、複数なら該当sessionを指定
$pkg="dev.nire9734.epicfightposture.integration."
javac --release 17 -encoding UTF-8 -cp $cp -sourcepath common/src/main/java -d $d (Get-ChildItem tools/preview/*.java).FullName
java -cp $cp "${pkg}MotionControl" $f .efpi-local/dense60/mobs
java -Xmx1g '-Defpi.structureExperiment=true' '-Defpi.motionQuality=true' '-Defpi.authoredPivotPair=dragon|ender_dragon' -cp $cp "${pkg}PreviewExporter" "$d/matrix.html" .efpi-local/dense60 (Get-ChildItem "$f/*.efpireplay").FullName > "$d/matrix.log"
java -Xmx1g '-Defpi.structureExperiment=true' '-Defpi.motionQuality=true' '-Defpi.graphExperiment=true' -cp $cp "${pkg}CataclysmABPreviewExporter" "$d/cat.html" .efpi-local/dense60 .efpi-local/textures $f > "$d/cat.log"
py -3 tools/preview/structure_summary.py $d $d
~~~

今回の最終行列ディレクトリは .efpi-local/axis、Cataclysmは .efpi-local/research。summary引数もこの順。通常のpreviewコンパイルにも追加クラスを含める。正式FULL/Client、ゲーム内再取得、全JUnit再実行なし。
