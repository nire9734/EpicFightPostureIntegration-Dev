# DESIGN.7a–7d — 権威・同期・cache・性能・診断（承認済み）
## 7a server権威・client描画
- serverはcompatibility definition/admission、候補選定、実行許可、task/damage/session所有の正。clientは抽出可能なモデルのsnapshot/meshとローカル表示。専用serverにclient classをロードしない。
- serverで抽出できないモデルの証拠は、権限を確認した管理者(OP)等の信頼できる経路で、schema/size/range/identity/距離・対象/epoch/rateを検証して扱う。通常clientの報告は診断・不一致検知のみで、新規資格を許可しない。serverが骨格/補完に必要な形状根拠・mesh readinessを確認できない場合pending。単なるhash自己申告では証明にならない。一般経路で全頂点/textureを送らない。必要最小限の形状表現/信頼モデルはAPI調査とテストで確定。
- generationを含むdefinitionと選択結果を原子的に公開。clientはserver選択されたasset/target fingerprint/digest/algorithmを検証して準備。local generation番号とserver番号の同値は仮定しない。session identityはworld/epoch、entity id+UUID、actor/role、実clip/accessor identity、source/target/mesh digest、generation、sequence等を照合。prefix一致だけは不可。
- poseをtickごとに送信しない。実EF/CE同期時計から同時サンプル。late trackingは現在有効sessionを同期。重複/out-of-order/古いsession/失効/OP剥奪/再接続/reload/死亡/切断/world移動に対応。client不一致は自分の表示のみfallbackし、他clientやserver結果を変更しない。serverのadmission失効は権威ある証拠で行う。

## 7b cacheと世代
- 不変の層: raw model snapshot→canonical rig/mesh→asset catalog→comparison/mapping→final augmented rig/mesh→retarget plan/clip→compatibility definition。session pose/lease状態は別。依存キーにmodel variant、rig/mesh/geometry fingerprint、source clip digest、axis/algorithm/schema version、catalog revision/generationと必要な契約。entity typeだけをキーにしない。
- reload/renderer variant/資産変化/証拠失効は依存層を無効化し再生成。完全な新generationを原子的公開。旧active sessionは契約有効な間pin、継続不能なら安全終了/表示fallback。旧cacheを新規採用しない。
- 予算は件数だけでなくメモリ見積/参照/使用中pinを管理、bounded LRU等。失敗cacheは恒久invalid、generation依存、不明/資源不足、runtime一時条件を分離。disk cacheは初期対象外。

## 7c 性能（品質を先に確立）
原則全入力/全必要poseを準備し、毎tick全探索/全頂点再解析/clip生成をしない。精度と確実性を先に検証し、後で同等出力を保ち最適化。thread安全を確認できるsnapshot後の純処理だけ分割/worker化し、EF/renderer/world APIは正しいthread。cancel/reload/generation検証、長いmain-thread freezeを防ぐ。graph/node/mesh/index/clip/key/組合せ/時間/queue/network等の上限とalloc前検査・memory予約。resource limitを不適合と扱わず測定し改善する。数値予算は実測と安全制約から確定。
- 初回準備とcache hit、異なるモデル・資産数、1/10/100体等、専用server/追跡clientでp95/max、heap/GC/GPU、TPS/tick・frame、packet量、cache hit/evictionを計測。baselineを保存しOPTIMIZATIONで同等性/性能比較、根拠なく早期スコアcutoffしない。

## 7d 診断と検証
統合フラグ -Defpi.runtimeDiagnostics=true（診断のみ）。server/client、stage、schema/version/commit/env/mod versions、asset/rig/mesh/generation/session、原因・結果・観測時刻を記録。候補発見/採用/plan prepared/実割当/実task/start/playing/終了解除/実drawを混同しない。pose metricsは品質診断。bounded集計・重複抑制、重要な1回の失敗を失わず毎frameログ洪水を防ぐ。必要時の限定診断を解決後削除。外部資産/個人ログ/認証情報を共有repoへ出さない。
| 出力 | 内容（初期schema、列は実装時確定） |
|---|---|
| summary.json | schema、環境、count、世代、commit、判定概要 |
| models.tsv | model/rig/mesh fingerprint、adapter、抽出範囲/不足理由 |
| assets.tsv | provider/role/ID/source、契約証拠と順位 |
| rigs.json | 抽出・mapping/virtual関節・共通rigの診断要約、機密資産本体なし |
| retarget.tsv | action/plan/clip、変換・品質指標・理由 |
| sessions.tsv | entity/session/実選択・実再生・draw・commit・release |
| performance.tsv | 初回/再利用/負荷、時間・メモリ・通信 |
| failures.json | stage/理由/根拠、候補/世代/一時状態 |
検証5段階: 純単体→合成統合→実EF/CE契約→実機→回帰/性能。CI成功と実機認定を分離。詳細はVERIFICATION。
