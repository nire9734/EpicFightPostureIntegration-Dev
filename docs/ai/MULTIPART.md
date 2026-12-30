# Multipartの安全条件と隔離プレビュー

> 現行の既存安全判定、両loaderのソース入口と未実装事項は [COMPATIBILITY](current/COMPATIBILITY.md)、既存の行動抑制は [COMBAT_SAFETY](current/COMBAT_SAFETY.md) を参照。この文書は診断結果と設計候補を記録する。

## 拒否経路

ForgeではEpic FightがEntityTypeをキーにPatch factoryを呼ぶ。標準の `PartEntity` は親の型を引き継ぐため、型だけでは親と子を区別できない。 `VanillaHumanoidCompat.canPreparePatch` は子を `NOT_LIVING` で先に拒否し、親については `AutomaticPatchSafety` が `isMultipartEntity` または `getParts` の実装元を比較する。独自実装はコンストラクタ途中で呼ばずに `STRUCTURAL_MULTIPART` で保留する。NeoForgeにも同等の早期判定がある。

Cataclysm 3.31のNetherite Monstrosityは、拡張人型・生成Mesh・Rendererの準備とtype登録までは成立する。親は固定の `isMultipartEntity=true` を返し、 `getParts` は独自の頭部Partを含む配列を返す。子の `hurt` は被ダメージを1.5倍にして親の `attackEntityFromPart` に渡す。親は自分の `hurt` を呼び、ネイティブの攻撃状態に応じた判定を行う。親の `setHeadPart` は元の身体Yaw・Pitch・状態と独自オフセットから頭部Partを動かす。EFの描画用Head関節と同じ更新経路ではない。

## 共通設計

| 段階 | 必要な証拠と動作 |
| --- | --- |
| 早期factory | 非Living／子の拒否を維持。コンストラクタ途中に `getParts`、所有権、当たり判定を推定しない。外部Patch・Rendererの所有を尊重する。 |
| 生成後の観測 | 親が接続・登録済みの時点で、有限個の子、親・Levelの同一性、IDの重複や競合、正の有限境界、子Patchなしを確認。初回・後続、サーバー・クライアントで子の対応を照合。増減するPartは世代とライフサイクルを管理し、未確認時は保留。 |
| 描画検証 | 既存3.4.1の生成済みMeshと同じDescriptorからArmatureを作り、分離した空間で登録Clipを評価。名前、型、AABBの近さだけでゲーム内のヒット部位対応を決めない。 |
| ゲーム内のPart連携 | 互換プロバイダーは、各Partの意味・所有・元ローカル座標・同期方式・描画責務を明示する。動作ごとに元の当たり判定が表示と許容差内で一致すること、またはサーバー側権威で姿勢連動できることを検証する。観測値の近さやMob ID一覧で承認しない。 |
| アクション許可 | 防御崩し、処刑、暗殺は独立。子から親へのダメージ転送を重複させず、倍率・例外・無敵・Part同期、ペア位置決め、最大移動、終了時の姿勢・Yaw・可視性復元を確認する。途中の生成／消滅、リロード、死亡、追跡開始・終了、専用サーバーを含め両loaderで検証する。 |

隔離プレビューの入口は、実体に外部Patchがなく、両側で子の構造を照合でき、既存EFPIの人型準備物とRendererを持つ親。基準Clipは `LightweightHumanoidPatch` が通常選ぶ `BIPED_COMMON_NEUTRALIZED`。実体へ取り付けず、Armature・Mesh上で60 Hzの姿勢評価とEF CPU draw照合を行う。攻撃・処刑・暗殺や当たり判定の変更は検証範囲に含まれない。

`MoreHitboxesMultipartCompatibility` の既存例外は、共有基底クラスへの特定Mixinを検証し、実際のPart所有マーカーを持たない通常Mobを区別するもの。独自Partを持つ親に与える許可ではない。将来の対応はLoader固有のPart列挙と、検証済みの親・Part対応を扱う共通契約を分ける。

動作ごとの承認には、提案する見た目の関節から各Part境界への対応、元のPart更新責務、現在の状態、誤差の単位・上限、状態切替前後の継続性を明示する。純粋な描画置換は試験で元のPartと表示の一致を示せる状態だけ。独立した弱点・攻撃範囲を持つPartには元実装側の連携を要求し、元のダメージ処理・判定順序を保持。必要な証拠が失われた場合は、その動作に対する切替を保留する。

## 再現

[BASEのForge取得手順](BASE_341.md)で隔離Clientを起動し、`tools/base/replay.py` で出力する。`capture/inventory.json` の `multipartServerEarly`、`multipartServer`、`multipartClientEarly`、`multipartClient` に子の実装・個体ID・親相対AABBを記録する。`multipartTopologyVerified` は境界の同値や追従を保証せず、子の識別と所有関係が一致した証拠。プレビューでNetherite Monstrosityを選択すると、EF Source、診断用3.4.1、元Rendererの3面で比較できる。

## Forgeでの結果

頭部Partは1個、親とEntityTypeは共通。サーバー生成直後と後続で子のID・所有は一致したが、親相対の下端Yは約60.0から2.4 blockに変化した。後続のサーバーとクライアントでは親相対AABBも一致した（約1.6×2.5×1.6 block）。IDが確定しても位置が初期化済みとは限らない例。後続の一致は元Rendererの状態についての観測で、クリップ中の追従は未検証。

隔離ガードブレイクは121フレーム／2秒。CPU drawとの差は最大 `8.18e-7` block、UV差0。診断ClipでHeadのBindからの最大変位は3.287 block、親子頂点の最大離隔増分は1.405 block。モデル空間の計測であり、実Partとの誤差は未測定。Chromeで同期再生と診断表示を例外0で確認。既存 `AutomaticPatchSafetyTest` はForge・NeoForge各12件成功。本番factory・同期経路にコード差分なし。
