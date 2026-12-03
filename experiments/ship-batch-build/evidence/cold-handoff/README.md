# 首次随船入轨的服务端慢刻

## 复测环境

- Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Temurin 21.0.13.1。专用服视距 12、模拟距离 5、堆上限 6 GiB。Linux，Xeon Platinum 8573C，4 核 CPU 配额，16 GiB 内存。客户端连接本机专用服，使用 Mesa llvmpipe。
- 对照为 `5c06ec8`。每趟使用种子 67 的新存档并重启专用服。两艘样船均从发射台生成并登船，再将飞船移到 `(10, 5933, 0)`，初速度为 `(125, 85, 4)` m/s。飞船在第 34 刻跨过上升交接线。第一次入轨后返回母星并在同一个进程中重新登上同型飞船。小船 4 节点，大船 63 节点、8,188 个船体方块。两版均用逐块写入对照。 [#418 计时环境与样船](../../README.md) · [样船固定提交](https://github.com/jxt159753/BlockSpaceProgram/tree/15efc31e159195861a9c4175d00a43a0136631fe/experiments/ascent-hitches)
- JFR 以 2 ms 为采样周期。探针另记录完整刻、维度刻、区块 future 的同步等待和交接方法的墙钟时间。嵌套事件的时间会重叠。编译线程上的 JIT 事件与服务端刻并行，表中的重叠时长不计入服务端方法耗时。
- 当前环境没有独立或集成显卡。光影单人三趟对照仍待实机复测。 [验收环境](https://github.com/jxt159753/BlockSpaceProgram/issues/443)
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

最小复现需要一个宽约 18 格的强制加载刚体、一名乘员和一段未加载的新地形。将刚体置于世界建造高度以上并沿水平方向飞行，记录进入新列时的 `ServerLevel.tick`。请检查高于所有地形碰撞体的刚体能否先排队加载地面列，再在列就绪后附加地面碰撞区块。刚体本身的加载票据和保存归属需要继续生效。

## 复测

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
