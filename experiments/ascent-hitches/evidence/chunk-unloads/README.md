# 单人入轨后的主世界区块卸载

## 测试环境

- Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6。Temurin 21.0.13，游戏堆上限 6 GiB。AMD EPYC 9V74，4 核 CPU 配额，16 GiB 内存。Mesa 25.0.7 llvmpipe 软件渲染，854 × 480，帧率上限 120 FPS，关闭垂直同步。
- 原版渲染器视距 12。光影组视距 32，使用 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1 HIGH。两组模拟距离均为 5。
- 对照为 `b9070a042ba0ecd4c6664102e11e22e82c4669d1` 的 `main`，修改版为 `0ef06f30b1b9d0254b1c49a3fdf5c56eab2fbb17`。两版都加载 PR #407 的开发采集器和增强动力小船。每趟重启客户端，新建种子 67 的默认地形单人存档。等视距边缘区块加载后，在 `(0, 150, 0)` 的发射台以 100% 节流点火。燃料降至约 455 kg 时分级，入轨关机，滑行至少 60 秒。 [样船与发射步骤](https://github.com/jxt159753/BlockSpaceProgram/blob/15efc31e159195861a9c4175d00a43a0136631fe/experiments/ascent-hitches/README.md#复现增强动力补测)
- 每刻记录旧主世界 `ChunkMap.processUnloads` 中调度和消费卸载任务的耗时。就绪任务峰值按调度前、进入消费循环前和消费结束时取最大值。积压是待转入卸载流程的区块与已经等待卸载的区块之和。排空时间取最后一个有待处理任务的刻结束时刻。
- 前 10 秒和完整 60 秒均从集成服务端交接刻结束时起算，按每个刻的开始时间归入窗口。JFR 以 5 ms 周期采样。首趟原版对照在滑行 CSV 写完后转储 JFR。

## 逐趟结果

