# 現行開発方針・工程

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。現行コードを要約。リンク先は固定ソースであり変更時は最新版を確認する。

公開3.4.1を実用基盤として改良する。4.0.0の完全自動認識研究とは分離し、既存対応を狭めないこと、自然なアニメーションを増やすこと、ゲーム内安全性を優先する。版番号および正式な全工程数は未定。

次バージョンの工程順序: `BASE → ARCH → DETECT → MULTIPART → BIND / RETARGET（並行） → VERIFY → RELEASE`（`SPIDER`・`SELECT`・`QUALITY` は後続バージョンへ延期。既存バニラ蜘蛛型の互換性は維持し、新規蜘蛛型への拡張は行わない）。

作業ブランチ: `feature/animation-quality`（`feature/body-profile-compatibility` の `93da403731995d8fe18d91db8fa8cd4b0bc942fc` から分岐。旧ブランチは検証済み基準として保全）。

| 工程 | 目的と進め方 | 完了判断の根拠 | 状態 |
| --- | --- | --- | --- |
| BASE | 3.4.1の実装・試験・Capture/Replay・プレビューの基準化 | 実Clip/Mesh/CPU出力の照合、観測範囲の明記 | BASE.1–7調査済み、実戦/NeoForge等は未検証 |
| ARCH | モデル実装と身体型を分離し、共通取得・型ごとの認識/変換・既存実行基盤を接続 | 3モデル実装の共通取得、独立した人型/蜘蛛型契約、既存機能回帰 | **正式完了**（CI Run `52773480054`・`f29a6b1` / code `0022078`） |
| DETECT | ModelPart等の取得範囲・人型認識を必要な範囲で改善 | 既存陽性・負例維持、新対象の対応根拠と実Patch/Renderer | **正式完了**（CI Run `52773480054`・`f29a6b1` / code `0022078`・M-21〜M-23 修正済み） |
| MULTIPART | 独立Partを持つ親の安全互換。Netherite Monstrosityを初期例 | 子Patch拒否、親の所有権/初期化、動作別のPart同期・ダメージ・復帰 | **正式完了**（検証範囲内・code `b214da2`・FULL CI Run `52876084558`。**一般既定有効化は別途判断・既定無効維持**） |
| BIND / RETARGET（並行） | 3.4.1基盤を維持し、共通入出力契約（`RigQualityContracts`）の上で BIND（割当・骨格・Weight・細分化）と RETARGET（旧4.0.0 `ReferenceRigFitter.applySourcePose()` 選択再利用）を統合 | 同一 Mob/Clip/時刻/座標での 4 方式視覚評価、D方式一本化本番接続、両loader回帰、実機キャプチャ/Server整合、独立監査 | **D方式本番接続・自動検証完了（独立監査待ち・正式完了保留）**（`feature/animation-quality`・A/B/C/D切替なし・旧処理分離済み） |
| VERIFY | 各工程の回帰と正式統合確認 | 両loader、実機、専用server、固定SHA、発動/終了/異常時 | 横断工程 |
| RELEASE | 監査・配布準備・利用者向け変更記録 | 正式候補の確認、開発者の公開承認 | 未着手 |

