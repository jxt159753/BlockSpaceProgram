# 低倍率时间加速原型

用 Minecraft 的 `ServerTickRateManager` 将 2、3、4 倍分别设为 40、60、80 TPS。物理加速时，轨道时钟仍随每个游戏刻前进一刻。地面快进试验用现有轨道快进的预测和停止规则，以 1,000 倍推进一小时轨道时间，并暂停当前维度的 Sable 解算器。 [设计决策 #428](https://github.com/jxt159753/BlockSpaceProgram/issues/428)

原型用 `-PtimeWarp` 启用。命令和 HUD 用于测量，正式的倍率按键、地图按钮和轨道事件目标等待「决定」一节确定。单人私有存档外无法使用 `/bsp_warp_trial`。专用服可用权限等级 2 的 `/bsp_warp_measure` 测量物理和飞行。

## 实测

专用服运行在 Linux x86-64，分配 4 个逻辑 CPU 的计算配额。版本为 Minecraft 1.21.1、NeoForge 21.1.267、Java 21.0.13、Sable 2.0.6。`SubLevelPhysicsSystem#tickPipelinePhysics` 中的子步长为 `1.0 / 20.0 / substepsPerTick`。四档实测均前进 200 个轨道刻，下落距离、Δv、耗油在表中精度内一致。物理试验无需修改 Sable 的步长。 [Sable 物理循环](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/common/src/main/java/dev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem.java#L250-L255)

| 预设 TPS | 墙钟时间（s） | 平均 MSPT | 实际倍率 | 下落距离（m） | Δv（m/s） | 耗油（kg） |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 20 | 9.862 | 1.976 | 1.014 | 342.015625 | 570.405442 | 19.119679 |
| 40 | 5.014 | 0.993 | 1.994 | 342.015625 | 570.405442 | 19.119679 |
| 60 | 3.356 | 0.644 | 2.980 | 342.015625 | 570.405442 | 19.119679 |
| 80 | 2.529 | 1.118 | 3.954 | 342.015625 | 570.405442 | 19.119679 |

单人原版渲染器试验中，步行和坐在已着陆飞船上都完成了 3,600.0 轨道秒的快进。两次试验的服务端都是 20 TPS，落地船的质心在暂停前后保持 `(8.5, -57.50252, 8.50001)`，速度保持为零。暂停标记在快进期间开启，结束后恢复。

单人实测把 `/tick rate 27.5` 改成 2 倍、再改成 4 倍，停止后恢复到 27.5 TPS。3 倍试验中途执行 `/tick rate 32`，停止原型后保留 32 TPS。专用服没有向玩家提供原型的快进命令。物理测量完毕后在专用服查询到常态的 20 TPS。

### 两级飞船升空

单人超平坦存档。原版渲染器使用 Mesa llvmpipe，窗口为 960×540，视距为 4，模拟距离为 5。火箭从发射台以 40 个节点起飞，在海拔约 2,505 m、竖直速度约 186 m/s 时执行分级。每档均在 912 个游戏刻后进入轨道局部物理区，此时剩 18 个节点。

| 预设 TPS | 墙钟时间（s） | 平均 MSPT | 实际倍率 |
| ---: | ---: | ---: | ---: |
| 20 | 45.588 | 4.251 | 1.000 |
| 40 | 22.709 | 6.767 | 2.008 |
| 60 | 15.177 | 6.786 | 3.005 |
| 80 | 11.400 | 3.638 | 4.000 |

80 TPS 列为换档后等待五秒再起飞的复测值。首次连续换档的 4 倍试验用时 10.502 s，MSPT 为 7.816，按该段墙钟时间折算为 4.342 倍。交接后出现一次服务端落后 1,256 ms 的警告。该样船的升空样本未出现持续低于档位的情况。交接时的短时波动值得用 HUD 观察，是否自动降档仍需结合更重的存档决定。

### 交接画面与地面光照

原版渲染器中，2、3、4 倍均到达轨道并随船返回母星，两次换维度间保持原设定倍率。4 倍的一次再入采样中 HUD 显示实际倍率 2.63。40–80 TPS 的分级和交接期间，Sable 报出收到已不存在的子层级移动包。20 TPS 的对照升空及再入样本没有出现该日志。 [4 倍入轨](evidence/warp-4x-orbit.webp)

光影组使用 Iris 1.8.14-beta.1、Sodium 0.8.13、Complementary Reimagined r5.5.1（POTATO）和 Distant Horizons 3.3.3（API 7.2）。相同的 3 节点测试船在各档都完成了入轨和再入。1 倍对照和 3 倍样本使用透明的交接画面。2 倍两轮中各出现一次不透明的原版加载画面，分别发生在入轨和再入。4 倍两轮入轨都出现原版加载画面，两轮再入都使用透明交接。相机和 HUD 在交接完成后恢复，尾焰与循环音在整段交接中的连续性尚未验证。 [Iris 2 倍再入](evidence/iris-reentry-loading-screen.webp)

同一光影环境补测一轮，在入轨、再入之前分别用 `/bsp_warp_trial stop` 从 4 倍回到 20 TPS。两次都使用透明交接。这组结果支持进一步验证交接前临时回到 1 倍的规则。最后一次退出客户端时，存档保存后 `WorldHullShells` 记录了读取已卸载配置的异常，归因尚未验证。

装 Distant Horizons 的地面试验同样推进了 3,600.0 轨道秒。母星每 1,200 轨道秒自转一圈，快进期间经过三轮日夜。客户端 `sky_darken` 读数在 0.20 至 1.00 间变化，采集的画面显示近地表、远景和天空均随日夜变暗和照亮。 [白天](evidence/ground-distant-horizons-day.webp) · [夜间](evidence/ground-distant-horizons-night.webp)

无 Sable 的专用服能载入原型并进入存档。`bsp_warp_measure` 命令不可用，服务器维持 20 TPS。

## 复测

使用 Minecraft 1.21.1、NeoForge 21.1.267、Java 21 和 Sable 2.0.6。把 Sable JAR 放入 `runs/timeWarp/server/mods/` 或 `runs/timeWarp/client/mods/`。专用服使用新的超平坦存档，种子 `428`，视距和模拟距离为 4 区块。 [Sable 2.0.6](https://modrinth.com/mod/sable/version/fg9dTRz9)

```sh
./gradlew -PtimeWarp runTimeWarpServer
./gradlew -PtimeWarp runTimeWarpClient
```

### 刻速率和飞行性能

1. 在专用服控制台依次运行 `bsp_warp_measure physics 1`、`bsp_warp_measure physics 2`、`bsp_warp_measure physics 3` 和 `bsp_warp_measure physics 4`。等当前档的 `WARP428 physics` 读数出现后再测下一档。两艘同型飞船从母星 Y=12,000 静止释放。对照船自由落体，另一艘以 50% 节流点火。200 刻后，以自由落体船到起点的竖直位移为下落距离，以两船速度之差的模为 Δv。读数包含耗油、轨道刻数、平均 MSPT 和实测倍率。
2. 在新建的私有单人超平坦存档放置一个发射台，周围保持空旷。用 `/bsp_warp_trial rate 2`、`3` 或 `4` 选档，等区块和刻速率稳定后执行 `/bsp_warp_measure launch <发射台坐标>`。命令在台上放置 40 节点的两级测试船并让玩家登船。测试船自动点火，在海拔 2,500 m 请求分级。入轨后会收油，日志输出 `WARP428 ascent orbit` 和全程平均 MSPT。每档从母星的同一布置重跑。

MSPT 用每刻的服务端 `Pre` 到 `Post` 耗时计算。实际倍率为运行的游戏刻数除以墙钟秒数，再除以 20。HUD 用一秒左右的采样窗口显示轨道时钟的实测倍率。

### 客户端、维度交接和地面快进

1. 在单人存档中使用 `/handoff314 small`、`/handoff314 powered` 和 `/handoff314 earth`，依次生成小飞船、从母星加速上升跨过交接高度、设置下降轨道。使用 `/bsp_warp_trial rate <倍率>` 比较 2、3、4 倍下的镜头、飞船姿态、尾焰、循环音和 HUD。用原版渲染器和 Iris 各测一轮。
2. 在母星空地运行 `/bsp_warp_trial ground`。比较前后天空、地表明暗和 `/bsp_warp_measure status` 的轨道刻。命令结束时应累计 72,000 轨道刻。用 `/bsp_warp_measure landed <发射台坐标>` 登上小飞船，等它稳定着陆，再执行同一命令。用状态命令检查快进时 Sable 解算器暂停，快进结束后恢复。加装 Distant Horizons 复测地表衔接。
3. 用 `/tick rate 27.5` 设置原版刻速率。执行 `/bsp_warp_trial rate 2`、`/bsp_warp_trial rate 4`、`/bsp_warp_trial stop`，通过 `/tick query` 核对刻速率恢复 27.5 TPS。再启用 3 倍，在试验中途执行 `/tick rate 32` 并停止原型，核对 32 TPS 保留。原型按设定值判断当前刻速率的归属，同值的 `/tick rate` 不会触发交还控制。
