# DESIGN.6a–6e — 資産探索・共通rig・EF/CE実割当（承認済み）
## 6a 資産索引
- 実登録されたEF animation/accessor/Armature、CEの登録済み通常処刑・背後暗殺pairとresolver、EFPI所有、他Mod（Dawn Day/Resurrection等）・データパック。全ての提供元を同じ候補機構で扱い、必須Modは増やさない。runtimeで任意JAR検索や未知private callbackを実行しない。登録されているだけで再利用可能とは限らない。
- guardは宣言・既存NEUTRALIZE割当等の根拠で、通常/背後は個別CE登録・契約で役割を決める。名前やクラスのみで推定しない。実native resolverで観測したtypeは存在・当該native選択の証拠で、他Mobへの転用許可ではない。
- record: providerと登録ID/identity、種類、source rig fingerprint、clip content digest、実行者/被実行者の各accessor、実行条件（武器/対象/カテゴリ）、offset、rotationOffset/yaw、totalTick/animation timing、death map、events/damage/音/FX、再利用契約・不明点。未知候補も診断inventoryに残すが実行枠には昇格しない。
- exact rig群を整理、各動作ごとの索引を用意。reloadごとに完成generationを原子的に公開。第三者資産本体のrepo保存や再配布なし。

## 6b 探索/順位
既存確立済みnative専用選択を優先・保護。新規自動経路ではexact rig→DESIGN.2の適合度→安定ID、同一rigでもclipごとに検証。failの作用範囲がrigかclipかprovider契約かを区別し、次候補を試す。動作ごとにsource rigが異なってよい。実処刑時はCEが選んだ武器/種類/提供元を維持し、類似順位だけで無関係なpairを置換しない。Iron Golemは専用資産、BIPED-only retarget、auto selectionの3条件で比較する。専用資産削除は別途承認。

## 6c 共通rig決定
- 3動作の候補を独立探索、3a/bの仮想関節要求を統合し、同一target rig/meshを構築。矛盾があれば組合せを戻り別候補。個々の変換成功のみでadmitしない。
- 最終rig上で3動作のclip・mesh・契約を再検証し最低1候補ずつ成立すること。追加武器候補は公開前に共通rigを再検証できる場合のみ拡張。公開後・実行中に武器でrig変更しない。
- 有限かつ決定的な探索順序、budget、失敗理由。制限超過はpending。serverが認可したcompatibility definitionにはrig/mesh evidence、各動作の検証済み候補、契約、世代を含める。基本admissionとruntimeの武器/地形/状態を分ける。

## 6d EFガードブレイクの実接続
- EFのNEUTRALIZE状態・割当・実animator identityを使用。getHitAnimation(NEUTRALIZE)等の実APIで新規所有patchのみ接続し、他stun/既存専用patchを変更しない。CE isTargetGuardBreakの実判定を両版で確認し、実際の登録accessor/object同一性または検証済み同一実体aliasだけで認証。同名だけでは認証しない。
- source clipのroot/timing/link/speedとnative state制御を尊重。変換poseを実再生clockに接続。既存parry上書き対策、watchdog、解除、再ガードブレイク防止、体幹0固定化防止を維持。clip長で任意の拘束時間を追加しない。選択/割当/実start/playing/finish/drawを別ログ。

## 6e CE通常処刑・背後暗殺の実接続
- CE実resolver（武器/対象/provider）で選ばれた種類を入口とする。元pairの実行者clip、処刑/暗殺区別、方向/offset、総tick、死亡資産map、処刑taskとイベント/damage/音/FXを維持。別Mob資産の転用はこの契約が成立する場合のみ。既存専用Mob、外部patch、強制処刑を保護。
- C優先: CE native Type/taskを維持しMob側poseだけ変換、実再生と変換描画の紐付け。これではarmature/特定accessor/死亡map等の契約が成立しない場合だけB: 独立した派生登録clip/Typeを安全に生成し実際のnative選択・再生に接続する。元資産/Type/registryを破壊的に変更しない。派生時のmetadata/event/クラス契約とregistry lifetimeをPREPARE以降で実確認。安全に成立しない候補は除外、独自時計や擬似taskは不可。
- CE isTargetSupported等の人型Armature必須箇所を調査。EFPI所有で検証済み汎用definitionに限定して入口と後続cast/joint/placement/Type/死亡の呼出しを接続。無条件gate bypass・不明callbackの再構成禁止。
- 既存位置/地形/移動距離・方向・実状態のgateは実行前に維持し、発動失敗時の解除・guard継続等も従来契約を守る。イベント/ダメージ確定はnative taskの証拠でexactly once、client表示から発生させない。
- 実Type resolved→prepared→requested→native task confirmed→actual clip started/playing→finished/interrupted→released と draw/commit を別々に認証。開始link、途中追跡、同名別accessor、死亡/中断も検証する。
