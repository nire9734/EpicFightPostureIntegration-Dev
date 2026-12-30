# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。
- **保全済み手動検証 JAR（ともに未変更維持）**:
  - **合格済み基準 `434fb7d`**（`.efpi-local/manual-verify-434fb7d/`）: Forge `0AED5DC705F1801C6A09FCC014C5BFE96C6D282E3D92F7795159C591E91B13AC` / NeoForge `D313818A57C6E9E4CBBEAD5E36DCC35F8BCF1F5574CC1F75B4FD281103102755`（Forge 1.20.1 手動実機検証合格）。
  - **実施済み基準 `d231d63`**（`.efpi-local/manual-verify-d231d63/`）: Forge `9AB42A980DD8EF3F6E806799685177F7940E67D37163B2CB512600C907078F8E` / NeoForge `F6E55AB79109DDD5EA3F6106FF2E3CF36F0944FC3306B626C9BADC454BC319F8`（`Netherite Monstrosity`・`Koboleton` 問題なし、`Kobolediator` は背後暗殺時の尻尾固定を除き問題なし）。
- **今回の累積検証 JAR（新ビルド・既定 `efpi.enableMultipartProductionCandidate=false`）**:
  - Forge `forge-1.20.1/build/libs/epicfight-posture-integration-forge-1.20.1-3.4.1.jar`: `1E139AB976323A08BAB8A68AAC82A1A3416C40C5DF0E761D99EEDA76EA7818A2`
  - NeoForge `neoforge-1.21.1/build/libs/epicfight-posture-integration-neoforge-1.21.1-3.4.1.jar`: `5098012AF82FA86EE3755D10E648EC1D575351C47FAAEEA9F920E339CD82379F`
- **今回の修正・検証（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **背後暗殺時の尾/骨盤固定不具合（`Torso (7)` 修正・Mob ID 非依存）**: EF `biped.json`（20.14 / 21.17 共通）で `Root (0)` は 0 頂点であり下半身/骨盤の変形関節は `Torso (7)`。`assassination.json` で `∠(Root, Torso)` が最大 `127.4°`（`executed_full2`: `177.1°`、`executed_full`: `71.2°`、`guard_break1`: `1.6°`）乖離する。旧 `HumanoidSkinWeightResolver` が未所有ノード（`pelvis`/`lower_body`/`tail1`/`tail2` 等）と `torsoWeights` 下端を `Root (0)` に割り当てていたのが原因。`TORSO=7` 導入・未所有ノード `TORSO` 剛体統一・`torsoWeights` `TORSO↔CHEST`・`SecondaryDeformationPolicy` `(TORSO, CHEST)`・`GeckoResolvedHumanoidRig` フォールバック修正を実施。`LayerPoseOverrideContext` にも共通反映。
  - **M-20 修正（Forge/NeoForge 対称）**: `OWNER_UNAVAILABLE_TIMEOUT` 昇格時に Patch 消失・`GlobalMobPatch` 化でも `instanceof LightweightHumanoidPatch` 等を必須条件とせず EFPI 所有状態を解放。他 MOD 所有 Patch の停止・改変は禁止。
  - **ARCH/DETECT 契約・NeoForge 必要環境・Dedicated Server 分担**: [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節へ追記。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17 `build`（全 JUnit・`checkHumanoidCoreDependencies`・`reobfJar`）**: `BUILD SUCCESSFUL in 2m 6s`
  - **NeoForge 1.21.1 / Java 21 `build`（全 JUnit・JAR）**: `BUILD SUCCESSFUL in 48s`
  - **実 Forge `kobolediator` リグ確認**: `pelvis` / `lower_body` / `tail1` / `tail2` すべて `j=7 (1.00)`（旧 `j=0 (1.00)`）。
  - **実 Forge `Netherite Monstrosity` 回帰（`PRODUCTION`）**: `ALLOWED_PRODUCTION`、`ratio=1.644`、`GUARD_BREAK_10`/`EXECUTION_30` `dist=0.76m`、`MID_EXEC_DEATH` 両側 `QUARANTINED`、`POST_DEATH prot=false posture=null`。
- **未確認・次の作業**:
  1. 新累積 JAR での開発者手動目視再確認（`kobolediator` 背後暗殺の尾追従、ワールド離脱時誤隔離ログ有無）。
  2. Dedicated Server での実プレイヤー接続・同期・途中参加/再接続/Chunk 再読込。
  3. NeoForge 1.21.1 実 Multipart 環境検証（`.efpi-local/mods-neoforge/` へ 1.21.1 対応 Cataclysm / Curios NeoForge 等を配置要）。
  4. 固定 HEAD 両 loader FULL CI（`workflow_dispatch`/PR）、一般 Multipart 既定有効化、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開（別承認）。
