# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装済み（本ブランチ・両loader対象JUnit成功）**:
  - **ARCH**: `common` に `compat.profile`（`ModelBackendKind` / `BodyProfileKind` / `CompatClassification` / `BodyProfileContracts`）を追加し、Forge `HumanoidClientDiscovery` を接続。既存カテゴリ（`VANILLA_HUMANOID` / `EXTENDED_HUMANOID` / `VANILLA_SPIDER`）維持。
  - **DETECT**: `LionfishSourceRigAdapter.capture` で `model.root()` および `getAllParts()` 祖先走査による到達可能ルート収集を追加（推測姿勢なし・`reflectedPartNames` 維持）。
  - **MULTIPART**: `common` に `MultipartParentPolicy`（`evaluateParent` / `DamageForwardingGuard`）を追加（非Living・外部所有・非有限AABB・範囲外オフセット・Partトポロジ変動・同一tick/攻撃者重複を拒否/抑止。**既定 `HOLD_PRODUCTION_DISABLED`、一般の本番許可は別承認**）。`neoforge-1.21.1/build.gradle` 明示 source/test set 更新済み。
  - 詳細仕様は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節。
- **ローカル検証済み**:
  - `tools/base`: `unittest` 2/2 OK。
  - Forge 1.20.1 / Java 17（`--offline --no-daemon`）: `BUILD SUCCESSFUL`（`BodyProfileContractsTest`, `MultipartParentPolicyTest`, `AutomaticPatchSafetyTest`, `ConservativeHumanoidSemanticAnalyzerTest`, `HumanoidSkeletonResolverTest`, `HumanoidSkinWeightResolverTest`）。
  - NeoForge 1.21.1 / Java 21（`--offline --no-daemon`）: `BUILD SUCCESSFUL`（`BodyProfileContractsTest`, `MultipartParentPolicyTest`, `AutomaticPatchSafetyTest`）。
- **未確認・残課題**:
  - 両loader FULL CI（固定HEAD）、Forge/NeoForge実Clientでの `Netherite Monstrosity` 親個体限定診断（`MultipartParentPolicy` 接続・Part追従誤差・1.5倍転送/重複防止・復帰）、専用Server、実戦同期・GPU。
  - 既存バニラ蜘蛛維持のみ。独自蜘蛛型拡張・新身体型・RETARGET/SELECT/QUALITYは後続。
- **次の作業**: 1) 固定HEADの `feature/body-profile-compatibility` での FULL CI 確認、2) `Netherite Monstrosity` の隔離Forge実機で `MultipartParentPolicy` を観測・検証し、結果提示後に一般許可可否を判断。