| 配置 | 版本 | 趟次 | 交接（ms） | 前 10 秒 >50 ms / 最长（ms） | 60 秒 >50 ms / 最长（ms） | 就绪任务峰值 | 积压峰值 | 排空（s） | 记录 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 原版 12 | 对照 | 1 | 77.05 | 6 / 93.10 | 7 / 93.10 | 1,760 | 1,760 | 0.82 | [CSV](before-vanilla-1/ticks.csv) · [时间图](before-vanilla-1/timeline.png) · [慢刻](before-vanilla-1/slow-ticks.csv) · [调用栈](before-vanilla-1/slow-stacks.csv) |
| 原版 12 | 对照 | 2 | 46.40 | 6 / 104.14 | 11 / 104.14 | 1,760 | 1,760 | 0.79 | [CSV](before-vanilla-2/ticks.csv) · [时间图](before-vanilla-2/timeline.png) · [慢刻](before-vanilla-2/slow-ticks.csv) · [调用栈](before-vanilla-2/slow-stacks.csv) |
| 原版 12 | 对照 | 3 | 37.41 | 6 / 112.09 | 10 / 112.09 | 1,744 | 1,744 | 0.91 | [CSV](before-vanilla-3/ticks.csv) · [时间图](before-vanilla-3/timeline.png) · [慢刻](before-vanilla-3/slow-ticks.csv) · [调用栈](before-vanilla-3/slow-stacks.csv) |
| 原版 12 | 4 ms | 1 | 73.96 | 1 / 66.20 | 1 / 66.20 | 1,756 | 1,756 | 5.89 | [CSV](after-vanilla-1/ticks.csv) · [时间图](after-vanilla-1/timeline.png) · [慢刻](after-vanilla-1/slow-ticks.csv) · [调用栈](after-vanilla-1/slow-stacks.csv) |
| 原版 12 | 4 ms | 2 | 114.22 | 2 / 96.43 | 4 / 96.43 | 1,757 | 1,757 | 6.09 | [CSV](after-vanilla-2/ticks.csv) · [时间图](after-vanilla-2/timeline.png) · [慢刻](after-vanilla-2/slow-ticks.csv) · [调用栈](after-vanilla-2/slow-stacks.csv) |
| 原版 12 | 4 ms | 3 | 40.66 | 3 / 95.39 | 4 / 95.39 | 1,760 | 1,760 | 6.52 | [CSV](after-vanilla-3/ticks.csv) · [时间图](after-vanilla-3/timeline.png) · [慢刻](after-vanilla-3/slow-ticks.csv) · [调用栈](after-vanilla-3/slow-stacks.csv) |
| 光影 32 | 对照 | 1 | 195.55 | 12 / 504.72 | 18 / 504.72 | 4,827 | 6,827 | 1.86 | [CSV](before-iris-1/ticks.csv) · [时间图](before-iris-1/timeline.png) · [慢刻](before-iris-1/slow-ticks.csv) · [调用栈](before-iris-1/slow-stacks.csv) |
| 光影 32 | 对照 | 2 | 71.48 | 9 / 614.88 | 12 / 614.88 | 4,980 | 6,980 | 2.19 | [CSV](before-iris-2/ticks.csv) · [时间图](before-iris-2/timeline.png) · [慢刻](before-iris-2/slow-ticks.csv) · [调用栈](before-iris-2/slow-stacks.csv) |
| 光影 32 | 对照 | 3 | 76.86 | 10 / 589.51 | 13 / 589.51 | 4,685 | 6,685 | 2.12 | [CSV](before-iris-3/ticks.csv) · [时间图](before-iris-3/timeline.png) · [慢刻](before-iris-3/slow-ticks.csv) · [调用栈](before-iris-3/slow-stacks.csv) |
| 光影 32 | 4 ms | 1 | 70.70 | 14 / 136.36 | 22 / 139.88 | 6,900 | 6,900 | 16.95 | [CSV](after-iris-1/ticks.csv) · [时间图](after-iris-1/timeline.png) · [慢刻](after-iris-1/slow-ticks.csv) · [调用栈](after-iris-1/slow-stacks.csv) |
| 光影 32 | 4 ms | 2 | 123.44 | 7 / 113.00 | 11 / 113.00 | 6,919 | 6,944 | 16.59 | [CSV](after-iris-2/ticks.csv) · [时间图](after-iris-2/timeline.png) · [慢刻](after-iris-2/slow-ticks.csv) · [调用栈](after-iris-2/slow-stacks.csv) |
| 光影 32 | 4 ms | 3 | 115.99 | 6 / 144.88 | 10 / 144.88 | 6,960 | 6,960 | 15.60 | [CSV](after-iris-3/ticks.csv) · [时间图](after-iris-3/timeline.png) · [慢刻](after-iris-3/slow-ticks.csv) · [调用栈](after-iris-3/slow-stacks.csv) |

完整字段包括每趟的 60 秒刻数、卸载阶段最长耗时、慢刻与卸载调用栈的重叠。 [汇总 CSV](summary.csv)

## 剩余慢刻

- 原版组修改前，前 10 秒每趟都有 6 个慢刻。修改后分别为 1、2、3 个，均与 GC 暂停重叠。第 2 趟的 96.43 ms 慢刻包含 87.99 ms 的 GC 暂停，窗口内未采到执行样本。60 秒滑行中的其他慢刻采到了 `ServerChunkCache.tickChunks`、`PersistentEntitySectionManager.canPositionTick` 和 `Rapier3D.step`。 [第 2 趟](after-vanilla-2/slow-ticks.csv) · [第 3 趟](after-vanilla-3/slow-stacks.csv)
- 光影组修改前，三趟前 10 秒的最长刻分别为 504.72、614.88 和 589.51 ms。其中卸载阶段分别占 494.14、556.33 和 558.24 ms。JFR 采到 `ChunkMap.processUnloads` → `ChunkMap.save` → `ChunkSerializer.write`。修改后，光影的最大就绪队列为 6,960 项，三趟在 15.60–16.95 秒排空。 [对照第 2 趟](before-iris-2/slow-stacks.csv) · [修改后第 3 趟](after-iris-3/timeline.png)
- 光影第 3 趟在 9.575 秒处有一个 52.63 ms 的刻，卸载阶段为 5.90 ms，其余为 46.72 ms。7 个执行样本中，1 个经过卸载保存，6 个经过方块计划刻和方块实体更新。该刻未与 JFR GC 暂停重叠。前 10 秒的卸载验收保留未勾选。 [慢刻明细](after-iris-3/slow-ticks.csv) · [调用栈](after-iris-3/slow-stacks.csv)
- 光影组修改后的最长刻为 144.88 ms，与 109.69 ms 的 GC 暂停重叠。另一个 138.51 ms 慢刻的卸载阶段耗时 4.09 ms。JFR 采到 `ServerChunkCache.tickChunks` → `PersistentEntitySectionManager.canPositionTick`、`Level.tickBlockEntities` 和 `Rapier3D.tick`。部分滑行慢刻采到 `ChunkMap.saveChunkIfNeeded` 的常规保存路径。 [第 1 趟](after-iris-1/slow-stacks.csv) · [第 3 趟](after-iris-3/slow-stacks.csv)
- 每次开始处理下一项卸载任务前都重新检查预算。单项同步保存和进程暂停可能让墙钟耗时越过 4 ms。逐刻 CSV 保留实测墙钟值，JFR 归因另列重叠的 GC 暂停和调用栈。

