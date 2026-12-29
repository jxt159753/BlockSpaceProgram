# BlockSpaceProgram

第一次造船可以从安装和第一枚火箭读起。 [玩家 Wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki)

BlockSpaceProgram 是 [BlockSpaceProgram 整合包](https://github.com/jxt159753/BlockSpaceProgram-Modpack)的自制模组。整合包受《坎巴拉太空计划》启发，让玩家用方块和成品零件组装飞船，并在天体附近的飞行模拟与轨道传播之间切换。工业、物理、任务和地形交给整合包里的现有模组，本模组提供飞船装配与飞行、轨道层、再入和天空渲染。 [项目路线图](https://github.com/jxt159753/BlockSpaceProgram/issues/24) · [整合包仓库](https://github.com/jxt159753/BlockSpaceProgram-Modpack)

近地飞行使用 Sable 解算整船刚体。玩家可从发射台登船，手动驾驶或切换内置飞控。安装 CC:Tweaked 后，地面电脑可以通过飞控终端驾驶无人飞船。飞船与机械动力（Create）机构共用 Sable 的碰撞层，原型中的活塞平台曾将测试刚体托高 8 格。 [飞船驾驶](docs/flight.md) · [CC:Tweaked 飞控外设](docs/flight-computercraft.md) · [飞行物理决策记录](experiments/physics-drop/README.md) · [维度交接复测](docs/evidence/issue-326/README.md) · [一级回收蓝图与试飞记录](docs/evidence/issue-665/README.md)

用燃烧室和喷管段拼装发动机，或在工作台制作带独立模型的大型发动机。同一个零件可以容纳多台发动机，每台在自己的喷口位置施力。发动机档位、成品模板、方块的零件属性和座椅标签都可通过数据包配置。 [发动机](docs/engines.md) · [零件属性数据包](docs/part-properties.md)

地面燃料罐可用燃料桶装取燃料，也能接入 Create 的流体管道。数据包可将其他模组的流体映射为飞船燃料。 [燃料流体与地面燃料罐](docs/fuel.md)

整合包可以用 KubeJS 订阅入轨、着陆、分级分离和影响球变更事件。 [KubeJS 飞行事件](docs/flight-kubejs.md)

在世界中用方块搭船体，再在装配台载入蓝图、接合零件并查看每级 Δv。发射台可按蓝图和备好的船体方块、零件生成飞船。服务器可以按玩家或 FTB Teams 队伍设置设施等级和制造上限。 [装配与发射](docs/vab.md) · [零件数据与碰撞格](docs/engines.md#零件数据与碰撞格) · [设施等级与上限](docs/facility.md)

在船体切面放置轴承或铰链可划分活动段。装配预览标出转轴、关节编号和活动段。 [船体关节](docs/joints.md)

母星绕恒星公转，卫星绕母星公转。新存档可以选择卫星间距和轨道形状。整合包可以用数据包定义天体，天空和轨道地图随存档中的天体位置推进。 [天体与新存档](docs/orbit.md#天体与新存档) · [天体数据包](docs/celestial-bodies.md) · [生成原型复测](experiments/star-system/README.md)

安装 Exotic Worlds 后，可用母星预设创建东西无缝环绕的新存档。 [Exotic Worlds 联动](docs/exotic-worlds.md)

服务器管理员可以开启只读网页，让玩家从浏览器查看轨道、飞船和已提交的机动节点。 [网页轨道预览](docs/web-orbit-preview.md)

## 安装

使用 Minecraft Java 版 1.21.1 和 NeoForge 21.1.267 或更新的 21.1.x 版本。在 Modrinth 项目页下载 JAR，放入客户端与专用服的 `mods/` 目录。 [Modrinth 项目页](https://modrinth.com/mod/blockspaceprogram)

本分支构建的 JAR 已内置 Sable 2.0.6，客户端和专用服都无需另装。升级到内置版时，请移走 `mods/` 中单独安装的 Sable，避免版本冲突。0.5.0 首发版及更早版本请按对应的[发布说明](https://github.com/jxt159753/BlockSpaceProgram/releases)安装依赖。

Patchouli 提供中英文[游戏内新手手册](wiki/安装.md#游戏内新手手册)。从首页可直接打开「第一枚火箭」「方块与物品图鉴」和「卡在哪一步？」。可选的 Applied Energistics 2（AE2）能给喷气背包充电，也能通过 ME 线缆给[地面供电口](docs/flight.md#地面充电)供电。CC:Tweaked 提供飞控终端脚本接口，FTB Teams 提供队伍设施等级，Iris 提供客户端光影兼容。客户端可加装 Distant Horizons 3.3.3，升空时远景逐渐融入星球球面。 [安装与依赖](docs/modrinth.md) · [Sable 2.0.6](https://modrinth.com/mod/sable/version/fg9dTRz9) · [Distant Horizons 联动](docs/sky.md#distant-horizons) · [优化模组兼容性实测](docs/evidence/issue-478/README.md)

使用游戏内命令和维护发布时可查阅相应文档。 [命令与权限](docs/commands.md) · [发布清单](docs/release.md) · [0.5.0 机构、一级复用与空间站联飞记录](docs/evidence/issue-668/README.md)

## 构建

安装 64 位 JDK 21，然后在项目根目录执行以下命令。首次构建会下载 Gradle、NeoForge、Minecraft、Sable、AE2 API、CC:Tweaked、FTB Teams、Exotic Worlds 和 Distant Horizons API 等依赖。Gradle 自动加载 Sable，无需复制到 `runs/`。

```sh
./gradlew build
```

Windows PowerShell 使用 `.\gradlew.bat build`。JAR 位于 `build/libs/`，可放入 Minecraft 1.21.1 实例的 `mods/` 目录。实例需使用 NeoForge 21.1.267 或同系列更新版本。每次推送后也可从对应的 Actions 运行下载 `blockspaceprogram-jar` 构建产物。

## 同步主分支到 0.5.0

在干净且与远端一致的 `dev/0.5.0` 上运行 `bash .github/scripts/sync-0.5.0.sh`。需要 Git、Bash、Python 3、JDK 21、Node.js 和该开发分支的推送权限。脚本只把 `origin/main` 合入 `dev/0.5.0`。已经包含主分支时直接退出。合并后检查 Wiki、Gradle 构建和网页轨道测试，再复查两条远端分支，通过后提交并推送。

遇到冲突或检查失败时，脚本保留现场并停止推送。用 `git status` 检查，修复后重新执行脚本中的三项验证，确认远端未变再提交和推送。也可用 `git merge --abort` 取消本次合并。推送被拒绝时先检查远端的新提交。

## 开发运行

动手前先读项目要求，再按改动范围查阅相关架构文档。 [项目要求](AGENTS.md) · [飞船数据与装配](docs/architecture/assembly.md) · [推进与电力](docs/architecture/propulsion.md) · [飞行](docs/architecture/flight.md) · [轨道](docs/architecture/orbit.md) · [渲染与音效](docs/architecture/rendering.md)

将项目作为 Gradle 项目导入 IDE，或在项目根目录运行下列任务。Windows PowerShell 将 `./gradlew` 替换为 `.\gradlew.bat`。

| 命令 | 用途 |
| --- | --- |
| `./gradlew runClient` | 启动客户端，在主菜单的「模组」列表查看 BlockSpaceProgram |
| `./gradlew runServer` | 在 `runs/server/` 启动无 GUI 的开发服务器，本机可用 `localhost:25565` 连接 |
| `./gradlew -PsableSaveTest runSableSaveTest` | 在 `runs/sableSaveTest/` 启动带 Sable 2.0.6 的独立测试服，检查删除多段飞船后同刻存盘和关服，确认其他飞船不受影响 |
| `./gradlew runData` | 运行数据生成器，生成的资源写入 `src/generated/resources/` |

并联点火、侧挂分离和推力矢量的专用服实测见原型记录。 [并联分级原型](experiments/parallel-staging/README.md)

六向气动遮挡、压心和返回舱减速的对照实测见原型记录。 [气动阻力原型](experiments/aero-occlusion/README.md)

大型合并飞船的稳态负载、对接开销和布局同步数据见原型记录。 [对接容量原型](experiments/docking-capacity/README.md)

候选维度池的专用服实测和复测步骤见原型记录。 [候选维度池原型](experiments/candidate-dimensions/README.md)

天体地表颜色图的采样、传输和画面对照见原型记录。 [天体地表颜色图原型](experiments/surface-color-map/README.md)

卫星安山岩与球面的亮度校准和复测见原型记录。 [卫星地表亮度原型](experiments/moon-albedo/README.md)

化学推进与电推进的 Δv 算例、Sable 推力和长时间点火实测见原型记录。 [推进剂原型](experiments/propellant-electric/README.md)

喷管的 JSON 与 OBJ 模型对照、截图和顶点计数见原型记录。 [功能方块模型原型](experiments/function-block-models/README.md)

成品发动机和多方块喷管的试制、装配与验收记录见原型说明。 [发动机原型](experiments/engine-templates/README.md)

自动级间段、包络整流罩和变径储箱的剖面、专用服实测与复测步骤见原型记录。 [光滑外形原型](experiments/procedural-shells/README.md)

用 `/bsp_bench` 复测零件渲染和飞船压力场景。 [性能基准命令](docs/benchmark.md)

Mod ID 为 `blockspaceprogram`，Java 包名为 `io.github.jxt159753.blockspaceprogram`。工程基于 [NeoForge 1.21.1 ModDevGradle MDK](https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle)。

## 许可证

项目使用 PolyForm Perimeter 1.0.1 许可证。它是源码公开的许可证，不是 OSI 认可的开源许可证。任何人都可以使用、修改和再分发本模组，但不能用它向他人提供与本模组竞争的产品。再分发时须附上许可证全文或链接，以及 `LICENSE` 第一行的 `Required Notice`。 [项目许可证](LICENSE) · [PolyForm Perimeter 1.0.1](https://polyformproject.org/licenses/perimeter/1.0.1)

0.2.0 及更早的版本，以及改用新许可证之前的提交，仍可按 MIT 许可证使用。已经按 MIT 取得的权利不受影响。 [0.2.0 的许可证](https://github.com/jxt159753/BlockSpaceProgram/blob/v0.2.0/LICENSE)

本模组通过 NeoForge Jar-in-Jar 原样分发 RyanHCode 的 Sable 2.0.6。再分发须保留许可条款或链接及原有的 `Required Notice`，用途不得与 Sable 或许可方及其关联方使用 Sable 提供的产品竞争。Sable 自带的库保留各自的许可证。 [随包声明和源码下载](licenses/Sable-NOTICES.txt) · [PolyForm Shield 1.0.0](https://polyformproject.org/licenses/shield/1.0.0)

NeoForge MDK 的模板文件保留其 MIT 许可证声明。整合包内其他模组的许可证在整合包仓库记录。复制其他模组的代码前，需确认其许可证允许以 PolyForm Perimeter 1.0.1 再授权。 [MDK 许可证](TEMPLATE_LICENSE.txt) · [Sable 2.0.6](https://modrinth.com/mod/sable/version/fg9dTRz9)
