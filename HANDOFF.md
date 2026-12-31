# HANDOFF — MULTIPART 両 loader 実機監査・正式 FULL CI 完了／統括承認待ち（コード固定 `b214da2`）

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準 `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`、**コード固定 HEAD: `b214da24d9f45885f5192bc845e74b650ae01954`**）。
- **正式完了承認済み**: **ARCH / DETECT**（FULL CI Run `52773480054`・code `0022078`）、**Forge 1.20.1 Dedicated Server 実機検証**（`b214da2`）、**FIX.1〜FIX.5**。
- **統括承認待ち**: **MULTIPART 正式完了**（両 loader Dedicated Server 実機監査 + 正式 FULL CI 完了、一般既定有効化・`BIND`/`RETARGET`・`main` 統合・公開は未承認）。
- **次バージョン工程（[ROADMAP](docs/ROADMAP.md)）**: `BASE → ARCH → DETECT → MULTIPART → BIND → RETARGET → VERIFY → RELEASE`（`SPIDER`・`SELECT`・`QUALITY` 延期）。
- **プロトコル・永続化形式（変更なし）**: `rig-sync v4` / `REPORT_FORMAT_V3` / `schema: 4` / 既定 `efpi.enableMultipartProductionCandidate=false`。

## 正式 FULL CI（固定コード `b214da2`）

- **Run ID**: [`52876084558`](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52876084558)（`workflow_dispatch`・`head_sha=aa36e7861f4d3949083da54cf3d13e4a48f5d388`、`b214da2` との差分は `HANDOFF.md` のみ）。
- **結果**: **completed / success（全 3 ジョブ合格）**
  - `Forge 1.20.1 (Java 17)`: **success**（`BUILD SUCCESSFUL in 2m 18s`、`reobfJar` / `reobfJarJar` / `checkHumanoidCoreDependencies` / `verify_forge_health_commit.py` mapped+SRG / `verify_fix7_package.py forge` / JAR artifact `2,537,688 B`）
  - `NeoForge 1.21.1 (Java 21)`: **success**（`BUILD SUCCESSFUL in 1m 7s`、`verify_fix7_package.py neoforge` / `test_compare_compatibility_reports.py` 7/7 / JAR artifact `2,322,054 B`）
  - `Windows Gradle bootstrap`: **success**（Gradle 8.8 / 9.2.1、`9m 19s`）
- **ローカル累積テスト基準（`b214da2`）**: Forge **597/597 passed**、NeoForge **564/564 passed**。

## 保全済み検証 JAR（`.efpi-local/manual-verify-b214da2/`）

- Forge 1.20.1: `466602FF5E2BB95AB7F191034DF3854C8002E8FED5A1A6C447C31B8B92317109`
- NeoForge 1.21.1: `33BE0DFBAAF8C849DEF1F574A614EE9BB31EDCA35A8CC858101985C3B63335B7`
- 旧保全 JAR（`434fb7d`〜`a2172f0`）は未変更維持。

## MULTIPART 実機検証・ログ監査結果（`b214da2`・コード変更なし）

