# HANDOFF — Forge Dedicated Server MULTIPART 検証実施中（ARCH・DETECT 正式完了）

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。
- **正式完了承認済み**: **ARCH / DETECT**（FULL CI Run `52773480054` 全 3 ジョブ成功・`f29a6b11e813330f5f3c4257e849d105e04f5dc8` / code `0022078909d84fc03845135fc6f66d42a90fb28a`）。既知の制限は維持。
- **次バージョン工程（更新済み・詳細は [ROADMAP](docs/ROADMAP.md)）**: `BASE → ARCH → DETECT → MULTIPART → BIND → RETARGET → VERIFY → RELEASE`（`SPIDER`・`SELECT`・`QUALITY` は後続バージョンへ延期、既存バニラ蜘蛛型互換は維持）。
- **保全済み検証 JAR（すべて未変更維持）**:
  - `434fb7d`（`.efpi-local/manual-verify-434fb7d/`）: Forge `0AED5DC7...13AC` / NeoForge `D313818A...2755`（Forge 手動合格）。
  - `d231d63`（`.efpi-local/manual-verify-d231d63/`）: Forge `9AB42A98...8F8E` / NeoForge `F6E55AB7...19F8`（`Koboleton` 手動合格）。
  - `e4c7f60`（`.efpi-local/manual-verify-e4c7f60/`）: NeoForge `5098012A...379F` 保全済み（Forge JAR 不在・再ビルド代替なし、`Kobolediator` 尾固定解消合格）。
  - `aeca8ca`（`.efpi-local/manual-verify-aeca8ca/`）: Forge `E1EBADC2...3A5D` / NeoForge `A3F95BFB...2F52`（`Netherite Monstrosity` 発光レイヤー合格）。
  - **`0022078`（現行固定検証 JAR・`.efpi-local/manual-verify-0022078/`・既定 `efpi.enableMultipartProductionCandidate=false`）**:
    - Forge: `D51D40129F2D4123B9665E0F1595B742F27849306497A699A154976383A1CC01`
    - NeoForge: `3C1EF3AE2D648498874A11468E58B938B2F87D3A0DDD09E3B544F74954C79D07`
- **現在実施中: Forge 1.20.1 Dedicated Server 実マルチ検証**
  - 実環境（SRG 正規 `forge-1.20.1-47.4.10`）を `.efpi-local/dedserver-multipart/` へ構築・起動済み（`localhost:25565`、`online-mode=true`、`-Defpi.enableMultipartProductionCandidate=true -Defpi.runtimeDiagnostics=true`）。
  - 開発者の実マルチ検証結果受領まで待機（**NeoForge 検証・BIND 実装・一般 Multipart 既定有効化・main 統合・公開は未着手/未承認**）。
- **BIND 初期検証課題（記録のみ・実装未承認）**:
  - `Maledictus`: `CHEST.y (1.275) < ROOT.y (1.4375)` 軸反転で `body=j=7` / `wing=j=8` 分断。**3.4.1 と現行版の変形品質比較も含める。**
  - `Ignis`: 腰装甲 `right_thighplate`/`left_thighplate` が `HIP_RIGHT (1)`/`HIP_LEFT (4)` へ対応付け。
