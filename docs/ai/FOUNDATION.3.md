# FOUNDATION.3 — structural mapping / four-component similarity / rank
開始 73d8a1e3297bfe1342204eb7e44c329efe0cfa66（承認済みF2）、固定コードHEAD c97db769a0d274af45f78d0525db30d39ad1704f。DESIGN.0–8d変更なし。正式CI 52075807234固定HEAD全3成功。Forge 685/685、NeoForge 660/660、新規各21/21、失敗/error/skip各0。
## 実装
- C=common/src/main/java/dev/nire9734/epicfightposture/animation/core/。C RigMatcher.compare(source,target) はF1/F2のModelSnapshotだけを入力、RigMatchはfingerprint、scale、全node state/candidates/unmatched可能性、確定pair（構造root、skip、localWeight、根拠）、4成分（OptionalDouble・sample/possible・根拠）、total、notesをimmutableで返す。新規core純Java17、既存raw/renderer/人型判定/実行caller未接続。
- 管理rootは明示Roleのみ除外（所有geometryと矛盾/根拠不明ならpending）。子をstructural component rootとし、単一root同士は固有の階層起点として対応、forestは同じ局所割当。未知root role/軸/枝はunknown。animation/motion root契約は入力にないので未認定。完全なrig fingerprint一致＋既知根拠の場合のみ元stable IDをidentityとする。それ以外はID同点決着しない。
- 正準座標実方向、root相対位置、枝子数・子孫数、親接続方向・正規化segment長、所有geometry AABB extentを局所特徴として利用。各局所比較で方向/長さ/shapeが全代替候補に共通するときのみ同一母数で用いる。名前は非空一致の記録のみ（重み/左右tie-breakには未使用）。左右はcanonical Xのroot相対符号が明白に逆ならpairを未確定とする。非対称を鏡像化しない。
- 各局所特徴0..1の平均−0.5を初期weight、正weightの候補とunmatched=0で最大weight一対一。0.5は局所の保留コストであって候補全体の適格閾値ではない。BranchAssignmentは矩形Hungarian＋dummy、各edge/unmatchedの強制最適化とtarget未使用最適化で同等解（絶対総weight差1e-9以内）を全列挙。複数解はAMBIGUOUS、子孫はUNKNOWN。確定pairのみ親から次枝へ進む。SOURCE_ONLY/TARGET_ONLYは局所で未選択（不可逆不適格とは別）。同名関節もIDで区別。実geometry所有なしを観測できた単子/親から距離<=1e-10 blocksのみ補助chain bypass（scoreのcoverage母数に残す）。clip作用/安全な省略は未認定。
- 数値/処理予算は初期値：非管理nodes片側2048、局所width片側32、Hungarian推定 work 40,000,000/比較、zero=1e-10、side=1e-8（正規化X）、tie=1e-9。超過/数値不成立は未訪問UNKNOWN・totalなし。実用性能と認定閾値ではない。全体cross-branch探索/非zero補助chain一般化は後続。
## 評価式（matchingで得た確定pairを共有）
- D：両側の観測mesh AABB対角長が有限非退化ならMESH_AABB（装備/装飾判別根拠がないため全取得geometry）。片側なし/退化なら両側共通RIG_AABB（全非管理joint位置AABB）。不明/退化はUNKNOWN。各側のstructural root平均位置を原点としてDで割る。元寸法/rigを変更しない。両側同じ種類の尺度を使う。
- Sh：各確定pairの（即時親一致 + 最近傍対応祖先一致 + 子数min/max）/3の平均。root同士・既知の葉同士は一致、補助skipの即時親差は減点。一意性・祖先全体整合を確認。
- Sp：各確定pairの 1/(1+正規化root相対位置距離) の平均。
- Sr：対応祖先からのendpoint segment正規化長のmin/maxの平均。双方zeroは方向/長さ比未評価、片側zeroは既知不一致0。root除外、合成skipの端点で評価。
- Sc：2*m/(n_source+n_target)、nは管理root除外の全node（補助/未対応/曖昧を含む）、mは確定pair数。曖昧/unknownがある場合は確定coverageの下界であって欠落確定値ではない。
- S=(Sh+Sp+Sr+Sc)/4。各成分のsample/possible公開、比較可能成分が全部存在し、UNKNOWN/AMBIGUOUS・祖先不整合がない場合だけ算出。不明成分を0/1補完しない。ジオメトリ未取得は構造比較でknownと捏造せず、common rig尺度へのfallback・shape非使用を記録。
- C RigRanker.rank(target,candidates)：全候補保持、exact rig優先、比較可能な同scale種内のみ降順、安定IDで同点表示順。異scale種間の総合順位は主張せずtier化し、totalなしはgroupRank=0（pending）。低スコアを除外しない。candidate id重複拒否。
## テスト（各loader新規21件）
- RigMatcherTest 18：自己/均一寸法差、合成Enderman型/BIPED、非人型・非対称・同名/左右逆名、欠損・zero helper・管理root/forest、unknown/degenerate、予算、ranking、独立手計算4成分、所有shapeの曖昧解消、局所最大weight対greedy、固定seed100ケース(3×3)全組合せoracleで各near-optimal choice/未使用target照合。
- RigMatchInputTest 3：F2 ModelPartSnapshotAdapterから実Minecraft Spider独立bake自己比較、実EndermanModelとHumanoidModel.createMesh BIPED基準、実SpiderとBIPED基準。実モデルであって実機renderer/clipではない。指紋不変/決定性/構造root/成分・ambiguityを検証しJUnit XML system-outにF3_ACTUALを保存、CIゲートは対象suite/件数とログ抽出。NeoForgeの既存animation/core/** main/test include、依存無変更。
## 実モデル有限比較結果（両loader F3_ACTUAL行完全一致）
| source/target | 確定pair/母数 | Sh | Sp | Sr | Sc | S | 曖昧 node source/target |
|---|---|---:|---:|---:|---:|---:|---:|
| Spider/Spider | 12 / 12+12 | 1 | 1 | 1 | 1 | 1 | 0/0 |
| Enderman/BIPED基準 | 8 / 8+8 | 1 | 0.7891407066000654 | 0.4579305692517484 | 1 | 0.8117678189629535 | 0/0 |
| Spider/BIPED基準 | 5 / 12+8 | 0.9757575757575758 | 0.8827940091417453 | 0.48992676308984573 | 0.5（下界） | 未確定 | 5/3 |

正式CIの対象job: Forge 161020815604 / NeoForge 161020815633。上記実モデルはF2からの実データ入力で、外部Mod資産・実再生・適格性の証明ではない。Spider/BIPEDのSh/Sp/Srは確定pairだけの値であり、S比較は禁止。

## 未認定事項
- 類似度は探索順。数値重み/尺度/側判定・予算は初期実装選択で物理・視覚の認定閾値ではない。F2の実Mod資産/材質/特殊scale/renderer制約は継続。組み合わせ探索は局所、個別clipの必要関節/実motion root/実際の左右対応契約、仮想関節・bind維持補完、retarget、GPU/EF/CE/専用server/実機未検証。既存3.5.0経路と公開repo無変更。F4は承認後。
