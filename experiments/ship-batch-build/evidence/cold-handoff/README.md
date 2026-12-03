# 首次随船入轨的服务端慢刻

按 #443 修订后的验收条件，先生成并加载沿线 105 列母星区块，再测首、次交接。 [预生成航线复测](#预生成航线复测) · [光影单人独显复测](#光影单人独显复测)

## 复测环境

- Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Temurin 21.0.13.1。专用服视距 12、模拟距离 5、堆上限 6 GiB。Linux，Xeon Platinum 8573C，4 核 CPU 配额，16 GiB 内存。客户端连接本机专用服，使用 Mesa llvmpipe。
- 对照为 `5c06ec8`。每趟使用种子 67 的新存档并重启专用服。两艘样船均从发射台生成并登船，再将飞船移到 `(10, 5933, 0)`，初速度为 `(125, 85, 4)` m/s。飞船在第 34 刻跨过上升交接线。第一次入轨后返回母星并在同一个进程中重新登上同型飞船。小船 4 节点，大船 63 节点、8,188 个船体方块。两版均用逐块写入对照。 [#418 计时环境与样船](../../README.md) · [样船固定提交](https://github.com/jxt159753/BlockSpaceProgram/tree/15efc31e159195861a9c4175d00a43a0136631fe/experiments/ascent-hitches)
- JFR 以 2 ms 为采样周期。探针另记录完整刻、维度刻、区块 future 的同步等待和交接方法的墙钟时间。嵌套事件的时间会重叠。编译线程上的 JIT 事件与服务端刻并行，表中的重叠时长不计入服务端方法耗时。
- Linux 组使用软件渲染。独显光影对照在 Windows 11 采集。 [验收环境](https://github.com/jxt159753/BlockSpaceProgram/issues/443)
- #442 合入批量建船后，一次独立显卡大船实测的首次交接刻为 497.12 ms，后三次为 97.51、86.00 和 46.12 ms。该组测量使用相同的飞船和起点。 [批量构建验收](https://github.com/jxt159753/BlockSpaceProgram/pull/445)

## 专用服结果

每个尺寸用三个独立的服务端进程和新存档。每个进程测首次及第二次交接。下表为完整刻的墙钟耗时，单位为 ms。

| 样船 | 首次入轨 | 第二次入轨 | 各趟首次多出 |
| --- | ---: | ---: | ---: |
| 小船 | 129.41、165.68、83.68 | 38.70、58.33、34.24 | 90.71、107.35、49.44 |
| 大船 | 1,072.82、1,185.32、2,496.30 | 222.03、316.58、347.84 | 850.79、868.74、2,148.47 |

六个对照进程从启动到 `Done` 用时 30.98–41.52 s，客户端从启动到加入专用服用时 31.45–35.44 s。所有完成的专用服交接都核对了乘员和客户端收到的格数与校验值。逐趟表还记录了载人飞船交接之前的最长刻和服务端各阶段耗时。空白格表示该次录制没有对应的计时探针。 [逐趟计时](dedicated-handoffs.csv)

## JFR 归因

额外用同一版本的大船采集了 `ServerChunkCache.getChunk` 同步等待。完整刻首次为 1,444.49 ms，第二次为 210.81 ms。冷刻中，母星区块 `[14,-1]`、`[14,0]` 和 `[14,1]` 分别等待 629.44、51.58 和 291.97 ms，合计 973.00 ms，占首趟多出的 1,233.68 ms 的约 79%。第二趟的交接刻无同步区块等待。读取发生在 `OrbitalRegion.enter` 前，JFR 栈经过 Sable 的 `PhysicsChunkTicketManager.inhabitChunk`。小船三个交接刻均无这类等待。

| 方法或事件 | 大船诊断趟首次 / 第二次（ms） | 小船首次 / 第二次中位数（ms） |
| --- | ---: | ---: |
| 主世界 `ServerLevel.tick` | 983.08 / 12.43 | 16.56 / 6.14 |
| 轨道空间 `ServerLevel.tick` | 3.89 / 0.24 | 2.18 / 0.23 |
| `OrbitalRegion.enter` | 412.56 / 190.33 | 86.21 / 32.76 |
| `SableShipFlight.rebuild` | 352.58 / 163.50 | 25.01 / 14.08 |
| `ShipCollisionBody.spawn` | 228.01 / 136.19 | 19.10 / 7.31 |
| `SubLevelContainer.allocateNewSubLevel` | 0.33 / 0.21 | 0.35 / 0.28 |
| `SableShipFlight.movePlayer` | 35.40 / 23.69 | 21.71 / 10.90 |
| 服务端线程 `jdk.ClassLoad` | 35.78 / 0.00 | 18.00 / 0.00 |
| 重叠的 `jdk.GCPhasePause` | 73.62 / 0.00 | 0.00 / 0.00 |

- Sable 在开服时已经为 `blockspaceprogram:orbital_space` 建立了 Rapier 场景。大船诊断趟的首次 plot 分配为 0.33 ms，轨道维度刻为 3.89 ms。船体重建比第二次多 189.08 ms，其中碰撞体构建多 91.82 ms。
- 大船三个正式对照的首趟类加载共 14.36、15.76 和 61.05 ms。类加载、JIT 和 GC 与其他阶段重叠。JFR 能看到编译活动与窗口并行，无法把编译线程重叠的时间当作主线程的停顿。
- 零件模型、光滑外壳和交接替身网格在客户端渲染。专用服与客户端分进程，服务端交接刻没有经过这些缓存。服务端的船体、碰撞格和六向投影重建仍随船体规模增大。光影单人里两个线程可能争用 CPU，需实机 JFR 对照。

## 光影单人补采

使用 Mesa 25.0.7 llvmpipe、Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1 HIGH。视距为 32，模拟距离为 5。各尺寸各开一次种子 67 的存档，记录同一进程中的首次和第二次交接。由于使用软件渲染，这组数据仅用于核对调用路径。

| 样船 | 完整集成服刻首次 / 第二次（ms） | 母星区块同步等待首次 / 第二次（ms） | 集成服启动至玩家加入（s） |
| --- | ---: | ---: | ---: |
| 小船 | 277.44 / 126.16 | 0.00 / 0.00 | 23.54 |
| 大船 | 1,308.55 / 233.83 | 584.82 / 0.00 | 20.78 |

大船首趟仍在母星等待同样的三列区块。JFR 记录的轨道维度刻为 4.07 ms，plot 分配为 0.58 ms。大船录制启动期间记录过 JFR 方法采样器错误。两个窗口都没有采到渲染线程的缓存栈，软件组无法量化零件模型和外壳网格的耗时。

## 预加载试验

沿用本模组现有的异步区块票据，试过按预测的离场位置和沿途船体范围提交母星区块。下表的「交接前最长刻」从飞船出发后的第一个物理刻起算，止于交接前一刻。大船三个对照的交接前最长刻为 1.64–2.06 s。

| 方案 | 大船首次 / 第二次交接（ms） | 大船交接前最长刻（ms） |
| --- | ---: | ---: |
| 按入轨点与船体半径申请区块 | 374.96 / 230.82 | 7,427.80 |
| 沿近程航线申请 `FULL` 区块 | 1,384.64 / 435.91 | 1,965.56 |
| 仅申请入轨点的船体占地 | 649.52 / 239.90 | 6,317.71 |
| 在入轨点的船体占地上加一段预测余量 | 615.68 / 305.95、335.81 / 315.31 | 7,691.10、7,536.75 |
| 每次只申请最近的一个缺失 `FULL` 区块 | 2,065.25 / 200.67 | 1,564.01 |

加预测余量后，两趟大船的交接刻均没有同步区块等待，但交接前 20 刻都在母星 `[6,-1]` 等了超过 7 s。小船同方案在交接前 25 刻等了 4.83 s。两项使用 `FULL` 票据的试验分别在关服保存阶段超过 65 s 和 40 s，近程方案的线程栈停在 `ChunkMap.processUnloads`。这些候选都已撤回。正式构建的启动、存档和网络路径与对照一致。

## 上游报告草稿

**Sable 2.0.6 的物理区块票据会在服务端线程等待主世界中的新列区块**

在 Minecraft 1.21.1、NeoForge 21.1.267 和 Sable 2.0.6 上，将已载人且持有子层级强制加载票据的刚体放到母星上空，以 125 m/s 水平经过未就绪的地面区块。JFR 的同步路径经过 `PhysicsChunkTicketManager.update`、`inhabitChunk`、`ServerChunkCache.getChunk(FULL, true)` 和 `managedBlock`。冷刻等待三个母星区块共 973 ms，第二次同路线飞行时这三列已经就绪。预取交接点的区块使交接前 20 刻的同步等待增长到 7 s 以上。 [Sable 2.0.6 调用点](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/common/src/main/java/dev/ryanhcode/sable/sublevel/system/ticket/PhysicsChunkTicketManager.java)

对强制加载的刚体，这个同步调用遍历水平包围盒覆盖的每一列，与刚体高度无关。物理区段登记随后才检查垂直区段索引。整个物理包围盒高于建造上限时，地面列不会加入碰撞所用的物理区段，所以同步等待不会提供碰撞数据。 [Sable 2.0.6 区段登记](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/common/src/main/java/dev/ryanhcode/sable/sublevel/system/ticket/PhysicsChunkTicketManager.java)

最小复现需要一个宽约 18 格的强制加载刚体、一名乘员和一段未加载的新地形。将刚体置于世界建造高度以上并沿水平方向飞行，记录进入新列时的 `ServerLevel.tick`。请检查高于所有地形碰撞体的刚体能否先排队加载地面列，再在列就绪后附加地面碰撞区块。刚体本身的加载票据和保存归属需要继续生效。

## 预生成航线复测

对照使用包含 #442 的 `bcae192`，修改版为 `4df9b55`。样船、起点、速度和专用服版本沿用上文。大船入轨使用正式的批量构建，小船逐块写入。每次开服复制同尺寸的种子 67 地形，保留母星和轨道空间的区块文件。测试脚本确认母星航线下方 `[-3,-2]` 至 `[17,2]` 的 105 列区块全已就绪，再从发射台生成并登上样船。每趟都在第 34 刻进入轨道空间。首趟完成后返回母星，以同型船再飞一次。JFR 采样周期为 3 ms。

### 专用服前后对照

每版每种样船独立开服三次。各趟的完整服务端刻及冷、热差值以 ms 计。24 个窗口中的母星区块同步等待均为 0 ms。修改前小船第一趟额外记录到 20.66 ms 的轨道区块等待，调用栈经过原版乘员重新定位到座椅。 [逐趟 JFR 和飞船状态](pregenerated-route.csv)

| 样船 | 版本 | 首次入轨 | 第二次入轨 | 各趟首次多出 |
| --- | --- | ---: | ---: | ---: |
| 小船 | 修改前 | 166.89、70.63、70.93 | 258.87、49.61、29.59 | −91.98、21.01、41.34 |
| 小船 | 修改后 | 127.95、102.47、98.52 | 42.73、64.60、72.95 | 85.21、37.87、25.57 |
| 大船 | 修改前 | 225.00、136.89、242.11 | 282.52、180.71、98.35 | −57.52、−43.83、143.76 |
| 大船 | 修改后 | 101.96、262.45、144.01 | 350.62、196.92、117.56 | −248.66、65.53、26.45 |

修改前的大船第三趟冷刻多出 143.76 ms，其中交接多 100.80 ms，重建多 84.11 ms。重建内，气动投影多 18.86 ms，碰撞体构建多 61.04 ms。碰撞体构建内，原版高度图与 Sable 质量重建各多 28.75 ms 和 29.17 ms。服务端类加载与这些阶段重叠，覆盖首刻中的 16.33 ms。

气动投影直接汇总整格可见面，只在与烘焙零件或外壳重叠处按 1/4 格判断遮挡。所有方向的面积、压心、阻力面积和分节点受风面积都用逐格投影做等价性测试。大船首次气动投影的中位数从 19.68 ms 降到 6.87 ms，飞船重建从 150.60 ms 降到 88.06 ms。完整首次交接刻的中位数从 225.00 ms 降到 144.01 ms。

修改后大船最大冷、热差为 65.53 ms。该趟碰撞体构建多 46.96 ms，气动投影少 13.33 ms，类加载和 GC 分别与首刻重叠 8.38 ms 和 32.47 ms。修改后小船首次交接刻中位数为 102.47 ms，修改前为 70.93 ms。两版小船的气动投影中位数均小于 2 ms。修改后小船最大冷、热差为 85.21 ms，其中传送乘员多 32.70 ms，母星维度刻多 12.11 ms，飞船重建多 2.47 ms。JIT 编译线程与服务端刻并行，其覆盖时间单独记录。

两版大小船每趟均核对服务端的乘员、分级、燃料、质量、质心、惯性和 plot 方块校验值。大船保有 8,224 格和 3,600 kg 燃料，小船保有 76 格和 900 kg 燃料。两趟大船测试服在保存阶段超过关服时限，结束进程后保留了已采集的完整交接窗口。每趟重开都用独立的地形副本。

| 样船 | 专用服从进程启动到 `Done` 中位数（s） | 从进程启动到玩家加入中位数（s） |
| --- | ---: | ---: |
| 小船 | 32.82 → 31.65 | 49.91 → 46.12 |
| 大船 | 33.92 → 30.80 | 44.22 → 41.73 |

`./gradlew --offline build` 通过，470 项 JUnit 测试全部通过。装有正式构建的无 Sable 专用服成功启动，发射台生成四节点静态飞船，随后正常保存并关服。

### 光影单人软件补测

使用上文的 Mesa llvmpipe、Iris 和 HIGH 光影配置。修改前后各为每种样船独立开档一次，两趟交接使用同一进程。下表用外层的 `IntegratedServer.tickServer` 作为完整刻，进档时间从集成服开始启动算到试飞员加入。 [逐趟 JFR 和飞船状态](pregenerated-route.csv)

| 样船 | 版本 | 首次 / 第二次入轨（ms） | 进档时间（s） |
| --- | --- | ---: | ---: |
| 小船 | 修改前 | 131.22 / 99.19 | 7.92 |
| 小船 | 修改后 | 104.28 / 154.03 | 6.51 |
| 大船 | 修改前 | 912.58 / 118.21 | 7.17 |
| 大船 | 修改后 | 166.13 / 216.09 | 8.28 |

修改前大船多出的 794.37 ms 中，580.54 ms（约 73%）来自乘员重新登船时同步取得轨道空间区块 `[1,-1]`。执行样本经过 Sable 的乘员定位钩子和原版 `Entity.setPosRaw`。飞船重建另多出 177.60 ms，其中碰撞体构建多 104.97 ms。软件组的八个窗口中，母星区块同步等待均为 0 ms。大船修改前后的进档时间在本次软件样本中增加 1.11 s。

### 光影单人独显复测

2026-12-03 使用 Windows 11、Core Ultra 9 275HX、RTX 5070 Laptop GPU（驱动 621.01，OpenGL 4.6）和 Microsoft OpenJDK 21.0.11。Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Sodium 0.8.13、Iris 1.8.14-beta.1、Complementary Reimagined r5.5.1 HIGH。视距 32、模拟距离 5、堆上限 6 GiB、窗口 854 × 480、帧率上限 120，关闭垂直同步。

对照为 `bcae192`，修改版为 `60f6f32`。两版均从同一份已预生成并确认实验性设置的种子 67 存档复制进档。每版每种船各启动三个独立客户端进程，同一进程内飞两趟。探针在航线 105 列区块全部就绪后发射。两种船都在出发后第 34 刻入轨。日志核对了显卡、HIGH 档、两个维度的光影管线，以及乘员、分级、燃料、plot 方块数和校验值。24 个交接窗口中的母星和轨道空间同步区块等待均为 0 ms。

下表取外层 `IntegratedServer.tickServer` 的墙钟时间，单位为 ms。各列的数字按同一组进程顺序排列。 [逐趟 JFR 和飞船状态](windows-hardware-handoffs.csv)

| 样船 | 版本 | 首次入轨 | 第二次入轨 | 各趟首次多出 |
| --- | --- | ---: | ---: | ---: |
| 小船 | 修改前 | 112.73、99.68、80.68 | 27.15、34.52、30.04 | 85.59、65.16、50.64 |
| 小船 | 修改后 | 114.08、88.73、109.33 | 21.40、38.11、30.57 | 92.68、50.62、78.76 |
| 大船 | 修改前 | 113.11、146.36、125.47 | 44.64、45.74、44.29 | 68.48、100.62、81.18 |
| 大船 | 修改后 | 138.40、199.11、172.69 | 53.65、48.10、50.84 | 84.76、151.01、121.85 |

大船首次 `ShipAerodynamics.project` 的中位数从 6.81 ms 降到 3.55 ms，完整首刻中位数从 125.47 ms 升到 172.69 ms。修改后大船有两趟超出 100 ms 的冷、热差预算。下表按 `OrbitalRegion.enter` 切分完整刻，每格为冷刻减热刻的墙钟时间。

| 修改后大船 | 完整刻差（ms） | 交接前 | `OrbitalRegion.enter` 内 | 交接后 |
| --- | ---: | ---: | ---: | ---: |
| 第 2 个进程，第 205 刻 | 151.01 | 47.32（31.3%） | 94.67（62.7%） | 9.03（6.0%） |
| 第 3 个进程，第 197 刻 | 121.85 | 7.45（6.1%） | 104.50（85.8%） | 9.91（8.1%） |

- 第 2 个进程的交接前差值中，母星 `ServerLevel.tick` 多用 42.43 ms。该段的两个服务端样本都在原版 `PalettedContainer.pack` 的调用栈中。交接内，重建、乘员传送和移除母星船体分别多用 44.54、14.18、9.84 ms，其余交接步骤合计多用 26.11 ms。重建差值中，碰撞体构建占 41.85 ms，含 Sable 登记物理区段 22.37 ms 和原版高度图 7.55 ms。气动投影多用 1.33 ms。
- 第 3 个进程的重建、乘员传送和移除母星船体分别多用 38.34、7.88、28.12 ms，其余交接步骤合计多用 30.16 ms。重建差值中，碰撞体构建占 33.04 ms，含 Sable 登记物理区段 9.73 ms 和原版高度图 8.44 ms。气动投影多用 3.26 ms。
- 这两趟首刻的服务端类加载覆盖 43.17 和 56.79 ms，第 3 个进程还记录到 20.44 ms 的 GC 停顿。这些事件与方法计时重叠。渲染线程在修改后大船首刻采到 0、1、2 个零件网格或交接替身相关样本，次刻为 0、0、1 个。它们只表明渲染工作与服务端交接并行发生。

集成服启动从 `ServerAboutToStartEvent` 算到玩家加入。进档从打开存档的请求算到客户端玩家就绪且加载界面关闭。下表为每版每种船三个独立进程的中位数，单位为 s。

| 样船 | 集成服启动到加入 | 请求到画面可操作 |
| --- | ---: | ---: |
| 小船 | 4.46 → 4.39（−0.07） | 9.35 → 9.29（−0.06） |
| 大船 | 4.44 → 4.59（+0.15） | 9.44 → 9.33（−0.11） |

按中位数比较，两个尺寸的集成服启动和进档都在 1 s 增量预算内。大船逐次进档为 8.763、9.489、9.440 s → 10.236、9.332、9.116 s，第一组独立进程相差 +1.47 s。表中同时保留了请求到加入的中间时间。Windows 上未加探针的修改版通过 `.\gradlew.bat --offline build`，470 项 JUnit 测试通过。 [逐趟计时](windows-hardware-handoffs.csv)

### 复测步骤

在两份临时工作树中分别检出 `bcae192` 和本 PR，添加同一套采集探针及 #407 样船。这个探针只用于验证。 [探针补丁](pregenerated-route-probe.patch) · [样船固定提交](https://github.com/jxt159753/BlockSpaceProgram/tree/15efc31e159195861a9c4175d00a43a0136631fe/experiments/ascent-hitches)

```sh
git fetch origin refs/pull/407/head
git archive 15efc31e159195861a9c4175d00a43a0136631fe experiments/ascent-hitches/resources/data \
  | tar -xf - --strip-components=3 -C src/main/resources
git apply --unidiff-zero /path/to/pregenerated-route-probe.patch
./gradlew jar
```

1. 使用种子 67，先在母星执行 `forceload add -48 -32 287 47`。轮询 `bsp_cold_handoff terrain`，直到日志显示 `pending=0`，保存地形作为各次测试的起点。修改前后为同尺寸的每次开服使用同一份地形副本。
2. 为专用服和客户端安装采集 JAR 及 Sable 2.0.6。专用服视距 12，模拟距离 5。在首次航行前执行同样的 `forceload` 和地形就绪检查。将玩家传送到 `(24, 153, 24)` 并执行 `bsp_facility set <玩家> assembly_table 2`。执行 `bsp_cold_handoff small` 或 `bsp_cold_handoff large`。入轨后执行 `bsp_cold_handoff state`。执行 `bsp_cold_handoff clear` 返回母星并重复。
3. 光影单人使用视距 32，模拟距离 5，安装指定版本的 Sodium、Iris 和 Complementary Reimagined，选择 HIGH。每次独立启动客户端并打开副本。给客户端加 `-Dbsp443.integrated=small` 或 `-Dbsp443.integrated=large` 可自动配好样船并完成两次交接。自动化客户端加 `-Dbspqa.noMouseGrab=true`。
4. 每组各运行三个独立进程。用 `jfr print --events bsp.ColdHandoffPhase handoff.jfr` 取 `OrbitalRegion.enter` 所在的同一刻号。专用服取 `MinecraftServer.tickServer`，单人取外层的 `IntegratedServer.tickServer`。同时查看该窗口内的 `jdk.ThreadPark` 和 `ServerChunkCache.getChunk`，确认母星航线上没有同步区块等待。比较各进程内部的首、次交接差值和完整的开服、进档耗时。

```text
-XX:FlightRecorderOptions=stackdepth=112
-XX:StartFlightRecording=name=cold,settings=profile,dumponexit=true,filename=handoff.jfr,jdk.ExecutionSample#period=3ms,jdk.NativeMethodSample#period=3ms,jdk.ClassLoad#enabled=true,jdk.ClassLoad#threshold=0ms,jdk.Compilation#threshold=0ms,jdk.ThreadPark#threshold=500us,jdk.JavaMonitorEnter#threshold=1ms
```

## 首轮诊断的复测步骤

在临时工作树里取回 #407 的样船资源并应用探针。探针依赖 #418 已有的试验构建。 [采集补丁](probe.patch)

```sh
git fetch origin refs/pull/407/head
mkdir -p runs
git worktree add --detach runs/issue-443-replay 5c06ec8614d24ecc7ede946b058442ed43e511e6
cd runs/issue-443-replay
git archive 15efc31e159195861a9c4175d00a43a0136631fe experiments/ascent-hitches/resources/data | tar -xf -
git apply --unidiff-zero ../../experiments/ship-batch-build/evidence/cold-handoff/probe.patch
./gradlew -PshipBatchBuild jar
```

服务端和客户端均安装实验 JAR 以及 Sable 2.0.6。以种子 67 新建世界并使用视距 12、模拟距离 5。给专用服加上下列 JVM 参数。玩家连接后将装配台设施等级设为 2，并移动到 `(24, 153, 24)`。运行 `bsp_cold_handoff small` 或 `bsp_cold_handoff large`。入轨后用 `batch342 state` 记录飞船。执行 `bsp_cold_handoff clear` 后发射同型船并重复，关服会写入 JFR。

```text
-Dbsp.handoff.fixture=true
-Dbsp.shipBatchBuild.mode=baseline
-XX:FlightRecorderOptions=stackdepth=128
-XX:StartFlightRecording=name=cold,settings=profile,dumponexit=true,filename=handoff.jfr,jdk.ExecutionSample#period=2ms,jdk.NativeMethodSample#period=2ms,jdk.ClassLoad#enabled=true,jdk.ClassLoad#threshold=0ms,jdk.Compilation#threshold=0ms,jdk.ThreadPark#threshold=1ms,jdk.JavaMonitorEnter#threshold=1ms,jdk.FileRead#threshold=1ms,jdk.FileWrite#threshold=1ms
```

用 `jfr print --events bsp.ColdHandoffPhase handoff.jfr` 取 `OrbitalRegion.enter` 所在刻的精确起止时间，再按该窗口筛选 `jdk.ExecutionSample`、`jdk.NativeMethodSample`、`jdk.ClassLoad`、`jdk.ThreadPark` 和 `jdk.GCPhasePause`。每次测试使用独立档案，避免覆盖首趟记录。
