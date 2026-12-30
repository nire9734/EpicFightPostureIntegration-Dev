# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。
- **手動実機検証用に保全済みの固定基準 `434fb7d`（`.efpi-local/manual-verify-434fb7d/`・未変更維持）**:
  - Forge JAR SHA256: `0AED5DC705F1801C6A09FCC014C5BFE96C6D282E3D92F7795159C591E91B13AC`
  - NeoForge JAR SHA256: `D313818A57C6E9E4CBBEAD5E36DCC35F8BCF1F5574CC1F75B4FD281103102755`
- **今回の追加実装・検証（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **NeoForge M-17 / M-18 / M-19**: `NeoForgeExistingPatchRefresh` で既存 `WEIGHT=0.0` を含む全個体を捕捉・復元（M-17）、未初期化 EFPI Patch 再試行経路でも属性捕捉・復元（M-18）、`supplier`/`instances`/`baseValue`/`toSync`/`toUpdate`/`attachment` 復元を個別 `try/catch` 隔離し不完全復元時は `quarantineFailedRefresh` で隔離（M-19、`hasQuarantined()` によりフラグ有無を問わず停止）。`NeoForgeExistingPatchRefreshTest` 3 件成功。
  - **`MoreHitboxesMultipartCompatibility` 汎用化評価**: 遅延 tick 観測への単純置換は、遅延生成 Multipart の誤許可危険と全通常 Mob への Patch 欠落窓/監視/reflection 拡大のため安全性を下げずに維持できないと結論（現行維持）。
  - **`Kobolediator` / `Koboleton` 実機検証（`forge-kobole3-20261230-125132-547`）**: 両体とも `LightweightHumanoidPatch`・20 関節 `Armature`・`SkinnedMesh`（1104 / 1662 頂点）・ガードブレイク・`clientOverrideSeen=true`・`execSupported=true`・`canExecute=true`・`canAssassinate=true` 成立、`koboleton` は `tryExecuteStarted=true`・処刑保護動作も確認。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17 全 JUnit**: `BUILD SUCCESSFUL in 1m 39s`
  - **NeoForge 1.21.1 / Java 21 全 JUnit**: `BUILD SUCCESSFUL in 53s`
  - **Forge Dedicated Server 起動確認（前ターン）**: `--nogui` `Done (16.846s)!`（実プレイヤー接続・同期検証は未完了）
- **未確認・次の作業**:
  1. 開発者による `434fb7d` 保全 JAR の Forge 手動実機検証結果の受領・反映（`kobolediator` 通常処刑実距離・両体の実戦暗殺確認を含む）。
  2. Dedicated Server への実プレイヤー接続・途中参加/再接続/Chunk 再読込の実戦検証。
  3. NeoForge 実 multipart MOD 実機検証（1.21.1 対応 Cataclysm 等がローカル未導入）、固定 HEAD 両 loader FULL CI。
  4. 一般 Multipart 既定有効化、他実 multipart MOD 検証、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
