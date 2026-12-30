# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **監査指摘対応済み（本ブランチ・詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: `BodyProfileDetector` / `HumanoidBodyProfileDetector` / `BodyProfilePipeline` を追加し、`SourceRigSnapshot` 取得と身体型認識・Descriptor生成を分離。`BodyProfilePipeline.uniqueBackend` を Forge `HumanoidBackendRegistry`・NeoForge `NeoForgeBackendSelection` の双方に接続。`LionfishSourceRigAdapter.capture` は到達可能ルート収集を維持。
  - **MULTIPART**: `MultipartParentPolicy` の監査4項目を解消（非有限親座標・世代変化・重複/自己所有Part・連続安定tick `HOLD_STABILIZING`、`AdmissionMode.PRODUCTION`/`DIAGNOSTIC` の厳格分離、`DamageForwardingGuard` を有界tick窓 `(parent, attacker, sourceToken)` へ刷新）。Cataclysm 3.31 `Netherite_Monstrosity_Part.hurt` が同一 `DamageSource` 参照を `1.5f` 倍で `parent.attackEntityFromPart` → `parent.hurt` へ転送することをバイトコード確認済み（`getAttackState()==4` で非バイパス無効化）。
  - `neoforge-1.21.1/build.gradle` 明示 source/test set 更新済み。
- **ローカル検証済み**:
  - Forge 1.20.1 / Java 17（`--offline --no-daemon`）: `BUILD SUCCESSFUL in 50s`（`BodyProfileContractsTest`, `BodyProfilePipelineTest`, `MultipartParentPolicyTest`, `AutomaticPatchSafetyTest`, `ConservativeHumanoidSemanticAnalyzerTest`, `HumanoidSkeletonResolverTest`, `HumanoidSkinWeightResolverTest`）。
  - NeoForge 1.21.1 / Java 21（`--offline --no-daemon`）: `BUILD SUCCESSFUL in 36s`（`BodyProfileContractsTest`, `BodyProfilePipelineTest`, `MultipartParentPolicyTest`, `AutomaticPatchSafetyTest`, `NeoForgeBackendSelectionTest`, `AutoCompatibilityRulesTest`）。
- **未確認・残課題**:
  - 固定HEADの両loader FULL CI。
  - Forge/NeoForge実Client・専用Serverでの `Netherite Monstrosity` 親個体限定診断（`MultipartParentPolicy` の実エンティティ接続、3動作適格性・実再生、Part当たり判定追従誤差、1.5倍転送・重複抑止、終了・異常時復帰）。
  - 既存バニラ蜘蛛維持のみ。独自蜘蛛型拡張・新身体型・RETARGET/SELECT/QUALITY・一般Multipart本番許可は別承認/後続。
