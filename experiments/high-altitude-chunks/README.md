# 验证高空飞船的地面区块等待

开启原型后，载人飞船的同步等待合计未能稳定下降，维护者决定不采用方案 A。 [#450 决定](https://github.com/jxt159753/BlockSpaceProgram/issues/450)

Sable 2.0.6 给子层级所在的区块列添加票据后，会在服务端刻内等待区块达到 `FULL`。原型保留票据，让距离地形足够远的子层级跳过这次等待。 [Issue #450](https://github.com/jxt159753/BlockSpaceProgram/issues/450) · [Sable 2.0.6 调用点](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/common/src/main/java/dev/ryanhcode/sable/sublevel/system/ticket/PhysicsChunkTicketManager.java)

`inhabitChunk` 中的混入只跳过返回值被丢弃的 `getChunk`。高度判断为 Sable 的向下预测留出 20 m，再为包围盒外扩留出 1 m。最低点达到建造高度上界加 21 m 才跳过等待。在主世界这个阈值是 Y=341。子层级接近建造上界时，Sable 照常加载碰撞区段。

## 实测环境

Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 专用服。计时场景的基线为 `bcae192`，高空操纵的复测基线为 `f7d8cd8`。Linux 容器有 4 核 CPU 配额和 16 GiB 内存，CPU 为 AMD EPYC 9V74。服务端使用 Corretto 21.0.13.1，堆上限 6 GiB，视距 12，模拟距离 5。客户端在同一台机器上用 Mesa llvmpipe 渲染，帧率上限 24。每趟启动独立的专用服进程，用种子 67 的新存档。

JFR 每 5 ms 采样。探针记录完整的 `MinecraftServer.tickServer` 耗时，并在 `ServerChunkCache.getChunk` 的 future 尚未完成时记录 `managedBlock` 的等待。表格的同步等待合计为观测窗口内各次主世界取块等待之和。冷航线的最长刻取交接前的服务端刻，等待合计包含交接刻。升空慢刻按超过 50 ms 的完整服务端刻计数，包含交接刻。

## 冷航线

大船每趟均为 63 节点、8,188 个船体方块，在出发后第 34 刻带着乘员入轨。

| 原型 | 交接前最长刻 (ms) | 交接刻 (ms) | 主世界同步等待合计 (ms) | 其中 `inhabitChunk` (ms) |
| --- | --- | --- | --- | --- |
| 关闭 | 1,207.12、847.63、1,614.95 | 613.32、550.92、726.94 | 5,482.30、5,988.03、5,881.88 | 5,482.30、5,988.03、5,881.88 |
| 开启 | 1,193.35、1,132.96、1,663.74 | 168.64、359.18、149.52 | 5,937.86、5,275.62、5,228.52 | 0、0、0 |

开启原型后，Sable 对乘员的世界位置更新仍可经 NeoForge 的 `Entity.setPosRaw` 同步加载区块。乘员碰撞也可经 `SubLevelEntityCollision.collide` 调用 `Entity.checkSupportingBlock`，继而等待 `Level.getChunkForCollisions`。例如开启组第一趟在 `[10,0]` 的脚下支撑检测等待了 1,166.52 ms，在 `[11,0]` 的位置更新等待了 730.57 ms。两个路径解释了交接前仍出现的秒级停顿。

## 发射台升空

两艘样船以保持航向和全节流升空。小船在剩余燃料降到 455 kg 时分级，大船保持初始级。两种尺寸在所有趟次中均到达轨道空间。

| 样船 | 原型 | 主世界超过 50 ms 的刻数 | 主世界同步等待合计 (ms) |
| --- | --- | --- | --- |
| 小船 | 关闭 | 37、42、28 | 0、0、0 |
| 小船 | 开启 | 50、47、31 | 0、0、0 |
| 大船 | 关闭 | 53、45、40 | 0、0、0 |
| 大船 | 开启 | 40、61、43 | 0、0、0 |

## 再入

大船载人进入轨道空间。初始轨道状态由母星的 `(2400, 5140, 192)` 和速度 `(145, -111, 4)` m/s 换算。专用服按正常下降交接把飞船送到种子 67 的新地形上空。接地前用垂直速度模式减速，进入低空后逐步降低下降目标和水平速度。从下降交接刻计时，到首次判定接地为止。

建造上界以下的等待按船体包围盒最低点低于 Y=320 的刻汇总。

六趟均带着乘员接地，接地时的设计节点数均为 63。所有趟次的下降交接刻都记录到 0 ms 同步取块等待。

| 原型 | 下降交接刻 (ms) | 到接地的最长刻 (ms) | 主世界同步等待合计 (ms) | Y=320 以下同步等待 (ms) |
| --- | --- | --- | --- | --- |
| 关闭 | 139.80、161.41、145.99 | 1,087.31、1,355.07、793.53 | 27,497.92、29,721.46、26,162.10 | 0、0、0 |
| 开启 | 308.71、167.92、366.64 | 1,226.37、941.45、1,231.42 | 29,010.32、24,808.65、28,386.39 | 0、0、0 |

关闭组的同步等待来自 `inhabitChunk`。开启组三趟的 `inhabitChunk` 等待均为 0 ms，同步等待来自乘员的位置更新和脚下支撑检测。

## 高空操纵

小船载人从 `(146, 3002, 0)` 出发，初速度为 `(160, 38, 4)` m/s。客户端通过普通驾驶载荷发送节流点按、持续增油、俯仰和分级输入。服务端逐刻检查飞船位姿和乘员，客户端记录字幕与尾焰渲染。

初版探针只发送了长按状态，开启组有一趟没有升起节流。补齐普通客户端的点按位后，关闭和开启各复测三趟。开启组有 6、2、2 个刻的船体下方仍有区块列未达到 `FULL`。三趟均完成俯仰和分级，最大节流分别为 6%、16%、23.5%，均记录到两台发动机出力。客户端记录了尾焰绘制、起飞和越过卡门线字幕。

操纵窗口的 110 刻中，船和乘员持续处于飞行流程。高空操纵和冷航线的误报 `LANDED` 次数为 0。开启组操纵的最长刻为 2,877.25、3,062.21、3,296.95 ms，乘员同步取块期间仍有短暂停顿。

## 60 s 水平飞行

大船载人从 `(10, 5500, 0)` 出发，初速度为 `(145, 0, 4)` m/s。用垂直速度模式保持高度。每趟飞 1,200 个服务端刻，即 60 s 模拟时间。

每隔 20 刻记录地面维度有 `FULL` 票据且最新状态仍低于 `FULL` 的区块列数和 JVM 已用堆。用 JFR 的 `jdk.GCHeapSummary` 核对垃圾回收后仍占用的堆。

六趟的最低水平速度均为 145.02 m/s。开启组的持票待生成列峰值为 64–65 列，前 10 个样本的中位数为 50.0–53.5 列，末 10 个样本为 51.5–53.0 列。三趟结束时均回到 45–48 列。飞行中的已用堆多次在 GC 后回落，开启组末次 GC 后为 767–856 MiB。 [每秒采样](evidence/cruise-samples.csv)

| 原型 | 趟次 | 实际耗时 (s) | 待生成列峰值 / 结束 | 已用堆峰值 (MiB) | 末次 GC 后已用堆 (MiB) | 关服保存 (s) |
| --- | --- | ---: | --- | ---: | ---: | ---: |
| 关闭 | 1 | 139.40 | 51 / 48 | 1,915 | 1,094 | 18.58 |
| 关闭 | 2 | 130.58 | 51 / 43 | 1,869 | 1,339 | 26.36 |
| 关闭 | 3 | 130.71 | 51 / 42 | 2,454 | 860 | 10.02 |
| 开启 | 1 | 130.72 | 64 / 45 | 1,766 | 856 | 6.26 |
| 开启 | 2 | 128.20 | 64 / 46 | 1,641 | 767 | 12.32 |
| 开启 | 3 | 136.71 | 65 / 48 | 1,957 | 842 | 8.77 |

## 构建与兼容性

在 `3883e2f` 上，普通构建和实验构建均通过，共 487 项测试通过。安装实验包的无 Sable 专用服到达 `Done`，随后保存所有维度并以退出码 0 停止。 [36 趟逐项数据](evidence/runs.csv)

同一提交上的额外冷航线复核均成功载人入轨。首趟开启原型后执行 `stop`，服务端在保存世界阶段超过 150 s，试验进程随后被终止。两次线程栈都经过 `ChunkMap.processUnloads`，一次在处理 future 回调，一次在取卸载任务。首趟开服阶段与无 Sable 复核的关服有短暂重叠。 [关服线程栈](evidence/shutdown-stacks.txt)

串行重跑关闭和开启两趟，关服保存分别用时 3.00 s 和 2.51 s。用新客户端进程单独再跑一次开启组，保存用时 2.77 s。超时的触发条件尚未定位。本地录制保存在 `runs/issue-450-probe/cases/cold-on-5/profile.jfr`。

## 复测步骤

使用 Java 21 构建实验包。

```sh
./gradlew -PhighAltitudeChunks build
```

在 Minecraft 1.21.1、NeoForge 21.1.267 专用服及客户端安装 `build/libs/` 下本次生成的 `*-high-altitude-chunks.jar`。当前构建已内置 Sable 2.0.6。专用服用视距 12、模拟距离 5。每轮用种子 67 建立新存档。专用服的 `config/blockspaceprogram-high-altitude-chunks.toml` 中默认启用原型。对照组在启动前把下面的值设为 `false`。

```toml
[flight]
defer_high_altitude_chunks = true
```

从 #407 的固定提交取出两座发射台结构，作为数据包装进各测试存档。大船需要装配台设施等级 2。升空按 #407 的顺序操作。高空对照在登上大船后把飞船移到 `(10, 5933, 0)`，赋予初速度 `(125, 85, 4)` m/s。 [样船与发射流程](https://github.com/jxt159753/BlockSpaceProgram/blob/15efc31e159195861a9c4175d00a43a0136631fe/experiments/ascent-hitches/README.md) · [冷航线采集方法](https://github.com/jxt159753/BlockSpaceProgram/blob/640262a695c53ba15cbfe136ea261a0ad3b6ad7a/experiments/ship-batch-build/evidence/cold-handoff/README.md)

以下探针固定使用 0.3.0 的文件名和独立的 Sable JAR。仅在包含采集补丁的原实验提交 `2ee51908` 上用带 X 显示的 Linux 重放旧实验。先在干净工作树恢复探针和样船。 [采集补丁](evidence/probe.patch)

```sh
git apply experiments/high-altitude-chunks/evidence/probe.patch
git fetch origin refs/pull/407/head
mkdir -p runs/issue-450-probe/fixture
git archive 15efc31e159195861a9c4175d00a43a0136631fe experiments/ascent-hitches/resources/data \
  | tar -x -C runs/issue-450-probe/fixture --strip-components=3
cp runs/issue-450-probe/pack.mcmeta runs/issue-450-probe/fixture/
./gradlew -PhighAltitudeChunks -I runs/issue-450-probe/probe.gradle jar prepareServerRun prepareClientRun --no-configuration-cache
python3 runs/issue-450-probe/run.py --sable /path/to/sable-2.0.6.jar cold-off-1 cold-on-1
python3 runs/issue-450-probe/summarize.py
```

用例名的第一段是场景，其中 `cold` 为冷航线，`small` 和 `large` 为发射台升空，`reentry` 为大船再入到接地，`controls` 为高空操纵，`cruise` 为 1,200 刻水平飞行。第二段的 `off` 和 `on` 指定服务端开关。最后一段是趟次。每趟起一个独立专用服。探针在游戏客户端连接后发射并登船。

每趟在 `runs/issue-450-probe/cases/` 下保存 `profile.jfr`、客户端和服务端日志以及关服保存时间。`summarize.py` 从 JFR 导出每刻的 `ticks.csv` 和每次同步等待的 `waits.csv`。关服保存从写入 `stop` 起计时，到日志显示所有维度已保存为止，轮询间隔 250 ms。探针在关服超时后尝试采集线程栈，再结束试验进程。默认超时为 150 s，可用 `--save-timeout` 调整。