| 環境・保全ログ | 確認済み項目 |
| --- | --- |
| **Forge 1.20.1 Dedicated Server**（**正式完了承認済み**）<br>`.efpi-local/manual-verify-b214da2/manual-logs/`<br>`.efpi-local/manual-verify-b214da2/reapproval-logs/` | ・25/25 登録・`cataclysm:ignis` 受理・`coral_golem` 登録（実戦は `a2172f0` で確認済み）<br>・`Ignis` GB=1・処刑=1・fail/timeout=0、`Monstrosity` GB=10/処刑=9（再承認回 GB=3/処刑=3）・fail/timeout=0<br>・初回 `HOLD_AWAITING_INITIAL_REGISTRATION` → `HOLD_STABILIZING` deferred（擬似失敗 0）→ `ATTACHED` / `FOLLOW BOUND`<br>・死亡解放（`2b648f49` `REJECT_PARENT_INACTIVE` → `QUARANTINED`）・骨格契約署名両側一致（`skelHash=fa3cb1ca989b7ca9`, `patchJoints=20`, `patchHierarchy=8ff7583ebf3ee348`, `patchPosHash=6f43c62363504144`, `liveBindDelta=0.0000`）<br>・稼働中取消（22 骨格復帰・両側 `FOLLOW PAUSED`）→ 再接続再承認（既存 3 個体復帰・新規 `e077e9a9` 装着）<br>・意図しない隔離 / EFPI 例外 / 同期異常 0、正常停止済み |
| **NeoForge 1.21.1 Dedicated Server**（`neoforge-21.1.264` スタンドアロン `forgeserver`・**ログ監査完了**）<br>`.efpi-local/manual-verify-b214da2/neoforge-manual-logs/`<br>`.efpi-local/manual-verify-b214da2/neoforge-restart-logs/` | ・Client/Server JAR SHA-256 完全一致・依存 5 Mod SHA-256 完全一致・Java 21<br>・26/26 登録（4 vanilla + 22 extended）・`conflicts=0`<br>・`Ignis`（`contract=5850e8c80c8fef41`, GB=1・処刑=1）・`Coral Golem`（`contract=bf25645473cf3427`, GB=1・処刑=1）<br>・`Monstrosity` 4 体（`80b6d7c8` / `0ae61cce` / `043fb5df` / `b3351bfe`）装着・Part 追従・`EntityFollowGate`・GB=4・処刑=4・fail/timeout=0、死亡解放（3 体 `REJECT_PARENT_INACTIVE` → `QUARANTINED`）<br>・Chunk 再読込（`043fb5df`）・稼働中取消（22 骨格復帰・`FOLLOW PAUSED`）→ 再接続再承認（既存復帰・新規 `b3351bfe` 装着）<br>・限定再起動（同一ワールド・空キャッシュ）: `HOLD_AWAITING_INITIAL_REGISTRATION`（`043fb5df`）→ `HOLD_STABILIZING` deferred（擬似失敗 0）→ `ALLOWED_PRODUCTION` / `FOLLOW BOUND`・承認維持下での切断/再接続復帰（GB=2・処刑=2）・骨格契約署名両側一致（Forge と同一ハッシュ）<br>・意図しない隔離 / EFPI 例外 / 同期異常 0、正常停止済み |

## 既知の制約・未検証範囲

- **一般 Multipart 本番既定有効化**: 未承認（既定 `efpi.enableMultipartProductionCandidate=false`）。
- **対象範囲**: 実 Multipart 実証は `cataclysm:netherite_monstrosity` 単一 Mob に限定。Multipart 全般の一般互換実証ではない。
- **複数クライアント・非 OP**: 2 アカウント以上の同時接続および非 OP クライアントでの同期検証は未実施。
- **Part 対応根拠**: Server 側は `STRICT_GEOMETRY_PROXIMITY`（厳格近接・包絡判定であり、意味的身体領域・Mesh 所有関係の証明ではない）。
- **FIX.4（案B）限界**: ピボット座標のみのため、正当な浮遊人型（`Ignis`）と意図的上方移動した同規模骨格は区別不能（認証済み OP2 境界内。必要時は `BIND` で案Aを再評価）。
- **軽微な運用・ログ注記**:
  - `renderer-discovery.json` の `pending_*` 永続形式表記（実行時受理・同期・TSV は正常）。
  - NeoForge 再起動検証サーバー `mods/` に同一 SHA-256 の重複バックアップ JAR 1 個が存在（NeoForge が重複排除し動作影響なし）。
  - Forge `b214da2` では `coral_golem` 未召喚（`a2172f0` および NeoForge `b214da2` で実戦確認済み）。
  - `MoreHitboxesMultipartCompatibility` は現行維持（将来課題）。
- **`BIND` 引継ぎ課題（実装未承認）**: `Maledictus`（胴体軸反転 `CHEST.y < ROOT.y`）・`Ignis`（腰装甲の脚関節所属）・`Netherite Monstrosity`（右脚/左脚変形品質）。

## 次の作業・承認境界

- **待機中**: `MULTIPART` 正式完了の統括承認。
- **未承認・保留**: 一般 Multipart 既定有効化、`BIND` / `RETARGET` 着手、`main` 統合、公開。
