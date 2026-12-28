# 4.0.0 検証・診断の規約
進捗はHANDOFF、詳細設計は[DESIGN](DESIGN.md)。3.4.1継承基準・PREPAREで固定する3.5.0 HEAD・INTEGRATION.9基盤HEADを区別。旧実機結果は[固定HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/HANDOFF.md) §4、旧検証文書は[履歴](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/10e3cf95d0e71c2a3e3f69e32f395a45c297f617/docs/ai/VERIFICATION.md)（廃止フラグとpreviewを現行手順としない）。
## CI
コードHEADとGitHub Actionsのhead_shaを照合し、Forge Java17、NeoForge Java21、Windows bootstrapの結果を確認。失敗時は該当jobのerror行と前後だけ取得し、原因から最小修正。build/testの成功、JAR verificationと成果物、実機結果を区別する。public CIは移行元の証明のみ。DevのCIは初回push以後必要に応じworkflow_dispatch。

## 5段階の検証
1. 純単体：graph/axis/bind/identity、非対称・同名・補助・欠損/曖昧・無効入力、mapping/score、補完 bind不変、TRS/FK、clip key/time/interpolation、mesh weight/UV/geometry、予算超過pending。
2. 合成統合：異なるsource rigを3動作へ選択、下位候補、共通rig競合・backtrack、3action欠落、武器変更でrig不変、cache/generation/所有権、診断理由。
3. 実API契約：両版EF/CEの真の登録/再生/clock/Type/resolver/死亡map/必須root/actor/event/damage/同期、model capture と renderer、狭い人型gate拡張、native/外部patch優先。JAR版・対象API・根拠を明示。
4. 実機：新規非人型Mod Mobが旧人型入口なしで抽出→共通rig→実guard/通常/背後→実draw、HUD、解除を確認。対応可能な登録資産がある実対象を使用。確認不能なら未達/理由記載。Golem専用/BIPED-only/auto3方式でクリップ・見た目・契約比較。旧専用資産無断削除なし。両loader + 専用server/tracking、既存対照。
5. 回帰/性能：下記既存仕様と4.0.0基盤baseline、初回/定常1/10/100等、p95/max、heap/GC/GPU/TPS/frame/network/cache。最適化前後同等性。
## INTEGRATION接続証拠の追跡
- [FOUNDATION.9接続台帳](FOUNDATION.9.md) I1a–I9を工程ごとに更新する。純処理検証・本番接続・実行到達・結果反映・実機確認は独立項目で、各loaderの固定SHA・テスト/実ログ・対象/世代/asset identity・否定例を添える。コードの存在/preview/CI成功だけで到達や実機認定を行わない。旧native/専用の既存証拠と新規経路の証拠を分離。
- F9の `FoundationDiagnostics` は純処理の構造化証拠のみ（9 section・通常Failure/任意詳細・cap/omitted）。実機ログへの接続はINTEGRATION.7、実割当/実task/実描画/結果反映の証拠は別に取得。実登録EF clip/CE resolverと3動作の正準化はI3/I4で必須検証。ヘッドレスのEF0を合成で代替して成功扱いにしない。
- 各工程は関連テストを適宜実行し、完了候補固定HEADへの正式FULL CIを確認。INTEGRATION.1–9では必要に応じ自動実行経路テストを先行、実機のみの阻害契約は限定確認、総合実機はI8を基本とする。I9で全台帳と基盤固定HEADを照合。

