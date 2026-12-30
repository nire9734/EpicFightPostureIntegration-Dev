# HANDOFF — M-24〜M-27 監査修正完了・独立再監査／FULL CI 待ち

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準 `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`、前回監査対象 `a784932a022619d1e4ac3357e59eb1df57b4b278`）。
- **正式完了承認済み**: **ARCH / DETECT**（FULL CI Run `52773480054`・code `0022078`）。
- **次バージョン工程（[ROADMAP](docs/ROADMAP.md)）**: `BASE → ARCH → DETECT → MULTIPART → BIND → RETARGET → VERIFY → RELEASE`（`SPIDER`・`SELECT`・`QUALITY` 延期）。
- **保全済み検証 JAR（未変更維持）**: `434fb7d` / `d231d63` / `e4c7f60`(NeoForge) / `aeca8ca` / `0022078`。
- **今回修正（Forge / NeoForge 対称・独立再監査待ち・手動検証保留）**:
  - **M-24（延期と成功の区別）**: `SyncedArmatureState` を追加し、`requestedHash` / `appliedHash` / `status`（`CANONICAL`・`APPLIED`・`DEFERRED_IN_COMBAT`・`WITHHELD_CONFLICT`・`REJECTED_INVALID`）を分離。戦闘中延期時は **`false` を返し `pendingUpdates` に保持**し、`RendererDiscoveryReportProcessor` は延期中 ID を `lastVerifiedSkeletons` に記録せず no-op short-circuit を禁止。サーバー tick（20 tick 間隔・`pendingUpdates` 空時は即 return）で戦闘終了後に再評価・適用。
  - **M-25（競合・欠損・取消・不正時の旧 Armature 保護）**: 戦闘中は既存 `Armature` の強制上書きを回避しつつ、`DEFERRED_IN_COMBAT` / `WITHHELD_CONFLICT` / `REJECTED_INVALID` 中は **`isSkeletonFollowEligible == false`** で Part 追従を即停止（`FOLLOW PAUSED`）。戦闘終了後に canonical へ復帰。
  - **M-26（キャッシュ寿命契約）**: ログアウト時は未完了 nonce/upload のみ破棄し受理済み合意は他クライアント・将来スポーン保護のため維持。**OP 権限喪失（`old>=2 && new<2`）時にも未完了 nonce/upload を即時破棄**。再接続時は OP 本人の枠のみ置換。Mod 構成変更時は `serverFingerprint` 不一致で全破棄。報告取消は永続削除・再計算。サーバー再起動後の永続 schema-3 復元骨格も `validateForEntity`＋`SyncedArmatureValidator.buildAndValidate` で全件再検証し、不正なら `REJECTED_INVALID`。
  - **M-27（実 Armature 整合性）**: `RendererDiscoveryStore.SkeletonConsensus` で `0.02F` 合意許容と `exactMatch`/`maxDisagreement` を分離（`maxDelta>0` 時は `CONSENSUS_ROUNDED` ログ）。`SyncedArmatureValidator.describeLiveArmature` / `maxBindJointDelta` を追加し、`FOLLOW BOUND` に `role={EXISTING|DEFERRED|NEW_SPAWN}`・`skelStatus`・`requestedHash`・`appliedHash`・`patchJoints`・`patchHierarchy`・`patchPosHash`・`liveBindDelta`・`patchGen` を出力。実 Patch Armature と適用済み骨格の乖離は `STALE_ENTITY_ARMATURE` で追従停止。
  - **ローカルビルド・累積自動テスト**: Forge 1.20.1 `test build` 成功（**576/576 passed**、`checkHumanoidCoreDependencies` 含む）、NeoForge 1.21.1 `test build` 成功（**543/543 passed**）。追加回帰テスト: `SyncedArmatureStateTest`。
- **検証済みベースライン（`0022078`）**:
  - Forge 1.20.1 Dedicated Server 手動検証（単一クライアント）: 25体受理・ガードブレイク4回・再接続復帰・`REJECT_EXTERNAL_OWNER=0`・正常停止。
  - NeoForge 1.21.1 手動検証（全8項目機能合格）: **26体**登録（Forge 25体＋`minecraft:bogged`）、両側 `FOLLOW BOUND`・ガードブレイク2回・`REJECT_EXTERNAL_OWNER=0`。
- **残存課題・実環境制限**:
  - 修正後 HEAD に対する **独立再監査** および **正式 FULL CI**。
  - 監査承認後の Dedicated Server 実機再検証（Server/Client 双方 `FOLLOW BOUND`・`skelHash`/`patchPosHash` 整合・Hitbox/ダメージ転送/処刑/死亡解放・OP/非OP 制御・競合/再探索/途中参加/再接続/離脱）。
  - **複数クライアント（2 アカウント同時接続）**: 追加アカウント不在のため実機検証不可（実環境検証上の制限として記録。単体テスト合格を実機合格とは扱わない）。
- **承認境界**: **手動再検証（独立再監査前）・BIND/RETARGET 実装・一般 Multipart 既定有効化・main 統合・公開は未承認。**
