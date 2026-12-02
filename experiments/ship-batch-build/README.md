# Sable 子层级批量建船原型

这个原型比较逐块写入和整段登记。发射台、分离后的船段、对接合并和随船交接都经过 Sable 的建船入口。读档调用同一处方块写入逻辑，再恢复原来的飞船和子层级 ID。 [#342](https://github.com/jxt159753/BlockSpaceProgram/issues/342)

## Sable 2.0.6 调用链

以下方法取自 NeoForge 版 Sable 2.0.6 的实际 JAR。SHA-256 为 `9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2`。

- 逐块写入由 `LevelChunkMixin.sable$setBlockState` 包装 `LevelChunkSection.setBlockState`。它调用 `SableCommonEvents.handleBlockChange` 更新 `PlotChunkHolder`、plot 边界和水遮挡，再进入 `SubLevelPhysicsSystem.handleBlockChange`。物理系统按需调用 `PhysicsChunkTicketManager.addSectionIfNotTracked`，并更新质量和 `RapierPhysicsPipeline.handleBlockChange`。`LevelChunkMixin.sable$postSetBlockState` 再通知 `ServerLevelPlot.onBlockChange`。
- `SubLevelContainer.allocateNewSubLevel` 通知 `SubLevelPhysicsSystem.onSubLevelAdded`。`ServerSubLevel.buildMassTracker` 读取空 plot，随后 `RapierPhysicsPipeline.add` 创建刚体。刚体创建时还没有区块段可登记。
- 读档的 `ServerLevelPlot.load` 对非空区块段调用 `PhysicsChunkTicketManager.addTicketForSection` 和 `RapierPhysicsPipeline.handleChunkSectionAddition`。最后一个参数为 `true` 时，Rapier 将碰撞段关联到该 plot 的刚体。原型采用同一条注册路径，每个新写的非空段调用一次。后续逐块变更读取已有票据。
- Rapier 先用 `onStatsChanged` 下发本地边界并创建八叉树，然后才能把整段插入该刚体。第一次省略这一步时，`Rapier3D.addChunk` 在原生层因缺少边界中止进程。原型按 `ServerLevelPlot.load` 的顺序先下发边界。 [Sable 2.0.6 原生层](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/lib.rs) · [区块载入](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/common/src/main/java/dev/ryanhcode/sable/sublevel/plot/ServerLevelPlot.java)
- `ServerLevelPlot.addChunkHolder` 注册区块、建立区块绑定和光照，并向已追踪该 plot 的玩家发完整区块。初次追踪和后来进入视距的玩家都由 `SubLevelTrackingSystem.sendFullSync` 收到完整区块和光照。

## 原型

`-PshipBatchBuild` 将实验代码织入 `ShipCollisionBody`。基线和批量模式使用同一个实验 JAR。批量模式将碰撞格、基础方块和本模组的整流罩板写入尚未发布的 `LevelChunkSection`。发布时用原版高度图和 Sable 的光照路径。发布完所有区块后登记碰撞，随后重建质量跟踪器、应用原有的飞船质量校正，再把质量和质心送入物理管线。

带专门放置回调的方块沿用逐块写入，包括带方块实体的方块。恢复已有区块时也沿用逐块路径修复差异，缺失区块走同一批量入口。实验覆盖本仓库的两艘样船。第三方方块回调和浸水时的水遮挡需要在正式实现前验证。

## 复测

1. 运行 `.\gradlew.bat --offline -PshipBatchBuild build`。用 `-PshipBatchMode=baseline` 或 `-PshipBatchMode=batch` 启动 `runShipBatchBuildServer`。把 Sable 2.0.6 装入对应的 `runs/shipBatchBuild/<模式>/mods`。也可以把实验 JAR 装入独立的专用服，JVM 参数为 `-Dbsp.shipBatchBuild.mode=baseline` 或 `-Dbsp.shipBatchBuild.mode=batch`，再加 `-Dbsp.handoff.fixture=true`。
2. 各服务器使用 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 和 Java 21，视距 12、模拟距离 5。先加载测试区块，使用专用的测试玩家和存档。`batch342 launch` 会在指定区域摆放发射台和供料箱，并给测试玩家配齐材料。先将装配台设施等级设为 2。用 `forceload add -48 -48 256 48` 预加载，再用 `fill -28 152 -28 40 152 40 minecraft:smooth_stone` 放置地板。
3. 每种模式和大小各做三次 `batch342 launch small|large`，用 `batch342 stage` 切到分离级，然后清理测试船。运行 `batch342 dock small|large` 验证两个实体实际合并，随后用 `batch342 state` 读取结果。小船临时加一级分离，大船保留原蓝图。对接保留 #314 样船的节点和船体，在指令舱上安装端口，再加一艘单节点对接船。
4. 交接用 `handoff314 small|large` 生成并登上 #314 的样船。每轮运行 `handoff314 ascent`，等到进入轨道空间。随后运行 `handoff314 earth`，等到母星再入完成。每种尺寸做三轮。用同一服务端刻的 `BSP342 build` 和 `BSP342 tick` 关联建船各段及整刻耗时。
5. 让大船落地静置。记录 `batch342 state`，再执行 `batch342 wall`。等飞船停下后再次记录。在已有客户端追踪和第二个客户端后来加入时，分别核对完整区块内容。给客户端 JVM 加 `-Dbsp.shipBatchBuild.observe=true`，在首次定型时记录方块数和校验值。分别使用原版渲染器和 Iris 截图。
6. 批量模式运行 `batch342 fault`，在登记第一段碰撞后抛出异常。命令核对 plot 清理、同一位置重新建船和箱子方块实体。重启前用 `batch342 state` 记录飞船，再用 `batch342 omit` 在测试存档中省略一个已有 plot 区块，再关闭专用服。启动同一存档后检查 `restore` 采样和飞船状态。

## 专用服实测

Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Microsoft OpenJDK 21.0.11。Windows 11，Core Ultra 9 275HX，RTX 5070 Laptop GPU。计时和游戏内对照基于主分支提交 `0fbab4259f167c8c3e337c21708f2d8b879852f0`。 两轮计时各用独立存档，视距 12 区块、模拟距离 5 区块。发射、分级、对接合并、母星入轨和母星再入按大小各测三次。`blocks_ms` 是 `placeBlocks`，`rebuild_ms` 是批量新船的质量重建，`other_ms` 包括参数验证和 plot 分配。 [逐船段计时和质量数据](evidence/build-timings.csv)

| 大船场景 | 逐块写入（ms） | 批量写入（ms） |
| --- | ---: | ---: |
| 发射 | 79.21–142.63 | 18.39–42.96 |
| 分级，27 个船段累计 | 161.56–336.10 | 251.12–476.40 |
| 对接合并 | 57.20–79.65 | 12.87–14.37 |
| 母星入轨 | 43.45–56.45 | 9.20–27.23 |
| 母星再入 | 58.29–87.19 | 8.28–20.71 |

大船六次交接的完整服务端刻由 71.47–120.27 ms 降到 30.34–78.41 ms，全部低于 100 ms。批量模式的小船首次入轨完整刻为 297.76 ms，其中 `placeBlocks` 为 1.37 ms。其余五次小船交接为 12.54–25.92 ms。首次入轨的其余耗时尚未定位。

### 质量、碰撞与追踪

- 对照 111 个新子层级。质量一致，质心任一坐标的最大差值为 6.7 × 10⁻⁸ m，惯性张量分量最大差值为 0.00554 kg·m²。满载大船为 9,162 kg。
- 同一块 `y=152` 的平滑石平台上，大船两种模式都落地并静置，包围盒最低点都为 153.000 m。撞墙测试从相同速度 8.0 m/s 开始，两艘船最终速度都是 0。墙体在 `x=7`，停稳时包围盒最大 X 坐标分别为 7.594 m 和 7.604 m。
- 两种模式各完成 3 次小船和 3 次大船对接。合并后分别有 4 个和 64 个节点，大船合并后的质量为 9,187 kg。
- 建船时在线且在视距内的玩家，以及后来加入的第二名玩家，都在定型后收到 8,224 格方块，包含 8,188 格船体和 36 格碰撞格。两种模式的服务端和客户端校验值都为 `fe5f32cb75af136c`。
- 登记第一段碰撞后注入异常。`body.remove()` 清除了 plot 坐标和 UUID 的索引。同一槽位立即重建成功，箱子方块实体正常创建，重试船质量为 9 kg。

### 光照与存档恢复

- 原版渲染器和 Iris 两组都保持了受光面、背光面及船体形状。Iris 组使用 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。 [原版逐块](evidence/baseline-vanilla.png) · [原版批量](evidence/batch-vanilla.png) · [Iris 逐块](evidence/baseline-iris.png) · [Iris 批量](evidence/batch-iris.png)
- 撞墙后大船质量为 9,112 kg。关服前省略一个区块，存盘方块减到 5,697 格。完整重启后，同一飞船和子层级恢复到 8,224 格，校验值回到 `fe5f32cb75af136c`。`restoreBlocks` 批量补回 1 个区块、3 个区块段，用时 27.41 ms。重启后质量仍为 9,112 kg，船体由地面支撑，包围盒最低点为 153.000 m。
- 常规构建和实验构建均通过，362 项 JUnit 测试通过。安装实验 JAR 的无 Sable 专用服到达 `Done` 并正常关服。

## 建议

建议保留方案 D。批量路径达到大船交接的 100 ms 目标，也缩短了大船发射和对接合并的写入时间。27 个船段的分级测试三次都变慢，累计 `placeBlocks` 最慢达 476.40 ms。正式采用批量写入前，可验证按单个船段的大小选用写入路径。
