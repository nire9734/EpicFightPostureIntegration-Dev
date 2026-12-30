# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。
- **保全済み手動検証 JAR（未変更維持）**:
  - **合格基準 `434fb7d`**（`.efpi-local/manual-verify-434fb7d/`）: Forge `0AED5DC705F1801C6A09FCC014C5BFE96C6D282E3D92F7795159C591E91B13AC` / NeoForge `D313818A57C6E9E4CBBEAD5E36DCC35F8BCF1F5574CC1F75B4FD281103102755`（Forge 手動合格）。
  - **実施済み基準 `d231d63`**（`.efpi-local/manual-verify-d231d63/`）: Forge `9AB42A980DD8EF3F6E806799685177F7940E67D37163B2CB512600C907078F8E` / NeoForge `F6E55AB79109DDD5EA3F6106FF2E3CF36F0944FC3306B626C9BADC454BC319F8`（`Koboleton` 手動合格）。
  - **実施済み基準 `e4c7f60`**（`.efpi-local/manual-verify-e4c7f60/`）: NeoForge `5098012AF82FA86EE3755D10E648EC1D575351C47FAAEEA9F920E339CD82379F` 保全済み（Forge フル JAR `1E139AB9...18A2` は手動検証移動により `build/libs/` 不在）。**`Kobolediator` 背後暗殺の尾固定解消を手動合格。**
- **今回の累積検証 JAR（新ビルド・既定 `efpi.enableMultipartProductionCandidate=false`）**:
  - Forge `forge-1.20.1/build/libs/epicfight-posture-integration-forge-1.20.1-3.4.1.jar`: `E1EBADC23BFE8FC7DCECF8B1747FAF194FF2A06351B2DD2B1608B056DF7F3A5D`
  - NeoForge `neoforge-1.21.1/build/libs/epicfight-posture-integration-neoforge-1.21.1-3.4.1.jar`: `A3F95BFB8B719988098653D3007D0BAA6D2E07413AC0481BC981BB0153F12F52`
- **今回の修正・実装（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **`Netherite Monstrosity` 等 `HierarchicalModel` 追加描画レイヤー修正**: 実 Forge 数値比較で本体 `SkinnedMesh` と剛体 `LayerPoseOverrideContext` の不一致は `upperbody`（2/8）・`rightleg`（4/8）・`leftleg`（4/8）の 3 箇所のみと確定。`LionfishPrimaryModelLayerBridge` を `HierarchicalModel`/公開 `ModelPart` 対応へ拡張し、Forge `HierarchicalModelLayerMeshMixin`・NeoForge `NeoForgeHierarchicalModelLayerMeshMixin` を追加（`visible`/`skipDraw` 不変時のみ `primaryMesh` 再利用、変化時は既存 `LayerPoseOverrideContext` へ安全フォールバック）。
  - **ARCH 実装強化**: Forge `PreparedHumanoidModel.profile` / `HumanoidBackendRegistry`・NeoForge `NeoForgeHumanoidRendererRegistration` で `BodyProfileContracts.classify` → `EXTENDED_HUMANOID` を登録前に実コード検査（`VANILLA_SPIDER` 独立維持）。
  - **DETECT 拡張**: `ModelPartSourceRigAdapter.extractPublicRoots` / `captureEntityModel` を実装し、非 `HierarchicalModel` 公開ルート取得（循環・重複・親子重複・深さ32/ノード512 制限検証、`HumanoidModel`/`SpiderModel` 除外）を両ローダー Backend・`ModelPartHumanoidMeshAdapter`・`LayerPoseOverrideContext` へ接続。合成テストで有限検証済み（実機には対象人型が存在しないため実機未検証）。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17 `build`**: `BUILD SUCCESSFUL in 1m`（`LionfishPrimaryModelLayerBridgeTest`・`ModelPartSourceRigAdapterTest` 含む全 JUnit・`checkHumanoidCoreDependencies`・`reobfJar`）
  - **NeoForge 1.21.1 / Java 21 `build`**: `BUILD SUCCESSFUL in 46s`（全 JUnit・JAR）
  - **直近自動実行ログ確認**: `d231d63` 以降の自動ランで `REJECT_EXTERNAL_OWNER` 誤隔離 0 件（`forge-nm-regression` の 2 件は意図的 `MID_EXEC_DEATH` `REJECT_PARENT_INACTIVE`）。
- **未確認・次の作業**:
  1. 新累積 JAR での手動確認（`Netherite Monstrosity` 発光レイヤーの脚・胴体・腰、`Koboleton` 最新回帰、ワールド離脱時誤隔離ログ有無）。
  2. Dedicated Server での実マルチクライアント接続・途中参加/再接続/Chunk 再読込・同期確認（開発者操作）。
  3. NeoForge 1.21.1 実 Multipart 環境検証（`L_Ender's Cataclysm 1.21.1-3.xx.jar` / `lionfishapi-3.x.jar` / `curios-neoforge-9.x.x+1.21.1.jar` を `.efpi-local/mods-neoforge/` へ配置要）。
  4. 非 `HierarchicalModel` 実機検証、固定 HEAD 両 loader FULL CI（`workflow_dispatch`/PR）、一般 Multipart 既定有効化、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開（別承認）。
