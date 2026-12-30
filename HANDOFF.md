# HANDOFF — M-28〜M-29 修正・自己監査修正完了（独立再監査・S2C同期設計承認待ち）

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準 `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`、前回監査対象 `bf87ed12f1c860464525b299b6937bbb8c516bd5`）。
- **正式完了承認済み**: **ARCH / DETECT**（FULL CI Run `52773480054`・code `0022078`）。
- **次バージョン工程（[ROADMAP](docs/ROADMAP.md)）**: `BASE → ARCH → DETECT → MULTIPART → BIND → RETARGET → VERIFY → RELEASE`（`SPIDER`・`SELECT`・`QUALITY` 延期）。
- **保全済み検証 JAR（未変更維持）**: `434fb7d` / `d231d63` / `e4c7f60`(NeoForge) / `aeca8ca` / `0022078`。
- **今回修正（Forge / NeoForge 対称・統一契約化）**:
  - **M-28（Server/Client 追従停止整合性）**: `!clientSide` バイパスを廃止し、両 loader の `updatePartFollow` を単一の `evaluateFollowEligibility` → `SyncedArmatureState.evaluateFollow` へ統合。統合サーバーでは Client もサーバー承認状態を参照して即時追従停止。リモート Dedicated Client は新規 S2C 通信未承認のため `UNVERIFIED_REMOTE` を明示（Server→Client 同期設計案を提出・承認待ち）。
  - **M-29（実 Armature 鮮度検査）**: `PATCH_ARMATURE_GEN`（初回観測タイミング推定）を廃止。`SyncedArmatureValidator.maxBindJointDelta(Armature, Armature)` を追加し、`Status.APPLIED`（対 `appliedPositions`）だけでなく **`Status.CANONICAL`（対 `Armatures.BIPED`）** でも実 `patch.getArmature()` の関節位置・階層を直接照合。カスタム→canonical 復帰・既存 Entity・Chunk 再読込・競合解消後の旧 Armature を `STALE_ENTITY_ARMATURE` として即時停止。
  - **自己監査で追加修正した実バグ**:
    - 取消後に戦闘終了した際、`tickPendingArmatureUpdates` が `Armatures.registerEntityTypeArmature(type, BIPED)` を呼ばずに状態のみ `CANONICAL` にしていた不具合を修正（共通 `revertToCanonicalOrDefer` へ統合）。
    - `revoke` 時に `currentExtended` から完全離脱した型の Armature が復帰されない不具合を修正（`reconcileWithdrawnArmatures` を両 loader に接続）。
    - 登録成功前に `armatureState` を `WITHHELD_CONFLICT`/`CANONICAL` へ更新していた順序を修正。
    - `FOREIGN` / `EXTERNALLY_PATCHED` 遷移時に `runtimeArmatures`・ハッシュ・`armatureState` を確実にクリア。
  - **回帰検証・ローカルビルド**: 実 `HumanoidArmature` を用いた `SyncedArmatureRuntimeIntegrationTest` を追加。Forge 1.20.1 `test build` 成功（**579/579 passed**）、NeoForge 1.21.1 `test build` 成功（**546/546 passed**）。
- **提出済み設計案（未実装・要承認）**: Dedicated Server リモート Client 向け最小 S2C `SyncedArmatureStatusPacket`（ログイン時＋状態変更時、`EntityType` ごとに `status` + `appliedHash`（16 hex）+ `followEligible` を送信。既存チャネルに 1 パケット追加、約 25–40 bytes/型）。
- **残存課題・実環境制限**:
  - 独立再監査、S2C 同期設計の承認判断、正式 FULL CI、監査後の Dedicated Server 実機再検証。
  - 複数クライアント（2 アカウント同時接続）は追加アカウント不在のため実環境検証上の制限として維持。
- **承認境界**: **手動検証・正式 FULL CI・BIND/RETARGET 実装・一般 Multipart 既定有効化・main 統合・公開は保留／未承認。**