## 実機・診断
- EF/CE＋必須プラットフォーム依存の最小環境から、後で任意Mod。版・jar SHA/CI・環境/対象/武器/clip/地形を記録。server/client `-Defpi.runtimeDiagnostics=true` は診断のみ。詳細motion等の旧3.4由来フラグは必要箇所の実ソースで現存確認する（例: executionMotionDiagnostics）。CLEANUP.2で廃止された個別runtime無効化/比較/previewフラグやコマンドの復活を前提にしない。
- 候補・plan・実割当・実task/再生・実描画・damage・releaseを別証拠とする。旧ログ接頭辞は実存箇所照合。4.0.0診断schemaは[RUNTIME](design/RUNTIME.md)。未観測は不作動と断定しない。失敗理由を限定してから修正。
- 姿勢確認：遠目でsource姿勢とtarget姿勢が似るか、体格維持、左右独立、関節欠損/補完、mesh接続/通常表示復帰。方向差/位置差/連続性を診断し初期は視覚の厳格cutoffなし。武器接触/ペア品質/高度IKは品質工程の別範囲。
## 回帰マトリクス
1. Zombie/Skeleton、Enderman、Vex、Iron Golem（3方式比較）、Spider、Deepling（Brute等）、自動互換人型（Haunted Knight/Citadel Keeper等）、非対応骨格。基本3動作、体幹/HUD、頭身・Yaw、ダメージ、完了後操作。
2. 平地・崖・段差/階段/ハーフ・狭所・水/溶岩、native fallback、暗殺、拒否時guard維持。空中の実測と原意を区別。
3. Legendary Monsters: Possessed Paladin/Cloud Golem/Endersent/Haunted Knight、Cataclysm: Ignis/Scylla/Maledictus、Iron's Spells 'n Spellbooks 古代の騎士など。対応対象/対象外/既存パッチ優先が正しいか（全てへの対応は必須でない）。
4. WoM Antitheus、Satsujin、Herrscher、Torment、Solar、Napoleon、Ender Blaster、Dawn Day代表（Night Ritus Dagger含む）、MEA/Resurrection任意。右クリックの競合、方向、ゴーレム処刑、処刑後移動/攻撃。既存確認の9種は必要時D/GOLEM-ADDON.2。
5. 3.4.1継承：Iron Golem通常/暗殺、EF parry（NeoForge21.18.0のrepelも）、Ignis独自フェーズ、処刑中guard再発/攻撃ダメージ抑制/処刑・暗殺ダメージ保証、Resurrection競合、独自攻撃・移動・effect抑制、騎乗拘束、武器操作復帰、guard SE/音量、診断。
6. 専用サーバー＋追跡者＋一人称/三人称、異常終了（死亡/切断/ディメンション）、資産/データreload、不一致や未知のfallback。多数Mobの初回解析/キャッシュ/メモリ計測。

7. 新規非人型Mod Mob（資産が成立する場合）、合成左右非対称・複数rig/未知・曖昧。Endersent等のIDは実環境で確認。原本の外部資産をテストrepoへ複製せず、合成fixtureを使用。
8. ownership/OP失効/世代、same-name別accessor認証、task/HP確定exactly once、yaw/travel/地形拒否、死亡・切断解除、PoseStack復元、PvP EF stamina、背後暗殺角度/距離/hysteresis、ガード中再ブレイク禁止、旧MIN.3接地範囲・採用補正非退行。3.4.1と3.5.0の既存回帰を確認。

提出資料は必要なもののみ: latest.log、coverage TSV、短い比較動画、該当版の依存JAR（必要な根・目的を示す）。第三者JAR/モデル/アニメーションデータ、ユーザー個人ログ、認証情報はGitHubに保存しない。ユーザーの環境ファイルはローカル解析のみ。

## INTEGRATION.1 限定確認
- [工程文書](INTEGRATION.1.md)：両loaderのbaked実モデルとactual EF Armatureテスト成功はイベント/attached patchの到達証拠ではない。新規Patch未登録のためI1完了保留。診断flagで `EFPI I1 MODEL`（静的モデルproof）と `EFPI I1 LIVE`（実Entity選択・既存attached native armature）を別記録。実機で必要最小限の観測を先行し、未登録/未反映を成功にしない。4.0.0候補 `4e19f68124d8371214278c1951781b96cb36125f` / CI 52178714378。

- Forge限定実機観測1：世代1の静的497対象/47 UNOWNED PREPARED、4 LIVE全PROTECTED、3 native rig digest一致、4 ModelPart取得失敗。原ログはrepo非保存。静的PREPAREDは戦闘Mob適格・実Entity新規Patch反映ではない。候補 `c3fb7cbdc92ea7f60f12ae257ceb75741f852694` で実EF mapped schema根拠付き修正、診断強化。CI 52181275396 Forge 793/793・NeoForge 768/768・Windows 全成功。次はForge新JARでSpider/Zombie/Coral Golem（またはEnder Golem）、UNOWNED選択・実クラス・同世代静的比較・native rowを観測。詳細[I1](INTEGRATION.1.md)。

- Forge観測2：c3fb7cbd診断形式/世代1、497/131 PREPARED/87376 vertex、schema116→0、5/5 LIVE snapshotとstatic digest一致、Coral静的UNOWNED→LEGACY_EFPI。native inverse実値m33=0.99999994（perspective厳密0）。候補 347d8b0220f8704e6f252116775bd227f5591707 でnative inverseの1 ULP限定処理・元行列不変と独立残差確認、既存I1テストへ反映。FULL CI 52182610711 Forge 793/793・NeoForge 768/768・Windows全3成功。修正後実機はZombie、Blaze、Silverfish。新規Patch未認定。

