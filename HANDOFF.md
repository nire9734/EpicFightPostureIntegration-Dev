# HANDOFF — EFPI 3.4.1基準

- 開発コードはDev `base-3.4.1` の `8d9543656d2eeb6e550a06cdffa7b288c15efb57`。固定基点は公開3.4.1 `e45ab97f302014ed0befeac5654a4663c9977b82`。新リリース版は未定。
- 4.0.0研究はATTACH.1〜6を受理し終了。コード `b6842911435082b4080937c6b0bcb6de527cba9a`、文書 `a6d6dcd`、旧進捗13/41を固定。[研究終了時のHANDOFF](https://github.com/nire9734/EpicFightPostureIntegration-Dev/blob/a6d6dcdfb0ed6befaefc0ed31ec430498ce6e272/HANDOFF.md)
- [BASE_341](docs/ai/BASE_341.md) に3.4.1の処理フロー、起動手順、10体の対応表、評価境界、後続計画を記録。生キャプチャ・テクスチャとプレビューはコードworktree内の `.efpi-local` に保存。
- Forgeでは10体を実観測。9体の実PatchとMesh、27クリップを取得。うちSpider・Ignis・Maledictus・Scyllaの暗殺4件は診断用。Netherite Monstrosityは拡張人型として準備・type登録済みで、実体factoryの `STRUCTURAL_MULTIPART` によりPatchが付かない。
- 旧比較画面に合わせ、プレビューを左Bind・中央再生・右元Rendererの3面に更新。カメラ・倍率・地面は共通。10体・27クリップのデータを維持し、Chromeで3面描画、再生進行、Netheriteの元Renderer表示を確認。
- 6,975フレームのCPU ReplayでEF CPU draw最大差 `7.73e-7` block、UV差0。Chromeでテクスチャ、Clip選択、再生時間進行、Bind、Netheriteの元Renderer表示を例外なしで確認。
- 公開基点と比較し、`common`・Forge・NeoForgeの本番コードおよびビルド設定は同一。両loaderでコンパイルと限定JUnit各20件、独立Replay Lab 2件を確認。FULL CI、NeoForge Capture、専用サーバー、実戦ブレンド・同期、GPU描画は対象外。
- 後続の優先はDETECTとRETARGET。multipart安全条件の検証と、Coral GolemでPivot／局所軸／Weightを分けた比較から進める。正式実装は別判断。
