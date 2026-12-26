# CC:Tweaked 飞控外设

在 Minecraft 1.21.1、NeoForge 21.1.267 的客户端和服务端安装 Sable 2.0.6 与 CC:Tweaked 1.120.2。用铁锭、红石粉和玻璃板无序合成飞控终端。 [CC:Tweaked 1.120.2 NeoForge](https://modrinth.com/version/1ewzHZYg)

1. 从发射台生成飞船，或用指令舱组装世界中的飞船。执行操作的玩家成为飞船所有者。
2. 在地面放置终端并右击，从同一维度已加载的自有飞船中按名称选一艘。无名船显示 UUID 前 8 位，同名船会在名称旁显示短 ID。悬停可查看完整名称、UUID 和位置。绑定按 UUID 保存，改名后继续指向原船。旧存档里没有所有者记录的船可通过保存蓝图并重新发射来绑定一艘新船。
3. 把 CC 电脑放在终端旁，也可以用有线调制解调器连接。连接到终端的电脑可控制已绑定的飞船。多人服可用方块与线路保护来限制接入。
4. 运行 [无人爬升脚本](examples/climb.lua)。脚本将船头保持竖直，设定 20 m/s 的垂直速度，并在海拔达到 1,000 m 时关闭节流。起飞前选好发动机级，并确认推力足以克服船重和阻力。可使用文档中的两级火箭。 [两级火箭搭建步骤](vab.md#两级火箭示例)

## Lua 接口

终端的外设类型为 `bsp_flight_terminal`，可用 `peripheral.find("bsp_flight_terminal")` 或 `peripheral.wrap(side)` 获取。设定值在物理步中生效，脚本可以在轮询遥测时休眠。

| 方法 | 行为 |
| --- | --- |
| `getTelemetry()`、`getStatus()` | 返回同一份飞行状态和可用的轨道遥测 |
| `getPower()` | 返回完好设备的剩余电量、总容量、发电和当刻耗电 |
| `getFuelTransfer()` | 返回已加载实体飞船的燃料段、输送状态与当前级剩余真空 Δv |
| `startFuelTransfer(layout, source, target)` | 启动段间输送。服务端接受时返回 `true` |
| `stopFuelTransfer(layout)` | 停止当前输送。服务端接受时返回 `true` |
| `setThrottle(value)` | 设置 0 到 1 的固定节流 |
| `setEngines(on)` | 用布尔值开关主发动机。`false` 使主发动机的推力和耗油耗电归零，并保留当前节流模式与设定。`true` 允许主发动机按当前节流出力 |
| `getEngines()` | 按飞船面板的编号返回逐台发动机的设置、状态和推力数据 |
| `setEngine(number, enabled)` | 用布尔值设置指定发动机的开关 |
| `setEngineLimit(number, fraction)` | 设置指定发动机的推力上限。比例为 0–1，按 1% 取整 |
| `getControlReference()` | 返回控制参考的节点编号。0 表示使用驾驶员的座椅 |
| `setControlReference(node)` | 选择完好的指令节点作为驾驶坐标系。传入 0 恢复默认设置 |
| `setVerticalSpeed(mps)` | 设置目标垂直速度，负数表示下降 |
| `setThrustToWeight(ratio)` | 设置非负的目标推重比 |
| `setAxes(pitch, yaw, roll)` | 切换为手动姿态模式，直接设置驾驶坐标系 X、Y、Z 轴的角加速度输入。各值在 −1 到 1 之间。输入 1 请求该轴当前可用的最大角加速度，多轴输入共用整船的可用扭矩 |
| `setRcs(enabled)` | 用布尔值开关 RCS。关闭时清除平移指令 |
| `setTranslation(x, y, z)` | 设置驾驶员坐标系中的平移输入。各分量须为 −1 到 1 之间的有限数值。RCS 开启时接收指令 |
| `setAttitudeMode(mode)` | 接受 `manual`、`kill_rotation`、`hold`、`prograde`、`retrograde`、`normal`、`anti_normal`、`radial_out`、`radial_in`。选择 `hold` 时记录当前姿态。传入 `maneuver` 会抛出 Lua 错误。驾驶员在地图中规划节点后，可在 `J` 的轮盘中选择该模式 |
| `holdAttitude(pitch, yaw, roll)` | 保持指定姿态，角度单位为度，按 Y、X、Z 顺序表示旋转 |
| `stage()` | 请求进入下一级。有后续级时返回 `true`。用分级事件确认已执行 |
| `setLandingLegs(deployed)` | 对已加载的实体飞船发送收放指令。`true` 展开，`false` 收起。指令被接受时返回 `true`。任一支腿接地时拒绝收起并返回 `false` |
| `setSolarPanels(deployed)` | 收放已加载实体飞船上的完好太阳能板。`true` 展开，`false` 收起。有可用翼面并接受指令时返回 `true` |
| `releaseControl()` | 主动交还控制权，关闭节流、清除电脑的平移指令并保持当前姿态。交还成功时返回 `true` |

`setAxes`、`setTranslation`、`holdAttitude` 和各姿态模式使用当前驾驶坐标系。例如 `setAxes(1, 0, 0)` 和默认按键 `S` 都绕驾驶坐标系的 +X 轴俯仰。 [驾驶坐标系](flight.md#控制参考)

| 遥测字段 | 单位或含义 |
| --- | --- |
| `ship`、`dimension` | 飞船 UUID、当前维度 ID |
| `position`、`velocity` | 质心世界坐标（m）和世界坐标系速度（m/s）。表键为 `x`、`y`、`z` |
| `altitude`、`verticalSpeed` | 相对海平面的海拔（m）、垂直速度（m/s）。无天体配置的维度以 Y=0 为海平面 |
| `attitude`、`angularVelocity` | 船体姿态表含 `pitch`、`yaw`、`roll`，单位为度。角速度是世界坐标系下的 `x`、`y`、`z`，单位为 rad/s |
| `mass`、`fuel` | 湿质量、全船剩余燃料质量，单位为 kg |
| `electric` | 全船剩余电量，单位为 J |
| `thrust`、`availableThrust` | 实际合推力、已点火且完好有供能的发动机在满节流时的合推力，单位为 N。均取船体坐标中推力矢量和的大小 |
| `gravity`、`thrustToWeight` | 当地重力加速度（m/s²）、实际推重比。重力为零时推重比返回 0 |
| `throttle`、`axes` | 仲裁后的节流与姿态输入。姿态表键为 `pitch`、`yaw`、`roll` |
| `engines` | 主发动机开关状态。开启为 `true`，关闭为 `false` |
| `rcs`、`translation` | RCS 开关状态和仲裁后的平移输入。平移表键为 `x`、`y`、`z`。RCS 关闭时各分量为 0 |
| `stage`、`attitudeMode`、`throttleMode`、`landed` | 当前级（从 1 开始，待分级为 0）、模式 ID、着陆状态。`attitudeMode` 和 `throttleMode` 都可读到 `maneuver`。节点节流由驾驶员或载人节点的自动点火选用。外设的节流命令对应 `direct`、`vertical_speed`、`thrust_to_weight` |
| `impactPosition` | 当前预测落点的维度坐标 `{x, y, z}`。无预测时为 `nil` |
| `timeToImpact` | 采样时到预计撞地的秒数，随落点每 10 游戏刻更新。无预测时为 `nil` |
| `impactEstimated` | 是否因未加载地形使用了海平面估计。无预测时为 `nil` |
| `landingTarget` | 所选着陆标或发射台的目标坐标 `{x, y, z}`。无目标时为 `nil` |
| `landing_legs` | 有完好的支腿正在收放时为 `moving`。收放完成后，至少一条完好的支腿展开时为 `deployed`，其余情况为 `retracted` |
| `recoveryPhase` | [无人一级回收](flight.md#无人一级回收)的当前阶段。依次可能为 `separate`、`return`、`coast`、`entry`、`land`、`settle`。没有运行时为 `idle`，包括已完成、中止和按轨道数据传播的飞船。电脑发出实体飞船控制指令会中止回收 |
| `grid_fins_deployed` | 全船栅格舵的自动展开指令。开始展开时为 `true`，开始收起或没有栅格舵时为 `false` |
| `solar_panels` | 有完好的翼面正在收放时为 `moving`。收放完成后，至少一块完好的太阳能板展开时为 `deployed`，其余情况为 `retracted` |
| `solar_panels_broken` | 已折断的太阳能板块数 |
| `planet` | 当前天体的 `seaLevel`、`radius`、`surfaceGravity`、`seaLevelDensity`、`atmosphereTop`、`scaleHeight`。维度没有配置时为 `nil` |

`getPower()` 返回表。`stored` 和 `capacity` 分别是剩余电量和容量，单位为 J。`generation` 和 `demand` 分别是发电功率和实际耗电功率，单位为 W。近地飞行的太阳能读数取最近一次结算所用的功率。按轨道数据传播时仍可查询。 [电力结算](flight.md#电力) · [太阳能板](flight.md#太阳能板)

电脑可用 `os.pullEvent()` 读取 `bsp_ship_fuel_depleted`、`bsp_ship_electric_depleted`、`bsp_ship_landed` 或 `bsp_ship_stage`。参数依次为事件名、外设连接名、飞船 UUID 和当前级。燃料事件表示正在供油的组耗尽。电量事件对应 `ShipFlightEvent.Kind.ELECTRIC_DEPLETED`，在实体飞船的储电降到零时发出。

驾驶员按住某一姿态轴或平移轴的键时，该轴由驾驶员控制。按 `X` 把节流归零并切回手动，保留发动机开关。驾驶员可用左 `Alt` 切换与 `setEngines(on)` 相同的开关。已绑定的飞船跨维度或进入轨道层时，终端仍可查询遥测。发动机开关、节流和姿态设定值随船交接。机动节点节流在交接后回到手动 0%，机动节点姿态回到保持航向。飞船按轨道数据传播时，物理飞控暂停，已排队的无人机动由轨道层执行。恢复实体后，RCS 为关闭状态。节流、发动机开关、姿态、分级和 RCS 指令需要已加载的实体飞船。

回收期间，`getEngines()`、`getControlReference()` 和 `getJoints()` 仍需取得独占控制权和加载票。只读查询、交还权限和断线不打断回收。通过飞控终端发送节流、姿态、分级等实体控制指令时，电脑接管飞船，回收程序中止。

电脑关机、断开线路、终端拆除或所在区块卸载后，飞船关闭节流、清除电脑的平移指令，并保持当时的姿态。船在轨道数据中时，可用 `releaseControl()` 主动交还之前取得的控制权。终端绑定随存档保存，控制权与设定值在重启后重置。读档后 `engines` 为 `true`，节流为 0。

每艘实体飞船同时接受一台电脑的物理飞控设定值。在终端继续加载的条件下，Sable 会为获得控制权的船保留区块加载票。每维度默认最多 8 艘，可在 `config/blockspaceprogram-server.toml` 的 `[flight]` 下调整 `maxRemoteShips`。释放控制或断开连接会移除这张票。恢复实体时如果所在维度的加载票已用完，飞船会关闭节流并保持当前姿态。 [性能预算 #22](https://github.com/jxt159753/BlockSpaceProgram/issues/22)

Java 调用方可在服务端从 `AssembledShipEntity.flightControl()` 获取飞控接口，并订阅 `ShipFlightEvent`。接口使用 Java 的零基分级和与 Lua 相同的物理单位。

## 控制参考

`getControlReference()` 和 `setControlReference(node)` 的使用条件与 `setEngines` 相同。节点编号从 1 开始，与发动机页的控制参考列表一致。编号可能随分级、对接或解除对接而变化。设置不存在、已损坏或不含控制核心的节点会抛出 Lua 错误。

选中指令节点后，无人飞船按该节点的朝向驾驶。使用默认设置时，无人飞船用第一个可入座的驾驶位，找不到时使用船体坐标轴。在无人飞船调用 `setControlReference(2)` 再调用 `setAttitudeMode("prograde")`，飞控会将节点 2 所定义的驾驶 +Y 轴对准速度方向。 [控制参考的朝向和保存规则](flight.md#控制参考)

## 段间燃料输送

`getFuelTransfer()` 返回布局编号 `layout`、当前级剩余真空 `deltaV`（m/s）和按段号排列的 `segments`。每个段有 `id`、分离级 `stage`、剩余 `fuel` 和可用 `capacity`。段号和分离级从 1 开始，`stage` 为 0 表示无分离级。燃料和容量单位为 kg。输送期间，顶层还有 `source` 和 `target` 两个段号。

启停沿用飞控终端的远程控制权限。传入当前读数的 `layout` 和段的 `id`。布局改变、来源空或目标满时，启动请求返回 `false`。停止请求在布局改变或已空闲时返回 `false`。重新读取即可获得当前布局和状态。

```lua
local flight = assert(peripheral.find("bsp_flight_terminal"))
local reading = flight.getFuelTransfer()
local source, target = reading.segments[1], reading.segments[2]
if source and target and flight.startFuelTransfer(reading.layout, source.id, target.id) then
  sleep(2)
  flight.stopFuelTransfer(reading.layout)
end
flight.releaseControl()
```

## 逐台发动机控制

三个方法的使用条件与 `setEngines` 相同。飞控终端需要绑定已加载的实体飞船，并取得电脑控制权。编号从 1 开始，先按节点顺序，再按节点内的 `engines` 顺序排列。对接、分级或解除对接后重新调用 `getEngines()`，因为编号可能变化。

| `getEngines()` 单项字段 | 内容 |
| --- | --- |
| `number`、`node`、`segment` | 发动机编号、所在节点编号、分离段号，均从 1 开始 |
| `stage` | 点火级，从 1 开始。0 表示未设点火级 |
| `status` | `working`、`off`、`waiting`、`no_fuel`、`no_power` 或 `damaged` |
| `enabled`、`limit` | 单台开关与当前上限。上限用 0–1 的比例表示 |
| `thrust`、`direction` | 额定推力，单位为 N。方向是船体坐标中的单位向量，含 `x`、`y`、`z` |
| `gimbal_degrees` | 该喷口的摆角上限，单位为度。0 表示固定喷口 |

对接后，在飞船面板确认主船的各段号。把下面的程序保存为 `aux_thrust`，将主船的段号作为参数传入，例如 `aux_thrust 1 5`。程序读取当前编号，逐台关闭主船的发动机。副船已点火且打开的发动机可继续使用。 [发动机控制](flight.md#发动机控制)

```lua
local flight = assert(peripheral.find("bsp_flight_terminal"))
local mainSegments = {}
for _, id in ipairs({...}) do
  mainSegments[assert(tonumber(id), "Expected a segment number")] = true
end
assert(next(mainSegments), "Usage: aux_thrust <main segment> [main segment ...]")

for _, engine in ipairs(flight.getEngines()) do
  if mainSegments[engine.segment] then
    flight.setEngine(engine.number, false)
  end
end
```

## RCS 平移示例

在装有 RCS 喷口且有可用燃料的飞船上运行。驾驶坐标系的 +X、+Y、+Z 分别指向当前控制参考的右方、上方和后方，对应默认键 `→`、`↑` 和 `Page Down`。越界或非有限分量会抛出 Lua 错误。驾驶员可用默认键 `O` 切换同一个 RCS 开关。

```lua
local flight = assert(peripheral.find("bsp_flight_terminal"))
flight.setRcs(true)
flight.setTranslation(0.35, 0, 0)
sleep(1)

local translation = flight.getTelemetry().translation
print(translation.x, translation.y, translation.z)
flight.setRcs(false)
flight.releaseControl()
```

## 轨道遥测与机动

在轨时，`getTelemetry().orbit` 提供下列字段。维度内飞行时该字段为 `nil`。轨道局部物理区内的状态也可用于读取轨道，纯径向等无法换算为轨道根数的状态返回 `nil`。

| 字段 | 单位或含义 |
| --- | --- |
| `soi` | 当前影响球的天体 ID，例如 `minecraft:overworld` |
| `seconds` | 共享轨道时钟上的当前时刻，单位为秒 |
| `onRails` | 飞船按轨道数据传播时为 `true`，在轨道局部物理区内为 `false` |
| `position`、`velocity` | 相对当前天体的惯性坐标和速度，单位为 m 和 m/s，表键为 `x`、`y`、`z` |
| `periapsis`、`apoapsis`、`period` | 近点海拔、远点海拔、周期，与轨道地图单位一致。开放轨道的远点和周期为 `nil` |
| `elements` | `semiMajorAxis`、`semiLatusRectum` 为 m，`eccentricity` 无量纲，`inclination`、`longitudeOfAscendingNode`、`argumentOfPeriapsis`、`meanAnomalyAtEpoch` 为弧度，`epochSeconds` 为历元秒数。抛物线的 `semiMajorAxis` 为 `nil` |
| `maneuver` | 节点的 `seconds`、`prograde`、`normal`、`radial` 和 `queued`。没有草稿或已排队节点时为 `nil` |

飞船按轨道数据传播时，顶层的 `dimension` 为 `blockspaceprogram:orbital_space`，顶层的 `position` 和 `velocity` 也使用天体惯性坐标。此时 `verticalSpeed` 为径向速度，姿态和角速度使用惯性轴，`throttle`、`thrust`、`axes` 和 `translation` 为 0，`rcs` 为 `false`。

| 方法 | 行为 |
| --- | --- |
| `addManeuverNode(seconds, prograde, normal, radial)` | 新建或替换未排队的草稿。时间为绝对轨道秒数，必须在未来 4 小时内。Δv 沿顺向、法向和径向向外，各分量单位为 m/s，范围为 −10,000 到 10,000 |
| `executeManeuverNode()` | 校验草稿并排队。模组按轨道地图的流程，在指定时刻改变轨道并结算耗油与耗电 |
| `deleteManeuverNode()` | 删除草稿或取消已排队的节点。删除成功时返回 `true`，没有节点时返回 `false` |
| `warpTo(seconds)` | 在未开放联机的单人存档里，安排轨道时钟快进到指定时刻。目标向上取整到轨道刻，到达时恢复 1 倍。遇到自动停止条件时退回 4 倍。专用服与开放联机的存档会抛出 Lua 错误 |

机动节点用于 `orbit.onRails` 为 `true` 的飞船。每艘船有一个节点位置。草稿保留到执行、删除、离开轨道数据或关闭存档。Lua 和地图的已排队节点共用同一位置。发动机推力抵消时，提交机动节点会抛出 Lua 错误，已排队的节点也会在执行时取消。提交时的燃料不足与电量不足有不同错误。可在母星低轨运行轨道机动脚本，比较点火前后的远点、燃料和电量。 [轨道机动脚本](examples/orbital-maneuver.lua)

绑定的飞船进入轨道后，房主满足轨道时钟加速条件时，地面终端即可请求快进。`warpTo` 返回后，脚本可通过 `getTelemetry().orbit.seconds` 读取时钟。命令 `/bsp_warp stop` 可手动恢复常速。 [时间加速规则](orbit.md#时间加速)

| 事件名 | `os.pullEvent()` 的后续参数 |
| --- | --- |
| `bsp_ship_entered_orbit` | 外设连接名、飞船 UUID、进入时的天体 ID |
| `bsp_ship_left_orbit` | 外设连接名、飞船 UUID、返回的维度 ID |
| `bsp_ship_soi_changed` | 外设连接名、飞船 UUID、原天体 ID、新天体 ID |

Java 调用方可在服务端用 `OrbitalFlightControl(server, shipId, ownerId)` 查询并控制已验证归属的飞船。轨道事件由 `ShipOrbitEvent` 发布。 [KubeJS 飞行事件](flight-kubejs.md)

## 控制关节

与 `setLandingLegs` 一样，使用已绑定飞船的飞控终端。无人驾驶的飞船也能接受指令。关节编号从 1 开始，与机构页一致。转动关节用度与度每秒，直线关节用米与米每秒。写入成功返回 `true`，编号或范围不适用时返回 `false`。

| 调用 | 说明 |
| --- | --- |
| `getJoints()` | 每行包含 `number`、`kind`、`position`、`target`、`speed`、`maxSpeed`、`rpm`、`moving`、`locked`、`group`、`preset`。有行程限制时另有 `min` 和 `max`。 |
| `setJoint(number, target [, speed])` | 设定目标，省略速度时沿用当前速度。 |
| `spinJoint(number, rpm)` | 仅轴承。负值反转，0 停转。 |
| `stopJoint(number)` | 立即保持当前位置。 |
| `setJointGroup(group, preset)` | 组号 1 至 4。传入 true 到预设位或开始连续转动，false 回零或停转。 |

用一号铰链把舱盖抬到 45°，最多等候 12 秒。

```lua
local flight = assert(peripheral.find("bsp_flight_terminal"))
assert(flight.setJoint(1, 45, 15))
for i = 1, 60 do
    sleep(0.2)
    local joint = assert(flight.getJoints()[1])
    if not joint.moving then
        print(joint.position)
        break
    end
end
flight.releaseControl()
```
