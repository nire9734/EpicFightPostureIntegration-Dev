# RUNTIME.6b/c — 症状・原因候補の有限調査（2026-12-26 JST）

固定コード: ffa49511500f95b11407be41739e1e23d01fe2d9, CI 51942614305 success. 調査のみ。実装・CI追加なし。Forge実機観測、NeoForge未検証。

## 定量根拠
- 手元の5ログ（105108,110610,112910,113853,114626）の Endersent / epicfight_dd:biped/execution/light_greatsword_execute 14 taskをSTART/TICK/FINISH/SUMMARYで照合。全14 taskの開始時、対象方向（atan2(executorX-victimX,victimZ-executorZ)）とserver patchYaw差は最大0.000006度、bodyYaw差最大97.57度、entityYaw差最大90.14度（Endersent限定母数）。開始actor Y差0が12件、+1が2件。victim非接地は各131/131、計1834/1834。client世界支持高・描画model matrix方位は未計測。
- START/FINISH含む観測のexecutor最大水平変位は13/14件が概ね2.486–2.4994、例外114626 20:45:45 taskは7.538（SUMMARYの131 TICKだけでは7.484）。同taskのfinish相対距離7.344、同ログ2回目3.815、両開始約2.051。同じ相対開始配置・patchYaw38.658463、同一clip; 両task全131 TICKで水平速度0とY=-60を観測。executor onGroundは例外全131/131 true、2回目4/131 true、他12件も非接地110–131/131。地面/衝突/移動処理の分岐候補だが相関のみ。ユーザーは無操作・スライド、浮き改善なしを報告。1回目を異常例として扱うが正確な画面同期は未確定。全13/14通常近似も正しさの証明ではない。
- 最新実機ではserver actor/victim proof成立、Thigh_L/R draw確認、GROUND_GATE、guard bind floor=-.1786、RATIO_LIMIT（Torso9.06、Hand/Elbow8.73、Leg/Knee4.59等）。pair actor draw/matched logなし。NATIVE_SCOPE。raw logやゲーム資産は保存しない。

## 原因候補と確認度
S1/S2 浮き: GuardBreakVisualPlan:57–90/ClientGuardBreakRetarget:294–316は局所並進のみ、ratio[.5,2]、.05合計、Root・回転・scale保持。HumanoidArmatureFactory:79–97/129–155はcanonical軸保持、対象pivotへ差替え。形状・root/pelvis/supportの整合性不足が有力。ratioは骨格区間比（whole-body比ではない、source helper pivotが短い可能性も確認対象）。ClientRuntimeContact:36–43/88–101のonGround gate拒否は実測。:68–75 bind origin検査はguardで拒否、処刑では未到達/同条件なら追加拒否候補。RuntimeSupportCorrection:42–65はpaired限度.035、下降禁止。現行補正は大きな浮きを直せないと確定、実際の描画浮きの全原因は未確定。source候補0は分析失敗・候補無し等を区別していない。
S3 方向: server初期patchYawは14/14正しい。body/entityとの差はcamera分離等で正常にも生じうる。ExecutionPlayerHeading:15–44はnative自動disableModelYRot(false)のみ抑制、explicit sync/camera/rotation/packetsはnative。clientのmodel matrix yaw、補間、最終root回転、rendererが何を参照したか対照が必要。ExecutionYawProtection:27–44はvictim CE標準およびown clipのみ、Dawn Day外部victimが対象外でbody yawも変動; playerそのものの誤方向の証拠ではない。
S4/S6 スライド/ペアずれ: horizontal velocity 0は観測点のみ、直接Entity.move/position update/プレイヤー位置packet等やtick間velocityを排除しない。RUNTIME.6.md/TERRAIN.3-YAW.mdの既存バイナリ監査（当時のEF版）によればCEは初期位置・方位設定、EF MODEL_COORDとAttackAnimation TRACE_TARGET_DISTANCEがルート/ターゲット追従・状態・地形の影響を受ける。1回だけgroundedかつ変位大、関連分岐を優先。現在版・Dawn Day clip property/実際の移動writer未確定。6aはrender/proofのみで位置を変更しない; 原因と断定不可。ClientPairVisualCorrection:70–165は同tick/partial・単一collider・phase・digest等の厳格gate、RuntimePairCorrection最大.025水平末端関節補正、actor位置は変更しない。actor snapshot失敗点は未確定; 実座標ペアずれの修理能力なし。
S5/S7 段差/地形: RuntimeTerrainPlacement:45–58/113–119はCE built-in type identity・両者grounded・level tolerance .1。ExecutionRange:173–180 built-in identity限定。Dawn Dayはscope外（NATIVE_SCOPE）、6はpre-start placementのみ、動的支持を再評価しない。固定Yで段差上に空間という症状と整合。Yを個別に書換えるだけでは同期ペア/意図的な空中動作を壊す。外部type契約と実経路支持を分離。

