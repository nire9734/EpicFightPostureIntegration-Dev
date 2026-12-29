# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`21c1285`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `88812b4`：非人型 `Spider → Spider` 成立（11/11, `FIT_OK`）＋15軸SAT OBB＆live `PartPose` キャプチャ。
  - `ee6e654`：`Vex → Vex` 成立（6/6, `FIT_OK`）・`solidCoreFrame` 正規化＆2D平面部位の回転不変対応。
  - `c44aeca`：2D平面部位のBind Pose方向整合（`computePlanarBindAlign`）・ヒンジピボット保持・退化面と法線反転の診断分離。
  - `93d0708`：`Dragon`/`Wither` 実資産取得＆評価・`fitPreservingUnmatched`・Lionfish API再利用監査。
  - `57b6060`：`Cataclysm` 3体（`Ignis`/`Maledictus`/`Scylla`）実モデル検証・`fitPreservingUnmatched` の複数部位階層保持。
  - `1e475c5`：外れ値耐性 `solidCoreFrame`・読取専用 `ConflictTopology`・`LionfishSnapshotAdapter` 未初期化部位診断改善。
  - `21c1285`：**端面ソケット接触判定（`endCapSeparation >= 0.65 && ratioMin < 0.20`）で `Wither → Wither` 競合0・基本リターゲティング成立**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [5×6 交差検証マトリクス](docs/ai/CROSS_RIG_MATRIX.md) ／ [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 今回実施した複雑な身体構造・異種モデル基盤の有限検証（`93d0708`）
- **1. `Dragon` / `Wither` 実資産取得・評価（Forge 1.20.1 実Client取得成功）**：
  - `ref_dragon`（38j, 2340v/780f, `dragon/neutralized` 4.0s, 同一Armature登録19本, `bindErr=4.77e-7`）vs `minecraft_ender_dragon`（21j, 792v/198f）：**`VARIANT_CONFLICT_PENDING` 安全保留**。原因は (a) `EnderDragonRenderer` が単一の `neck` パーツを首5回・尾12回手続き的にインスタンス描画するため静的 `ModelLayer` に38関節構造が存在しない表現上の限界（`neck`↔`head` 重複 `1.000`）、(b) 脚ソケット重複（`0.125–0.250`）。閾値緩和は行わず保留維持。
  - `ref_wither`（6j, 324v/108f, `wither/neutralized`, `bindErr=1.49e-8`）vs `minecraft_wither`（7j, 216v/54f）：**`VARIANT_CONFLICT_PENDING` 安全保留**。`Head_M ↔ center_head` は `cost=0.105` で一致するが、`ModelLayers.WITHER` が `shoulders`↔`left/right_head`（`ov=0.117`）・`ribcage`↔`tail`（`ov=0.172`）を親子でなく兄弟として平坦化しているため現行 `TOUCH_OVERLAP_MAX=0.10` に抵触（`Illusioner` `0.684–0.708`・`Silverfish` `0.250–1.000` より小さいが閾値緩和は行わない）。
  - `dragon ↔ wither` も双方 `VARIANT_CONFLICT_PENDING` で安全保留。
  - 取得済みアニメーションは `dragon/neutralized`・`wither/neutralized` とも **GUARD_BREAK のみ**（3動作揃う基準は `biped` のみ）。
- **2. 未対応の追加身体領域（`fitPreservingUnmatched`）**：
  - 既存 `ReferenceRigFitter.fit(...)` は厳格拒否（`FULL_BODY_DIAGNOSTIC_PENDING` 必須）を維持。
  - 明示opt-inの `fitPreservingUnmatched(...)` を追加し、未対応部位を最も近い一致済み祖先関節の下に仮想受動関節 `ext:<id>` として元メッシュ・UV・局所Bind姿勢のまま保持（他部位への無理な割当や偽アニメーション生成なし）。`core-lab` **179/179 pass**（新規合成テスト `extraUnmatchedAppendageIsPreservedPassivelyWithoutForcing` 追加）。
  - 併せて、**長い3D追加部位（例: 胴体奥行の2.6倍の尾）が `solidCoreFrame` を歪め主要部マッチを崩す**という構造的知見を確認。
- **3. `L_Ender's Cataclysm` 3体実モデル検証（`57b6060`・ローカル専用公式Modrinth jar + `.efpi-local/cataclysm.init.gradle` `fg.deobf`）**：
  - `L_Enders_Cataclysm-3.31.jar` + `lionfishapi-3.0.jar` + `curios-forge-5.14.1+1.20.1.jar` を `.efpi-local/mods/`（gitignore）に配置。`forge-1.20.1/build.gradle` は未変更。
  - **`Ignis`**（Lionfish `AdvancedEntityModel`）: `LionfishSnapshotAdapter` が `Lionfish default pose not established` で安全拒否。`Ignis_Model.getAllParts()` が手動列挙で一部子 `AdvancedModelBox` を漏らすため `updateDefaultPose()` 後も `defaultscale==0` が残る実Provider制約を特定。
  - **`Maledictus`**（vanilla `HierarchicalModel`, `ModelPartSnapshotAdapter`）: **58j, 1872v/468f**, `prim=22, nest=3, conf=21, empty=12` → **`VARIANT_CONFLICT_PENDING`**（鎧/武器 `halberd`/`bow`/`right_mace`/`cube_r*` が四肢と `0.50–1.00` 重複。最多一致 `9/22` vs `dragon` / `5/22` vs `biped`）。
  - **`Scylla`**（vanilla `HierarchicalModel`, `ModelPartSnapshotAdapter`）: **123j, 3168v/792f, depth=13**, `prim=41, nest=13, conf=57, empty=12` → **`VARIANT_CONFLICT_PENDING`**（`belt_sea_snake` 多節鎖・`hair`・`anchor2`・`cube_r*` 装甲が `0.61–1.00` 重複。最多一致 `8/41` vs `biped`）。
  - **共通結論**：`Maledictus`/`Scylla` の装飾重複（`0.50–1.00`）は `Illusioner`（`0.684–0.708`）・`Silverfish`（`0.250–1.000`）と重複率が重なり、**単純なAABB/OBB閾値では絶対に分離不能**。可視状態・所有関係・剛体装飾グルーピング証拠が必要。
- **4. `fitPreservingUnmatched` 階層保持（`57b6060`）**：
  - 未対応部位を `tm.rig().parentFirst()` 順に処理し、`ext:<child>` を `ext:<parent>` 配下に接続して内部階層を完全保持（`body -> ext:extra_tail -> ext:extra_tail_tip`）。`core-lab` **179/179 pass**（`bind=0`, `drift=0`, `inv=0`）。
- **回帰検証**：30組 `PreviewExporter` **`okPairs=14, held=16`** 完全維持。

## 今回実施した必須検証対象5組の進展（`21c1285`）
- **`Wither → Wither`：基本リターゲティング成立**（`TOUCH_OVERLAP_MAX=0.10` 無変更・閾値緩和なし）：
  - 無次元幾何条件 `ratioMin < 0.20 && endCapSeparation >= 0.65`（外端ソケット接触のみ）により、`Wither` の平坦兄弟間接触（`heads↔shoulders` `ov=0.117, sep=0.692` / `ribcage↔tail` `ov=0.172, sep=0.734`）が競合0に解消。
  - `MATCH`：`PARTIAL_BODY_DIAGNOSTIC_PENDING` (`conflicts=0`, `4/6`: `Tail 0.075` / `Head_R 0.079` / `Head_L 0.079` / `Head_M 0.105`)。
  - `FIT (preserveExtra)`：`REF_FIT_WITH_PRESERVED_EXTRA_PENDING`, `extra=2` (`ribcage`・`shoulders` を `Root` 配下で受動保持), `j=8/6`, `uv=60/60`, `bind=2.3e-16`, `conn=4.4e-16`, `inv=0`, `degen=0`, `disp=3.308`, `build=37.3ms`（`GUARD_BREAK` のみ検証、3動作資格とは区別）。
- **既存回帰・安全保留**：`core-lab` **179/179 pass**、30組 `PreviewExporter` **`okPairs=14, held=16`** 完全維持。`Illusioner` (`conf=9`)・`Silverfish` (`conf=1`, `ov=0.250`) 安全保留完全維持。
- **残り4体の実際の技術的阻害要因（根拠確定・安全保留維持）**：
  1. **`Dragon → Dragon`**：`conflicts` が `6 → 4` に減ったが、`EnderDragonRenderer` が単一 `neck` を首5回・尾12回手続き的に描画するため静的 `ModelLayer`（21j）に38関節構造が欠如（`neck↔head ov=1.000`, `body↔neck ov=0.500`, `front_leg↔body ov=0.250`）。専用手続き展開Providerが必要。
  2. **`Cataclysm: Ignis`**：`Ignis_Model.getAllParts()` が一部子 `AdvancedModelBox` を漏らすため `updateDefaultPose()` 後も `defaultscale==0` が残る。推測補完禁止のため `LionfishSnapshotAdapter` が安全拒否。
  3. **`Cataclysm: Maledictus`**（58j, `conf=20, rotLeaf=4`）**＆ `Scylla`**（123j, `conf=52, rotLeaf=3`）：Blockbench回転装飾・武器サブCube重複（`0.50–1.00`）が `Illusioner`/`Silverfish` の排他バリアント重複域と重なるため、幾何閾値のみでは分離不能（実行時可視状態／剛体装飾集約証拠が必要）。

## 残存課題・次の作業
1. `Dragon` 手続き的描画展開Provider、`Lionfish` 子パーツ走査契約（`Ignis`）、`Maledictus`/`Scylla` の剛体装飾集約・可視状態証拠。
2. **`INTEGRATION.1` 最小本番接続・正式FULL/Client CI**（未承認の間は未接続維持）。
