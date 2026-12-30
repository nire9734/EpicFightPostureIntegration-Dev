# HANDOFF — 身体型ベースの自動互換開発

- 作業ブランチ `feature/body-profile-compatibility`（基点 `7b9d1d108b5e3be895fb2e64000fbd800f2d00f7`、3.4.1基準コード `4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60`）。実HEADはGit照合。main無断統合・公開・旧ブランチ削除・一般Multipart既定有効化なし。
- **手動実機検証用に保全済みの固定基準 `434fb7d`（`.efpi-local/manual-verify-434fb7d/`）**:
  - Forge JAR SHA256: `0AED5DC705F1801C6A09FCC014C5BFE96C6D282E3D92F7795159C591E91B13AC`
  - NeoForge JAR SHA256: `D313818A57C6E9E4CBBEAD5E36DCC35F8BCF1F5574CC1F75B4FD281103102755`
  - *以降の開発コミットとは明確に分離して保全。*
- **今回の追加実装・検証（詳細は [COMPATIBILITY](docs/COMPATIBILITY.md) 第5節）**:
  - **根拠名称の誠実化**: `GEOMETRY_ANATOMY_VERIFIED` → **`STRICT_GEOMETRY_PROXIMITY`**（厳格な近接・包絡判定であり、意味的身体領域・Mesh 所有関係の証明ではないことを明記）。
  - **NeoForge 1.21.1 `WEIGHT` 属性契約修正**: EF 21.17 の `EpicFightAttributes$EventBus` はバニラ固定 Mob のみに `WEIGHT` を付与し、`LivingEntityPatch#onJoinWorld` が `getAttribute(WEIGHT)` を参照するため、`NeoForgeExistingPatchRefresh` に欠落 Mob のみ `AttributeSupplier` コピーへ追加し失敗時原子的復元する `captureAndEnsureWeight` / `AttributeSnapshot` を実装（`NeoForgeExistingPatchRefreshTest` 2 件成功）。
  - **DETECT 全数スキャンと人型認識漏れ修正**:
    - 非標準モデル 27 体すべてが四足動物・鳥・魚・シュルカー系（非 `HierarchicalModel` 人型 0 体）。
    - 除外 54 体の監査から `cataclysm:kobolediator`（`modelpart`）・`cataclysm:koboleton`（`lionfish`）の 2 体が距離 5 の `mid_root/pelvis/lower_body` + `legs` ラッパで除外されていたことを確認。`MAX_LEG_DISTANCE_FROM_BODY: 4 → 5` へ最小拡張し、回帰テスト＋Forge 実機で **`stage=REGISTERED` 23 → 25**（追加は 2 体のみ、除外 0、`frog`・`modern_remnant` 非登録維持）を確認。
- **ローカル検証済み**:
  - **Forge 1.20.1 / Java 17 全 JUnit**: `BUILD SUCCESSFUL in 1m 11s`
  - **NeoForge 1.21.1 / Java 21 全 JUnit**: `BUILD SUCCESSFUL in 47s`（`NeoForgeExistingPatchRefreshTest` 含む）
  - **Forge 実機回帰（`forge-verify3-20261230-121953-784`）**: `EXIT=0`、`ACCEPTED_COUNT=25`（`kobolediator` / `koboleton` 追加、`frog` / `modern_remnant` 除外維持）、両側 `FOLLOW BOUND (evidence=STRICT_GEOMETRY_PROXIMITY)`。
  - **Forge Dedicated Server 起動確認（`forge-dedserver-20261230-122254-477`）**: `--nogui`・`-Defpi.enableMultipartProductionCandidate=true` で `Done (16.846s)!`、client クラス漏れ・EFPI 例外ゼロ（`runServer` の stdin 未転送のため停止はタイムアウト回収）。
- **未確認・次の作業**:
  1. 開発者による `434fb7d` 保全 JAR の Forge 手動実機検証結果の受領・反映。
  2. Dedicated Server への実プレイヤー接続・途中参加/再接続/Chunk 再読込の実戦検証。
  3. NeoForge 実 multipart MOD 実機検証（NeoForge 1.21.1 対応 Cataclysm 等がローカル未導入）、固定 HEAD 両 loader FULL CI。
  4. 一般 Multipart 既定有効化、他実 multipart MOD 検証、独自蜘蛛型拡張、RETARGET/SELECT/QUALITY、main 統合・公開は別承認。
