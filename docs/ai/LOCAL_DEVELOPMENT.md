# ローカル開発手順

> 現行コードの起動・検証は [VALIDATION](current/VALIDATION.md) と [BASE_341](BASE_341.md) を参照。以下の4.0.0用コマンドは旧研究再現専用。

現行 main の作業規約は [AGENTS](../../AGENTS.md)、起動・検証は [BASE_341](BASE_341.md) を参照。以下は旧4.0.0当時の記録で、ブランチ操作・CI・進捗は現行に適用しない。再現する場合は別clone/worktreeで[固定研究コード](https://github.com/nire9734/EpicFightPostureIntegration-Dev/tree/b6842911435082b4080937c6b0bcb6de527cba9a)（タグ保全後は対応タグも可）をcheckoutし、当時の[HANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/a6d6dcdfb0ed6befaefc0ed31ec430498ce6e272/HANDOFF.md)を参照する。以下の旧ブランチ名・文書専用mainのコマンドはそのまま実行しない。

## 1. 正本・作業範囲
- 開発状態の正本は Dev repo の `4.0.0`（実装）と `main`（文書）。[AGENTS](../../AGENTS.md)・[HANDOFF](../../HANDOFF.md) を最初に読む。承認範囲・正式進捗・CI固定SHAはHANDOFFを正とする。チャット、AIメモ、PC固有設定は正本ではない。3.5.0/公開repo/第三者資産/未承認の本番処理は変更しない。
- 既に確定したAPI調査・実験の反証を再調査しない。SOURCE_MAPで関係ソース・テストを絞る。文書の歴史は固定コミットで参照し、同じ結果を各AI固有ファイルへコピーしない。
- AIのアクセス先は開発ディレクトリと明示許可した資源のみ。個人ファイル・認証情報・秘密鍵・他repoを探索しない。GitHub認証はOS/Gitの資格情報管理で実施し、トークンをチャット、環境設定例、ログ、Gitに保存しない。

## 2. 新規Windows PC（PowerShell）
必要: Git、完全なJDK 17と21（例: Temurin、ランタイムだけでは不可）、Python 3.10以上。既存のインストールを優先し、グローバルGradleやPython追加パッケージは不要。Forge/NeoForgeの固定版・EF/CEの依存file IDは各 `gradle.properties` と既存Gradle設定を正とする。現在 Forge MC1.20.1/Java17/pinned Gradle8.8、NeoForge MC1.21.1/Java21/pinned Gradle9.2.1。初回はGitHub認証/インターネットと依存ダウンロードが必要。Gradle bootstrapは既存SHA-256検査を再利用、CurseMaven等から許可された依存を取得。第三者JAR手動コミット不要。空き容量は初回両loader用に十分確保（最低2 GiBは起動前拒否条件であって導入推奨容量ではない）。

```powershell
git clone https://github.com/nire9734/EpicFightPostureIntegration-Dev.git
cd EpicFightPostureIntegration-Dev
git switch 4.0.0
git fetch origin main 4.0.0
git show origin/main:AGENTS.md
git show origin/main:HANDOFF.md
# 実際の各JDKインストール先に置き換える（binの親）
$env:EFPI_JAVA17_HOME = 'C:\path\to\jdk-17'
$env:EFPI_JAVA21_HOME = 'C:\path\to\jdk-21'
py -3 tools/dev.py doctor
py -3 tools/dev.py core --tests '*SegmentGraphTest'
```

`py -3` がない場合は正しいPythonの `python` を使用。変数はシェル内のみで設定してもよい。必要ならWindowsのユーザー環境変数として各PCに保存（設定をGitへ入れない）。JAVA_HOME/PATHのJDKもバージョン一致時に利用可能。doctorはJDK major/javac・Git・wrapper・空き容量を確認するだけで、依存/ゲーム/GPUの保証ではない。パスの空白は可、Windows bootstrapのshell/PowerShell特殊文字（例: %、&、括弧、単一引用符）を含む開発/JDKディレクトリは避ける。ビルド/実験はmodsフォルダや普段遊ぶワールドを使わない。
Linux: 同じコマンドを `python3`、`export EFPI_JAVA17_HOME=...` 等に置換。Linux CIの既存bounded runner/仮想画面は別途下記。

## 3. 開発サイクル（正式検証頻度と合格条件を分離）
| 層 | 手段 | 用途 |
|---|---|---|
| 探索 | `dev.py core` / `replay` / 対象テスト | 代表case、原因分析、算法比較。毎回MC起動不要 |
| 機構回帰 | core 全対象、loader関連test、必要時ローカルClient | 未使用ケース、否定例、数値/動的変形、両loader差 |
| 正式 | 固定HEAD FULL CI、必要なClient/Server CI・独立/実機監査 | 工程完了、本番接続、重要共有機構。既存全検査・合格基準維持 |

```powershell
# Minecraftなし、同じ本実装common、Java17/Gradle/JUnit5。Forge/NeoForge pluginを設定しない。
py -3 tools/dev.py core --tests '*SegmentGraphTest'
py -3 tools/dev.py core
# 初回ダウンロード済みの軽量反復（cache不足は失敗、オンラインで取得してから再試行）
py -3 tools/dev.py core --tests '*SegmentGraphTest' --offline --daemon
# loader実APIを使用する関連JUnit（Minecraft Clientは起動しない）
py -3 tools/dev.py test forge --tests '*PoseRetargeterTest'
py -3 tools/dev.py test neoforge --tests '*SegmentGraphTest'
# CLI自体のテスト（標準ライブラリだけ）
py -3 -m unittest discover -s tools -p test_dev.py
```
Standalone core-lab は `common/src/main/java/.../animation/core/` の同一ファイルを直接compileし、純JUnitクラスを明示include（F1–F9・SegmentGraph + fixture roundtrip）。追加純テストはincludeも更新。Minecraft依存のテスト、登録、JAR検査は対象外。GradleキャッシュはPCごとに維持し、通常clean不要。max-workers=2、core実験では必要に応じ --daemon（利用終了後は既存wrapperの --stop）。正式CIでは従来設定/cleanを維持。

## 4. 実Clientとローカル入力の再利用
初回や入力変更時のみ、開発Clientの独立した診断を実行する。通常プレイのmods、ワールド、Renderer、Patch等を変更しない。既存のGameTest/Client resourceロード完了マーカー・監査の条件を使用する。

```powershell
py -3 tools/dev.py client forge
py -3 tools/dev.py client neoforge
# 利用条件上許される場合にのみ、実入力を明示的にローカルcapture
py -3 tools/dev.py client forge --capture
# .efpi-local/runs/各session/fixtures の対象ファイルを指定
py -3 tools/dev.py replay ".efpi-local/runs/実際のsession/fixtures/実際のファイル.efpireplay"
```
Native desktop起動は前景監督用でゲームウィンドウが開く。診断は既存自動終了経路を使うが、失敗/ハング時は手動でClientを閉じ、Ctrl+C、当該プロセス終了を確認。自動タイムアウト/Windows process-tree強制終了・稼働中のディスク上限は未実装。無人の長時間実行には使わない。Linux無人検証では従来の bounded runner `python3 tools/run_minecraft_integration.py forge --client --output .efpi-local/ci-like-forge --timeout 420`（Xvfb/Mesa等を用意）、serverは --client を外す。他loaderは neoforge に変更。既存 runner の制限・正常終了条件を維持。

- Captureの対象は既存SegmentDiagnosticが実登録参照・native FK/skin照合後に使用する2つのModelSnapshot（Rig・Mesh・UV・法線・Weight・Evidence・世代）と有限の絶対local Pose sample/時刻/行列不確かさ、label。生のJAR/texture/全Clip・event・Provider契約やゲーム状態を複製しない。ただし数値geometry/Poseも第三者由来なので**ローカル限定**。16 MiB/fixture、64 files/session、256 joints/rig、2万 vertices/faces、64 samples等の上限でfail closed。スキーマv1、SnapshotFingerprint厳密照合、異常/truncated/trailing input拒否。capture失敗を成功根拠にしない。
- `replay` はJDK17で同じSegmentDiagnostic・RigMatcher・SegmentGraph・RegionSurfaceTransfer等を実行。元の対応結果を正解として保存せず毎回再計算する。元のサンプル時刻を再利用できるが、新しい時間補間・Renderer可視性・Native登録・CE選択/時間/死亡・全身admissionは再現できない。入力源変更、追加時刻・資産が必要なら実Clientで再取得。フォーマット変更に伴い再取得が必要な場合も明記する。
- `.efpi-local/runs/<session>/run.json` にコードSHA、dirty、操作、対象、時刻、終了結果、fixture SHA（capture/replay時）、経過時間。Clientはconsole.log/evidence.txt、replayはreplay.log、JUnit XMLは該当Gradle build/test-results/test に残る。同一入力を再実行する際はSHAと開始コード・dirty状態を照合し、調整/holdout、比較時刻、変更点・反証を短く記録。dirty時は固定HEAD再現性を主張しない。開発PC間では原則再生成し、合法な自作fixture・非資産の数値集計と手順のみを共有する。第三者由来データの移送/共有は権利条件の確認を要する。
- `.efpi-local/`、`*.efpireplay`、build/cache/log/生成物は除外。強制追加（git add -f）、公開CI artifactへのraw入力追加、第三者資産や個人ログの共有は禁止。不要なローカルsessionは実行終了後に選択削除。再生プレビュー等の追加は独立経路で実施（現時点のCLIは数値診断のみ、画像/動画生成なし）。
- 現在の移行時確認: Python CLI test4件（Windows実行はmock）、Java21のcompiler -source/-target17でcompile、合成fixture往復/4異常拒否。**実Windows、JDK17 Gradle、実Client capture→replay、元ログとの数値比較、ローカル速度/メモリ実測は未確認。** 初回PC検証でこの順に確認する。通常配布JARにtestコードは含めない従来source setを維持。

## 5. 正式CIの起動（4.0.0）
通常pushはFULL workflowの3ジョブをskip。既存FULLのjob内容、検査、成果物、PR/他枝の起動条件は維持。PR/手動起動が利用できれば従来通り。Dev mainは文書専用でworkflowが存在しないため、GitHub UIの workflow_dispatch が使用できると仮定しない。コード枝で確実に明示する方法は**push先端コミットのメッセージ**に `[efpi-full]` を含めること。
Client/Server workflowは既存の明示trigger fileだけを変更して起動可能。正式候補で必要な範囲を同一コミットにまとめる（以下は両方必要な例。Clientのみならserver fileを変更しない）。

```powershell
# 対象差分を明示stage、必要な統合triggerも同じ候補SHAに含める
Add-Content integration-test/client-trigger.txt "formal candidate"
Add-Content integration-test/trigger.txt "formal candidate"
git add integration-test/client-trigger.txt integration-test/trigger.txt
git commit -m "[efpi-full] Validate integration candidate"
git push origin 4.0.0
```
既に対象差分をstage済みなら上のcommitに含まれる。静的確認のみでFULL不要ならmarker/triggerを追加しない。既にpushしたSHAにFULLが必要なら新しい明示検証commit（必要なら `git commit --allow-empty -m "[efpi-full] Validate frozen candidate"`）を作り、その**新SHA**が検証対象であることを記録する。複数commitをpushするときは先端にmarker。Actionsでhead_sha・各job結果・JUnit/JAR/診断ログ照合。skip、cancelled、片側のみ成功は合格ではない。試験で発生した失敗を隠さない。

## 6. AI/PCの切替・Git競合防止
- **単一writer原則**: 4.0.0への直接書込みは現在の担当1者のみ。ユーザーが次担当を決める。切替前、旧担当が変更を完了または安全なWIPとしてcommit/push（未検証状態を明記）。共有HANDOFFに基準HEAD・済/未済・結果/次の関係パスを残す。新担当はfetch、先端照合、作業ツリー確認してから再開。異なるAI/PCで同じ作業を重複させない。
- 並行が必要な場合は別のworktree/clone・`research/<担当>/<topic>` ブランチを切る。担当・対象パス・基準SHAをユーザー/共有台帳で合意。共有branchを同時編集しない。研究ブランチからの統合は差分・基準・衝突確認のうえ現在のwriterが行う（mainへのコードmerge禁止）。force push/reset/rebaseで他者履歴を消さない。
- 開始/復帰: `git fetch origin main 4.0.0`; `git status --short`; cleanなら `git switch 4.0.0`; `git pull --ff-only origin 4.0.0`。dirty/diverged/競合時は勝手に破棄/stashせず、差分・所有者を確認してから合意。AIの実行中に別AIがHEADを移動した場合も停止・照合。
- 中断/終了: 対象ファイルだけstage（`git add -A`無条件使用不可）、`git diff --cached` と `git status --short` で秘密/資産/生成物を確認。小さな差分をcommit、push直前にfetch/先端照合（非fast-forward拒否は調査、force禁止）。共有実装HEAD更新後に文書mainを更新。更新中に読んだ場合はHANDOFFとcodeの差分を限定照合。mainは別worktree/cloneで文書のみ変更（例: `git worktree add -b docs-local ../EFPI-Dev-docs origin/main`、その作業ツリーから最新main確認後 `git push origin HEAD:main`）。コードworktreeにmainをmergeしない。
- **Codex / Antigravity**: 同一repoフォルダを開き、コード枝AGENTSの入口またはこの共通開始文を使用。AI固有rulesは参照だけとし複製しない。新規PCでツールがAGENTSを自動読込しない場合も開始文で明示する。ツール自体のインストール・GitHub認証はユーザーのPC側。 
- **ChatGPT（コネクタ）**: 同じDev mainのAGENTS/HANDOFFと最新コードHEADを取得。ローカル環境がない場合は必要な差分のみ取得し、local replayの実行を装わない。CIを探索の代替として濫用しない。
- **GitHub Actions**: 固定コードの検証実行者であり自動研究状態の正本ではない。正式結果を固定SHAに結びつける。

共通開始文：
> Dev repo nire9734/EpicFightPostureIntegration-Dev の4.0.0を開発する。mainのAGENTS/HANDOFFを読みHEADを照合し、LOCAL_DEVELOPMENTに従い、承認済みI1研究を再開する。実験はローカル優先、関連差分・テストのみ取得。正式検証済HEADと作業HEADを区別し、3.5.0・公開repo・第三者資産・未承認の本番接続を変更しない。結果を共有repoへ記録する。13/41、I1完了保留は維持。
