# EFPI 現行アーキテクチャ — 3.4.1基準

[開発状況](../HANDOFF.md)

確認基準: 3.4.1基準実装 [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。固定リンクはこの確認時点のソース。変更時は対象HEADの実装を確認する。今回の文書再編にコード変更・再試験なし。

## まず理解すること

EFPIはEpic Fight（EF）の体幹・スタン機構とCombat Evolution（CE）の処刑・暗殺を結び付けるアドオン。独自の汎用アニメーションエンジンを全面的に作るのではなく、既存Modの戦闘・通常描画を尊重し、必要な動作に限ってEFの骨格・Animator・Rendererを使用する。

- **EF**: Patch、Armature、Animator、スタン、アニメーション同期。
- **CE**: 処刑・暗殺の対象/タイプ選択、実行タスク、両者のアニメーション、元の攻撃イベント。
- **EFPI**: 自動互換、Posture計算・表示、実行条件補助、特別な描画と状態同期、行動・ダメージ・復帰の安全契約。
- **元MobのMod**: 通常AI・攻撃・当たり判定・描画・固有状態。EFPIはこれらを全面置換しない。

## 全体フロー（自動互換Mob）

```mermaid
flowchart TD
 A["Renderer・モデル取得"] --> B{"人型・拡張人型・蜘蛛型？"}
 B -->|非対応・不明| Z["元の処理のまま"]
 B -->|候補| C["骨格・Mesh・Weight・描画準備"]
 C --> D{"型登録・外部所有・設定"}
 D -->|不可| Z
 D -->|成立| E{"個体Patch生成安全判定"}
 E -->|Multipart等で拒否| Z
 E -->|許可| F{"Posture事前適格性"}
 F -->|不可・保留| Z
 F -->|成立| G["体幹管理・HUD同期"]
 G --> H["攻撃・パリィ・ガードで体幹減少"]
 H --> I{"体幹0・NEUTRALIZE確認"}
 I -->|拒否| R["回復"]
 I -->|確認| J["BROKEN・特別描画・行動保護"]
 J --> K["通常処刑の実行時判定"]
 G --> L["背後暗殺の実行時判定"]
 K --> M["CEタスク登録と両側同期再生"]
 L --> M
 M --> N["確定 EXECUTING・保護継続"]
 J -->|再生終了・異常| R
 N -->|終了・中断・期限| R
 R --> G
```

図は自動互換の主要正常経路。独立した外部実行・ネイティブPatch・死亡・失敗時の扱いは詳細仕様を参照。ネイティブEF/他Mod所有のPatchは自動Patchに置き換えず、固有の実行契約を維持する。

## BIND / RETARGET 本番 D 方式（`CONNECT.2` 統合済み）

開発者による 4 方式視覚評価を受け、`feature/animation-quality` で **D 方式（新 BIND ＋ 新 RETARGET）を自動互換人型の唯一の本番方式として一本化**（A/B/C/D 切替や暫定フラグなし。旧ローカル差分比較コードは開発専用 [tools/quality/BaselineCurrentRetargeter.java](../tools/quality/BaselineCurrentRetargeter.java) へ分離）。

```mermaid
flowchart LR
  S["SourceRigSnapshot (ModelPart / Lionfish / GeckoLib)"] --> R1["HumanoidSkeletonResolver<br/>(胴体軸反転補正)"]
  R1 --> W["HumanoidSkinWeightResolver<br/>(上向き安全胴体Weight / 水平非脚再割当)"]
  W --> M["Mesh Adapters<br/>(適応的 Quad SkinningSubdivision)"]
  R1 --> A["HumanoidArmatureFactory -> RetargetingHumanoidArmature<br/>(PoseRetargeting.REFERENCE_FIT)"]
  A --> C["Client 描画 (本体/追加レイヤー/装飾)"]
  A --> SV["Client/Server Multipart Part追従"]
```

- **BIND**: `HumanoidSkeletonResolver.resolve()` が `HumanoidBindRefiner.correctInvertedTorsoAxis()` を適用して補正後 `HumanoidSkeletonDescriptor` を生成（既存 `rig-sync v4` 17 関節形式のまま Server へ同期）。`HumanoidSkinWeightResolver` が `safeTorsoWeights()` と `isHorizontalNonLegBranch()` / `rerouteHorizontalNonLeg()` を適用。`ModelPartHumanoidMeshAdapter`・`GeckoHumanoidMeshAdapter`・`LionfishHumanoidMeshAdapter` の全 3 経路が適応的 Quad `SkinningSubdivision` を適用。
- **RETARGET**: `RetargetingHumanoidArmature`（`HumanoidArmature` 継承）が `setPose()` / `getPoseAsTransformMatrix()` / `getBoundTransformByJointIndex()` / `deepCopy()` すべてで不変 canonical BIPED から `PoseRetargeting.REFERENCE_FIT`（`ROTATION_AND_VERTICAL_OFFSET` ＋ `rootHeightRatio` 比例局所並進、正のローカルスケール上書き保持、特異/反転時は Bind Pose フォールバック）を単一評価。Client 描画・追加レイヤー・Server/Client Multipart Part 追従が同一行列を共有（二重適用・追加パケットなし）。EF/他 Mod 所有 Patch、専用経路、バニラ蜘蛛型、通常 AI・描画は未変更。

## 将来設計 — 既知の身体プロファイル単位での互換拡張

**承認済みの将来方針（未実装・現CONNECT工程の対象外）。** 旧4.0.0のように未知の任意の身体構造を単一の汎用処理で扱うのではなく、EFの既存Armature・モデル構造を基準とした既知の身体プロファイルに類似するMob群へ、自動互換を段階的に広げる。BIPED型、Iron Golem型、Enderman型、Vex型、Spider型などを候補とする（名称・実装順序・対応可否は今後の検証で決定）。個別Mob IDや描画ライブラリによる分類ではない。人型/拡張人型という既存互換区分と基準骨格型は別の情報として扱う。

```mermaid
flowchart TD
 S["共通モデル取得・形状/階層解析"] --> P{"身体プロファイル判定"}
 P -->|BIPED型| B["型固有 BIND・動作割当・RETARGET"]
 P -->|Golem型| G["型固有 BIND・動作割当・RETARGET"]
 P -->|他の既知型| O["型固有 BIND・動作割当・RETARGET"]
 P -->|未知・曖昧| X["保留・元の処理を維持"]
 B --> R["共通ランタイム / 同期 / 描画 / 戦闘安全"]
 G --> R
 O --> R
```

| 責務 | 共通基盤 | プロファイル固有 |
| --- | --- | --- |
| モデル取得・認識 | SourceRigSnapshot等の共通取得、幾何・階層解析、候補評価・競合解決 | 適合条件、身体領域の識別 |
| BIND | Armature/Mesh構築、行列演算、Weight・細分化の共通部品 | 基準Armature、関節配置、領域割当、必要な補正 |
| 動作割当・RETARGET | 資産管理、適格性検証、姿勢変換・補間の基礎処理 | 対応する動作群、関節対応、体格・姿勢補正 |
| ランタイム | Patch所有/管理、骨格同期、描画・レイヤー・Multipart、戦闘・診断・復帰 | 骨格契約、必要な固有の安全・適格性条件 |

**基盤は汎用化するが、アルゴリズムは無理に完全汎用化しない。** 型ごとの固有処理を共通契約に接続し、実際に共有可能な処理のみ共通化する。自動互換Mobの基準骨格はプロファイル判定により決まり、その型のBINDと動作割当・RETARGETを使用する。例としてGolem型に認定された未対応MobはGolem互換骨格を生成し、その型の適格なアニメーションを利用する。単なる外見の類似や骨格名だけで採用しない。既存EF/他Mod所有のPatch・Armature・Mesh・専用経路は原則維持し、未知・競合・安全性未確認の構造は無理に対応させない。

現行のBIPED前提（17関節同期、BIPED由来の骨格構築・ID・Weight等）は残っているため、非BIPED型への拡張時には必要な契約を見直す。現CONNECTのBIPED完成を優先し、後続の順序・完了条件は[ROADMAP](ROADMAP.md)、旧研究との関係は[RESEARCH](RESEARCH.md)を参照する。

## 仕様書の分担

| 文書 | 現在の責務 |
| --- | --- |
| [COMPATIBILITY](COMPATIBILITY.md) | モデル・身体認識・骨格・Mesh・Weight・Patch・Multipart |
| [COMBAT](COMBAT.md) | Posture・発動・同期・行動/ダメージ保護・終了 |
| [DEVELOPMENT](DEVELOPMENT.md) | 開発環境・テスト・実機・Capture/Replay・公開手順と基準証拠 |
| [ROADMAP](ROADMAP.md) | 未完了の目標・完了条件（実装済み仕様ではない） |
| [RESEARCH](RESEARCH.md) | 旧研究・廃止仕様・歴史記録への固定SHA索引 |

モデル準備、型登録、個体Patch初期化、適格性、動作選択、開始、描画、自然さ、Part/ダメージ安全は別段階。前段成功を後段成功とみなさない。プレビューは実行許可の証拠ではない。