- Forge観測3：同世代4/4実LIVE model digest一致、Silverfish/Blaze UNOWNED・attached none、Zombie/Coral既存inverse取得成功。Silverfish第一検証対象、追加探索不要。他のモデル取得失敗は担当工程へ。新規Patch登録/反映は未確認。次の実機は原則として安全な登録実装＋正式FULL CI後、同一Rig/世代・server/client実attached、Animator初期化、通常AI・属性/Tick/死亡・描画/HUD非介入、Native/legacy保護と終了復元をまとめて検証。I6-preは承認待ち、full I6未着手。詳細[I1](INTEGRATION.1.md)。

- I6-pre承認済の有限実装 a0080ac3d3d7e7b1a9e8c50fceeceb9379d80530：LocalRigAdmissionTest 10件で実Silverfish baked model/独立EF Armature一致と模擬server boundary否定例。READYは純処理candidateであり実world/server権威/登録/Animator/rollback/LAN隔離の実証ではない。runtime接続未実装、全環境で新規登録なし。次回実機はPatch反映実装後のみ。正式CI記録[I1](INTEGRATION.1.md)。

- I1追加監査 `c591ccfdb9a7b56a4c04bedaf4124561f460669e`：両loader新規10件、実EF detached Animator/Source非依存tryHurt・死亡要求/bytecode検証。初回52187596786両loader各4件失敗（Registry未bootstrap/誤ったStun検査）を修正。[Run 52187939879](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52187939879) 対象 c591ccfdb9a7b56a4c04bedaf4124561f460669e、Forge 127 suites/813 tests・NeoForge 123 suites/788 tests、新規各10/10、failure/error/skip各0、両JAR検査・artifact upload成功（実jobログ）、Windows 成功、全3ジョブ成功。初回Run 52187596786はForge/Neo各4件失敗、Windows成功。実EntityのDamageSource/イベント/Tick/属性/死亡/初期化例外公開・登録復元、server証明・LAN境界は未確認。実ゲームにPatchを公開していない。A早期登録不可、B未公開準備のみ、実機追加要求なし。詳細[I1](INTEGRATION.1.md)。

- I1公開境界再設計 `d7c7baf11e88a06f9eac85f281e9594d45438310`：RegisteredActionInputTest +3、実EF/CE registry read-only、3動作登録/契約/選択の分離、実Brigadier command tree。[正式FULL CI 52189888801](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52189888801) 対象 d7c7baf11e88a06f9eac85f281e9594d45438310、Forge 127 suites/816 tests、NeoForge 123 suites/791 tests、RegisteredActionInputTest 各6/6（増分3/3）、failure/error/skip各0、両JAR検査/artifact upload、Windows Gradle成功・全3ジョブ成功（実jobログ照合）。両loaderのI1_PREP行一致：generation29、inventoryComplete=false、EF assets=0、issues=16、guard resolved/unresolved=0/0、CE execution 0/6・assassination 0/2、rawParticipants/canonicalVictims/completeFacts=全0、publication=NOT_AUTHORIZED、runtimeSelection=NOT_EVALUATED。本番診断入口追加、実worldコマンド到達/実EF登録clip/実選択/実公開/rollback/イベント同等性未認定。設計提案は[I1](INTEGRATION.1.md)、追加実機要求なし。

- 限定先行承認I1内 `60baecbae119eacf684519c7ff626dd22d83b88f`：[正式FULL CI 52191717657](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52191717657) 対象 `60baecbae119eacf684519c7ff626dd22d83b88f`、Forge 127 suites/819 tests、NeoForge 123 suites/794 tests、RegisteredActionInputTest 各9/9（増分3/3）、failure/error/skip各0、両JAR検査/artifact upload、Windows Gradle成功、全3ジョブ成功（実jobログ照合）。両loader I1_PREP / I1_PREP_DETAIL / I1_PREP_ADMISSION 3行完全一致。 実依存API：EF登録0、guard7宣言未解決、CE通常6/暗殺2全pending、全8 timing=100 ticks、actor/victim reference UNKNOWN、inventory incomplete。実Minecraft Spider baked Rig＋実索引 INDEX PENDING/0組合せ/構成なし。実EFクラスのdetached 1 joint/1 track/2 keys/1 raw second・generation digest pinとunknown mesh、完全合成契約でもprovider scope不明ならPENDING/Native PROTECTED。実登録Clip/転用scope/実戦闘/公開/実機未認定。 production OP inventoryの詳細診断接続のみ・実command到達未確認。I5判定はテストのみ。型map・provider・Renderer・戦闘・HUD変更なし。I2–5/I6は非計上。次は自動ロード後inventory検証を検討、ユーザー実機要求なし。

