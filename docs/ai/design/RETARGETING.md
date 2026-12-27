# DESIGN.3a–3e — 対応付け・骨格補完・ポーズ変換・クリップ生成（承認済み）
入力: 対象raw rig/mesh、資産source rig/clip、動作契約。出力: 同一の対象固定rig、sourceごとの不変Mapping/RetargetPlan、変換済みpose clip、根拠・理由。対象の身体寸法を維持し、遠目で元動作の全身シルエット/方向/姿勢が似ることを目標とする。

## 3a 関節対応
- 管理rootと実動作rootを区別し、階層/実位置/方向/geometry/animation root contractから対応するrootを確定。名前はヒントであり必須一致ではない。
- rootから親子を辿り局所chain・枝を比較。親との接続位置、方向、長さ、子孫構造、geometry所有、名前を根拠に局所枝の最大weight一対一割当（Hungarian等同等方式、unmatched選択肢付き）。全体の高コストな組合せ探索を最初の方式にしない。安定順序を使用し、曖昧な同点をIDだけで対応確定しない。
- matched / source_only / target_only / ambiguous、対応根拠と未知を記録。補助chainのskipと関節不足を識別。親祖先・一意性・方向の全体整合を検証。左右非対称は各側の位置・方向・階層を独立比較。鏡像コピーや左右平均は禁止。名前差・局所階層差は許容。
- 無理に対応するのではなく、変換に必要な軸/関節が不明なら別候補。未使用補助関節を安全に省略できるかはclipの作用を調べる。

## 3b 対象骨格の補完
- 元の対象rigに必要な仮想関節だけ追加。既存身体chain上の対応済み端点間でsource内の相対位置を求め対象segment/pathに投影、対象geometryと照合。実在しない腕・脚・翼など身体構造を生成しない。局所不足と大きな形態差は別。
- 挿入して親子を組み替えても全既存nodeのmodel bind行列を変えない。新local = inverse(new parent model bind) * original model bind。仮想関節も対象側の位置を正とする。同一箇所を重複生成せず、複数src要求の矛盾は平均で隠さず代替候補へ。
- 対象だけにある尾/翼等はbind localのまま親を追従する初期方針。sourceだけの補助関節は必要な作用がない場合のみ省略。重要な身体部位が欠けて代替不能なら当該候補は失敗。複雑な多対多の動作blendは延期。
- 3動作で共通の拡張rig/meshを使用。個別候補が通っても共通rigで再検証。武器候補追加は公開前のみ、実行中や武器持替えでrigを差し替えない。

## 3c bind相対変換
- source bindとanimation deltaを分離し、対象bindのTRSは保持。各adapterのposeがbind相対か絶対か、掛け順、軸、単位、scaleを確認してから変換。正準座標の回転basis Qs/Qt が確立した場合 C = inverse(Qt)*Qs、R_target = C*R_source*inverse(C)（列ベクトル例）。source/target親階層差はFKで取り扱う。
- local translationは部位固有の寸法比で必要分を調整。対象のbind寸法をsource規格へ伸縮しない。意図的なscale animationは有効な場合だけ扱う。scale/shearや非可逆変換は正しい分解を確認できなければ拒否。仮想関節のbasisはsegment方向・近接対象軸・source参照・形状の根拠で構成、未解決軸を恣意的に固定しない。
- EF/CEの物理root motion・移動・位置・方向・イベント時計は既存native制御を維持。表示pose変換を物理移動へ勝手に適用しない。変換planはsourceと最終target rigごとに不変。

## 3d モデル空間ポーズ
1. sourceの時刻tの全局所poseをFKしmodel global変換を得る。対応segmentの動作方向 d = normalize(child-parent) と相対位置を取得。
2. targetをrootから再構成。対象固有segment長とsource model-space方向を使って望ましい全体姿勢を形成、3cで変換した回転のtwistを可能な限り保持。
3. 分岐する親は一つの一貫したposeを採用し、子ごとに矛盾回転を作らない。対象の未対応枝は親に追従。局所補正に留め全身IKは実装しない。zero-lengthは方向未定として処理。
4. desired model変換→inverse(parent global)*desired globalで局所へ戻し、EF pose規約のbind相対に変換。target FKで再評価。sourceとtarget同一骨格では元動作を維持するidentity試験。
5. 方向差、正規化相対位置、回転・長さ・時間連続性を評価記録する。遠目の全身ポーズ再現に重要な指標だが未検証の数値でハード拒否しない。明白な数値/構造/実行破綻はVALIDATION。武器接触や厳密衝突は対象外。

## 3e clip生成
- 初期は前計算、60Hzを基準候補として全source key時刻（開始/終了込み）の和集合を使い、元のduration、イベント時刻、意図的な不連続・interpolation semanticsを維持。評価時刻は重複なし昇順、補間はtranslation/scaleの線形・quaternion SLERPと符号連続化を初期案。EFの元補間と再生リンクの実仕様を確認する。30/60/120Hzやkey間評価で妥当性測定、必要なら根拠付き修正。
- native時計（速度、link/interruption、実clip/accessor）でサンプル。別時計でイベントやダメージを発生させない。source未改変、生成結果別所有。検証結果とcontent digest/planでcache。圧縮・間引きは基盤精度の確認後に比較検証。リソースbudget超過を骨格不適合と扱わない。