## 存档与构建验证

单独注册轨道服务端 Mixin 后，在 `0774121ccce0ed7f48177eb004cd8778c4485b57` 复验。配置按物理客户端侧加载，目标为集成服的 `ChunkMap`。12 趟性能对照使用迁移前的同一段卸载逻辑。存档复验使用原版渲染器、视距 32 和同种子预先生成的主世界区块。

- 退出请求发出时有 7,420 个区块等待调度或卸载。关服开始时，测试区块 `[-20, -20]` 仍有未保存的改动。完整退出并重开后，在 `(-312, 151, -312)` 核对了绿宝石块和相邻箱子里的 37 颗钻石。乘员已回到轨道飞船的座位，飞船 UUID 与退出前一致。
- 在另一份存档中通过返回主世界功能回到同一测试位置。读取时仍有 6,640 个待卸载区块，绿宝石块和箱中 37 颗钻石均可读取。
- Sable 2.0.6 专用服在区块 `[20, 0]` 放置绿宝石块和存有 37 颗钻石的箱子。移除强制加载，确认区块卸载后正常关服。重启后读回方块与物品，执行 `save-all flush` 成功。移除 Sable 后，新世界正常启动并完成保存。
- `./gradlew build` 通过 421 项 JUnit 测试。另通过 8 项 Node 测试与 Wiki 链接检查。发布 JAR 包含轨道 Mixin 和配置文件。 [轨道 Mixin 配置](../../../../src/main/resources/blockspaceprogram.orbit.server.mixins.json)

## 复测

在 `runs/` 下为两个版本各建一个临时工作树。取 PR #407 固定版本的采集器和样船，再应用本次的探针补丁。补丁给逐刻 CSV 加入卸载队列字段，并自动执行点火、分级、关机和采集。 [探针补丁](probe.patch)

```sh
git fetch origin refs/pull/407/head
mkdir -p runs
git worktree add --detach runs/issue-410-replay 0ef06f30b1b9d0254b1c49a3fdf5c56eab2fbb17
cd runs/issue-410-replay
git archive 15efc31e159195861a9c4175d00a43a0136631fe experiments/ascent-hitches | tar --exclude='*/evidence' -x
git apply --unidiff-zero ../../experiments/ascent-hitches/evidence/chunk-unloads/probe.patch
```

先用 `./gradlew prepareAscentHitchesClientRun` 准备目录，在 `runs/ascentHitches/vanilla/mods/` 放入 Sable。在运行目录的 `options.txt` 写入 `onboardAccessibility:false`。每趟使用不同的 `bspqaRun` 名称。光影组参照 PR #407 放置 3 个模组和光影包，选 HIGH 预设，追加 `-PascentProfile=iris`，把 `bspqaDistance` 改为 32。 [光影组安装步骤](https://github.com/jxt159753/BlockSpaceProgram/blob/15efc31e159195861a9c4175d00a43a0136631fe/experiments/ascent-hitches/README.md#复测步骤)

```sh
./gradlew -PbspqaRun=after-vanilla-1 -PbspqaDistance=12 runAscentHitchesClient
```

CSV 写入运行目录的 `ascent-hitches/`。运行目录的 `ascent.jfr` 会随下一趟采集重新生成。保存每趟的 JFR 和同目录下的 `capture.properties`，可按该文件的标签和线程 ID 关联采样与刻区间。
