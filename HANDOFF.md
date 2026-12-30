# HANDOFF — EFPI 4.0.0（2026-12-30 JST）
## 現在地（最小読込）
- Dev: `nire9734/EpicFightPostureIntegration-Dev`。mainは文書専用、コード `4.0.0`。**13/41（31.7%）：PREPARE.0–3・FOUNDATION.1–9正式完了。INTEGRATION.1承認済・完了保留、I2未着手。**
- 現行コードHEAD **`b6842911435082b4080937c6b0bcb6de527cba9a`**（`origin/4.0.0` 一致、正式FULL/Client CI未実行）。
  - `b684291`：[ATTACH 有限研究](docs/ai/I1_ATTACH.md)。診断用部分対応でも3体とも身体改善と従属悪化が併発。回転付き多面追従は不採用。14成立・負例維持。取付表現と伝達の部分再設計を提案、未承認。
  - `eb875a8`：[JOINT 統合変形](docs/ai/I1_JOINT.md)。6体で局所・取付面追従・Pivotを比較。補正採択0、独立Pivot4体中Ignisは評価時に条件違反。14成立維持、統合方式は不採用。
  - `eb10835`：[局所Weight・追加器官誤保護](docs/ai/I1_LOCAL_WEIGHTS.md)。固定点悪化は一律153→局所49、厳格条件では全て無変更。Scyllaは蛇18・腕装甲45。合成同型器官は可動兄弟の観測なしで8/8誤保護。14成立維持、診断限定。
  - `fd343a1`：[Pivot自動選定・共有面再構築・主肢保護](docs/ai/I1_PIVOT_REBUILD.md)。Scylla独立時の選定外6本で最大離隔.813→.259。共有時の固定点比較で63件悪化。合成主肢の誤除外8→0、実5体の割当は不変。14成立維持、診断限定。
  - `c4e3822`：[部分構造対応・共有部位・観測窓](docs/ai/I1_ORDERED_SURFACES.md)。Scylla主要6一致、別部位割当で左腕遠位Pivotのみ変更し全身最大離隔.813→.259。共有時は逆効果。観測窓依存・反復主肢誤除外あり。14成立維持、診断限定。
  - `28c560f`：[反復運動と枝の識別](docs/ai/I1_BRANCH_RESEARCH.md)。5体観測再利用、Scyllaの蛇3本18節を検出。名称ありHOLDで主要6一致を保ち蛇4→0、離隔.259→.490。診断限定。14成立・負例4保留・HTML SHA維持。
  - `e06fc4c`：[対象モデル状態別観測と比較](docs/ai/I1_TARGET_OBSERVATION.md)。Forge隔離Client 2回、5体の元setupAnim。対象名称なしのCataclysm粗対応一致4→13/18、名称あり12→12。離隔は一部悪化、単純加算不採用。14成立と負例4保留、行列HTML SHA維持。
  - `1666bee`：[R1–R5 身体構造再研究・結果と再現手順](docs/ai/I1_STRUCTURE_RESEARCH.md)。tools/preview限定、全Javaファイルをまとめてコンパイル。7×11で14成立・58保留・19再生・21934フレーム、HTML SHA一致、既存負例4保留。新4候補は既存89対応のうち最大74一致、名称・運動量・離隔単独の選択は不十分。本番採用なし。
  - `88812b4`：非人型 `Spider → Spider` 成立（11/11, `FIT_OK`）＋15軸SAT OBB＆live `PartPose` キャプチャ。
  - `ee6e654`：`Vex → Vex` 成立（6/6, `FIT_OK`）・`solidCoreFrame` 正規化＆2D平面部位の回転不変対応。
  - `c44aeca`：2D平面部位のBind Pose方向整合・ヒンジピボット保持・退化面と法線反転の診断分離。
  - `93d0708`：`Dragon`/`Wither` 実資産取得＆評価・`fitPreservingUnmatched`・Lionfish API再利用監査。
  - `57b6060`：`Cataclysm` 3体検証・`fitPreservingUnmatched` の複数部位階層保持。
  - `1e475c5`：外れ値耐性 `solidCoreFrame`・読取専用 `ConflictTopology`・`LionfishSnapshotAdapter` 診断改善。
  - `21c1285`：端面ソケット接触判定で `Wither` 競合0。
  - `ca21875`：`Ignis` 全階層取得成立・Pass 2 残余直接頂点対応で `Wither` 全5可動関節一致。
  - `1d89dd3`：`analyzeAggregated` 非破壊集約（Cataclysm競合 50–67%削減）。
  - `1998c8d`：`EnderDragonProceduralSnapshotProvider` 正式化・独立回転可動部位の非集約回帰テスト。
  - `84b20f2`：`ReferenceRigFitter` null `partBoxes` ガード・`Cataclysm` 3体×`EF BIPED` 9クリップ完走。
  - `0b11d1c`：`Dragon` 頭部/下顎回復（`32/36, nested=0, conf=0`）・7×11テクスチャ付きプレビュー拡張（19組再生可能）。
  - `c49efd4`：3.4.0読取専用参照比較・`localTransScale` 高さ比クランプ・有向 `chainSplit`（Pass 1/2）＋`Wither` 維持（`j=7/6, uv=54/54`）。
  - `bfd128f`：3.4.0 A/B/C 分離検証・コア領域正規化＆空ホルダ元Pivot保持（`Maledictus` Test B 頂点離隔 `+5.570 → +0.211`）・対称祖先整合＆AP順整合（`Dragon` `30/36`・4脚整合、`Spider` `11/11` 維持）。
  - `f30fc2f`：Cataclysm 3体 Test B（3.4.0由来）vs Test C（4.0.0自動）60fps比較プレビュー＋パーツ対応表エクスポータ追加（`Ignis` リフレクション名復元で 3/3 すべて Test B 成立）。
  - `94c82f9`：**`CataclysmABPreviewExporter` 埋め込みJSONルート閉じ括弧 `}` 欠落を修正・再生成＆実ブラウザ検証完了（コンソールエラー0・9クリップ・3モデル描画・再生時間進行確認）**。
