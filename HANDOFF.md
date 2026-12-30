# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。**本HEADを監査・手動実機検証の固定対象とし、結果受領まで次工程へ進まない。**
- **保全済み手動検証 JAR（すべて未変更維持）**:
  - **合格基準 `434fb7d`**（`.efpi-local/manual-verify-434fb7d/`）: Forge `0AED5DC705F1801C6A09FCC014C5BFE96C6D282E3D92F7795159C591E91B13AC` / NeoForge `D313818A57C6E9E4CBBEAD5E36DCC35F8BCF1F5574CC1F75B4FD281103102755`（Forge 手動合格）。
  - **実施済み基準 `d231d63`**（`.efpi-local/manual-verify-d231d63/`）: Forge `9AB42A980DD8EF3F6E806799685177F7940E67D37163B2CB512600C907078F8E` / NeoForge `F6E55AB79109DDD5EA3F6106FF2E3CF36F0944FC3306B626C9BADC454BC319F8`（`Koboleton` 手動合格）。
  - **実施済み基準 `e4c7f60`**（`.efpi-local/manual-verify-e4c7f60/`）: NeoForge `5098012AF82FA86EE3755D10E648EC1D575351C47FAAEEA9F920E339CD82379F` 保全済み（Forge JAR `1E139AB9...18A2` はローカル不在・再ビルドによる代替保全なし）。**`Kobolediator` 背後暗殺の尾固定解消を手動合格。**
  - **実施済み基準 `aeca8ca`**（`.efpi-local/manual-verify-aeca8ca/`）: Forge `E1EBADC23BFE8FC7DCECF8B1747FAF194FF2A06351B2DD2B1608B056DF7F3A5D` / NeoForge `A3F95BFB8B719988098653D3007D0BAA6D2E07413AC0481BC981BB0153F12F52`。**`Netherite Monstrosity` 発光レイヤー不一致解消を手動合格。**
- **今回の固定累積検証 JAR（M-21/M-22/M-23 修正済み・既定 `efpi.enableMultipartProductionCandidate=false`）**:
  - Forge `forge-1.20.1/build/libs/epicfight-posture-integration-forge-1.20.1-3.4.1.jar`: `D51D40129F2D4123B9665E0F1595B742F27849306497A699A154976383A1CC01`
  - NeoForge `neoforge-1.21.1/build/libs/epicfight-posture-integration-neoforge-1.21.1-3.4.1.jar`: `3C1EF3AE2D648498874A11468E58B938B2F87D3A0DDD09E3B544F74954C79D07`
- **今回の監査指摘修正・整理（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **M-21**: `ModelPartSourceRigAdapter.validateRootGraph` / `dfsValidate` を単一 `visited` 集合へ統一し、同一ルート内での複数親共有 `ModelPart` も拒否。
  - **M-22**: `collectPublicRoots` で `Map.size()` 事前検査および `Map`/`Iterable`/getter ループの `MAX_MODEL_PART_COUNT = 512` 上限制御を適用。
  - **M-23**: `hasVerifiedStandardRenderBasis(EntityModel<?>)` を追加し、構造取得と描画座標系契約を分離。両ローダーの自動互換登録は **`renderToBuffer` 未オーバーライドの `HierarchicalModel`** かつ全ノード有限・正スケールのみ許可（Cataclysm 70 モデル中オーバーライド 0 件）。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17 `build`**: `BUILD SUCCESSFUL in 1m 17s`（M-21/M-22/M-23 回帰含む全 JUnit・`checkHumanoidCoreDependencies`・`reobfJar`）
  - **NeoForge 1.21.1 / Java 21 `build`**: `BUILD SUCCESSFUL in 44s`（全 JUnit・JAR）
- **未確認・開発者依頼事項**:
  1. **固定 HEAD FULL CI**: ローカルに `gh` CLI 不在・`build-neoforge-port.yml` は `feature/*` push 未対象のため、GitHub Actions で `workflow_dispatch`（または PR）による両 loader FULL CI 実行が必要。
  2. **手動回帰確認**: 新累積 JAR で `Koboleton` 回帰・`Netherite Monstrosity` / `Kobolediator` 回帰・ワールド離脱時誤隔離ログ有無を確認。
  3. **Dedicated Server 実マルチ検証**: 接続・権限2探索報告・途中参加・再接続・Chunk 再読込・同期確認（AI 側は headless 起動・クラスロード確認済み）。
  4. **NeoForge 1.21.1 実 Multipart 環境**: CurseForge/Modrinth から `L_Ender's Cataclysm`（1.21.1 NeoForge 3.x）・`lionfishapi-3.1.jar`・`curios-neoforge-9.6.x+1.21.1.jar` を `.efpi-local/mods-neoforge/` へ配置。
  5. 一般 Multipart 既定有効化・独自蜘蛛型拡張・RETARGET/SELECT/QUALITY・main 統合/公開（別承認）。
