# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD `bdeca1873985573fb1ab06c9ebbae08a6b6543c5`（`origin/4.0.0` 一致）。新規2 commits：
  - `cce6d29`：Windows Forge Clientの `fmlearlydisplay` 回避（`earlyWindowControl = false`）と `tools/test_dev.py` のWindowsパス期待値修正。
  - `bdeca18`：読取専用 `RegionMotionDecomposition`（回転FKと対角Scale/Shear/動的平行移動の分離診断）および `SegmentGraphTest` 1件追加。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（下記）。現行HEADの正式FULL/Client CIおよびNeoForge実Clientは未実行。
- 固定3.5.0 `8fb94a73a2a5b9a8898790f4edda5962a3fa1a0a`、公開repo、第三者資産、本番Patch/Renderer/HUD/CE Task/damage/syncは変更禁止。既存専用/Native保護、Root UNKNOWN→PENDING、3動作共通適格性は維持。
- 開始は [AGENTS](AGENTS.md) と本書、コードHEAD照合のみ。[ローカル開発](docs/ai/LOCAL_DEVELOPMENT.md) にセットアップ・実験・Git/AI交代手順。担当箇所のみ [SOURCE_MAP](docs/ai/SOURCE_MAP.md)・[I1](docs/ai/INTEGRATION.1.md) を確認。

## Windowsローカル環境検証（2026-12-29 JST、完了）
- Forge `SegmentGraphTest`: **25/25 passed**（skip/fail/error 0、初回全体6m17s、test 1.232s）
- NeoForge `SegmentGraphTest`: **25/25 passed**（skip/fail/error 0、初回Gradle 9.2.1取得込み全体8m45s、test 0.741s）
- Forge 実Client診断+Capture: **LOCAL_PASS（exit 0、133.75s）**、ローカル`.efpireplay` **14件取得**（`.efpi-local/`ローカル限定・未追跡）。
- Capture→Replay数値一致: **14/14 完全一致**（`elapsedNanos` 除く、合計82.8s、1件5.15–7.11s、`--offline --daemon`）。
- `tools/test_dev.py`: **4/4 passed**（0.020s）。
- `core-lab`: `SegmentGraphTest` **26/26 passed（6s）**、全純テスト **passed（5s）**。

## 最新 I1研究基準（2026-12-29 JST）
- 正式基準 `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`：FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功（Forge860/860・Neo835/835・SegmentGraphTest25/25）、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致。
- ローカル実Capture解析（`bdeca18` で診断基盤化、既存`LOCAL_BUDGET`/`MOTION_BUDGET`緩和なし）：
  - CE 8 Clipは腕の運動上3グループ（`colossalsword`/`spear`/`tachi`、`dagger`/`greatsword`/`sword`、`assassination_*`）。**Shear ~5e-16・動的平行移動 0.00000**、`LOCAL_BUDGET`超過原因は微小対角Scale（Arm `~3e-5`、Thigh `~1.3e-4`、Tool `~7.8e-4`）。**純回転FKの元メッシュ頂点誤差は最大 `≤ 0.00002` blocks（`dagger`は`0.00000`）**。
  - EF Native `guard_break1` の残差はScaleではなく `Elbow_L(ef:19)/Elbow_R(ef:14)` の**動的平行移動（0.10042 / 0.07444 blocks）**が支配的。
  - 腕メッシュは `y_norm=0.500` に `Elbow` 補助リング（100% weight、`Arm`共回転）を持つ **3-carrier・重み遷移ゼロ（`bendMixed=[]`）のC⁰不連続**。共有リング1本で不連続を跨ぐと誤差頭打ち・`bands`増で薄帯が反転し `opposed` 急増。2-piece seam split（`[Arm, Hand]`のみ）で `opposed` は `68–80 → 0–3` に低減したが、`Elbow`混合三角形（`26/72`）の扱いが残存課題（`holdVert 0.104–0.156`）。

## 次の作業
1. `RegionMotionDecomposition` を全14件（特にBiped全9 Clip）のローカルReplayで検証し、`Elbow`（第3 carrier）を含む **3-carrier seam-split / 剛体回転FK仮説** をローカル探索。
2. 局所残差・`opposed`・`lengthDrift` の同時改善を定量確認したのち、全身領域対応（親/頭部copy/胴体四肢）、共通Rig・Skin Weight再構築、3動作リターゲティング、未使用モデル（Illusioner/Silverfish等）汎用性検証へ進む。
3. 成立候補で両ローダーFULL CI・Client CI（NeoForge実Client含む）・目視検証を実行。新規Patch/Renderer接続は別承認。
