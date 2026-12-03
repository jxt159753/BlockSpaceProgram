# #393 单人测试记录

RTX 5070 本机复测包含修改前后 24 趟对照和 6 趟光影大船分段计时。 [本机复测报告与逐趟证据](rtx-5070/README.md)

第二轮记录比较了延迟创建区块渲染缓冲前后的三趟原版小船航程，还包含增强动力大船从发射台进入轨道空间的记录。逐次的交接帧、交接刻、区块视图分配量和光影结果见 [区块渲染缓冲复测](terrain-buffers/README.md)。

基线为 `8f577d09ddaf932614f0918ecbd0331cfa11d976`，只加计时器和测试夹具。Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6，Temurin Java 21.0.13，堆上限 6 GiB。测试机为 Linux 云实例，Intel Xeon Platinum 8573C，5 个可见 CPU，CPU 配额相当于 4 核，内存上限 16 GiB。OpenGL 使用 Mesa 25.0.7 llvmpipe 软件渲染。窗口 854 × 480，帧率上限 120，关闭垂直同步，模拟距离 5。新建默认地形世界，种子 67。原版视距为 12。

## 发射台样船

两艘船都从实际发射台生成，登船后切到保持航向并以 100% 节流点火。小船照 `docs/vab.md` 的几何搭成 4 个烘焙零件，下级油量余约 1 kg 时执行第 2 级。0.3.0 内置数据使实测满油质量为 982 kg、燃料共 150 kg，每级推力 80 kN。这次飞行在海拔 725.03 m 达到最高点，大气层顶为 4,000 m。

大船沿用 `HandoffTestShip.design(level, true)`。发射后的实测质量为 9,147 kg，燃料 50 kg，唯一发动机的满推力为 12 kN。推重比约 0.134，记录中船留在发射台。#342 最初把样船放在交接线附近测换维度。 [原型复测步骤](../../ship-batch-build/README.md#复测)

| 原样船与渲染器 | 最长帧（ms） | 帧 >50 ms | 最长刻（ms） | 刻 >50 ms | 记录 |
| --- | ---: | ---: | ---: | ---: | --- |
| 小船，原版 | 1,799.67 | 226 | 558.31 | 102 | [CSV 和图](vanilla-small-fixture) |
| 大船，原版 | 369.79 | 63 | 152.26 | 32 | [CSV 和图](vanilla-large-fixture) |
| 大船，光影 | 无完整帧 | — | 109.05 | 24 | [CSV 和图](iris-large-fixture) |

光影大船的点火记录有 219 个完整集成服务端刻。客户端在该窗口内没有一帧同时完成起止采样。

## 补测航程

补测沿用小船的几何、分级和正常发射、飞行及交接路径。测试夹具把每级燃料设为 450 kg，每级两个喷口各 30 kN。下级燃料余约 5 kg 时分离。母星上升交接后关机，滑行 60 秒。推力和燃料调整只用于这次采样。

基线在 8.65 秒经过最大动压 3,861.63 Pa，在 26.54 秒完成服务端上升交接。交接刻为 117.18 ms。客户端交接帧为 324.35 ms，JFR 记录了原版 `SectionRenderDispatcher.RenderSection` 构造和取消任务。构造经 `TerrainBuffers.createSections` 调用。 [逐帧、逐刻及归因](before-vanilla-powered-small)

同一增强动力小船的原版渲染器对照如下。交接前范围从点火开始，到服务端交接刻开始为止。

| 指标 | 基线 | 修改后 |
| --- | ---: | ---: |
| 交接前帧时间中位数（ms） | 103.92 | 55.42 |
| 交接前帧时间 P95（ms） | 385.36 | 117.52 |
| 交接前 >50 ms 帧累计时长（s） | 25.80 | 19.87 |
| 整段 >50 ms 帧数 | 263 | 363 |
| 最长非交接帧（ms） | 941.87 | 1,147.38 |
| 整段 >50 ms 刻数 | 148 | 63 |
| 交接帧（ms） | 324.35 | 227.99 |
| 交接刻（ms） | 117.18 | 59.57 |

这是每个版本各一趟的软件渲染对照。整段超过 50 ms 的帧数增加，交接帧仍超过 150 ms。原样小船和大船均未到达交接线。完整场景的三次重复和 150 ms 交接帧预算尚未达标。 [修改后逐帧、逐刻及归因](after-vanilla-powered-small)

光影组使用 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1，视距 32，光影包为默认 HIGH 档。增强动力小船按同一油量和分级条件完成航程。

| 光影组指标 | 基线 | 修改后 | 修改后复测 |
| --- | ---: | ---: | ---: |
| 交接前帧时间 P95（ms） | 694.04 | 1,316.62 | 1,148.59 |
| 整段 >50 ms 帧数 | 240 | 239 | 132 |
| 最长非交接帧（ms） | 953.71 | 5,591.87 | 6,210.85 |
| 整段 >50 ms 刻数 | 107 | 102 | 176 |
| 交接帧（ms） | 3,446.35 | 10,219.65 | 2,453.58 |
| 交接刻（ms） | 91.77 | 112.35 | 191.74 |

软件渲染下三份记录的每一帧都超过 50 ms。光影按修改后、基线、修改后复测的顺序采集。每次交接都触发 Iris 管线重建。最后一次按墙钟滑行 60 秒，交接后记录了 992 个完整游戏刻。 [光影基线](before-iris-powered-small) · [光影修改后](after-iris-powered-small) · [光影复测](after-iris-powered-small-repeat)

## 已定位的耗时

