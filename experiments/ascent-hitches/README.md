# 单人飞船升空计时

这个开发运行同时给客户端帧和集成服务端刻计时。CSV 和 JFR 使用同一起点。 [#393](https://github.com/jxt159753/BlockSpaceProgram/issues/393)

## 复测步骤

1. 使用 Java 21。运行 `./gradlew -PascentHitches prepareAscentHitchesClientRun`。在 `runs/ascentHitches/vanilla/mods/` 放入 NeoForge 版 Sable 2.0.6。
2. 运行 `./gradlew -PascentHitches runAscentHitchesClient`，新建开启指令的默认地形单人世界，视距设为 12，模拟距离设为 5。用 `-PascentHeap=6G` 指定堆上限，默认也是 6 GiB。记下世界种子、分辨率、帧率上限、Java 版本、CPU、GPU 和内存。
3. 在发射台造好样船并登船。点火前运行 `/bsp_ascent_capture start before-vanilla-small-1`，关闭聊天后起飞。通过大气层和上升交接线，进入轨道空间后关机滑行 60 秒。运行 `/bsp_ascent_capture stop`，等待日志出现 `Ascent trace saved to`。每次飞行用不同的记录名。
4. 退出游戏，保存本次 `ascent.jfr`。复测光影时加 `-PascentProfile=iris`，在相应的运行目录安装 Sodium 0.8.13 和 Iris 1.8.14-beta.1，启用 Complementary Reimagined r5.5.1，视距设为 32。修改前后保持相同的场景、设置和采集参数。
5. 安装 Python 3 和 Matplotlib，使用 Java 21 读取 JFR 并生成时间图和逐项归因表。Windows 运行时可用 `gradlew.bat`。如果默认 `java` 指向其他版本，用 `--java` 指定 Java 21 可执行文件。

```sh
python3 experiments/ascent-hitches/analyze.py \
  runs/ascentHitches/vanilla/ascent-hitches/<记录目录> \
  --jfr runs/ascentHitches/vanilla/ascent.jfr
```

## 复现增强动力补测

实验资源里有两座备好蓝图和材料的发射台。复现本轮数据时，分别新建开启指令的默认地形世界，种子设为 67，在出生点附近执行对应命令。小船发射台中心为 `(0, 150, 0)`，大船为 `(0, 155, 0)`。大船先执行 `/bsp_facility set @s assembly_table 2`。换用其他地形时，结构占地 5 × 5，发射台在中央，周围及上方要为 18 格宽的大船留出空间。

```mcfunction
/place template bsp_ascent_hitches:small_powered_pad -2 150 -2
/place template bsp_ascent_hitches:large_powered_pad -2 155 -2
```

从发射台北侧的箱子取出蓝图，拿着蓝图使用发射台，然后登船。选择保持航向，开到 100% 节流。小船在总燃料剩约 455 kg 时分级。大船保持第一级。跨过 6,000 m 上升交接线后关机，滑行 60 秒。两座发射台使用与补测相同的增强动力蓝图。原样船仍按上文的验收步骤搭建。

高速旋转复测使用按当前零件格式更新过的发射台。小船仍有 4 个节点，两台发动机使用原尺寸和推进参数的模板零件，指令舱和分离器使用船体方块。大船仍有 63 个节点和 8,188 个船体方块，已移除的整流罩板以白色混凝土代替。旧升空记录对应各自注明的提交。

## 高速旋转复测

用种子 67 新建默认地形单人世界，模拟距离设为 5。加载上一节的小船或大船并坐在指令座椅上。母星组在约 3,000 m 关机，轨道组入轨后关机。切到手动姿态、关掉 RCS，切到第一人称。开始记录后松开姿态按键并关上聊天窗口。

`/bsp_ascent_spin <roll|tumble> <rad_s>` 只给当前飞船设定角速度。`roll` 沿船体 Y 轴，`tumble` 沿船体 X 轴。加上 `<记录名> <秒数>` 会同时开始计时并自动停止。每趟都用不同的记录名。

```mcfunction
/bsp_ascent_spin roll 0 home-small-roll-0 15
/bsp_ascent_spin roll 1 home-small-roll-1 15
/bsp_ascent_spin tumble 4 orbit-small-tumble-4 60
```

两艘船、两处位置和两种转轴分别测 0、1、4 rad/s。原版组用视距 12。取原版组最差的 3 种组合，在视距 32 的 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1 HIGH 组及限制 4 个逻辑核的原版组各复测。最差的一组另外用载具视角测一次。修改前后对比时，最差的 3 种组合各测 3 趟，取中位数。记录 CPU、GPU、内存、Java 版本、游戏堆大小、分辨率和帧率上限。有显卡的机器用于帧时间验收，软件渲染只提供参考。 [#608](https://github.com/jxt159753/BlockSpaceProgram/issues/608)

## 记录说明

- `frames.csv` 的间隔从一次 `Minecraft.runTick` 开始到下一次开始，包含帧率限制、任务队列和渲染提交。客户端的 `handoff` 标记调用 `Minecraft.setLevel` 切换到不同维度的一帧。
- `ticks.csv` 记录 `IntegratedServer.tickServer` 的完整执行时间，刻末读取船体高度、速度、动压、燃料、节流和从 0 开始编号的分级。轨道空间中的高度和速度使用中心天体坐标。集成服务端刻末乘员处于不同维度时标记 `handoff`。
- 每个区间记下该侧收集到的 `ChunkEvent.Load`，只数 `LevelChunk`，包含读盘和新生成后载入。JFR 采样周期设为 5 ms。
- `hitches.csv` 列出每个超过 50 ms 的区间。帧关联最近完成的服务端刻。采样归因保留栈顶方法及栈中最靠近栈顶的本模组、Sable、Sodium 或 Iris 方法，阻塞和 GC 事件另列。`samples.csv` 汇总整个时间窗口的采样栈。样本数为 0 的区间需要结合重叠事件和相邻样本核对。
- 捕获到原版区块视图的创建或释放时，`terrain.csv` 另列每次操作的耗时、区块段数及渲染线程分配的字节数。数据来自 JFR 事件 `bsp.AscentTerrainReset`，分配计数不可用时写 `-1`。
- `timeline.png` 显示逐帧、逐刻耗时、海拔和动压，竖线标出分级和交接。旋转记录另外显示角速度、世界包围盒体积和顿挫帧。`summary.json` 包含平均值、p99、最大值、超过 50 ms 的计数和 GC 暂停。
- `ticks.csv` 在刻末读取角速度和按当前物理姿态变换后的世界包围盒体积。`frames.csv` 在摄像机求朝向时读取 Sable 已插值的飞船四元数和采样时刻。没有飞船位姿的帧保留其帧耗时。
- 对设定转速大于 0 的趟次，`rotation.csv` 比较相邻两帧姿态的最短转角与预期转角。预期转角等于帧间隔乘以采样时间中点前最新一刻的角速度。绝对偏差超过预期值的 50% 就记为顿挫。只统计飞船相同且姿态和转速样本齐全的帧对，预期转过 180° 或更多的帧对单独计数。0 rad/s 对照组的顿挫占比留空。
- 采样放进内存，停止后由后台线程写盘。缓冲达到 262,144 帧或 36,000 刻后会记录丢弃计数，分析器会拒绝汇总该次记录。
- 计时区间需要在记录开始后开始、结束前完成。点火前先开始记录，滑行结束后多等几帧再停止。某一侧在窗口内没有完整区间时，汇总的该侧计数为 0，耗时统计为空。

两艘样船的发射数据、补测航程和逐项归因见 [实测记录](evidence/README.md)。

高速旋转的帧、刻、顿挫和碰撞回归数据见 [高速旋转复测记录](evidence/issue-608/README.md)。
