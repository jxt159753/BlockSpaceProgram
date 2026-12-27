# BlockSpaceProgram

Build rockets from Minecraft blocks, fly them from the launch pad to orbit, and dock ships to build space stations.

The player wiki is currently available in Simplified Chinese. [Player Wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki)

![A rocket climbing away from its launch pad](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/launch.webp)

> **v0.3.0 alpha.** Back up your world before upgrading. Registry IDs, save formats and balance can change between alpha releases. Replace single-nozzle RCS thrusters with Quad RCS Blocks. [v0.3.0 release notes](https://github.com/jxt159753/BlockSpaceProgram/releases/tag/v0.3.0)

## Features

### Assembly and staging

Attach factory-made or data pack parts to a hull blueprint in the Assembly Table, then choose when engines ignite and boosters separate. Save the design to a blueprint and use it to build the ship at a Launch Pad.

Build a connected hull directly from blocks with Sable. Hold **I** with the Ship Wrench to choose a mode, then use **Assemble** to open the staging preview. Place Separator Tanks or separation interfaces to stage across an entire contact plane. Smooth fuel tanks, nose cones and payload fairings shape the hull. Edit hull blueprints and generate custom-sized fuel tanks at the Assembly Table.

![The Assembly Table with a rocket model and its stage list](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/assembly.webp)

### Flight

Fly with Sable 2.0.6, using manual inputs or onboard attitude and throttle assistance. Choose a bell engine or build a modular engine from combustion chambers and nozzle segments. Use Quad RCS Blocks to translate and press **U** to transfer fuel between sections of the ship. The live view and engine sounds continue during spacecraft dimension transitions.

![A rocket in flight with the flight instruments visible](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/flight.webp)

### Orbit

Press **M** for the 3D orbital map. Rotate the view, focus on a body or spacecraft and chain manoeuvre nodes to plan a transfer. The flight HUD shows the countdown to the next burn and its remaining delta-v. Use manoeuvre attitude mode to aim for the burn.

![A planned lunar capture in the 3D orbital map](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/evidence/issue-305/lunar-capture-vanilla.png)

### Return and recovery

Protect the ship with heat shields on atmospheric return. Jettison fairings in flight, deploy parachutes for descent and press **Y** to extend landing legs. Use the Ship Wrench to dismantle a stationary landed ship back into intact blocks and parts.

![A returning spacecraft descending under parachutes](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/recovery.webp)

### Space stations

Dock ships to add modules to a station, then undock them when they are ready to leave. Use template parts with docking ports.

![Docked station modules above the planet](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/station.webp)

## Getting started

Install Sable 2.0.6 on the client and server for this flight. [First rocket in the Simplified Chinese wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki/第一枚火箭)

1. **Build a hull.** Stack a Fuel Tank and a Command Seat above a Launch Pad, leaving room underneath the tank for the engine. Add a parachute block above the return section.
2. **Fit an engine.** Craft a Small Engine from a Blast Furnace and a Copper Ingot. Hold the engine and right-click the underside of the tank. Its nozzle should point down.
3. **Assemble the ship.** Hold a Ship Wrench, hold **I**, and select **Assemble**. Right-click the hull. Check upward thrust in Stage 1 and set a later stage for the parachute. Click **Assemble Ship**.
4. **Board and lift off.** With an empty hand, right-click the ship to take the pilot seat. Hold **R** to raise the throttle. **X** cuts the throttle. **Space** advances the stage.

### Default controls

| Key | Action |
| --- | --- |
| W / S | Pitch while piloting |
| A / D | Yaw while piloting |
| Z / C | Roll left / right |
| R / V | Increase / decrease throttle |
| X | Cut throttle |
| J / K | Cycle attitude / throttle mode |
| U | Transfer fuel between ship sections |
| Y | Extend or retract landing legs |
| Space (Jump) | Advance to the next stage |
| Left Shift (Sneak) | Leave the seat |
| F5 | Cycle camera views |
| Unbound | Toggle ship camera |
| O | Toggle RCS |
| Up / Down Arrow | Translate up / down with RCS |
| Left / Right Arrow | Translate left / right with RCS |
| Page Up / Page Down | Translate forward / backward with RCS |
| M | Open the 3D orbital map |
| Period (`.`) / Comma (`,`) | Increase / decrease orbital time warp |
| G / H | Toggle surface attachment / cycle the incoming face when placing world parts |
| B / N | Rotate the incoming part / cycle surface placement symmetry |
| Hold I | Open the Ship Wrench wheel while holding the wrench |
| F8 | Toggle part collision boxes |

## Installation

- Use Minecraft Java Edition 1.21.1 and NeoForge 21.1.267 or a newer 21.1.x build. Install the BlockSpaceProgram JAR in `mods/` on the client and dedicated server.
- Install Sable **2.0.6** on both sides for rigid-body flight. With Sable absent, the assembly table works and the launch pad spawns a static ship. [Sable 2.0.6 for NeoForge](https://modrinth.com/mod/sable/version/fg9dTRz9)
- Install Patchouli on the client and server for the in-game beginner’s guide. Each player receives one copy per world, including existing worlds. Craft a replacement from a book and a copper ingot. Open the guide for a first flight, an illustrated index of blocks and items, and help by symptom. [Patchouli 1.21.1-93 for NeoForge](https://modrinth.com/mod/patchouli/version/BIogJv2D)
- In a Minecraft 1.21.1 dedicated server test, NeoForge 21.1.267 stopped loading with Sable 2.0.5 installed. It reported that BlockSpaceProgram requires Sable 2.0.6. [Sable 2.0.5 for NeoForge](https://modrinth.com/mod/sable/version/U678xqle)
- With Applied Energistics 2, place a jetpack in a Charger or connect an ME cable to a ground power port.
- Install CC:Tweaked to operate a ship from a flight terminal using Lua. Install FTB Teams to share facility levels within a team. Clients can add Iris for shader compatibility and Distant Horizons 3.3.3 to blend distant terrain into the planet during ascent. [CC:Tweaked](https://modrinth.com/mod/cc-tweaked) · [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams) · [Iris](https://modrinth.com/mod/iris) · [Distant Horizons](https://modrinth.com/mod/distanthorizons/version/9w34y8ai)
- Install Exotic Worlds 1.4.6+mc1.21.1 to use the east–west wrapping home planet preset when creating a world. [Exotic Worlds for NeoForge](https://modrinth.com/mod/CdjG7l5z/version/J0AlHSdN)
- The compatibility tests used Lithium 0.15.4+mc1.21.1, FerriteCore 7.0.3 and ModernFix 5.28.0+mc1.21.1 on both sides. They used ImmediatelyFast 1.6.15+1.21.1, EntityCulling 1.12.2, Sodium 0.8.13, Iris 1.8.14-beta.1 and Distant Horizons 3.3.3 on the client. Install Noisium 2.3.0+mc1.21-1.21.1 on the dedicated server or the client running a singleplayer world. Sable 2.0.6 requires Sodium 0.8.12-alpha.2 or newer when Sodium is installed. When Lithium and ModernFix are both installed, Lithium's overwrites win for `Biome.getTemperature` and `SortedArraySet.removeIf`. With Complementary Reimagined r5.5.1, Iris logs an unknown `BIOME_PALE_GARDEN` variable. Joining a dedicated server without Distant Horizons can log a rejected `distant_horizons:msg` payload while the client continues loading. [Test results and known issues](https://github.com/jxt159753/BlockSpaceProgram/tree/main/docs/evidence/issue-478)

## For modpack makers

- Use data maps for block properties and `ship_flight` data for celestial bodies. Changes take effect with `/reload`.
- Use KubeJS to listen for flight events such as reaching orbit, staging, and landing.
- Set facility tiers and configure their limits per player or per FTB Teams team.
- Use the CC:Tweaked flight terminal to read telemetry and control ships from Lua.

## Known limitations

- Minecraft Java Edition 1.21.1 on NeoForge is the supported platform. Install the mod on both the client and server.
- Orbital time warp is available in private singleplayer worlds.
- Moonrise, C2ME and ScalableLux are unsupported. Moonrise replaces the chunk-unload method that BlockSpaceProgram patches in singleplayer. C2ME rewrites the chunk system. Sable 2.0.6 declares all ScalableLux versions incompatible.
- The player wiki and reference guides on GitHub are currently available in Simplified Chinese.

## License

Version 0.3.0 uses the PolyForm Perimeter License 1.0.1. Versions through 0.2.0 are available under MIT. [License](https://github.com/jxt159753/BlockSpaceProgram/blob/v0.3.0/LICENSE)

[Source and player guides](https://github.com/jxt159753/BlockSpaceProgram) · [Issue tracker](https://github.com/jxt159753/BlockSpaceProgram/issues)

<details>
<summary>简体中文</summary>

用 Minecraft 方块造火箭，从发射台飞向轨道，再把飞船对接成空间站。

第一次玩可以从安装和第一枚火箭开始。 [玩家 Wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki)

![火箭从发射台升空](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/launch.webp)

> **v0.3.0 alpha。** 升级前请备份存档。Alpha 版本之间可能变更注册 ID、存档格式和数值。旧的单向 RCS 推力器可换成四向推力块。 [v0.3.0 更新说明](https://github.com/jxt159753/BlockSpaceProgram/releases/tag/v0.3.0)

## 功能

### 装配与分级

在装配台连接零件，并安排发动机的点火级和助推器的分离级。把设计保存成蓝图，再用蓝图在发射台造船。

加装 Sable 后也可直接用方块搭船体。手持造船扳手时按住 **I** 打开轮盘，用「组装」模式查看分级预览。用分离储箱或分离接口切开整片接触面。可以给船体加上光滑储箱、鼻锥和载荷整流罩。在装配台可编辑带船体的蓝图，也可按尺寸生成储箱。

![装配台中的火箭模型和分级列表](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/assembly.webp)

### 飞行

加装 Sable 2.0.6 后，可以手动驾驶，也可以使用内置飞控辅助姿态和节流。可以选用成品钟形发动机，或用燃烧室和喷管段拼装发动机。用四向 RCS 推力块平移，按 **U** 在船段之间输送燃料。随船换维度时保留实时视角和发动机声音。

![飞行中的火箭和飞行读数](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/flight.webp)

### 入轨

按 **M** 打开三维轨道地图。可以旋转视角、聚焦天体或飞船，并串联机动节点规划转移。驾驶读数显示下一次点火的倒计时和剩余 Δv，可以用「机动节点」姿态模式对准点火方向。

![三维轨道地图上的卫星捕获计划](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/evidence/issue-305/lunar-capture-vanilla.png)

### 返回与回收

返回大气层时用隔热罩保护飞船。在飞行中抛离整流罩，用降落伞减速，按 **Y** 放下着陆支架。飞船落地停稳后，可用造船扳手把它拆回完好的方块和零件。

![飞船撑开降落伞下降](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/recovery.webp)

### 空间站

将飞船对接到空间站以扩充舱段，需要离开时可以解除对接。对接使用带接口的模板零件。

![天体上空已对接的空间站舱段](https://raw.githubusercontent.com/jxt159753/BlockSpaceProgram/main/docs/modrinth/station.webp)

## 上手步骤

本次飞行需要在客户端和服务器安装 Sable 2.0.6。 [第一枚火箭](https://github.com/jxt159753/BlockSpaceProgram/wiki/第一枚火箭)

1. **搭船体。** 在发射台上方叠放燃料储箱和指令舱座椅，给储箱下方留出发动机的位置。在返回舱顶装降落伞。
2. **装发动机。** 用一个高炉和一枚铜锭合成小型发动机。手持发动机右击储箱底面，让喷口朝下。
3. **组装飞船。** 手持造船扳手按住 **I**，选择「组装」，再右击船体。确认第 1 级推力朝上，把降落伞排到后一级。点击「组装成飞船」。
4. **登船起飞。** 空手右击船身进入驾驶座。按住 **R** 增加节流，按 **X** 关停节流，按**空格**进入下一级。

### 默认按键

| 按键 | 操作 |
| --- | --- |
| W / S | 驾驶时俯仰 |
| A / D | 驾驶时偏航 |
| Z / C | 向左 / 向右滚转 |
| R / V | 增加 / 降低节流 |
| X | 关停节流 |
| J / K | 切换姿态 / 节流模式 |
| U | 在飞船段之间输送燃料 |
| Y | 收放着陆支架 |
| 空格（跳跃） | 进入下一级 |
| 左 Shift（潜行） | 离座 |
| F5 | 循环切换视角 |
| 未绑定 | 切换飞船视角 |
| O | 切换 RCS |
| 上 / 下方向键 | 用 RCS 向上 / 向下平移 |
| 左 / 右方向键 | 用 RCS 向左 / 向右平移 |
| Page Up / Page Down | 用 RCS 向前 / 向后平移 |
| M | 打开三维轨道地图 |
| 句点（`.`）/ 逗号（`,`） | 提高 / 降低时间加速倍率 |
| G / H | 世界内放置零件时切换表面附着 / 接入面 |
| B / N | 旋转来件 / 切换表面附着对称数 |
| 按住 I | 手持造船扳手打开轮盘 |
| F8 | 切换零件碰撞框 |

## 安装

- 使用 Minecraft Java 版 1.21.1 和 NeoForge 21.1.267 或更新的 21.1.x 版本。把 BlockSpaceProgram 的 JAR 放入客户端和专用服的 `mods/` 目录。
- 刚体飞行需要两侧安装 Sable **2.0.6**。未安装时，装配台仍可用，发射台生成静态飞船。 [Sable 2.0.6 NeoForge 版](https://modrinth.com/mod/sable/version/fg9dTRz9)
- 两侧加装 Patchouli 后，每名玩家在每个存档中可领取一本游戏内新手手册，已有存档也会发放。可以用一本书和一枚铜锭补领。手册首页可直接打开「第一枚火箭」「方块与物品图鉴」和「卡在哪一步？」。 [Patchouli 1.21.1-93 NeoForge 版](https://modrinth.com/mod/patchouli/version/BIogJv2D)
- 在 Minecraft 1.21.1 专用服实测中，加装 Sable 2.0.5 后，NeoForge 21.1.267 中止加载并报告 BlockSpaceProgram 要求 Sable 2.0.6。 [Sable 2.0.5 NeoForge 版](https://modrinth.com/mod/sable/version/U678xqle)
- 加装 Applied Energistics 2 后，可用充电器给喷气背包充电，也可用 ME 线缆给地面供电口供电。
- 可加装 CC:Tweaked，通过飞控终端用 Lua 控制飞船。加装 FTB Teams 后，队员共享设施等级。客户端可加装 Iris 使用兼容的光影，也可加装 Distant Horizons 3.3.3，让远景在升空时逐渐融入星球球面。 [CC:Tweaked](https://modrinth.com/mod/cc-tweaked) · [FTB Teams](https://www.curseforge.com/minecraft/mc-mods/ftb-teams) · [Iris](https://modrinth.com/mod/iris) · [Distant Horizons](https://modrinth.com/mod/distanthorizons/version/9w34y8ai)
- 加装 Exotic Worlds 1.4.6+mc1.21.1 后，可在创建存档时选择东西无缝环绕的母星预设。 [Exotic Worlds NeoForge 版](https://modrinth.com/mod/CdjG7l5z/version/J0AlHSdN)
- 优化模组实测版本为两端的 Lithium（锂）0.15.4+mc1.21.1、FerriteCore 7.0.3 和 ModernFix 5.28.0+mc1.21.1，以及客户端的 ImmediatelyFast 1.6.15+1.21.1、EntityCulling 1.12.2、Sodium 0.8.13、Iris 1.8.14-beta.1 和 Distant Horizons 3.3.3。Noisium 2.3.0+mc1.21-1.21.1 装在专用服或运行单人存档的客户端。和 Sable 2.0.6 一起装 Sodium 时，需要 Sodium 0.8.12-alpha.2 或更新版本。同时装锂与 ModernFix 时，`Biome.getTemperature` 和 `SortedArraySet.removeIf` 由锂覆盖。启用 Complementary Reimagined r5.5.1 时，Iris 会记录未知变量 `BIOME_PALE_GARDEN`。连接未装 Distant Horizons 的专用服时，客户端可能记录 `distant_horizons:msg` 载荷被拒绝，仍能进入世界。 [实测结果和已知问题](https://github.com/jxt159753/BlockSpaceProgram/tree/main/docs/evidence/issue-478)

## 整合包作者接口

- 用数据映射设置方块属性，用 `ship_flight` 定义天体参数。修改后可用 `/reload` 生效。
- 用 KubeJS 监听入轨、分级和着陆等飞行事件。
- 可按玩家或 FTB Teams 队伍设置设施等级，并配置各等级的上限。
- 用 CC:Tweaked 的飞控终端在 Lua 中读取遥测并控制飞船。

## 已知限制

- 支持 Minecraft Java 版 1.21.1 和 NeoForge。客户端和服务器都要安装本模组。
- 时间加速只在未开放联机的单人存档中可用。
- 不支持 Moonrise、C2ME 和 ScalableLux。Moonrise 替换了 BlockSpaceProgram 在单人存档中注入的区块卸载方法。C2ME 重写了区块系统。Sable 2.0.6 声明与所有版本的 ScalableLux 不兼容。
- GitHub 上的玩家 Wiki 和参考手册目前只有简体中文。

## 许可证

0.3.0 使用 PolyForm Perimeter 1.0.1 许可证。0.2.0 及更早版本可按 MIT 使用。 [许可证](https://github.com/jxt159753/BlockSpaceProgram/blob/v0.3.0/LICENSE)

[源码和玩家文档](https://github.com/jxt159753/BlockSpaceProgram) · [问题追踪](https://github.com/jxt159753/BlockSpaceProgram/issues)

</details>
