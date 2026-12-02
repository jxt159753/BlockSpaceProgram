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

## 记录说明

- `frames.csv` 的间隔从一次 `Minecraft.runTick` 开始到下一次开始，包含帧率限制、任务队列和渲染提交。客户端的 `handoff` 标记调用 `Minecraft.setLevel` 切换到不同维度的一帧。
- `ticks.csv` 记录 `IntegratedServer.tickServer` 的完整执行时间，刻末读取船体高度、速度、动压、燃料、节流和从 0 开始编号的分级。轨道空间中的高度和速度使用中心天体坐标。集成服务端刻末乘员处于不同维度时标记 `handoff`。
- 每个区间记下该侧收集到的 `ChunkEvent.Load`，只数 `LevelChunk`，包含读盘和新生成后载入。JFR 采样周期设为 5 ms。
- `hitches.csv` 列出每个超过 50 ms 的区间。帧关联最近完成的服务端刻。采样归因保留栈顶方法和最靠近栈顶的本模组方法，阻塞和 GC 事件另列。采样栈只表明采样时线程经过的方法。样本数为 0 的区间需要结合重叠事件和相邻样本核对。
- 捕获到原版区块视图的创建或释放时，`terrain.csv` 另列每次操作的耗时、区块段数及渲染线程分配的字节数。数据来自 JFR 事件 `bsp.AscentTerrainReset`，分配计数不可用时写 `-1`。
- `timeline.png` 显示逐帧、逐刻耗时、海拔和动压，竖线标出分级和交接。`summary.json` 记录 50 ms 计数、交接耗时及相邻卡顿相隔约 1 秒的次数。用相同方法分组查看时间戳，可以区分周期性热点和连续低帧率。
- 采样放进内存，停止后由后台线程写盘。缓冲达到 262,144 帧或 36,000 刻后会记录丢弃计数，分析器会拒绝汇总该次记录。
- 计时区间需要在记录开始后开始、结束前完成。点火前先开始记录，滑行结束后多等几帧再停止。某一侧在窗口内没有完整区间时，汇总的该侧计数为 0，耗时统计为空。

两艘样船的发射数据、补测航程和逐项归因见 [实测记录](evidence/README.md)。
