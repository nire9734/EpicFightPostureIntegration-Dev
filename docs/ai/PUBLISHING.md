# Dev / 公開リポジトリの境界

- Dev main は開発コードとAI開発台帳・規約の正本。Dev専用の文書・実験・生成物は公開repoに同期しない。公開用にコード差分を選別し、公開側のREADME・既存履歴を維持する。Dev mainを公開repoへ丸ごとmerge/pushしない。
- 公開用repoのmain・3.4.1・3.5.0の全refは移行作業で変更しない。開発中はDevのみ更新。承認済みの公開時だけ、公開repoの最新refとDevコードの祖先関係・差分・JAR/CI・ライセンスを比較し、コードのみ反映。公開先の追加変更や衝突は自動上書きしない。公開main統合、タグ、CurseForge uploadは別承認。
- 公開用の既存ソース・過去履歴は維持。履歴を書き換え、プライバシーを変える、旧repoを削除することはしない。
## 初回移行の歴史記録（現行手順ではない）

- 初回移行完了: Dev 3.5.0 は公開側の固定 c14a304f51fb27754b5c981a9e0ace9b9cebe504 と同じcommit/tree。初回Actionsによる直接pushはworkflow権限不足で拒否されたが、転送済みGit objectからGitHub連携の権限でrefを作成し、全758 entries（647 blobs）のpath/mode/SHA一致を確認した。初回bootstrapワークフローは削除済み。現在は以下の復旧手順を実行する必要はない。
- 以下は初回移行時の記録。現行の開発・再移行に使用しない。旧3.5.0の復元・参照には [研究索引](RESEARCH_INDEX.md) の固定SHAを使う。

```bash
git clone --branch 3.5.0 --single-branch https://github.com/nire9734/EpicFightPostureIntegration.git EFPI-dev-import
cd EFPI-dev-import
git rev-parse HEAD
# c14a304f51fb27754b5c981a9e0ace9b9cebe504 であることを確認
git remote add dev https://github.com/nire9734/EpicFightPostureIntegration-Dev.git
git ls-remote --heads dev refs/heads/3.5.0
# 結果が空の場合のみ
git push dev c14a304f51fb27754b5c981a9e0ace9b9cebe504:refs/heads/3.5.0
```

現行の文書・コードはDev mainに統合済み。公開用への同期は上記境界に従い、別承認で実行する。