- 最終正式FULL/Client検証済HEAD `a9bb73dc1a30bdcac7c89bbb4b87eb8138248f10`（FULL [52429320408](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320408) 全3成功、Client [52429320389](https://github.com/nire9734/EpicFightPostureIntegration-Dev/actions/runs/52429320389) 両成功・18行一致）。
- 関連文書: [5×6 交差検証マトリクス](docs/ai/CROSS_RIG_MATRIX.md) ／ [骨格方式 A/B 比較評価](docs/ai/RIG_STRATEGY_AB_COMPARISON.md) ／ [I1本番接続設計・QUALITY移管記録](docs/ai/INTEGRATION.1_CONNECTION_DESIGN.md)。3.5.0/公開repo/第三者資産/本番経路は未変更。

## 動的品質評価・全体探索・Pivot比較（`488f2aa`）
- **S1** `MotionQualityReport` は既存CPU Skinningを使い、単関節30°回転の3軸テストで、子孫・非子孫にかかるSkin Weightの理論応答と実際の頂点移動を比較する。JSONLに関節・領域・符号付きゲイン・誤差を出力。キャプチャ済みクリップを走査し、局所基底・Bind長で正規化した並進・面積/辺長・領域重心の速度差・Bindで最も近い親子領域頂点ペアの離隔増分とピークフレームを記録する。元クリップ側の計測も出力し、意図的な変形や元からの離隔は診断所見として扱う。離隔値の定義は過去の毎フレーム最近傍指標と異なる。
- **S2** `RegionGraphExperiment` は位置・形状・分岐・祖先関係・連鎖の長さから、未割当も含む一対一仮説を幅48のビーム探索で順位付けする。Cataclysm 3体×9クリップで最上位候補を試行。Test C→探索候補の最大離隔増分（block）は Ignis **0.925→0.732**、Maledictus **0.921→2.200**、Scylla **0.614→0.776**。Scyllaのchest・head・両腕とMaledictusのbodyを回復したが、装飾や蛇・弓弦への誤割当が残る。Maledictusの上位2候補のスコア差は約0.0005。Test B/Cを比較基準に維持し、探索候補は診断専用。
- **S3** Dragonでは回転応答を前後脚のメッシュで確認。後脚先端は1部位を2関節で共有し、最大Pivot差が約0.694 block。一対一部位のみ元Pivotへ戻す試験で右前足先の最大離隔 **0.733→0.406**、左前足先 **0.558→0.329**、左右後脚の最大値 **1.317/1.454** は同値。翼側の最大値はわずかに増えたため試験用に留める。Vexの両翼は基準Bind入力で頂点RMS **0.500 block** の初期変位を観測。3軸プローブは設計上の回転に追従し、実クリップの開閉方向の正否は未判定。合成試験で逆回転・欠落・漏れ・Pivotずれを識別した。
- **S4** Core Lab **182/182**、Forge `LocalRigAdmissionTest` **10/10**。キャプチャ済みIllusioner/Silverfish各2入力はいずれも `VARIANT_CONFLICT_PENDING`。7×11行列は **14成立・58保留・19組再生・21,934フレーム** を再現し、従来HTMLとSHA一致。CataclysmのTest B/C各9クリップ×3体（54組）のHTML埋め込みJSONをパースし、フレーム配列を検証。正式FULL/Client CIは未実行。
- **ローカル再現** Core LabのJava出力をclasspathに入れ、Java 17で `tools/preview/{PreviewExporter,CataclysmABPreviewExporter,RegionGraphExperiment,AuthoredPivotExperiment}.java` をUTF-8でコンパイル（`-sourcepath common/src/main/java`）。既存入力と各Exporterを使い、Java起動に `-Defpi.motionQuality=true` を追加すると出力HTMLと同階層へ `matrix_motion_quality.jsonl` / `cataclysm_motion_quality.jsonl` を生成する。Cataclysmには `-Defpi.graphExperiment=true`、行列には `-Defpi.authoredPivotPair=dragon|ender_dragon` を併用。PowerShellでは各 `-D` 引数を単一引用符で囲む。今回の出力先は `.efpi-local/preview/motion/`。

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

## 今回実施した身体分離原因特定・3.4.0参照比較・汎用修正（`c49efd4`）
- **1. 公開 `v3.4.0`（`f65b882`）読取専用クローン調査（`EFPI-Public-340-ro`, merge/cherry-pickなし）**：
  - `ConservativeHumanoidSemanticAnalyzer`＋`HumanoidSkinWeightResolver` は、主要関節（`BODY`/`HEAD`/`ARM`/`FOREARM`/`HAND`/`LEG`/`LOWER_LEG`/`FOOT`）を対応付け、装飾/武器/装甲を `nearestSemanticOwner` で直近親の意味的関節へ継承させることで3体を自然に動かしていたことを確認。
- **2. `ProbeBodySeparation` / `ProbeDragonDeform` による身体分離の確定原因**：
  - **`Cataclysm` 共通**：巨大な武器・翼により `localTransScale` が **`(4.82, 1.89, 9.70)`（`Ignis`）・`(9.88, 1.88, 9.96)`（`Maledictus`）・`(2.17, 3.33, 11.17)`（`Scylla`）** へ10–11倍に膨張。
  - **`Maledictus` 腕分離（`GAP +3.168`）**：`ef:8 (Chest)` が `head` に誤対応し、両腕・肩装甲が `head` 基準へ引き剥がされていた（クランプ後も残存＝誤対応が主因）。
  - **`Dragon` 尾・首・脚の破綻**：`BodyRegionMatcher` の `chainSplit` が **無向**（`A→B || B→A`）かつ Pass 2 で未実施だったため、`Neck5↔head / Head↔neck_4` 反転、`Tail1..10` 逆順、`Leg_Front_L2/R2↔hind_leg_tip` 交差が発生していた。
- **3. 汎用修正**：
  - `ReferenceRigFitter`：`localTransScale` のX/Z比を身長比 `ry` の **`[0.5*ry, 1.5*ry]`** にクランプ（`Ignis 2.84/1.89/2.84`, `Maledictus 2.82/1.88/2.82`, `Scylla 2.17/3.33/5.00`）。既存14組・`Wither`・`Dragon` 無影響。
  - `BodyRegionMatcher`：Pass 1/2 双方で **有向 `chainSplit`** を適用（`Dragon` の首・尾が厳密に単調順序化）。Pass 2 では平坦ルート共有兄弟（`Wither ribcage/tail`）のみ許容し、`Wither`（`j=7/6, uv=54/54`）を完全維持。
- **4. 回帰**：`core-lab` **180/180 pass**、`Wither` `j=7/6, uv=54/54, bind=2.2e-16, conn=3.7e-16, inv=0`、既存14組維持。

## 今回実施した 3.4.0 分離検証（A/B/C）・コア正規化・Dragon 4脚整合（`bfd128f`）
- **1. 3.4.0 身体領域抽出・分離検証（A/B/C、`Probe340ExtractAndABC`・ローカル限定）**：
  - **Test A（3.4.0割当＋3.4.0運動伝達）**：`HumanoidArmatureFactory` 等が実行時 Epic Fight `Armature`/`Animator` に依存するため Core Lab 単体では実行不可（事実として記録）。
  - **Test B（3.4.0由来 `SOURCE` 対応 → 4.0.0 `ReferenceRigFitter`、診断専用）** vs **Test C（4.0.0自動解析 → 4.0.0）** を回転不変の **最近傍頂点間離隔（`closestVertDist`）** で全9 Bipedクリップ評価。
    - `Ignis`：名前無し階層（`r0/0/...`）のため 3.4.0 `ConservativeHumanoidSemanticAnalyzer` は `Major humanoid nodes are missing, duplicated, or ambiguous` で安全拒否（Test C のみ）。
    - `Maledictus`（3.4.0 `ACCEPTED`, direct=6/follow=42）：修正前は Test B でも **`maxVertGap=+5.570`**（`>0.15: 6`）が発生。原因調査（`ProbeMaledictusExplode`）で **`tgtAllBox`（`x=[-5.01, 4.99]`, 武器込み）と空ホルダ関節 `left/right_shoulder`（`faces=0`, `tb==null`）のフォールバックが `ef:11` を `X=+3.70` へ飛ばし、3.71ブロックのテコ腕を作っていた** と確定。
    - `Scylla`（3.4.0 `ACCEPTED`, direct=6/follow=106）：Test B は **`maxVertGap=+0.096`（`>0.15: 0`）・`uv=810/810`・`inv=0`** で身体分離ゼロ。**対応付けが正しければ 4.0.0 リターゲティング基盤自体は破綻なく動作する** ことを確認。
- **2. 汎用修正（Mob ID・関節名・対応表・閾値緩和なし）**：
  - `ReferenceRigFitter.java`：暫定の高さ比 `localTransScale` クランプを廃止し、一致領域のみからなる **`srcCoreBox`/`tgtCoreBox`** 正規化へ置換。さらに `tb == null`（空ホルダ関節）時は `tgtAllBox` 外挿をやめ **対象関節自身の `modelBind` ピボット** を使用。
    - 結果：**`Maledictus` Test B `trans=(0.83,1.08,1.16)`, `maxVertGap=+5.570 → +0.211`（約26分の1）**、Test C `+5.283 → +0.457`（約11.5分の1）。**`Scylla` Test B `trans=(0.90,0.88,1.03)`, `maxVertGap=+0.096`（`>0.15: 0`）**、Test C `+0.255 → +0.154`（`>0.15: 1`）。
  - `BodyRegionMatcher.java` & `tools/preview/PreviewExporter.java`：
    - 対称な親子チェーン整合性（`srcAnc <=> tgtAnc`, 非ハブ対象チェーンの分断禁止、`tgtHubs` = 非空子部分木≥3）を Pass 1/2 双方に追加。
    - 同側の前後複数肢に対して非平面部位のみを対象とした **前後（AP）Z順ソフトペナルティ（`+0.25`）** を導入。
    - 結果：**`Dragon → EnderDragon` が `30/36` 一致**（翼4/4・首5/5・尾9/9・頭/顎2/2・前脚6/6・後脚4/4。前後脚の混線・入れ替えを解消）。
- **3. 回帰検証・プレビュー更新**：
  - `core-lab`：**180/180 pass**（`py -3 tools/dev.py core --offline --daemon`）。
  - `.efpi-local/preview/index.html`（7×11 テクスチャ付き60fps）：**90.41 MB, `okPairs=14`, `held=58`, 19組ライブ再生, `21,934` frames, `47.33s`**。`Spider → Spider`（`11/11`, `jB=11 uv=66/66`）・`Vex → Vex`（`jB=17 uv=59/59`）・`Wither → Wither`（`jB=7 uv=54/54`）完全維持。

## 今回追加した Cataclysm 3体 Test B vs Test C 比較プレビュー（`f30fc2f`）
- **ツール**: `tools/preview/CataclysmABPreviewExporter.java`（ローカル限定・診断専用。`BodyRegionMatcher` / `ReferenceRigFitter` / 本番経路は未変更）。
- **`Ignis` の 3.4.0 取得経路確認**:
  - 3.4.0 の `LionfishSourceRigAdapter.reflectedPartNames(model)` は `boxName` が空の場合に `AdvancedModelBox` フィールド名をリフレクションで補完していた一方、4.0.0 の `LionfishSnapshotAdapter` は `p.boxName` のみを記録していたため `cataclysm_ignis.efpireplay` の全53関節名が空になっていた。
  - ローカル診断時のみ `Ignis_Model` の53フィールド名（`upperbody`/`head`/`left_arm`/`right_arm`/`left_hand`/`right_hand`/`right_thighplate`/`left_thighplate` 等）を復元し、**`Ignis` も Test B（`matches=6`）が成立**。
- **生成物（すべて `.efpi-local/preview/`・gitignore対象）**:
  - 比較プレビュー: `.efpi-local/preview/cataclysm_test_b_vs_c.html`（**124.95 MB**, `EF Source | Test B | Test C`, 全9 EF BIPED クリップ・60fps・テクスチャ・Bind Pose・Armature・Wire・Y=0地面）。
  - パーツ対応表: `.efpi-local/preview/cataclysm_340_vs_400_mapping.json` / `.efpi-local/preview/cataclysm_340_vs_400_mapping.md`。
  - 既存プレビュー `.efpi-local/preview/index.html` は未変更で維持。
- **Test B / C 成立状況**: `Ignis`（`B=OK 6`, `C=OK 6, j=64, uv=589/589`）・`Maledictus`（`B=OK 6`, `C=OK 10, j=58, uv=494/494`）・`Scylla`（`B=OK 6`, `C=OK 10, j=122, uv=810/810`）。

## 残存課題・次の作業
1. I1_ATTACHを先に読む。ATTACH.1〜6は終了。同種の局所探索追加は停止。取得・Replayを維持し、取付拘束と元の独立運動を分ける中間表現、部位局所の検証契約を次の設計判断にする。
2. DragonはPivot・共有重み・元局所軸の単独変更を比較済み。一律補正は不採用。次は後脚の面分割と運動欠落、Vexは共通ID不足と翼の位相を調べる。
3. 正規化軌跡比較は実装済み。動的貫通と既知実クリップの自動判定は未確定。正式進捗13/41、I1正式完了保留、本番Patch/Renderer未承認。
