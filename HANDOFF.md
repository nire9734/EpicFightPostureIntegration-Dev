# HANDOFF — 身体型ベースの自動互換開発（ARCH・DETECT・MULTIPART 正式完了判定待ち）

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。**検証対象コード固定HEAD: `0022078909d84fc03845135fc6f66d42a90fb28a`**（本文書更新はドキュメントのみ）。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。**SPIDER / BIND / RETARGET / SELECT / QUALITY の実装は未承認・未着手。**
- **保全済み検証 JAR（すべて未変更維持）**:
  - `434fb7d`（`.efpi-local/manual-verify-434fb7d/`）: Forge `0AED5DC705F1801C6A09FCC014C5BFE96C6D282E3D92F7795159C591E91B13AC` / NeoForge `D313818A57C6E9E4CBBEAD5E36DCC35F8BCF1F5574CC1F75B4FD281103102755`（Forge 手動合格）。
  - `d231d63`（`.efpi-local/manual-verify-d231d63/`）: Forge `9AB42A980DD8EF3F6E806799685177F7940E67D37163B2CB512600C907078F8E` / NeoForge `F6E55AB79109DDD5EA3F6106FF2E3CF36F0944FC3306B626C9BADC454BC319F8`（`Koboleton` 手動合格）。
  - `e4c7f60`（`.efpi-local/manual-verify-e4c7f60/`）: NeoForge `5098012AF82FA86EE3755D10E648EC1D575351C47FAAEEA9F920E339CD82379F` 保全済み（Forge JAR `1E139AB9...18A2` はローカル不在・再ビルド代替なし、`Kobolediator` 尾固定解消合格）。
  - `aeca8ca`（`.efpi-local/manual-verify-aeca8ca/`）: Forge `E1EBADC23BFE8FC7DCECF8B1747FAF194FF2A06351B2DD2B1608B056DF7F3A5D` / NeoForge `A3F95BFB8B719988098653D3007D0BAA6D2E07413AC0481BC981BB0153F12F52`（`Netherite Monstrosity` 発光レイヤー合格）。
  - **`0022078`（現行固定累積検証 JAR・`.efpi-local/manual-verify-0022078/`・既定 `efpi.enableMultipartProductionCandidate=false`）**:
    - Forge: `D51D40129F2D4123B9665E0F1595B742F27849306497A699A154976383A1CC01`
    - NeoForge: `3C1EF3AE2D648498874A11468E58B938B2F87D3A0DDD09E3B544F74954C79D07`
- **残存手動報告 2 件の調査結論（回帰なし・`BIND` 工程へ引継ぎ）**:
  - `Maledictus`: `DESC` の `CHEST.y (1.275) < ROOT.y (1.4375)` による胴体軸反転で `body=j=7` / `wing=j=8` に分断（3.4.1 でも同構造・回帰なし）。
  - `Ignis`: 腰装甲 `right_thighplate`/`left_thighplate` が 3.4.1 同一の語彙規則で `HIP_RIGHT (1)`/`HIP_LEFT (4)` へ対応付け（回帰なし）。
- **工程別状態（詳細は [ROADMAP](docs/ROADMAP.md)・[COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH**: 完了条件充足（3モデル共通取得・`HUMANOID`/`VANILLA_SPIDER` 独立実コード検査・両 loader 責務分離・拡張点確定）。FULL CI 結果受領で正式完了可。
  - **DETECT**: 完了条件充足（M-21〜M-23 修正済み・25体回帰維持・`frog`/`modern_remnant` 除外維持・非 `HierarchicalModel` 保留制限許容確定）。FULL CI 結果受領で正式完了可。
  - **MULTIPART**: Forge 有限実機・M-01〜M-20 修正・headless Dedicated Server 起動確認済み。正式完了および既定有効化判断に向け **Dedicated Server 実マルチ検証・NeoForge 実 Multipart 検証・FULL CI** が残存。
- **開発者実施依頼（固定対象 `0022078909d84fc03845135fc6f66d42a90fb28a`）**:
  1. **FULL CI**: GitHub Actions `.github/workflows/build-neoforge-port.yml` を `workflow_dispatch`（対象ブランチ `feature/body-profile-compatibility`、追加入力不要）で実行。
  2. **Dedicated Server 実マルチ検証**: `0022078` Forge JAR＋EF/CE/Cataclysm/Lionfish/Curios、`--nogui`（任意 `-Defpi.enableMultipartProductionCandidate=true`）で接続・OP2探索報告・途中参加・再接続・Chunk 再読込・同期・`latest.log` 確認。
  3. **NeoForge 1.21.1 実 Multipart 環境**: MC `1.21.1` / NeoForge `21.1.264` / EF `10567689` / CE `10081971` ＋ `L_Ender's Cataclysm` 3.x / `lionfishapi-3.1.jar` / `curios-neoforge-9.6.x+1.21.1.jar` を `.efpi-local/mods-neoforge/` へ配置。
  4. 一般 Multipart 既定有効化・SPIDER/BIND/RETARGET/SELECT/QUALITY・main 統合/公開は別承認。