- I1自動Minecraft `2de686ed6cc51c84916ca879869ab87e4f2a6207`：[FULL CI 52194197637](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52194197637) 同SHA、Forge127 suites/819、Neo123 suites/794、各failure/error/skip0、両release JAR検査/成果物/互換report、Windows bootstrap成功、全3成功。独立[実GameTest CI 52194197808](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52194197808) Forge140.18s exit0/load+raw PASS、Neo94.03s exit1/PREPARE Mixin target interface不整合、GameTest未到達。Forge 350 registry/15独立raw source/3 action refs解決、完全正準Clip・時間/event/death/reuse/scopeは未知、Silverfish PENDING未実planner。起動、登録監査、適格性、実公開/実ゲームを分離。runner local py_compile/NBT生成確認、isolated temp/上限/cleanup、成果物はログのみ。通常CI成功で統合失敗を上書きしない。テストから既存Mixinの無効化なし、修正承認待ち。再実行方法と詳細は[I1](INTEGRATION.1.md)末尾。

- I1 Yaw修復 `a08c91b065f2a780bbf24691590658e41d86aefe`：[FULL CI 52195790064](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52195790064) Forge821、Neo796、Windows/JAR検査全3成功。[統合CI 52195790003](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52195790003) Forge164.17s/Neo114.10s exit0・登録350/363・SOURCE15行一致。実transform handler/required1/null gate2、実パケット未認定。既存契約/Forge処理無変更。
- I1最終raw監査 `f53e8c02459e82a3b84aa5622129a915b0b8f548`：[FULL CI 52196304045](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52196304045) Forge127 suites/822、Neo123 suites/797、failure/error/skip0、両JAR検査/artifact・Windows Gradle bootstrap成功、全3ジョブ成功。[Minecraft CI 52196304056](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52196304056) Forge142.16s/Neo74.06s exit0、350/363・SOURCE15/CHANNEL15行一致、server geometry15、detached14、runtime canonical0・dagger PENDING、実Clip/rig不変、Yaw変換観測再成功。I1正式完了ではない。Client/実登録全身pose、実時間/event/death/reuse、Silverfish planner/安全公開/実Yaw packetは未確認。[I1詳細](INTEGRATION.1.md)。

- I1実Client/実幾何 d9f38d6c719960fe1208ef4b205214a8fe849113：[GameTest CI 52198368714](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52198368714) 対象0b98d75d、Forge166.18s/Neo108.12s exit0、SOURCE15/CHANNEL15/TIME1/PROVIDER8行一致。[最終Client CI 52200280534](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52200280534) 同最終SHA Forge146.13s/Neo112.15s exit0、SOURCE15/CHANNEL15/MATCH15/GEOMETRY15/MODEL1/ADMISSION1/TIME1/PROVIDER8行一致、登録350/363。原初Clientタイムアウト52197994018両720s（Render thread到達、onboarding gate不適切）、修正版52199623518両成功、置換されたclient runs 52198368705/52200249762 cancelled。全15 source bind一致、5 actor全身20 tracks、dagger独立bake vs Client登録68 sample差0、時間契約不明。Silverfish共通構成PENDING、14 F4 PENDING、Spider guard F7 Bind誤差0/F5 prepare REJECTED。実CPU pose変形/完全Clip/実再生/Task/HUDなし。[正式FULL CI 52200280590](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52200280590) Forge822/822、Neo797/797 failure/error/skip0・JAR検査成功、Windows Gradle 8.8/9.2.1 bootstrap成功・全3ジョブ成功。直前52199623519全3成功。詳細[I1](INTEGRATION.1.md)。

- I1実入力 実入力限定診断 56e39cfa175ad24704428df1e4a0d670b2d7b064（d9f38d6cから2 commits/4 files、追加1/変更3/削除0）。[Client CI 52232493866](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52232493866) 両loader成功（Forge job161523270736、Neo161523271141）；中間Client 52231922066も両成功。中間FULL CI 52231922021 全3成功。最終FULL CI 52232493840 対象56e39cfa175ad24704428df1e4a0d670b2d7b064 Forge822/822・Neo797/797（failure/error/skip0、両JAR検査成功）、Windows Gradle 8.8/9.2.1 bootstrap成功・全3ジョブ成功。 44 BIND_RESIDUAL/11 BIND_ROUNDING/Illusioner MATCH15/GEOMETRY15/PROVIDER8/TIME1行一致。両各105 raw geometry候補試行、101 F4 PENDING/3 F5 PENDING/1 F5 REJECTED、動的CPU0。Root float単一cast仮説棄却、許容値無変更；Pillager/Vindicator PROTECTED、Illusioner UNOWNED static/PENDING。実世界owner/実行/3動作未認定。[I1](INTEGRATION.1.md)。
