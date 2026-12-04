# 对接合并容量原型

补丁与当前 `main` 的飞船设计源码失配。在固定提交 `584ae48b70ccbdc5ce8cc363d4d2862a61ecabe7` 上检查补丁并构建原型。 [固定版本](https://github.com/jxt159753/BlockSpaceProgram/tree/584ae48b70ccbdc5ce8cc363d4d2862a61ecabe7/experiments/docking-capacity)

```sh
git worktree add --detach ../bsp-docking-capacity 584ae48b70ccbdc5ce8cc363d4d2862a61ecabe7
cd ../bsp-docking-capacity
git apply --check --directory=src/main/java experiments/docking-capacity/integration.patch
./gradlew -PdockingCapacity prepareDockingCapacitySources build
```

样船覆盖 36、72、144、288 个零件，27、54、108 个船体节点，以及每个船体节点 1,024、4,096、8,192 格。原型使用真实的 `flight_layout` 实体同步、飞行状态和 Sable 刚体。 [设计决策 #140](https://github.com/jxt159753/BlockSpaceProgram/issues/140)

## 测量方法

- 每个烘焙零件由 4 × 4 × 4 格平滑石和切制铜组成，按 1/4 比例摆放。零件在同一平面连接，每半艘船各有一个指令舱、一个对接口和两个分级。船体节点是 1 格厚的实心平滑石板，分别为 32 × 32、64 × 64、64 × 128 格。船体挂在相邻零件的上下两面。两半船通过一个对接连接组成完整的零件图。
- 稳态场景直接生成该零件图。一次性试验从相距 4 m 的两艘刚体开始，将间距调到 0.125 m，由常规对接检测完成捕获。来船的最后一个零件预置损坏，合并后检查下标超过 63 的损坏位。解除对接时核对两船 UUID、分级和损坏。轨道重建由旁观者进入局部物理区触发。重启从同一世界内保存的 Sable 实体和子区恢复。
- 稳态复用 `/bsp_bench` 的采样器。每档先测空场景，再在相同机位测一艘刚体。两次均预热 8 s、采样 12 s。漂浮状态在轨道局部物理区绕竖直轴以 0.2 rad/s 开始自转。预算取 #22 的 MSPT 中位数 50 ms 和帧耗时 P95 16.7 ms。 [基准设置](../../docs/benchmark.md#复测步骤)
- `layout_wire` 是 `FLIGHT_STREAM_CODEC` 实际写入实体物品组件的未压缩字节数，含布局分支标记。`layout_nbt` 是存档中该组件作为独立 NBT 标签的字节数。`entity_nbt` 是完整飞船实体快照的未压缩 NBT 字节数。
- `TRACK` 是服务端开始追踪实体的时间。`RECEIVED` 是客户端收到整个布局的时间。`SHOWN` 取同机客户端渲染烘焙零件且全部船体渲染区段均已编译的首帧。`watch` 让观察者在主世界从追踪范围外移动到固定机位，同时记录 `ENTER`。两端用本机时钟关联时间戳。
- 原型用 `BigInteger` 临时拓宽节点掩码，以字节数组存储损坏和分级块的成员。上限设为 288 个零件、108 个船体节点和 576 级，以便覆盖试验档位。传入 `-PdockingCapacityWideNbt` 时将布局 NBT 的解码记账上限从 2 MiB 提到 16 MiB。线上的 NBT 内容与数据长度一致。游戏传输层仍使用本来的包限制。

单船压测使用一种重复零件和一种船体材质。推进、着陆腿、采集船体的装配耗时及多人追踪开销尚未测试。原型只在 `-PdockingCapacity` 下编译，正式代码和现有配置由正常构建加载。

## 正式实现需要核对的代码

| 现有节点掩码 | 调用方 |
| --- | --- |
| `ShipFlightState.damagedParts`、`pendingDamage`、`commandPods` | 初始化截断，命中与落地伤害，指令舱选择和姿控力矩，分离时重排，对接时拼接 |
| `ShipLandingGear.legParts`、`Leg.part` | 过滤损坏起落架，按仍工作的起落架数分配重量 |
| `ShipDockingState.StageBlock.parts` | 对接时生成并偏移原船成员，解除对接与分级时投影，查询节点的分级归属，持久化到 `NeoForgeData` |
| `ShipDocking` 的 `damage` 参数和 `SableShipFlight` 的合并、恢复与同步调用 | 屏蔽损坏对接口，建立新刚体，把损坏状态交给实体和起落架 |
| `AssembledShipEntity.DAMAGED_PARTS`、实体存档 `DamagedParts` | 实体同步、客户端损坏计数、读档与轨道层快照 |
| `OrbitalShipPropulsion` 的 `damage` | 读取快照，禁用损坏的推进器、燃料和电力来源 |

| 现有容量检查 | 正式实现需要处理的路径 |
| --- | --- |
| `ShipDesign.MAX_PARTS`、`MAX_HULL_NODES`、`MAX_NODES` | 单次装配与合并上限分开。检查 `SableShipFlight.tryDock`、`ShipDesign.isValidLayout`、`FLIGHT_CODEC` 的节点列表和 `Endpoint.CODEC` 的下标 |
| `ShipDesign.MAX_STAGES`、`ShipDesign.STAGE` | 合并分级检查、零件点火级和开伞级、连接分离级、`StageBlock` 的数量与进度。装配台和 `WorldAssembly.Group` 沿用单船限制 |
| `ShipDesign.MAX_LINKS`、`MAX_NODE_LINKS` | 区分蓝图流编解码、无船体飞行布局流编解码和含船体布局的连接列表。检查 `ShipDocking.closeAlignedPorts` 对同船开口自动闭合时的连接容量 |
| `OrbitalShipView.VECTOR_GROUP_OFFSET`、`ELECTRIC_GROUP_OFFSET` 和燃料组数检查 | 轨道快照推进预览使用的燃料组序列化，含向量、电力旧格式的标记区间 |
| `PartPose.MAX_OFFSET` | 无船体飞行布局的偏移检查。合并船距离设计原点的上限需独立于单个零件的烘焙边长 |
| `AssemblyMenu`、`AssemblyScreen`、`ShipPlacement`、`WorldAssembly`、`WorldPartPlacement`、`HullAssembly` | 保留单次装配的零件、分级和设施上限。现有 `BENCHMARK_MAX_PARTS` 仍供 #22 的小船压测使用 |

## 复测

按照 [基准设置](../../docs/benchmark.md#复测步骤) 准备种子 `68` 的超平坦存档。Minecraft 1.21.1、NeoForge 21.1.267 和 Java 21。两端各使用 3 GiB 最大堆，把 Sable 2.0.6 放入 `runs/dockingCapacity/<名称>/server/mods/` 和 `client/mods/`。使用本机开发端口。关闭垂直同步，确认客户端的 `options.txt` 中 `maxFps:260` 对应「无限」，并核对报告的 `fps_limit` 为 `null`。

```powershell
.\gradlew.bat --offline build
.\gradlew.bat --offline -PdockingCapacity build
.\gradlew.bat -PdockingCapacity -PdockingCapacityWideNbt runDockingCapacityServer
```

服务端显示 `Done` 后，在另一终端启动客户端。

```powershell
.\gradlew.bat -PdockingCapacity -PdockingCapacityWideNbt '-PdockingCapacityJoin=127.0.0.1:25565' runDockingCapacityClient
```

1. 由权限等级 2 的在线玩家执行 `/bsp_capacity steady landed 72 27 1024 8 12`。分别将参数换成 `landed`、`drifting` 和各档的零件数、船体节点数、每节点方块数。用 `trial.id` 对齐两端 `blockspaceprogram/benchmarks/` 的 JSON。
2. 在设有 Sable 的试验服依次执行 `/bsp_capacity ops spawn 72`、`ops dock`、`ops undock`、`ops orbit`、`ops persist`。每次等服务端记录对应的 `CAPACITY TICK` 或 `CAPACITY PERSIST`。档位 144、288 重复同样的操作。保存并关闭服务器。重启后到主世界的 X=0、288、864 各查看一次飞船，记录 `op=restart`。
3. 使用单独的试验存档，两端去掉 `-PdockingCapacityWideNbt`，执行 `/bsp_capacity watch 72 27 8192`。核对客户端连接结果。再在开启实验 NBT 参数的试验服执行同一命令，核对 `TRACK`、`SHOWN` 和 `client/screenshots/` 的截图。
4. 在可渲染最大载荷的试验服执行 `/bsp_capacity ops save_max`。关闭并复制整个世界到另一套运行目录，两边都移除 Sable。连接同版本的专用服，执行 `/bsp_capacity ops read_max`，在日志核对 `blocks=221184 sable=false`。

## 实测

Windows 11，Intel Core Ultra 9 275HX，NVIDIA GeForce RTX 5070 Laptop GPU，Java 21.0.11。Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 专用服与客户端同机运行。两端堆上限 3 GiB，未安装 Create。客户端为 1280 × 720、Fancy、视野 70°、视距 6、模拟距离 5。两端报告通过版本和 `trial.id` 核对。客户端关闭了云、实体阴影、垂直同步和帧率上限。 [性能测量基线 `73526b8`](https://github.com/jxt159753/BlockSpaceProgram/commit/73526b8bac7e52dcb510903e6d2e71c26eb27583)

### 稳态负载

八种构型各跑两个状态。每格为中位数 / P95，括号内是同机位空场景增量，单位为 ms。开启原型的 16 MiB NBT 解码记账选项。

| 零件 | 船体节点 | 每节点块数 | 状态 | MSPT（Δ） | 帧耗时（Δ） |
| ---: | ---: | ---: | --- | ---: | ---: |
| 36 | 27 | 1,024 | `landed` | 6.31 / 14.19（+2.97 / +4.64） | 3.54 / 6.16（+0.35 / +0.17） |
| 36 | 27 | 1,024 | `drifting` | 5.86 / 17.02（+0.77 / +1.84） | 2.95 / 5.27（+0.63 / +0.51） |
| 72 | 27 | 1,024 | `landed` | 5.59 / 21.00（+0.38 / +7.20） | 3.62 / 6.22（+1.25 / +1.42） |
| 72 | 27 | 1,024 | `drifting` | 4.88 / 15.19（+1.26 / −0.72） | 3.54 / 6.19（+1.14 / +1.10） |
| 144 | 27 | 1,024 | `landed` | 1.94 / 3.52（−1.56 / −7.45） | 4.63 / 7.74（+1.43 / +1.27） |
| 144 | 27 | 1,024 | `drifting` | 2.34 / 23.85（+0.66 / +12.97） | 4.37 / 7.21（+2.26 / +2.70） |
| 288 | 27 | 1,024 | `landed` | 3.39 / 14.99（+0.59 / +2.12） | 6.53 / 9.70（+3.91 / +4.64） |
| 288 | 27 | 1,024 | `drifting` | 1.94 / 5.57（−2.29 / −17.91） | 6.09 / 8.79（+3.77 / +3.86） |
| 72 | 54 | 1,024 | `landed` | 2.24 / 6.45（+0.99 / +4.75） | 3.94 / 6.42（+1.53 / +2.07） |
| 72 | 54 | 1,024 | `drifting` | 1.90 / 6.34（−0.03 / −2.59） | 3.31 / 5.82（+0.98 / +1.20） |
| 72 | 108 | 1,024 | `landed` | 2.90 / 3.73（+1.38 / +0.14） | 2.81 / 5.42（−0.16 / +0.17） |
| 72 | 108 | 1,024 | `drifting` | 6.30 / 42.31（+4.53 / +28.00） | 3.62 / 6.97（+1.34 / +2.45） |
| 72 | 27 | 4,096 | `landed` | 5.45 / 15.94（+4.06 / +14.01） | 2.69 / 4.78（+0.98 / +1.37） |
| 72 | 27 | 4,096 | `drifting` | 8.21 / 20.00（+2.05 / −1.21） | 2.85 / 5.42（+0.46 / +0.71） |
| 72 | 27 | 8,192 | `landed` | 10.76 / 20.99（+5.91 / +4.14） | 2.88 / 5.53（+0.08 / +0.26） |
| 72 | 27 | 8,192 | `drifting` | 10.08 / 22.56（+5.49 / +5.00） | 2.74 / 5.24（+0.47 / +0.59） |

各轴都未出现首个越线档。最高 MSPT 中位数为 10.76 ms，最高帧耗时 P95 为 9.70 ms。144 件漂浮和 288 件档的采样时段与一次同机原型构建部分重叠。

### 布局与同步

同一布局的两个状态共用编解码大小。实体 NBT 的范围包括两种状态名称的长度差。表中延迟取首次追踪到渲染的时间。4,096 格档的首次完整显示时间取漂浮场景，8,192 格档使用单独的固定机位补测。

| 零件 / 船体节点 / 每节点块数 | 节点总数 | 布局同步 B | 布局 NBT B | 实体 NBT B | `landed` / `drifting`（ms） |
| --- | ---: | ---: | ---: | ---: | ---: |
| 36 / 27 / 1,024 | 63 | 503,059 | 503,054 | 504,584–504,586 | 616 / 179 |
| 72 / 27 / 1,024 | 99 | 664,603 | 664,598 | 666,704–666,706 | 141 / 139 |
| 144 / 27 / 1,024 | 171 | 987,675 | 987,670 | 990,929–990,931 | 106 / 168 |
| 288 / 27 / 1,024 | 315 | 1,633,819 | 1,633,814 | 1,639,377–1,639,379 | 307 / 214 |
| 72 / 54 / 1,024 | 126 | 1,005,979 | 1,005,974 | 1,008,512–1,008,514 | 98 / 130 |
| 72 / 108 / 1,024 | 180 | 1,688,751 | 1,688,746 | 1,692,149–1,692,151 | 273 / 242 |
| 72 / 27 / 4,096 | 99 | 1,659,931 | 1,659,926 | 1,662,032–1,662,034 | 未观测 / 2,743 |
| 72 / 27 / 8,192 | 99 | 2,987,035 | 2,987,030 | 2,989,136–2,989,138 | 1,520（固定机位补测） |

使用现有 2 MiB 记账上限时，客户端追踪最大载荷后因 `NbtAccounterException` 断开。失败的数据包是 `clientbound/minecraft:set_entity_data`。这档船体有 221,184 格。稳态表的最大节点数来自另一档，为 315 个节点。

开启 16 MiB 实验记账上限后，最大样船完整收包。第一轮截图可见船体，烘焙零件受实体位置的距离剔除。实体原点在指令舱下方 128 格。补测把布局原点移到指令舱，保持船体几何和组件字节数。用 `9655bb7` 上的原型复测，从开始追踪到完整解出 99 个节点为 1,126 ms，到完整显示为 1,520 ms。从移动观察者到完整显示共 2,407 ms。 [首帧截图](evidence/max-layout.png)

把同一最大载荷样船写入轨道层存档并正常关闭专用服。复制存档到无 Sable 的 Minecraft 1.21.1、NeoForge 21.1.267 专用服。无 Sable 的客户端成功连接，服务端从存档读回 72 个零件、27 个船体节点和 221,184 格船体。

普通构建和开启原型的构建均通过，共 124 项 JUnit 测试。普通构建的 JAR 中无原型类。

### 单次操作

每个值是实际发生操作的整个服务器刻，单位为 ms。三档各含 27 个船体节点，每节点 1,024 格。72 件为会话中的首个对接样本。

| 合并零件数 | 对接合并 | 解除对接 | 进入物理区重建 | 重启后加载 |
| ---: | ---: | ---: | ---: | ---: |
| 72 | 656.80 | 412.98 | 383.13 | 272.44 |
| 144 | 301.66 | 331.49 | 309.47 | 167.73 |
| 288 | 294.58 | 320.72 | 359.04 | 100.60 |

三档合并后的最高损坏下标分别为 85、157、301，均包含两个原船分级块。解对接恢复了两艘船的 UUID、各自两级和来船损坏。实际进入局部物理区触发了轨道快照重建。完整重启后，三艘船均恢复同样的布局、原船分级块和高位损坏状态。

## 决定

维护者确认采用方案 A。默认上限定为 72 个零件、54 个船体节点、144 级。对应零件和船体节点档的帧耗时 P95 最高为 6.42 ms，布局组件约 1.01 MB。144 级可容纳两艘各用满 72 级的装配船。原型的一次性场景使用两个分级块，共四级。

代码绝对上限定为 288 个零件、108 个船体节点、576 级。288 个零件和 108 个船体节点分别测到，组合上限还需要正式实现的专用服验收。576 级按每零件两级的现有规则推导。合并还要满足整船布局的同步预算。正式实现要实测最大允许构型的客户端接收和显示，并报告导致对接拒绝的上限项。 [Issue #140 的决定](https://github.com/jxt159753/BlockSpaceProgram/issues/140#决定)
