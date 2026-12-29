# 发布模组

## 首次设置

1. 在 Modrinth 控制面板创建 Minecraft 模组项目，建议将网址短名设为 `blockspaceprogram`。填写许可证和源码链接，上传仓库自带的 256×256 图标。PolyForm Perimeter 1.0.1 不在 SPDX 列表中，许可证按自定义许可证填写 `LicenseRef-PolyForm-Perimeter-1.0.1`，链接指向仓库的 `LICENSE`。 [Modrinth 项目控制面板](https://modrinth.com/dashboard/projects) · [项目图标](../src/main/resources/blockspaceprogram.png)

   - Modrinth 和 CurseForge 的 Summary 填写 `Build rockets from blocks, recover and reuse boosters, assemble space stations in orbit, and fly to the Moon, Rime and Cinder.`
   - 将 `docs/modrinth/` 下的截图上传到 Gallery，将 `launch.webp` 设为 Featured。
   - 将 `docs/modrinth.md` 的英中正文粘贴到 Modrinth 项目描述。预览时检查出舱、一级回收和霜棱三张图及「简体中文」折叠。CurseForge 可用精简的英文版并链接中文 Wiki。 [项目正文](modrinth.md)
2. 从 Modrinth 项目设置复制项目 ID，将它写入 `gradle.properties` 的 `modrinth_project_id`。
3. 由有权上传该项目版本的账号创建 Modrinth 访问令牌，授予创建版本的权限 `VERSION_CREATE`，并确保它能读取该项目的版本。在 GitHub 仓库的 **Settings → Secrets and variables → Actions** 中保存为仓库 secret `MODRINTH_TOKEN`。 [Modrinth 访问令牌](https://modrinth.com/settings/pats) · [版本上传 API](https://docs.modrinth.com/api/operations/createversion/)
4. 核对 `gradle.properties` 的 `curseforge_project_id`。由有权上传文件的 CurseForge 作者账号创建上传令牌，在同一处保存为仓库 secret `CURSEFORGE_TOKEN`。 [CurseForge 项目](https://www.curseforge.com/minecraft/mc-mods/blockspaceprogram) · [上传 API](https://support.curseforge.com/support/solutions/articles/9000197321-curseforge-upload-api)

## 每个版本

升级 Sable 时核对许可及[随包声明和源码链接](../licenses/Sable-NOTICES.txt)，同步更新 `gradle.properties` 的 `sable_version`、`build.gradle` 的官方 SHA-512 和发布工作流里的 Modrinth 版本 ID。构建时 `checkBundledSable` 校验成品 JAR。

1. 更新 `gradle.properties` 的 `mod_version` 和 `release_type`。发布类型可以是 `alpha`、`beta` 或 `release`。首发为 `0.1.0` alpha。
2. 在 `CHANGELOG.md` 添加标题形如 `## 0.1.0` 的小节。先写英文，再写简体中文。工作流提取该标题下直到下一个二级标题之前的内容。
3. 合并发布改动并确认该提交通过构建。维护者在最新 `main` 的发布提交上打标签并推送。首发示例见下方。

```sh
git switch main
git pull --ff-only
git tag -a v0.1.0 -m "BlockSpaceProgram 0.1.0 alpha"
git push origin refs/tags/v0.1.0
```

推送 `v<版本>` 标签触发 GitHub Actions 的 **Release** 工作流。标签必须等于 `v` 加 `mod_version`。工作流运行 `./gradlew build`，把同一个 JAR 附到 GitHub Release 草稿，并分别上传到 Modrinth 和 CurseForge。Modrinth 上传成功后，工作流公开 GitHub Release。GitHub 将 alpha 和 beta 标为预发行版。CurseForge 接收文件后可能还需要审核。

如果发布中断，先查看 Actions 日志和各平台版本。重新运行相同标签的工作流时，会用记录的版本 ID 或 JAR 哈希核对 Modrinth 版本，并跳过已记录文件 ID 的 CurseForge 上传。如果 CurseForge 上传超时或返回了文件 ID 但记录失败，先在作者后台核对该文件，再决定是否重试。

## 发布后核对

- 发布工作流只上传版本。玩法或安装步骤变化时，另行更新两站的短简介与正文，核对图片和链接。
- 三个平台各有一个对应版本。首版需要将 Modrinth 项目送审，页面通过审核后再核对公开下载。
- 更新说明都来自同一个 `CHANGELOG.md` 小节，发布类型与 `release_type` 对应。
- 从各平台下载 JAR，确认 SHA-256 一致。在 Windows 上用 `Get-FileHash -Algorithm SHA256 <文件路径>`，在 Linux 上用 `sha256sum <文件路径>`。
- Modrinth 版本显示 Minecraft 1.21.1 和 NeoForge。Sable 2.0.6 标为内置（`embedded`）。可选依赖为 CC:Tweaked、Exotic Worlds 1.4.6+mc1.21.1 和 Patchouli。
- CurseForge 文件将 Sable 标为内置（`embeddedLibrary`），可选依赖中列有 Patchouli（`patchouli`）。 [Patchouli 项目](https://www.curseforge.com/minecraft/mc-mods/patchouli)
- 用 Modrinth 下载的 JAR 启动 Minecraft 1.21.1、NeoForge 21.1.267 专用服和客户端。两端只装本模组。确认模组列表显示图标和 Sable 2.0.6。用装配台保存蓝图，从发射台起飞，到母星海拔 6 km 后进入轨道层。
