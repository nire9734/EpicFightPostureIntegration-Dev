# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。
- **保全済み手動検証 JAR（ともに未変更維持）**:
  - **合格済み基準 `434fb7d`**（`.efpi-local/manual-verify-434fb7d/`）: Forge `0AED5DC7...13AC` / NeoForge `D313818A...2755`（Forge 1.20.1 手動実機検証合格）。
  - **実施中累積基準 `d231d63`**（`.efpi-local/manual-verify-d231d63/`）: Forge `9AB42A98...8F8E` / NeoForge `F6E55AB7...19F8`。
- **今回の追加実装・検証（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節の完了条件マトリクス）**:
  - **継続 `MISSING`/`UNKNOWN` 所有権の安全強化（Forge/NeoForge 対称）**: 発生直後から追従停止＋オーバーライド遮断（`LightweightHumanoidPatch.compatibilityEnabled()` へ O(1) `!isOwnerUnavailable` 追加で NeoForge `canUsePatch` と同水準化）。通常の 1〜2 tick 離脱では誤隔離せず、通常プレイ中 **40 tick（2.0 秒）以上継続** 時のみ `OWNER_UNAVAILABLE_TIMEOUT` で `QUARANTINED`＋全状態解放へ昇格。`MultipartRuntimeControllerTest`（6 件）で一過性保留・回復・クロック巻戻り・昇格・解放を検証済み。
  - **環境・CI 事実確認**: `.efpi-local/mods/` は Forge 1.20.1 版のみ（NeoForge 1.21.1 版 Cataclysm / Lionfish API / Curios 未導入）。`.github/workflows/build-neoforge-port.yml` は `feature/body-profile-compatibility` push 未対象のため、FULL CI 実行には `workflow_dispatch` または PR トリガが必要。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17 全 JUnit**: `BUILD SUCCESSFUL in 1m`
  - **NeoForge 1.21.1 / Java 21 全 JUnit**: `BUILD SUCCESSFUL in 37s`
- **未確認・次の作業**:
  1. 開発者による `d231d63` 保全 JAR 手動実機検証結果の受領・後続反映（離脱誤隔離解消、`kobolediator`/`koboleton` の処刑・暗殺・復帰）。
  2. Dedicated Server での実プレイヤー接続・同期・途中参加/再接続/Chunk 再読込。
  3. NeoForge 実 Multipart 環境検証（1.21.1 対応 Cataclysm / Lionfish API / Curios 導入要）。
  4. 固定 HEAD 両 loader FULL CI（`workflow_dispatch`/PR）、一般 Multipart 既定有効化、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開（別承認）。
