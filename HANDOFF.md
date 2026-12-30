# HANDOFF — NeoForge 1.21.1 実機検証完了・設計承認待ち（コード固定 `0022078`）

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`、**コード固定HEAD: `0022078909d84fc03845135fc6f66d42a90fb28a`**）。
- **正式完了承認済み**: **ARCH / DETECT**（FULL CI Run `52773480054` 全 3 ジョブ成功）。
- **次バージョン工程（[ROADMAP](docs/ROADMAP.md)）**: `BASE → ARCH → DETECT → MULTIPART → BIND → RETARGET → VERIFY → RELEASE`（`SPIDER`・`SELECT`・`QUALITY` 延期）。
- **保全済み検証 JAR**: `434fb7d` / `d231d63` / `e4c7f60`(NeoForge) / `aeca8ca` / `0022078`（Forge `D51D4012...CC01`・NeoForge `3C1EF3AE...9D07`）。
- **検証済み結果**:
  - **Forge 1.20.1 Dedicated Server 手動検証（単一クライアント）**: 25体探索報告受理・`ATTACHED`・ガードブレイク4回・再接続復帰・`REJECT_EXTERNAL_OWNER=0`・正常停止。差異: Server は `Armatures.BIPED`（1.8m）のため初回スポーン時 **`PROXIMITY_ONLY_DIAGNOSTIC (mapped=0 unmapped=1)` → `FOLLOW SKIPPED`**。
  - **NeoForge 1.21.1 手動検証（全8項目機能合格）**: 25/25 登録（Forge 一致）、両側 `ATTACHED`＋**両側 `FOLLOW BOUND (STRICT_GEOMETRY_PROXIMITY) mapped=1 unmapped=0`**、ガードブレイク2回、`REJECT_EXTERNAL_OWNER=0` / `QUARANTINED=0` / `OWNER_UNAVAILABLE=0`。
  - **NeoForge ログ監査で検出した既存軽微不具合（未修正・要承認）**: `ExecutionTaskState.java:182` の `real.registryName().toString()` で `registryName()==null` 時に NPE（`HookGuard` で捕捉・継続）。
- **調査完了（実装未承認・待機中）**:
  - **Netherite Monstrosity 脚変形異常 → `BIND`**: `ModelPartHumanoidMeshAdapter` が `SkinningSubdivision` 未呼び出し（1ボーン `24×29×19 px` 脚が膝中間頂点なしでせん断）＋外側偏心（`[-19..+5] px`）による `KNEE`/`ANKLE` 外側変位。本体・発光レイヤーは `aeca8ca` で一致済み。
  - **Dedicated Server Part 追従不一致 → プロトコル拡張案提出済み（実装未着手）**: 既存 OP2/nonce/fingerprint `RendererDiscoveryUpload` へ `EXTENDED_HUMANOID` 単位の 17 関節 `(x,y,z)`（204 bytes/型、計 ~4.5 KB）を追加し、サーバー自身が `HumanoidArmatureFactory` で構築する案。閾値緩和なし。
- **承認待ち項目**: ① Dedicated Server 関節座標同期プロトコル拡張の実装承認、② `ExecutionTaskState.java:182` null ガード修正承認、③ 複数クライアント検証要否・MULTIPART 完了判断。**BIND/RETARGET 実装・一般 Multipart 既定有効化・main 統合・公開は未承認。**
