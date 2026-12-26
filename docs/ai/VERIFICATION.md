# 検証・診断の規約

## CI
コードHEADとGitHub Actionsのhead_shaを照合し、Forge Java17、NeoForge Java21、Windows bootstrapの結果を確認。失敗時は該当jobのerror行と前後だけ取得し、原因から最小修正。build/testの成功、JAR verificationと成果物、実機結果を区別する。public CIは移行元の証明のみ。DevのCIは初回push以後必要に応じworkflow_dispatch。

## 実機の最小手順
- 現行EF/CEのみ＋必須プラットフォーム依存で開始し、任意アドオンは後で。JARのコミット/CI runとMod版を記録。
- `-Defpi.runtimeDiagnostics=true`（統合診断。サーバー/クライアント両側、専用なら双方のlog）。これは有効化フラグではなく診断。詳細motionは `-Defpi.executionMotionDiagnostics=true`（最大240サンプル/task）。
- `-Defpi.runtimeTerrainDiagnostics=true` 地形詳細、`-Defpi.disableRuntimeTerrain=true` 新旧比較。他個別flag: `-Defpi.disableGuardBreakVisualRetarget=true`、`-Defpi.disableExecutionVisualRetarget=true`、`-Defpi.disableRuntimeContact=true`、`-Defpi.disableRuntimePairCorrection=true`。同一Mob/武器/clip/位置で比較。
- [EFPI-RUNTIME-ELIGIBILITY] 選択/理由、[EFPI-RUNTIME-TERRAIN] result/placement/rootPreview（予測のみ）、実測 EFPI MOTION START/FINISH/SUMMARY（詳細TICK）、visual retarget・CONTACT・PAIRのdraw confirmedを照合。候補採用=処刑開始ではない、plan準備=描画ではない。対象外の理由はcoverage TSV。失敗の原因を特定するまで機能追加しない。
- 追加診断: `/efpi_animation_audit @e[type=minecraft:zombie,sort=nearest,limit=1]` (OP/近距離)、private singleplayer `/efpi_preview live_original` / `live_auto` / `stop`。previewは認定ではない。詳細D/FINAL.1-TEST-PLAN.md。

## 回帰マトリクス
1. Zombie/Skeleton、長身Enderman型、Vex、Iron Golem、自動互換人型（Haunted Knight/Citadel Keeper等）、非対応骨格。基本3動作、体幹/HUD、頭身・Yaw、ダメージ、完了後操作。
2. 平地・崖・段差/階段/ハーフ・狭所・水/溶岩、native fallback、暗殺、拒否時guard維持。空中の実測と原意を区別。
3. Legendary Monsters: Possessed Paladin/Cloud Golem/Endersent/Haunted Knight、Cataclysm: Ignis/Scylla/Maledictus、Iron's Spells 'n Spellbooks 古代の騎士など。対応対象/対象外/既存パッチ優先が正しいか（全てへの対応は必須でない）。
4. WoM Antitheus、Satsujin、Herrscher、Torment、Solar、Napoleon、Ender Blaster、Dawn Day代表（Night Ritus Dagger含む）、MEA/Resurrection任意。右クリックの競合、方向、ゴーレム処刑、処刑後移動/攻撃。既存確認の9種は必要時D/GOLEM-ADDON.2。
5. 3.4.1継承：Iron Golem通常/暗殺、EF parry（NeoForge21.18.0のrepelも）、Ignis独自フェーズ、処刑中guard再発/攻撃ダメージ抑制/処刑・暗殺ダメージ保証、Resurrection競合、独自攻撃・移動・effect抑制、騎乗拘束、武器操作復帰、guard SE/音量、診断。
6. 専用サーバー＋追跡者＋一人称/三人称、異常終了（死亡/切断/ディメンション）、資産/データreload、不一致や未知のfallback。多数Mobの初回解析/キャッシュ/メモリ計測。

提出資料は必要なもののみ: latest.log、coverage TSV、短い比較動画、該当版の依存JAR（必要な根・目的を示す）。第三者JAR/モデル/アニメーションデータ、ユーザー個人ログ、認証情報はGitHubに保存しない。ユーザーの環境ファイルはローカル解析のみ。