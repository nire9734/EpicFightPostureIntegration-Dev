# DESIGN.1–2 — 汎用骨格抽出・適合度評価（承認済み）
## DESIGN.1: 抽出と共通表現
対象と資産の基準rigを同じ表現に変換する。抽出段階にBIPED/人型の主要関節要求を置かない。元モデルの情報を取得可能な限り全量取得し、後から必要性に応じ軽量化。対象の元骨格を正とし、資産の骨格へ対象を置き換えない。

1. 入力adapter: EF Armature（既存配下・資産）、vanilla ModelPart階層/cube、GeckoLib bone/cube、Lionfish/Citadel等は実APIを確認したものから。renderer/model variantやreloadを識別。専用サーバーからclient専用型をロードしない。
2. 不変raw snapshot: 全nodeに元の安定ID（同名を区別）、親参照、子順、名前、local bindとmodel bind、pivot、座標/軸/単位/原点/handedness、所有geometryと実material/texture layer、元weight/rigid part、頂点・index・面・UV・normal、モデル変種・出典。取得不能・不明を明示し、偽geometryを作らない。資産側meshがない場合も骨格は保持。
3. 正準表現: 実寸（blocks）を保存し、比較用正規化は別。列ベクトル規約を採用する場合 M_child = M_parent * L_child、L_child = inverse(M_parent) * M_child。各adapter固有の軸・オフセット・bind/pose semanticsはJAR・テストで確かめ変換し、実描画との往復一致で検証。直接既存APIが異なる場合境界変換で吸収する。
4. provenance: authored / inferred / virtual / unknownを区別。抽出で身体部位を決めつけない。補助関節・ゼロ長・geometryなし関節は直ちに無効にしない。複数rootは管理rootと真正の複数成分を識別し、未対応ならpending/理由付き。循環、破損親、重複identity、非有限、必要な逆変換不能は拒否。
5. 指紋: 正準化規則・階層/identity/実寸bindを含むrig fingerprint、model variant/source、mesh/weight/material fingerprint、generationを区別。順序・数値表現を安定化し、異なるgeometryを比較に利用したならキーに含める。entity typeだけでは同一性を保証しない。
6. 出力は immutable rig / mesh / evidence。rawから分析形状を別生成。リソース制約を超えたら未判定、部分的な人型偽装なし。テストでsource→canonical→描画のbind再現、左右非対称/同名/補助/無効graphを確認。

## DESIGN.2: 適合度
構造の類似性を目安とし、実変換の安全性とは分離する。身体全体の比較を簡単な4成分等重みで開始する。
| 成分 | 定義方針 |
|---|---|
| 階層 | DESIGN.3aの対応関節間の親/祖先関係と局所枝構造の一致 |
| 位置 | root/共通基準原点からの正規化bind位置の近さ |
| 比率 | 対応segmentの正規化長さの min/max 等（ゼロ長補助は別扱い） |
| coverage | 2*m/(n_source+n_target)、比較対象node数と対応数を明記 |

- 対応付けはDESIGN.3aと共有し、別々のマッピングでスコアを作らない。軸・単位を正準化してから、身体AABBの対角長Dを比較尺度の初期案とし、装備・装飾であると根拠があるものを除外。座標はrootなど共通基準で相対化しDで正規化。片側meshなしなら両側共通の骨格由来尺度を使用できるか検証。尺度が不明/退化なら未評価とする。
- 数式の細部（階層一致/位置距離、補助関節の母数、未知成分の比較可能性）はFOUNDATIONで合成データにより確定する。未知を0や1にする、異なる情報量のスコアを無条件で比較することは禁止。各成分・根拠・母数を診断する。
- nativeで実対応が確立した専用経路を保護。候補順位はexact rigを優先、次に比較可能な適合度、安定IDで最終tie。名前・Mob分類・身長のみで決めない。左/右を別に対応し、非対称を鏡像化・平均化しない。スコア下限や一律体格伸縮率で除外せず、候補の変換・mesh・実行契約で判定し失敗時次候補へ。順位tie解決と関節対応の曖昧性は別。