### 後続バージョンへ延期（現行対象外）
- **SPIDER**: 独自ModelPart・GeckoLib・Lionfish等の蜘蛛型認識・変形拡張（既存バニラ蜘蛛型互換は維持）。
- **身体プロファイル拡張（将来方針）**: [設計方針](ARCHITECTURE.md#将来設計--既知の身体プロファイル単位での互換拡張) に従い、BIPEDの正式完了後に共通契約からBIPED固有処理を必要な範囲で分離し、非BIPED骨格の同期・描画等を対応させる。既知の基準骨格型を一つずつ追加し、型の適合判定・BIND・動作割当・RETARGET・安全性・既存型の回帰を独立検証する。候補（Golem、Enderman、Vex、Spider等）の採用順序は未定。
- **SELECT**: プロファイルに対応する登録アニメーションの適切な選択。未知構造への完全汎用基準骨格探索は目標としない。
- **QUALITY**: 高度な接地・支持・ペア調整・連続メッシュ。

### BIND工程の初期検証課題（記録のみ・実装未承認）
- **Maledictus**: 通常処刑時に肋骨状部位と背中の翼が一体となって不自然に変形（ガードブレイク時は自然）。`CHEST.y (1.275) < ROOT.y (1.4375)` の軸反転。**3.4.1 と現行版の変形品質比較も初期検証に含める。**
- **Ignis**: 胴体の一部（腰装甲 `right_thighplate`/`left_thighplate`）が脚関節 `HIP_RIGHT`/`HIP_LEFT` へ所属している不自然な変形。
- **Netherite Monstrosity**: 右足（および左足）の変形が不自然。原因候補: ① `ModelPartHumanoidMeshAdapter` のメッシュ分割不足（`SkinningSubdivision` 未呼び出しのため 1 ボーン巨大脚 Cube `24×29×19 px` の膝位置に中間頂点がなくせん断）、② Cube 外側偏心（`[-19..+5] px`）による推定 `KNEE`/`ANKLE` の外側変位、③ Skin Weight 分布。**`BIND` 開始時に分割・関節位置・Skin Weight を個別比較し寄与を確認する（現工程は実装なし）。**
- 旧4.0.0研究資産は必要な部分のみ選択的に再利用し、未完成基盤や完全汎用化目標を無条件に復活させない。

## 今回の開発範囲

対象ブランチ: `feature/body-profile-compatibility`（Dev mainの3.4.1基準から分岐）。以下は承認された開発目標・制約であり、実装済み仕様ではない。細かな工程、順序、クラス名、アルゴリズム、変更単位は実装担当に委任する。

### 目標
- モデルの実装方式（ModelPart・GeckoLib・Lionfish）ごとの取得と、身体の型（人型・蜘蛛型等）ごとの認識/骨格/メッシュ変換を分離する。取得は共通形式とし、身体型の追加時に既存の型固有処理を作り直さない設計にする。既存クラス情報は根拠・互換経路に利用可だが、新規型の認識をモデルライブラリやEntity継承だけに依存させない。
- 3.4.1のSourceRigSnapshot、取得adapter、人型解析・骨格・Weight・描画資産を優先して再利用する。旧4.0.0のModelSnapshot/SnapshotCapture、ModelPart/Lionfish adapter、GeckoBindPoseCore、身体領域・分岐解析、fingerprint、実入力テストを [RESEARCH](RESEARCH.md) に沿って必要な部分だけ採用・適応する。二重の本番取得基盤や全面汎用rig/retarget/選択基盤を無条件に導入しない。
- ModelPartは既存の公開root/部位取得を優先し、必要なら安全な限定的探索を追加する。任意クラスの無制限reflection、状態不明の姿勢・独自描画変換の推測は避ける。取得不能/曖昧は理由を記録し保留する。
- 人型と既存バニラ蜘蛛の処理を独立した身体型契約に接続する（人型/拡張人型は同一の身体型として扱えるが、互換登録・既存設定等の差異は保護）。新規蜘蛛型の実装は後続SPIDER。Born in Chaosの蜘蛛は形態差が大きいため後続の候補に留める。
- 具体的な到達目標は Cataclysm の Netherite Monstrosity（ModelPart系）への安全な人型自動互換。既に拡張人型としてRenderer準備とtype登録は成功しているため、主な障害は個体Patch生成時の STRUCTURAL_MULTIPART。身体型認識とは独立して、[MULTIPART](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/MULTIPART.md) の観測と既存戦闘保護を利用する。Mob ID固定許可や一律拒否解除は不可。

### 完了判断・安全境界
- 共通取得と身体型分離が実装され、既存のModelPart/GeckoLib/Lionfish人型およびバニラ蜘蛛の対応を退行させない。未知・競合・非対象構造は無理に採用しない。外部Patch・専用経路、設定、reload/世代、権限付き探索報告、専用サーバーとの互換を維持する。
- Netherite Monstrosityは親子の所有/初期化・Part同期、動作中の当たり判定追従、頭部経由のダメージ転送/倍率・重複防止、終了・異常時の復帰を検証する。非Living/子PartへのPatch禁止と外部所有保護を維持。親の安全な候補経路を限定実機で実証し、危険な未確認ケースは保留。Partの有限AABB・世代/増減と両側の同一性、元Part更新の責務、追従の時刻/誤差上限、リロード/死亡/追跡状態も確認する。汎用許可の有効化は証拠提示後に別承認。
- ガードブレイク・通常処刑・背後暗殺の適格性と実発動/描画/同期は独立して検証する。新規人型では3動作の成立を目標にし、不足は未対応として明示する。既存蜘蛛の暗殺非対応など従来の例外は変更しない。単にバーが表示される、プレビューで動く、型登録できることを本番成功としない。
- 既存のPosture・EF/CE連携、AI/攻撃抑制、ダメージ、位置/イベント、復帰、隔離プレビュー/Replay基盤を原則維持する。Forge/NeoForgeの関連回帰・固定HEADのFULL CI、必要な実Client/Server検証をAGENTS/[DEVELOPMENT](DEVELOPMENT.md)に従い実施し、未確認を明記。必要なJARや環境が不足する場合は名称/版/用途を特定してユーザーに確認する。
- 承認済みの範囲内で工程を任意に組み、実装・試験・局所修正を進める。完了または具体的な阻害要因まで継続する。重要な安全条件変更、対象外機能の拡大、一般の本番許可、main統合・公開は別承認。仕様に変化があった場合だけ関連文書を更新し、HANDOFFに固定SHA・証拠・残課題を記録する。

MULTIPARTは身体型認識・変形と独立した安全課題。すべてのMultipart Mobを無条件に認定する目標ではない。実際の承認範囲・次の作業は [HANDOFF](../HANDOFF.md) を正とする。

[4.0.0の旧工程](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/e7623ddbcfbac1648a4543bc3d6455b6a43fa358/docs/ai/ROADMAP.md) は保全するが、旧13/41を現行の進捗率として利用しない。
