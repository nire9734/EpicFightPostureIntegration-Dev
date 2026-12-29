# HANDOFF — EFPI 4.0.0（2026-12-29 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`84b20f2`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `88812b4`：非人型 `Spider → Spider` 成立（11/11, `FIT_OK`）＋15軸SAT OBB＆live `PartPose` キャプチャ。
  - `ee6e654`：`Vex → Vex` 成立（6/6, `FIT_OK`）・`solidCoreFrame` 正規化＆2D平面部位の回転不変対応。
  - `c44aeca`：2D平面部位のBind Pose方向整合（`computePlanarBindAlign`）・ヒンジピボット保持・退化面と法線反転の診断分離。
  - `93d0708`：`Dragon`/`Wither` 実資産取得＆評価・`fitPreservingUnmatched`・Lionfish API再利用監査。
  - `57b6060`：`Cataclysm` 3体検証・`fitPreservingUnmatched` の複数部位階層保持。
  - `1e475c5`：外れ値耐性 `solidCoreFrame`・読取専用 `ConflictTopology`・`LionfishSnapshotAdapter` 診断改善。
  - `21c1285`：端面ソケット接触判定で `Wither` 競合0。
  - `ca21875`：`Ignis` 全階層取得成立（53j, 2112v/528f）・Pass 2 残余直接頂点対応で `Wither` 全5可動関節一致（`Torso↔ribcage 0.081`）。
  - `1d89dd3`：`analyzeAggregated` 非破壊集約（Cataclysm競合 50–67%削減）。
  - `1998c8d`：`EnderDragonProceduralSnapshotProvider` 正式化・独立回転可動部位の非集約回帰テスト（`core-lab` 180/180 pass）。
  - `84b20f2`：**`ReferenceRigFitter` null `partBoxes` ガード修正・`Dragon` 退化面/運動監査・`Cataclysm` 3体×`EF BIPED` 9クリップ完走**。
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

## 今回実施した `Dragon` 精密監査・`Cataclysm` 3体×`EF BIPED` 9クリップ検証（`84b20f2`）
- **1. `Dragon` 監査**：
  - `degen=128` は **100% 元メッシュ由来**（`rawDragon=16`：左右 `wing`/`wing_tip` 各4枚の厚さ0側面quad × 8サンプル、手続き展開による新規退化面 `0`）。
  - 未一致/NESTED部位の独立運動損失を実測：`Head=59.0°`, `Mouth_Lower=29.3°`（`r0/4:head` が `NESTED_ACCESSORY` 扱いで欠落）、前脚遠位部 `Leg_Front_L2=77.2° / L3=84.0° / R2=86.2° / R3=127.5°`（受動保持で欠落）。
- **2. `Cataclysm` 3体 × `EF BIPED` 全9クリップ（`GUARD_BREAK` / `EXECUTION`×6 / `ASSASSINATION`×2）完走**（`chainSplit` 有効・`ReferenceRigFitter` null `partBoxes` ガード修正後）：
  - **`Ignis`**：`9/9 clips`, `j=63/20, extra=43, uv=593/593, bind=9.9e-16, maxConn=3.7e-7, maxInv=0, build=118.4ms`。**7/7主要部位が意味的にも正常一致**（`Chest↔upperbody 0.322`, `Arm_R/L`, `Hand_R/L`, `Thigh_R/L`）。
  - **`Maledictus`**：`9/9 clips`, `j=55/20, extra=35, uv=494/494, bind=1.0e-15, maxConn=1.1e-7, maxInv=0, build=60.0ms`。四肢は正常だが **`Chest↔head (0.381)`・`Elbow↔upper_arm` 誤対応**および **`bow↔halberd (ov=1.000)` 排他武器**が残存。
  - **`Scylla`**：`9/9 clips`, `j=121/20, extra=101, uv=806/806, bind=1.8e-15, maxConn=2.9e-7, maxInv=0, build=77.3ms`。下肢は正常だが **`Chest↔l_armor`・`Hand_R↔belt_sea_snake2`・`Arm_L↔l_sea_snake_head3` 誤対応**が残存。
- **3. 回帰**：`core-lab` **180/180 pass**。

## 残存課題・次の作業
1. `Maledictus`（`Chest↔head`）・`Scylla`（`sea_snake`/`armor` 誤対応）の**階層・次数ベースの主要体幹/四肢優先マッチング**、および `Dragon`（`head`・前脚遠位4部位）の独立運動回復。
2. `Maledictus` `bow↔halberd` 等の実行時可視状態証拠の扱い。
3. **`INTEGRATION.1` 最小本番接続・正式FULL/Client CI**（未承認の間は未接続維持）。
