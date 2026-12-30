# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除なし。
- **保全タグ4件作成・リモートSHA照合済み**（[RESEARCH](docs/RESEARCH.md)）: `archive/3.5.0-research`, `archive/4.0.0-research`, `archive/base-3.4.1`, `archive/pre-doc-consolidation`。
- **実装・接続済み（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **ARCH / DETECT**: `ModelPartHumanoidMeshAdapter` / `GeckoResolvedHumanoidRig` / `LionfishHumanoidMeshAdapter` を `BodyProfilePipeline.evaluate()` へ直接接続（二重解析なし・`defaultPipeline()`・両 loader で `uniqueBackend` 共有）。`LionfishSourceRigAdapter.capture` 到達可能ルート収集。`ModelPart` は現行 `HierarchicalModel` 公開 `root()` 限定。
  - **MULTIPART（M-01〜M-07 対応済み・診断限定）**:
    - 属性供給契約を特定・解消: `ForgeExistingPatchRefresh.install` で `AttributeMap.supplier` を Epic Fight 正規の `new EpicFightAttributeSupplier(previousSupplier)` で未ラップ時のみラップし、既存属性を全保持しつつ `LivingEntityPatch` 要求属性を供給（全失敗経路で `CapabilityDispatcher` / `providers` + `AttributeMap.supplier` + 新規 `WEIGHT` インスタンスを復元: M-07）。
    - `ForgeMultipartParentBridge`: `FAILED_ATTACH` / `QUARANTINED` を `(clientSide, levelGeneration, levelKey, parentUuid)` の `TrackKey` で統一（M-05）、Server/Client 双方で `refreshSingle` 実行（M-06）、一過性 `HOLD_STABILIZING` は恒久隔離せず終端 `REJECT_*` のみ `QUARANTINED` として `LightweightHumanoidPatch.compatibilityEnabled()` を `false` 化し実停止（M-04R）。**本番既定は無変更で `STRUCTURAL_MULTIPART` を拒否。** `DamageForwardingGuard` は重複非発生のため本番未接続。
- **ローカル検証済み**:
  - **NeoForge 1.21.1 / Java 21**: 全 JUnit **`BUILD SUCCESSFUL in 16s`**（`--offline --no-daemon`）。
  - **Forge 1.20.1 / Java 17**: 全 JUnit **`BUILD SUCCESSFUL in 1m 10s`**（`--offline --no-daemon`）。
  - **隔離 Forge 1.20.1 実 Client 診断（`-PefpiDiagnosticMultipart=true`, `.efpi-local/forge-diag-mp-20261230-101348-151`）**:
    - `cataclysm:netherite_monstrosity` 親個体で **Client（tick 119）・Server（tick 118）双方に `LightweightHumanoidPatch`＋`SpecialStateLionfishRenderer` が実装着**。
    - `inventory.json`: `result=native_pair_captured`, `executionTarget=true`, `assassinationEligible=false`（ボス規則・`ignis`/`maledictus`/`scylla` と同様）、`guard_break=selected_sampled`（121f）・`execution=selected_sampled`（321f）・`assassination=diagnostic_selected_sampled`（337f）。既存9体の結果も維持。
    - Client tick 139 で `POST_ATTACH_HOLD`（`owner=OWNED`, `partOffset=(0.00, 3.65, 1.65) d=4.01`, `HOLD_STABILIZING`）を恒久隔離せず維持。終了時 Server tick 340 で `EntityPatchProvider.clear()` 由来の `owner=MISSING` → `REJECT_EXTERNAL_OWNER` → `QUARANTINED` 実停止を確認。子 Part は `NOT_LIVING allowed=false` 維持。
    - `bind Head`（モデル空間）`(0.0, 4.152, -1.082)` と `headPart`（ワールド空間・yaw 未正規化）`(0.00, 3.65, 1.65)` は座標系が異なるため直接差分を離隔距離として認定しない。
- **未確認・次の作業**:
  1. 実戦での Posture バー表示、体幹ダメージ、3動作実再生、Part 1.5 倍ダメージ転送・無敵条件（`getAttackState()==4`）・重複処理有無の実測、entity yaw 正規化後の Part AABB と EF 関節位置差の実測。
  2. NeoForge 側への `refreshSingle` / 属性ラップ / `ForgeMultipartParentBridge` 相当の展開、専用 Server 検証、固定 HEAD の両 loader FULL CI。
  3. 一般 Multipart 本番許可、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