- 小船原样试飞的最长帧包含 31 个从 `PlanetSkyClient.draw` 进入 `GL11C.nglDrawElements` 的原生采样。软件渲染下的这次耗时为 1,799.67 ms。
- 地表叠加层的区块载入和窗口移动原先立即执行 `LoadedSurface.sample`。采样可见 `LoadedSurface.column`、`BiomeManager.getBiome` 和方块着色。现在每帧最多采样 8 个区块，时间预算为 2 ms，跨帧合并相同区块，取样前检查区块仍在当前窗口内。
- `LoadedSurface.bind` 原先对任一脏区块重建整张 1040 × 1040 纹理的 mipmap。现在把相邻脏区块合并成一段，只重建并上传对应区域。首次创建和超过 32 个脏区块的批次走整图上传。
- 两次补测中，采到 `LoadedSurface.column` 的最长帧从 762.91 ms 降到 158.03 ms。超过 50 ms 的帧内，原先采到 18 次 `glGenerateMipmap`，修改后为 0 次。修改后采到 `uploadTiles` 的最长帧为 148.50 ms。这些数值是整帧耗时，包含采样方法以外的工作。
- 补测基线中，`Rapier3D.step` 出现在 45 个超过 50 ms 的服务端刻内。小船原样试飞的 191.48 ms 刻还采到 `RapierPhysicsPipeline.handleChunkSectionAddition` 和 `VoxelNeighborhoodState`。最长的 558.31 ms 刻和 GC 暂停重叠。
- 小船原样试飞有 3 对相邻慢刻间隔在 0.9–1.1 秒内，大船有 1 对。补测基线为 5 对。慢刻的采样方法各不相同，当前数据没有显示本模组每秒触发的重复热点。

## 构建验证

航程对照所用版本通过 403 项 JUnit 测试。合并更新后的主分支 `5629477fd4e89202912f33e381e19f82336d4100` 后，正式构建和开启 `-PascentHitches` 的构建均通过，415 项 JUnit 测试全部通过。正式 JAR 的内容检查确认采集器和测试夹具均未打包。Wiki 的链接和物品索引检查通过。

## Sable 上游报告草稿

Integrated server tick spikes during continued powered ascent in a fresh normal world

Run Minecraft 1.21.1 with NeoForge 21.1.267, Sable 2.0.6 and BlockSpaceProgram 0.3.0. Create a default world with seed 67 and set the render and simulation distances to 12 and 5. Launch the two-stage baked rocket described in the BlockSpaceProgram VAB guide and record the integrated server with JFR from ignition through separation. Samples in slow ticks reach `Rapier3D.step`, `PhysicsChunkTicketManager.update`, and `RapierPhysicsPipeline.handleChunkSectionAddition`. A 191.48 ms tick contained the latter method and `VoxelNeighborhoodState$2.apply`. The 50 ms tick budget is exceeded on a four-core Linux VM using llvmpipe. Reproducing on a hardware renderer would show how much of the effect comes from CPU contention with the render thread. [VAB guide](../../../docs/vab.md#两级火箭示例) · [Per-tick trace](vanilla-small-fixture/hitches.csv)

## 原版区块渲染上游报告草稿

RenderSection construction during a dimension switch on an integrated server

Use Minecraft 1.21.1 with NeoForge 21.1.267, BlockSpaceProgram 0.3.0 and Sable 2.0.6. Use the vanilla renderer at 12 chunks and create a default world with seed 67. Ascend through the dimension boundary at 6,000 m with a crewed rocket. The renderer switches to an empty orbit dimension while the integrated server runs. With llvmpipe, the frame containing the switch lasted 324.35 ms in one recording and 227.99 ms in another. Samples include `ViewArea.createSections`, `SectionRenderDispatcher.RenderSection.<init>` and `RenderSection.cancelTasks`. BlockSpaceProgram already defers GPU buffer allocation for these sections. The timings include other work on the same frame. [Before](before-vanilla-powered-small/hitches.csv) · [After](after-vanilla-powered-small/hitches.csv)

A subsequent three-flight comparison measured 15,000 sections per view. Capturing the layer list once per view and delaying Java buffer creation reduced median render-thread allocations across release and creation from 19.78 to 9.83 MiB. The median whole switch frame went from 200.25 to 111.09 ms. The development run includes two stocked launch pads for reproduction. [Measurements](terrain-buffers/README.md) · [Launch pads](../README.md#复现增强动力补测)

## Iris 上游报告草稿

Long frame when Iris rebuilds the shader pipeline on a single-player dimension switch

Run Minecraft 1.21.1, NeoForge 21.1.267, Sodium 0.8.13, Iris 1.8.14-beta.1 and Complementary Reimagined r5.5.1 at the HIGH preset. Use 32 chunks of render distance. With BlockSpaceProgram 0.3.0 and Sable 2.0.6 installed, create a normal world and fly a crewed rocket from the Overworld through the 6,000 m transition into the mod's orbit dimension. All runs logged an Iris pipeline reload. On Mesa 25.0.7 with llvmpipe, the switch frame lasted 2.45–10.22 s in three recordings. JFR sampled `CompositeRenderer.createProgram`, `GL20C.glLinkProgram`, `GL20C.glDeleteProgram`, and subsequent draw calls. A hardware GPU reproduction would help distinguish shader pipeline time from software rasterization. [Before](before-iris-powered-small/hitches.csv) · [After](after-iris-powered-small/hitches.csv) · [Repeat](after-iris-powered-small-repeat/hitches.csv)

For an isolated handoff, the repository also provides a fixture. Run `./gradlew -PseamlessHandoff -PhandoffFixture runSeamlessHandoffClient` with the same mods and video settings. Use `/handoff314 small` and then `/handoff314 ascent` in a new single-player world with commands enabled. The timings above come from pad launches. [Handoff fixture](../../seamless-handoff/README.md)
