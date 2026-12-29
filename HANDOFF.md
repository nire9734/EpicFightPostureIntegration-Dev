# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD `1da570de92a35f9d3e530025706bc5fa6d3be109`。環境非依存の開発支援基盤のみ追加（研究アルゴリズム・本番処理変更なし）。
- 最終研究実装/正式検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（下記）。新支援HEADでのGradle、Windows実行、実Client capture/replay、正式FULL/Client CIは未検証。通常Push Run 52432796125 は意図どおり **skipped**（合格ではない）。
- 固定3.5.0 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`、公開repo、第三者資産、本番Patch/Renderer/HUD/CE Task/damage/syncは変更禁止。既存専用/Native保護、Root UNKNOWN→PENDING、3動作共通適格性は維持。
- 開始は [AGENTS](AGENTS.md) と本書、コードHEAD照合のみ。[ローカル開発](docs/ai/LOCAL_DEVELOPMENT.md) にセットアップ・実験・Git/AI交代手順。担当箇所のみ [SOURCE_MAP](docs/ai/SOURCE_MAP.md)・[I1](docs/ai/INTEGRATION.1.md) を確認。過去チャット不要。
- 以前の全開発履歴・CI・契約・反証は [移行前固定HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/219f68e51660ee79b354db36ce23e4b156b2ba98/HANDOFF.md) と同固定mainの工程文書で保全。古い次工程指示は履歴、現行状態は本書を正とする。

## 最新 I1研究基準（2026-12-29 JST、旧記録に優先）
- `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（e06d2410→2 commits/5 files）。正式13/41・I1保留。ユーザー承認：A–F統合研究・局所分割実装・内部算法/順序の裁量拡大、本番接続/安全契約変更は別承認。最終FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 固定HEAD、Forge860/860・Neo835/835、SegmentGraphTest25/25、failure/error/skip0、Windows bootstrap成功・全3ジョブ成功。
- Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行elapsed除き完全一致（132.18/118.25秒）。実Zombie左右腕×9 Clip×5密度×2方式、affine90/90・回転FK10/90（guard左右×5）計100構成/900 sample、CE80 PENDING。2 virtual/局所、2区間固有8→12/面6→10/entry増8、Bind位置・長さ最大4.44e-16（回転FK）、無関係領域0、guard2区間holdout面内L.0849313/R.0610183 block。affine最大面内.3540109→.1662910、4/8頭打ち、feature8 .2409108、法線対向比較増加。affine length drift最大.1056293。近位確定0・条件付き仮説のみ・全身/完全Clip/3動作未認定。
- 次：局所変位場/面変形残差、CE局所動的Scaleの実値・影響と代替、安全な回転/非剛体差分分離、独立全身対応、共通Rig/weight・未使用モデル・目視検証。詳細[INTEGRATION.1](docs/ai/INTEGRATION.1.md)最終節。旧厳密経路/Root UNKNOWN/所有権維持、I2未着手。処理時間実測あり・heap/GPU/目視未測定。3.5.0/公開repo/第三者資産/本番経路未変更。

## 次の作業
1. まずWindows PCで `tools/dev.py doctor`、Core関連テスト、必要時両loaderテスト。初回実Client診断で許可されたローカルcaptureを検証し同じfixtureを再実行。Python自動テスト4件とJava21 compiler -source/-target17による合成fixture往復/4拒否のみこの移行中に確認（正式JUnit/Java17実動ではない）。
2. I1研究再開：前述の有限証拠から局所変位場/CE動的Scale（回転FKと非剛体差分の分離）を優先。代表case・replayで探索、必要時実Client、成立候補で正式FULL/Client。実Client再取得・再生/Provider・意味対応・全身/共通3動作・未使用モデル・目視・heap/GPU・公開境界は未確認。新規Patch等への接続は別承認。
3. 研究成果を随時code枝にcommit/push、正式証拠と未達をmain HANDOFF/必要な工程文書へ更新。内部研究の進捗は41工程へ加算しない。
