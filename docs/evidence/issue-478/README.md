# 优化模组兼容性实测

测试使用 `main` 的 `9c5fb596b6e0add1341e7759baf19136d274df26`。BlockSpaceProgram 0.3.0 由 `./gradlew build` 生成，JAR 的 SHA-256 为 `ebfbe6dc1d7f853b0b3d8225334f5f0c27e4d47fa9b4b8322c428db8db662692`。Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6，Java 21.0.13，Linux x86_64。客户端用 Mesa llvmpipe 25.0.7 和 Xvfb 渲染。专用服绑定回环地址，单人存档不开放联机。 [Issue #478](https://github.com/jxt159753/BlockSpaceProgram/issues/478)

探针用发射台、装配台、造船扳手和飞控的游戏内入口操作。后台客户端以 `-Dbspqa.noMouseGrab=true` 运行，日志中的 `grabbed=false` 记录了进入维度时的状态。短流程样船有两段船体和三项分级动作，依次为一级点火、分离并点燃二级、开伞。组合流程另装四条着陆支架并用装配台保存蓝图。

升空和分级从发射台正常运行。需要验证轨道交接时，分级后将带驾驶员的飞船置于主世界 Y=6055、竖直速度 45 m/s 处，继续由游戏完成上升和下降交接。返回主世界后从 Y=146、竖直速度 −8 m/s 开始着陆段。专用服的短流程在分级后关机，由顶点自然下降。两组均使用默认物理和交接阈值，样船初始条件相同。

## 单独加装

| NeoForge 1.21.1 模组 | 版本 | 专用服短流程 | 单人短流程 |
| --- | --- | --- | --- |
| Lithium | 0.15.4+mc1.21.1 | 通过 | 通过 |
| FerriteCore | 7.0.3 | 通过 | 通过 |
| ModernFix | 5.28.0+mc1.21.1 | 通过 | 通过 |
| ImmediatelyFast | 1.6.15+1.21.1 | 通过 | 通过 |
| EntityCulling | 1.12.2 | 通过 | 通过 |
| Noisium | 2.3.0+mc1.21-1.21.1 | 通过 | 通过 |

ImmediatelyFast 和 EntityCulling 的专用服使用基础环境。Noisium 的专用服在服务端加装，客户端在单人存档时加装。表中的「通过」包括开伞后无损着陆。 [短流程日志](short-flights.txt) · [加锂的单人存档入轨截图](lithium-orbit.webp)

## 组合环境

专用服装 Lithium、FerriteCore、ModernFix 和 Noisium。客户端装表中全部六个模组、Sodium 0.8.13、Iris 1.8.14-beta.1 和 Distant Horizons 3.3.3。Iris 启用 Complementary Reimagined r5.5.1，指定阴影分辨率 512 和距离 64 格。无 Sable 的组合专用服和客户端均进入世界，发射台生成 15 个船体方块组成的静态飞船。 [无 Sable 截图](static-ship.webp)

完成飞行和拆回后，从两份存档各复制一份继续遥控和卫星对照。最初的遥控目标未通过完好核心检查，专用服记录了核心损坏。续测用扳手重新组装带完好 `probe_core` 的无人船，用 `/bsp_ship orbit` 放入主世界半长轴 70 km 的圆轨道，再用这一艘船检查重启读档。

| 基准步骤 | 专用服 | 单人存档 |
| --- | --- | --- |
| 烘焙、装配、发射 | 烘焙台产出零件，装配台对称装上两件并保存蓝图，含四条着陆支架 | 同专用服 |
| 扳手组装方块船 | 组装出带 `probe_core` 的方块船，世界中的原始方块移除 | 同专用服 |
| 起飞、分级、入轨 | 驾驶员随船进入轨道维度，点燃二级时节点由 4 个变为 3 个，二级推力 14.4 kN | 同专用服 |
| 时间加速 | 专用服无时间加速 | 依次进入 2、3、4、5 倍并回到 1 倍。前三档游戏刻速率为 40、60、80，5 倍和 1 倍均为 20 |
| 遥控 | 接入无人船虚拟驾驶位，结束后回到出发点，位置偏差 0 m | 同专用服 |
| 再入、开伞、着陆、拆回 | 返回主世界，约 3,979 m 高度记录热比 0.651。伞全开，着陆无损，扳手拆回后指令座椅位于 `(0, 72, 0)` | 同专用服 |
| 卫星落物 | 同时从 Y=175 释放圆石，25 个服务器刻后母星下落 11.14 m，卫星下落 1.10 m | 母星下落 11.14 m，卫星下落 0.40 m |
| 完整重启 | 重新启动游戏进程后，无人船仍在轨道存档，装配设施仍为 2 级，拆回的指令座椅仍在原坐标 | 同专用服 |

### 专用服 MSPT

在二级发动机点火后立即运行 `/neoforge tps`。两组飞行配置相同，其他测试实例也在同一台机器上运行。记录只供参考。

| 组合 | 全服 MSPT | 主世界 MSPT |
| --- | ---: | ---: |
| 加装 Lithium | 62.034 | 28.211 |
| 移除 Lithium | 53.852 | 26.958 |

### 混入日志

组合专用服和单人存档启用光影时，Iris 记录 `inPaleGarden` 无法解析 `BIOME_PALE_GARDEN`。专用服没有安装 Distant Horizons，客户端进入 `CLIENT_ONLY` 后记录 `distant_horizons:msg` 被 NeoForge 拒绝，随后进入世界。

基础环境和组合环境都没有安装 Create。Sable 在为方块加载物理属性时报告 `Unknown block: create:flywheel`，客户端继续进入世界。

锂接受了 Sable 声明的规则，禁用了 `entity.collisions.unpushable_cramming`、`world.chunk_access`、`world.chunk_ticking` 和 `world.tick_scheduler`。专用服的 TNT 对照中，`BlockGetter.clip` 由 Sable 的 `BlockGetterMixin` 生效，优先级为 1100。组合环境报告 `Biome.getTemperature` 和 `SortedArraySet.removeIf` 的覆盖冲突。两个方法均保留锂的实现，跳过 ModernFix 的实现。

逐个加装、组合和风险对照的两端日志均未出现 `InvalidInjectionException`、`MixinApplyError`、`MixinTransformerError` 或 `Critical injection failure`。 [短流程日志](short-flights.txt) · [组合环境日志](combination.txt) · [风险对照日志](comparisons.txt)

## 风险对照

### Lithium 的 TNT 爆炸

在一艘静止的 19 方块船旁约 1.7 格处放置一枚 TNT。两组均使用爆炸随机种子 478，80 刻后船上各剩 12 个方块，零件图中各有 0 个损坏节点。船心位移分别为基础环境 0.0042864 m、加锂 0.0042869 m，差约 0.0000005 m。 [基础环境](tnt-base.webp) · [加锂](tnt-lithium.webp) · [对照日志](comparisons.txt)

### Lithium 的甲板碰撞和交互

两组均让生存模式玩家登上缓慢移动的 7×7 甲板，用前进和跳跃键移动。测试存档关闭摔落伤害。两组都记录到玩家在同一甲板层上行走、跳起约 1.13 m、再落回甲板，观测期间均未穿过船体。右击指令座椅均成功入座，造船扳手的「查看」也都报告选中 1 个方块、燃料容量 50.0 kg。 [基础环境](wrench-base.webp) · [加锂](wrench-lithium.webp) · [对照日志](comparisons.txt)

### EntityCulling 的飞船遮挡

一名玩家站在石质平台上，从四个视角观察缓慢移动的方块船，第二名玩家全程坐在船上的指令座椅。每个视角在间隔 35 个服务器刻的两个时点请求截图。基础与加装两组的可见情况一致。石墙遮住飞船时，两组都只剩露出的少量甲板。绕出石墙后，两组均显示烘焙发动机、指令座椅和乘员，取样画面中未见异常消失或闪烁。 [无遮挡（基础）](culling-clear-base.webp) · [无遮挡（EntityCulling）](culling-clear-entityculling.webp) · [石墙后（基础）](culling-wall-base.webp) · [石墙后（EntityCulling）](culling-wall-entityculling.webp) · [绕出石墙（基础）](culling-return-base.webp) · [绕出石墙（EntityCulling）](culling-return-entityculling.webp)

### ImmediatelyFast 的仪表、字幕、地图和尾焰

两组均能看到右下角飞行仪表、飞行阶段字幕和轨道地图。在 Y=123 的有动力悬停段，切到第三人称观察，飞船和喷口下方的尾焰均可见。 [仪表与尾焰（基础）](hover-base.webp) · [仪表与尾焰（ImmediatelyFast）](hover-immediatelyfast.webp) · [字幕（基础）](caption-base.webp) · [字幕（ImmediatelyFast）](caption-immediatelyfast.webp) · [轨道地图（基础）](map-base.webp) · [轨道地图（ImmediatelyFast）](map-immediatelyfast.webp)

### ModernFix 的资源重载

从客户端调用 F3+T 使用的资源重载入口。两组重载均完成，重载后画面中仍显示 2×2 拼合燃烧室和圆形喷口、大型成品发动机以及 2×2×3 的圆柱形储箱外壳。 [基础环境重载后](models-base.webp) · [加 ModernFix 重载后](models-modernfix.webp) · [对照日志](comparisons.txt)

### Noisium 的卫星地形与颜色图

各用种子 67 新建一个普通存档。两组均到达 `blockspaceprogram:moon`。在 X、Z 各取 −32、0、32 的九个位置，地表均为安山岩，顶面高度为 Y=59–67，每个采样点的高度一致。母星的 1024×512 颜色图在两组都生成，哈希均为 `cb4b76ff1c6b27d81dc910616f41032ed4e0b22471fcbe696c120e6a1952076f`。内置卫星只使用单一生物群系，两组均按该规则跳过卫星颜色图。 [对照日志](comparisons.txt)
