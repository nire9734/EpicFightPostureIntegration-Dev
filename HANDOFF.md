# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。
- **手動実機検証合格（`434fb7d` 保全 JAR・`.efpi-local/manual-verify-434fb7d/` 未変更維持）**:
  - **Forge 1.20.1 手動実機検証合格**: PRODUCTION 許可、初期化直後異常 Part 拒否、安定化後装着、両側骨格追従、ワールド再入場後の再装着を確認（実プレイ問題なし）。
  - Forge SHA256: `0AED5DC705F1801C6A09FCC014C5BFE96C6D282E3D92F7795159C591E91B13AC` / NeoForge SHA256: `D313818A57C6E9E4CBBEAD5E36DCC35F8BCF1F5574CC1F75B4FD281103102755`。
- **今回の追加修正・検証（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **離脱直前の `REJECT_EXTERNAL_OWNER` 4 件の原因確定・修正（Forge/NeoForge 対称）**: `owner=MISSING`（離脱/解放時の `CUSTOM_CAPABILITIES` 消去）を `ownerState != OWNED` により `externallyOwned` へ誤分類していた。`State.FOREIGN` / `isExternallyPatched` のみ `REJECT_EXTERNAL_OWNER` とし、`MISSING` / `UNKNOWN` は fail-closed で追従停止（`HOLD_OWNER_UNAVAILABLE`）のみへ変更。
  - **NeoForge M-19R1 / M-19R2 / M-17R 修正**: `AttributeSnapshot.restore()` の `boolean` 返却と不完全復元時の確実な隔離（M-19R1）、`setData` 例外時も含む実 Attachment 確認復元（M-19R2）、`toSync`/`toUpdate` 追加・消失の対称復元（M-17R）。意図的例外注入含む `NeoForgeExistingPatchRefreshTest` 4 件成功。
  - **`MoreHitboxesMultipartCompatibility`**: 現行維持を承認済み（今回完了条件から除外、将来課題）。
  - **`Kobolediator` / `Koboleton`**: 認識・Patch・20 関節 `Armature`・`SkinnedMesh`・ガードブレイク成立受理済み。未確認: `kobolediator` 通常処刑開始/完走、`koboleton` 通常処刑完走、両体の背後暗殺開始/完走、処刑後保護解除・Posture 復帰。
- **最新ビルド・テスト済み（`434fb7d` とは別ハッシュ）**:
  - **Forge 1.20.1 / Java 17**: `gradlew build` **`BUILD SUCCESSFUL in 1m 11s`**（JAR SHA256: `9AB42A980DD8EF3F6E806799685177F7940E67D37163B2CB512600C907078F8E`）
  - **NeoForge 1.21.1 / Java 21**: `gradlew build` **`BUILD SUCCESSFUL in 37s`**（JAR SHA256: `F6E55AB79109DDD5EA3F6106FF2E3CF36F0944FC3306B626C9BADC454BC319F8`）
- **未確認・次の作業**:
  1. 累積変更版 JAR の手動実機確認（ワールド離脱時に誤 `QUARANTINED` が消えること、`kobolediator`/`koboleton` の通常処刑・背後暗殺・復帰）。
  2. Dedicated Server での実プレイヤー接続・同期・途中参加・再接続・Chunk 再読込。
  3. NeoForge 実 Multipart 環境検証（1.21.1 対応 Cataclysm 等がローカル未導入）、固定 HEAD 両 loader FULL CI。
  4. 一般 Multipart 既定有効化、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