## 次
6b: 既存実機ログだけではwriterを帰属できない。実使用EF/CE/Dawn Dayのclip property・move coordinate getter/setter・world move/position packet・client/server model frameを限定確認。必要時まとめた診断で正常/異常の同一tick移動起源を捕捉し、追従・衝突分岐への限定修正。cameraを固定せず、root/回転全消去・位置強制固定・速度一律停止はしない。
6c: guardを維持し、処刑用に意味のある骨格区間・Root/pelvis原点とモデル/世界座標を分離。元クリップの支持期間・支持部位（背/尻/足）と実メッシュ距離を検証して、意図的な浮遊を保存しつつ signed補正、地面貫通・相手との接触・回転/遷移を検査。単純上限緩和・onGround削除は不可。
6d: 外部ペアの実際の登録type/anchor/geometry・初期および動作中の支持条件を明文化し、標準人型/大型/段差で対照検証。ユーザーへの再試験はまとめて最小回数。全症状の修復未承認、公開repo変更なし。

## 追加実機根拠（21:01、latest(20261226-120303).log + 2枚のスクリーンショット）
- ガードブレイク21:01:40–41、通常処刑21:01:52–58、同一Endersent entityId=1、平面。画像21:01:45は処刑前のguard提示、足・脚の地面からの離隔、片腕先端の地面侵入をユーザー報告（画像上も足の離隔確認、侵入量は未計測）。画像21:01:57は処刑中の全身の明瞭な浮き。撮影時刻とログは整合、厳密な部分tick相関は未確定。以前の「guardは問題なし」を訂正。guard clip guard_break1、Thigh_L/R draw confirmed ratio1.9994/1.9996、他の主要区間はRATIO_LIMIT、source候補5、対象bind floor=-.178600654 top=6で接地拒否。処刑もactorProof成立、Thigh_L/R draw、GROUND_GATE、NATIVE_SCOPE。上下全体移動だけでは足の離隔と腕侵入を同時解消できない可能性が高く、6cの骨格/複数支持領域/地面貫通解決をguardにも拡張。ただし原作者姿勢の意図を保存し、正常なguardの既存動作・時間・ダメージは変更しない。
- 今回の開始方向ずれユーザー再現（スクリーンショット21:01:57は処刑中で開始フレームではない）。task 2038、START offset0のserver patchYaw=38.658463（対象方位と一致）、entityYaw/bodyYaw=-15.283241。最初のTICK offset1にはpatchYaw=-14.637466（差-53.295929°）、entityYaw=-14.583652、bodyYaw=-15.283241、turnLocked=true。以後offset131 FINISHまで同じpatchYaw、最初のclient ROOT sample time=.061 entityYaw/bodyYaw=-14.637466。開始直後のEF patch yaw上書きを初めて実測。client model matrix実方位とwriter（EFの明示回転、同期packet、自動解放その他）は未確定。6bは最初のtick/同期処理を優先、無条件固定禁止。executorMaxHorizontal=2.4994、victim非接地131/131、executor非接地100/131。過去14件の方向開始計算結果を否定しない。追加を含む15件のvictim非接地1965/1965、14/15は最大変位約2.5、1件のみ大スライド。ログ・画像本体をrepoへ保存しない。
