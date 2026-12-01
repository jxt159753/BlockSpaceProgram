# 飞船段间燃料输送原型

燃料输送已进入正式模组。用 `-PfuelTransfer` 启用专用服复测场景。 [玩家说明](../../docs/flight.md#段间燃料输送) · [设计决策 #273](https://github.com/jxt159753/BlockSpaceProgram/issues/273) · [原型源码与记录](https://github.com/jxt159753/BlockSpaceProgram/blob/89d5a874365d447df1b6c552229b01a1d4a879ff/experiments/fuel-transfer/README.md)

## 原型规则

- 分离段沿用发动机的供油分组。段号取组内最小的节点编号，从 1 起算。界面显示方块数或烘焙零件数。没有编排分离动作的段显示「无分离级」。
- 每艘实体飞船执行一条输送指令，以服务端收到的最后一条有效指令为准。服务端配置 `[flight].fuel_transfer_rate` 默认 100 kg/s，即 20 TPS 时每刻 5 kg。来源耗尽、目标装满或乘员点「停止」时结束。段内按零件图顺序取用储箱，损坏的储箱不参与输送。
- 输送跟随仍含两个端点的船体。分级或解除对接使两个端点分属不同飞船时，输送随即结束。新对接、读档和实体重建时均从空闲状态开始。各节点余量沿用飞船存档和轨道快照中的 `Fuel`。
- 更新通过飞行中的储箱质量变更路径提交。发动机仍由本段供油，装配预览仍按满油估算。按轨道数据传播的无人飞船只保存各段余量。

## 启动与复测

环境为 Minecraft 1.21.1、NeoForge 21.1.267、Java 21 和 Sable 2.0.6。分别把 Sable 放到 `runs/fuelTransfer/server/mods/` 和各客户端运行目录的 `mods/`。用全新的超平坦世界运行复测。

```powershell
.\gradlew.bat --offline build
.\gradlew.bat --offline -PfuelTransfer build
.\gradlew.bat --offline -PfuelTransfer runFuelTransferServer
.\gradlew.bat --offline -PfuelTransfer '-PfuelTransferJoin=127.0.0.1:25565' runFuelTransferClient
```

专用服启动后，在服务端控制台执行以下命令。`read` 把每段余量、Sable 质心和惯量写到 `logs/latest.log` 的 `FUEL_TRIAL` 行。

1. 用 `bsp_fuel_trial pad` 在发射台生成两级火箭。执行 `tick freeze`，再执行 `bsp_fuel_trial start FuelPad 1 2` 和 `tick step 100`。步进结束后用 `bsp_fuel_trial read FuelPad` 读取结果。
2. 用 `bsp_fuel_trial dock` 摆放两艘对接船。步进几刻，确认 `FuelStation` 已包含两段。执行 `bsp_fuel_trial start FuelStation 2 1`，步进一部分后读取燃料。用 `bsp_dock ship <FuelStation 的 UUID> release 1` 解除对接，再读取 `FuelStation` 和 `FuelTanker`，核对各自余量和指令状态。
3. 让一名测试玩家入座。在 `FuelPad` 输送期间执行 `bsp_fuel_trial stage FuelPad`，放行几刻，确认两段分开，留在主船上的输送指令为空闲。
4. 用 `bsp_fuel_trial wide` 生成总计 8,192 块的双段船体。用 `bsp_fuel_trial throttle FuelWide 1` 点火，再用 `bsp_fuel_trial start FuelWide 1 2` 同时输送。
5. 重新生成 `FuelPad`。让两个测试玩家执行 `bsp_fuel_trial board FuelPad 1` 和 `bsp_fuel_trial board FuelPad 2` 入座。第二个客户端可用 `-PfuelTransferPlayer=FuelCrew` 启动。让专用服推进，等待两端收到挂载和船体数据。两端按 `U`，依次发出相反方向的输送请求。切到船外视角查看段轮廓。
6. 在 `FuelPad` 输送进行中冻结游戏刻，记录余量后正常保存并重启服务器。再次读取 `FuelPad`。另一次输送中，用 `bsp_ship orbit <UUID> minecraft:overworld 100000 0 0 0 0 0` 将无人船写入轨道层，再用 `bsp_ship position <UUID> 1.5 82 1.5 0 0 0` 恢复实体并核对余量。

## 原型实测

Windows 11，Intel Core Ultra 9 275HX，Java 21.0.11。专用服运行 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 和 CC:Tweaked 1.120.2。发射台、解除对接和耗时测试在没有客户端接入时测量，基线为 `45a4382`。

### 发射台

上段向下段以 5 kg/刻输送，100 刻后目标装满。两段总燃料为 1,100 kg，Sable 总质量为 2,160 kg。质心采用船体坐标。惯量分量依次为 `Ixx`、`Iyy`、`Izz`、`Ixy`、`Ixz`、`Iyz`。

| 读数 | 输送前 | 输送后 |
| --- | ---: | ---: |
| 上段燃料（kg） | 800 | 300 |
| 下段燃料（kg） | 300 | 800 |
| 当前级真空 Δv（m/s） | 381.265 | 1,179.565 |
| Sable 质心（m） | (1.500000, 2.212963, 1.550926) | (1.500000, 1.764468, 1.521992) |
| Sable 转动惯量（kg·m²） | (4,251.435, 3,224.398, 4,257.037, 0, 0, −141.574) | (4,359.128, 3,353.956, 4,360.173, 0, 0, −82.438) |

上段储箱中心为 `(1.5, 2.9375, 1.625)` m，下段储箱中心为 `(1.5, 1.0, 1.5)` m。将两中心的差乘 `500 / 2160`，算得输送后的质心为 `(1.500000, 1.764468, 1.521991)` m，与 Sable 的读数相差约 0.000001 m。

### 对接与质量更新耗时

原本带 1,200 kg 燃料的加油船自动捕获对接口，向带 2,650 kg 的空间站输送。37 刻后解除对接，空间站保有 2,835 kg，加油船保有 1,015 kg。两船在解除对接当刻均为空闲，20 刻后余量相同。

在 8,192 块船体上以 100 kg/s 输送了 100 刻。中位数为 **1.109 ms/刻**，P95 为 **2.252 ms/刻**，最大值为 **4.853 ms/刻**。计时范围为计算本刻输送量、逐块更新 Sable 质量，以及提交一次合并质量数据。

### 双乘员

两个独立客户端通过默认键打开界面，操作同一艘船。专用服以 5 TPS 运行此试验，给两次请求留出观察间隔。首条指令运行期间，上段和下段分别为 700 kg 和 400 kg。第二名乘员点选反向输送，两端均显示段 2 向段 1 输送，余量转为 755 kg 和 345 kg。第二名乘员点「停止」后，两段余量保持在 785 kg 和 315 kg。两次服务端读数间隔 2 秒。

两端截图展示了段号、分离级、块数和燃料进度条。截图为乘员视角，船体上可见青色和橙色轮廓的局部。 [FuelPilot 截图](evidence/fuel-transfer-pilot.png) · [FuelCrew 截图](evidence/fuel-transfer-crew.png)

### 轨道交接与重启

输送开始后步进 32 刻，上下段分别为 460 kg 和 640 kg。将无人实体飞船交给轨道数据层，再恢复到主世界。恢复后仍为 460 kg 和 640 kg，指令状态为空闲。

在另一轮输送中冻结游戏刻时，上下段分别为 575 kg 和 525 kg。执行 `save-all flush` 后正常关闭专用服。完整重启后，两段仍为 575 kg 和 525 kg，指令状态为空闲。

原型同步到 `238ea7d` 后，开启原型的构建通过，262 项 JUnit 测试全部通过。无 Sable 的专用服成功启动并响应控制台命令。

## 自动化接口

Lua 和 KubeJS 的段号与界面一致，从 1 开始。 [CC:Tweaked 接口](../../docs/flight-computercraft.md#段间燃料输送) · [KubeJS 接口](../../docs/flight-kubejs.md#着陆后输送燃料)
