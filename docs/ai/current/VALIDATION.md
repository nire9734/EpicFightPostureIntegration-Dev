# 検証・実機・プレビューの使い分け

[現行仕様の目次](ARCHITECTURE.md) ｜ [開発状況](../../../HANDOFF.md)

確認基準: 旧 `base-3.4.1` の固定実装 / [4854484](https://github.com/nire9734/EpicFightPostureIntegration-Dev/commit/4854484fc1e9ddcd1b33d881f8b1b6b399f2cb60)。現行コードを要約。リンク先は固定ソースであり変更時は最新版を確認する。

## 検証レベル

| レベル | 目的 | 証明しないこと |
| --- | --- | --- |
| 静的ソース監査 | コードの存在、呼出し、拒否、契約 | 実機で常に到達すること |
| 限定単体・合成テスト | 判定、安全性、数値、失敗ケース | 全MODの対応品質 |
| 実資産Capture/Replay | 実登録Clip・実Mesh/ArmatureとCPU結果の比較 | 実戦入力・CE Task・当たり判定・ネットワーク |
| ブラウザプレビュー | 自然さ・破綻・UV・骨格の目視確認 | ゲーム内の再生許可、GPU一致 |
| Forge/NeoForge実Client | 登録・Patch・描画・実機動作 | 他loader、専用server、すべての条件 |
| 専用server・実戦 | 本物の3動作の条件・同期・Part/ダメージ・解除 | 未観測のMODや状態 |
| 固定HEAD正式CI | 両loaderのビルド・テスト・成果物 | 目視品質や未テストの実機条件 |

## 現行の再現入口

[BASE_341](../BASE_341.md) が固定依存、Windows実Client取得、Replayの再現手順、対象10体の表と既存数値を管理する。旧4.0.0のtools/dev.pyやcore-labを現行の必須コマンドと誤認しない。

コードworktreeのルートで（Windows例）:

```powershell
py -3 -m unittest discover -s tools/base -v
powershell -File tools/base/run_forge.ps1 -Mods '<local mods folder>'
py -3 tools/base/replay.py '.efpi-local/<run>/capture' '.efpi-local/<run>/preview'
Start-Process (Resolve-Path '.efpi-local/<run>/preview/index.html')
```

第三者資産・生データ・テクスチャ・HTMLはローカル専用。普段遊ぶワールドへ診断を直接導入せず、隔離環境で実行する。AIのブラウザ目視は必須にしない。ユーザー確認と数値診断を使い分け、必要なときだけ画像・時刻・比較条件を記録する。

### 何を比較するか

Bindの形状/UV、身体領域の割当、Pivot/軸、頂点間離隔、面積・辺・法線、運動欠落、Root移動、接地、独立部位の動き。割当と変形伝達は個別に変更して原因を切り分ける。元のAABB重複・診断交差候補をそのまま実際の貫通や認識誤りとしない。

### 回帰と正式検証

既存3.4.1対応、既存安全拒否、外部Patch保護、通常AI、Posture、CE動作、位置・方向、装備、同期、ダメージ、終了・異常ケースを維持。Guard/Execution/Assassinationの実行時条件は独立して検証。何を観測したか、固定SHA、依存版、各loader、テスト数、CI run ID、未実行項目を記録。正式FULL/Client CIのskipを成功としない。現行CIの実workflowと各loaderのGradle設定を対象HEADで確認する。

BASEの実測・未確認一覧は [BASE_341](../BASE_341.md)、Multipartは [MULTIPART](../MULTIPART.md)、現在の結果は [HANDOFF](../../../HANDOFF.md)。旧研究固有の検証は [旧4.0.0 VERIFICATION](../VERIFICATION.md) に保全。旧検証件数を新規工程の合格実績に転記しない。
