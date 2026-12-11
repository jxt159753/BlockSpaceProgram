# 高速旋转卡顿复测

修改前为 `650dce72`，修改后为 `a2a3166d`。两版使用相同的计时探针和样船。Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6、Java 21.0.13，种子 67 的默认地形单人存档。视距 12，模拟距离 5，分辨率 960 × 540，关闭垂直同步，帧率上限 260。

云端测试机为 AMD EPYC 9V74，分配 5 个逻辑 CPU，配额为 4 核，内存上限 16 GiB，游戏堆上限 6 GiB。渲染使用 Mesa 25.0.7 的 llvmpipe。帧时间和顿挫数据仅供参考，显卡验收待测。 [#608](https://github.com/jxt159753/BlockSpaceProgram/issues/608)

## 场景

- `home` 在母星 Y = 3,063 放置已登乘的飞船，给 60 m/s 向上速度。等待约 2 秒后执行旋转命令并记录 15 秒。
- `orbit` 在 Y = 6,047 给飞船 950 m/s 向上速度，走正常入轨交接。关掉发动机和 RCS，待客户端加载完成后记录 60 秒。交接后由游戏计算轨道坐标系中的初始姿态，两版的初始朝向略有差异。
- `air` 在母星 Y ≈ 240 对大船每刻修正竖直速度，让包围盒保持在构建高度内的空中。先记录 0 rad/s，再给 4 rad/s 各测三趟。每趟 15 秒。这组用于让两个版本在相同高度扫描同类空区块段。各组保持手动姿态和第一人称。

各记录目录包含帧与刻的 CSV、时间图、汇总和 JFR 归因。每个超过 50 ms 的区间见 `hitches.csv`。GC 暂停列在 `summary.json`。下表括号内是与 GC 重叠的超时刻数。 [汇总 CSV](comparison.csv)

| 记录 | 平均帧 ms | 帧 p99 ms | 平均刻 ms | 最长刻 ms | >50 ms 帧 | >50 ms 刻（含 GC）| 顿挫 % |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [before-small-home-roll-0](before-small-home-roll-0/timeline.png) | 30.10 | 44.42 | 8.51 | 49.17 | 2 | 0（0） | — |
| [before-small-home-roll-1](before-small-home-roll-1/timeline.png) | 24.05 | 37.93 | 8.15 | 46.12 | 1 | 0（0） | 0.16 |
| [before-small-home-roll-4](before-small-home-roll-4/timeline.png) | 23.69 | 38.18 | 7.83 | 57.61 | 2 | 1（0） | 0.16 |
| [before-small-home-tumble-0](before-small-home-tumble-0/timeline.png) | 27.27 | 39.20 | 7.70 | 63.96 | 1 | 1（0） | — |
| [before-small-home-tumble-1](before-small-home-tumble-1/timeline.png) | 28.73 | 49.66 | 7.58 | 28.08 | 4 | 0（0） | 0.19 |
| [before-large-air-tumble-0](before-large-air-tumble-0/timeline.png) | 137.41 | 197.16 | 9.19 | 65.34 | 108 | 1（0） | — |
| [before-large-air-tumble-4-rep1](before-large-air-tumble-4-rep1/timeline.png) | 65.25 | 208.16 | 16.80 | 71.12 | 91 | 5（2） | 0.88 |
| [before-large-air-tumble-4-rep2](before-large-air-tumble-4-rep2/timeline.png) | 61.07 | 186.02 | 12.43 | 43.86 | 82 | 0（0） | 0.00 |
| [before-large-air-tumble-4-rep3](before-large-air-tumble-4-rep3/timeline.png) | 60.41 | 190.71 | 12.46 | 84.84 | 80 | 3（0） | 0.41 |
| [before-large-home-tumble-0](before-large-home-tumble-0/timeline.png) | 46.04 | 81.88 | 8.53 | 73.59 | 68 | 4（0） | — |
| [before-large-home-tumble-4](before-large-home-tumble-4/timeline.png) | 38.24 | 69.67 | 8.86 | 54.10 | 35 | 1（0） | 0.51 |
| [before-small-home-tumble-4-retest](before-small-home-tumble-4-retest/timeline.png) | 35.07 | 80.64 | 12.10 | 68.47 | 31 | 4（1） | 0.47 |
| [before-small-orbit-tumble-0](before-small-orbit-tumble-0/timeline.png) | 23.21 | 34.62 | 4.40 | 58.91 | 9 | 3（0） | — |
| [before-small-orbit-tumble-4](before-small-orbit-tumble-4/timeline.png) | 19.75 | 38.71 | 5.42 | 72.61 | 14 | 8（0） | 0.59 |
| [after-small-home-roll-0](after-small-home-roll-0/timeline.png) | 60.07 | 117.71 | 23.19 | 109.56 | 162 | 21（5） | — |
| [after-small-home-roll-1](after-small-home-roll-1/timeline.png) | 45.81 | 87.25 | 19.86 | 81.63 | 96 | 13（4） | 1.53 |
| [after-small-home-roll-4](after-small-home-roll-4/timeline.png) | 31.77 | 57.81 | 10.92 | 61.44 | 10 | 2（0） | 0.64 |
| [after-small-home-tumble-0](after-small-home-tumble-0/timeline.png) | 33.95 | 47.50 | 9.13 | 61.43 | 1 | 1（0） | — |
| [after-small-home-tumble-1](after-small-home-tumble-1/timeline.png) | 33.89 | 74.74 | 10.83 | 74.91 | 19 | 5（2） | 0.46 |
| [after-small-home-tumble-4](after-small-home-tumble-4/timeline.png) | 33.05 | 57.23 | 9.38 | 60.47 | 19 | 2（0） | 0.67 |
| [after-large-air-tumble-0](after-large-air-tumble-0/timeline.png) | 24.74 | 36.85 | 9.65 | 35.34 | 0 | 0（0） | — |
| [after-large-air-tumble-4-rep1](after-large-air-tumble-4-rep1/timeline.png) | 54.79 | 206.46 | 16.23 | 79.88 | 107 | 5（2） | 4.44 |
| [after-large-air-tumble-4-rep2](after-large-air-tumble-4-rep2/timeline.png) | 53.40 | 177.78 | 13.01 | 71.68 | 77 | 4（0） | 3.65 |
| [after-large-air-tumble-4-rep3](after-large-air-tumble-4-rep3/timeline.png) | 54.02 | 185.71 | 12.39 | 53.74 | 80 | 2（1） | 3.65 |
| [after-large-home-tumble-0](after-large-home-tumble-0/timeline.png) | 26.31 | 43.58 | 10.07 | 81.02 | 3 | 1（0） | — |
| [after-large-home-tumble-4](after-large-home-tumble-4/timeline.png) | 34.78 | 63.32 | 9.56 | 48.74 | 41 | 0（0） | 0.23 |
| [after-small-orbit-tumble-0](after-small-orbit-tumble-0/timeline.png) | 29.96 | 91.55 | 10.19 | 213.47 | 95 | 19（0） | — |
| [after-small-orbit-tumble-4](after-small-orbit-tumble-4/timeline.png) | 20.51 | 40.33 | 5.51 | 126.90 | 16 | 7（0） | 0.72 |

修改后，小船 4 rad/s 的母星滚转、母星翻滚和轨道翻滚分别有 10、19、16 帧超过 50 ms，顿挫比例为 0.64%、0.67% 和 0.72%。大船 `air` 组 4 rad/s 的顿挫比例中位数从 0.41% 变为 3.65%。原版完整组合、载具视角和显卡验收预算均待复测。

## JFR 归因

- 本模组的船体碰撞探测在 `air` 组触发。大船翻滚到最大时，世界包围盒约 20,736 m³。修改前三趟在 `SableShipFlight.probeHullContacts → terrainBoxes → BlockCollisions` 栈上分别有 36、37、50 个样本。修改后三趟均为 0 个。区块段预检本身有 0、1、1 个样本。原版碰撞迭代器的一格边界和 `1.0E-7` 边界余量也用于预检。遍历到有方块的区块段时继续走原探测。调试世界也走原探测，因为其中的方块可由区块直接合成。大船三趟的平均刻耗时中位数由 12.46 ms 变为 13.01 ms，总刻耗时的改善尚未验证。 [JFR 采样栈](jfr-stacks.csv)
- 母星约 3,000 m 和轨道约 Y = 4,096 时，原有构建高度检查已排除这条地形探测。小船的轨道翻滚基线在 `Rapier3D.step` 有 81 个样本，0 rad/s 对照有 90 个。翻滚基线的最长刻为 72.61 ms，采样涉及 `ServerChunkCache.tickChunks`、`DistanceManager.purgeStaleTickets` 和 `SableUDPServer.sendUDPPacket`。 [轨道基线超时区间](before-small-orbit-tumble-4/hitches.csv)
- 帧耗时和画面顿挫在 `air` 组可分别观测。改前第二趟的帧 p99 为 186.02 ms，顿挫比例为 0%。这趟的渲染线程在 `Frustum.cubeInFrustum` 有 70 个样本，在 `GL44C.nglClearTexImage` 有 88 个。改后同趟分别为 75 和 77 个。线程转储中的清纹理调用经过 Sable 附带的 Veil `VeilFirstPersonRenderer.bind → DSAAdvancedFboImpl.clear`。显卡环境、Sodium/Iris 光影组和四核关联组待实测。 [修改前渲染样本](before-large-air-tumble-4-rep2/samples.csv) · [修改后渲染样本](after-large-air-tumble-4-rep2/samples.csv)

## 回归验证

| 10 m/s 接触场景 | 修改前损坏节点 | 修改后损坏节点 |
| --- | --- | --- |
| 小船竖直落地 | 3 | 3 |
| 小船侧倒 90° 触地 | 1、3 | 1、3 |

节点从 0 开始编号。两趟都在 Y = 226 的石头平台上测试，刚体包围盒距平台顶面 0.015 m，初始竖直速度为 −10 m/s。另在正负 X 坐标各测一次跨区块段的栅栏碰撞，栅栏存在时保留查询，移除后跳过空区块段。

`./gradlew build` 通过，634 项 JUnit 测试通过。Minecraft 1.21.1、NeoForge 21.1.267 专用服在无 Sable 的模组列表下加载 BlockSpaceProgram 并完成启动。服务器通过 SIGTERM 停止，所有维度完成保存。
