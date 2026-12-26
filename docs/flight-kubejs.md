# KubeJS 飞行事件

在 Minecraft 1.21.1 的服务端安装 KubeJS。把脚本放在 `kubejs/server_scripts/`，启动服务器或执行 `/reload`。用 `NativeEvents.onEvent` 订阅 BlockSpaceProgram 发布到 NeoForge 游戏事件总线的事件。

| 事件类 | `kind()` | 触发时机 |
| --- | --- | --- |
| `assembly.ShipFlightEvent` | `FUEL_DEPLETED` | 正在供油的燃料组耗尽 |
| `assembly.ShipFlightEvent` | `ELECTRIC_DEPLETED` | 工作中的电推进耗尽全船电量时发出一次。恢复供电后再次耗尽时会再发出 |
| `assembly.ShipFlightEvent` | `LANDED` | 飞船离地后重新获得碰撞支撑，速度降到着陆阈值。停在地面上的飞船只发一次 |
| `assembly.ShipFlightEvent` | `STAGE_CHANGED` | 飞船成功执行分级。有船体分开时，`separatedShipIds()` 包含其余船体的 UUID。单纯切换级序时列表为空 |
| `orbit.ShipOrbitEvent` | `ENTERED_ORBIT` | 升空交接完成。无人飞船已写入轨道存档，载人飞船已进入轨道局部物理区 |
| `orbit.ShipOrbitEvent` | `LEFT_ORBIT` | 下降交接完成。飞船已在目标维度恢复实体 |
| `orbit.ShipOrbitEvent` | `SOI_CHANGED` | 轨道传播切换中心天体，或局部物理区切换共享参考天体。一次传播越过多个边界时依次发出事件 |

`ShipFlightEvent.shipId()` 返回船只 UUID，`ownerId()` 返回归属玩家的 UUID，`dimensionId()` 返回所在维度。Java 调用方也可以通过 `ship()` 取得飞船实体。`stage()` 是保留船体当前级的零基编号，待分级时为 `-1`。

在 `ShipFlightEvent` 中可用 `event.ship().flightControl().telemetry()` 读取推力。`thrust()` 是最近一次物理步施加的合推力，`availableThrust()` 是已点火、完好且有供能的发动机在满节流时的合推力。两者均取船体坐标中推力矢量和的大小，单位为 N。分级事件中可用 `availableThrust()` 读取保留船体分离后的可用推力。

在同一遥测对象上调用 `attitudeMode().id()` 可读取姿态模式。乘员使用「机动节点」模式时返回 `maneuver`。

两个事件类都提供 `event.fuel()` 和 `event.electric()`，分别返回事件发生时的剩余燃料（kg）和电量（J）。分级事件报告保留船体的读数。

`ShipOrbitEvent.shipId()` 和 `ownerId()` 返回相同用途的 UUID，无需加载船体实体。`center()` 返回当前天体 ID，下降交接时返回目标维度 ID。`orbit().elements()` 返回交接或切换时的轨道根数，下降交接时为离开前的轨道。轨道局部物理区的 SOI 切换和下降事件报告共享参考轨道。`orbit().elements().epochSeconds()` 是从轨道时钟起点计的秒数。`previousCenter()` 在 SOI 事件中返回原天体 ID。旧存档或无主飞船的归属 UUID 可能为 `null`。

入轨事件表示成功切入轨道层。合同若要求稳定的束缚轨道，可以用偏心率和近点距离继续判断。调试指令直接设定轨道、轨道地图预测以及轨道层内部的实体加载均不发出入轨事件。

下面的脚本在服务端记录燃料与电量耗尽、着陆、分级分离、轨道交接和影响球切换。科研、合同进度和团队归属由整合包脚本处理。

```js
const BspShipFlightEvent = Java.loadClass('io.github.jxt159753.blockspaceprogram.assembly.ShipFlightEvent')
const BspShipOrbitEvent = Java.loadClass('io.github.jxt159753.blockspaceprogram.orbit.ShipOrbitEvent')

NativeEvents.onEvent(BspShipFlightEvent, event => {
  const kind = String(event.kind())
  const id = event.shipId()
  const owner = event.ownerId()
  const fragments = event.separatedShipIds()

  if (kind === 'FUEL_DEPLETED' || kind === 'ELECTRIC_DEPLETED') {
    console.info(`[BSP] ${kind} ship=${id} fuel=${event.fuel()} electric=${event.electric()}`)
  } else if (kind === 'LANDED') {
    console.info(`[BSP] LANDED ship=${id} owner=${owner} dimension=${event.dimensionId()}`)
  } else if (kind === 'STAGE_CHANGED' && fragments.size() > 0) {
    console.info(`[BSP] STAGE_SEPARATED ship=${id} owner=${owner} stage=${event.stage()} fragments=${fragments}`)
  }
})

NativeEvents.onEvent(BspShipOrbitEvent, event => {
  const kind = String(event.kind())
  const previous = event.previousCenter()
  const orbit = event.orbit()
  console.info(`[BSP] ${kind} ship=${event.shipId()} owner=${event.ownerId()} from=${previous} to=${event.center()} epoch=${orbit.elements().epochSeconds()}`)
})
```

Java 模组也可以订阅同一组事件。安装 Sable 后可以复测飞行交接、着陆和分级。 [飞船驾驶](flight.md) · [轨道数据](orbit.md)

## 飞行阶段事件

`assembly.ShipMilestoneEvent` 在服务端主线程发布。常规飞行时，`stage()` 返回 `liftoff`、`max_q`、`karman_line`、`left_atmosphere`、`orbit`、`soi_enter`、`reentry` 或 `landed`。`shipId()` 和 `ownerId()` 分别返回飞船和所有者的 UUID。无主飞船的 `ownerId()` 为 `null`。`bodyId()` 返回所在天体的 ID，`soi_enter` 返回新进入的天体。

[无人一级回收](flight.md#无人一级回收)还会按分离后一级的 UUID 发布 `recovery_separate`、`recovery_return`、`recovery_coast`、`recovery_entry`、`recovery_land`、`recovery_settle`、`recovery_landed` 和 `recovery_aborted`。只发布实际进入的阶段，同一阶段可再次进入。常规着陆的 `landed` 与程序确认停稳的 `recovery_landed` 是两个事件，统计回收成功次数时只计后者。

`orbit` 阶段要求轨道闭合且估算的近点海拔高于阈值。`ShipOrbitEvent` 的 `ENTERED_ORBIT` 仍表示轨道层交接完成。无人飞船达到阶段条件时也会发布事件，乘员关闭字幕也会正常发布。 [飞行阶段的触发条件](flight.md#飞行阶段字幕)

```js
const BspShipMilestoneEvent = Java.loadClass('io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneEvent')

NativeEvents.onEvent(BspShipMilestoneEvent, event => {
  console.info(`[BSP] ${event.stage()} ship=${event.shipId()} owner=${event.ownerId()} body=${event.bodyId()}`)
})
```

## 返回母星

玩家确认「返回母星」且通过服务端检查后，服务端主线程发出 `orbit.PlayerReturnHomeEvent`。此时玩家仍在原处，`player()` 返回 `ServerPlayer`。脚本可检查条件或扣除物品，再决定是否允许传送。

调用 `setCanceled(true)` 可阻止离座和传送。用 `setCancellationReason(Component)` 指定动作栏文案。省略原因时，动作栏会显示默认提示。示例用玩家的 `expedition` 标签限制返回，可在整合包的语言文件中为 `pack.return_home.expedition` 提供译文。

```js
const BspPlayerReturnHomeEvent = Java.loadClass('io.github.jxt159753.blockspaceprogram.orbit.PlayerReturnHomeEvent')
const ReturnHomeComponent = Java.loadClass('net.minecraft.network.chat.Component')

NativeEvents.onEvent(BspPlayerReturnHomeEvent, event => {
  if (!event.player().getTags().contains('expedition')) return
  event.setCancellationReason(ReturnHomeComponent.translatableWithFallback('pack.return_home.expedition', '远征期间无法返回母星。'))
  event.setCanceled(true)
})
```

## 远程驾驶事件

`orbit.ShipRemoteControlEvent` 在服务端主线程发布。请求已通过权限和座位检查。此时玩家还在原处，按轨道数据运行的飞船还未重建。

`player()` 返回请求遥控的 `ServerPlayer`，`shipId()` 返回飞船 UUID。物理区中的目标由 `ship()` 返回，按轨道数据运行的目标由 `orbitingShip()` 返回。两个方法中只有一个返回对象。用 `setCanceled(true)` 可阻止接管。`setCancellationReason(Component)` 可指定动作栏提示。

下例用玩家标签代表通信授权。整合包可以在同一事件里检查通信距离和中继。

```js
const BspShipRemoteControlEvent = Java.loadClass('io.github.jxt159753.blockspaceprogram.orbit.ShipRemoteControlEvent')
const RemoteControlComponent = Java.loadClass('net.minecraft.network.chat.Component')

NativeEvents.onEvent(BspShipRemoteControlEvent, event => {
  if (event.player().getTags().contains('remote_link')) return
  event.setCancellationReason(RemoteControlComponent.translatableWithFallback('pack.remote.no_link', '尚未建立遥控链路。'))
  event.setCanceled(true)
})
```

## 飞船删除事件

扳手和轨道地图确认删除后，或管理员执行 `/bsp_ship remove` 时，服务端主线程在移除飞船前发出 `assembly.ShipRemoveEvent`。飞船掉出世界时，服务端先救出乘员，再发出此事件。`shipId()` 返回飞船 UUID。`operator()` 返回操作的 `ServerPlayer`，控制台和自动移除返回 `null`。`source()` 返回 `WRENCH`、`MAP`、`COMMAND`、`OUT_OF_WORLD` 或 `STAR`。`STAR` 表示按轨道数据传播的飞船进入恒星半径。

调用 `setCanceled(true)` 可以保留飞船、轨道记录和排队的机动。坠毁时已经救出的乘员留在安全位置。有操作者时，操作者会看到删除已取消的提示。下例用玩家标签限制删除。

```js
const BspShipRemoveEvent = Java.loadClass('io.github.jxt159753.blockspaceprogram.assembly.ShipRemoveEvent')

NativeEvents.onEvent(BspShipRemoveEvent, event => {
  const operator = event.operator()
  if (operator !== null && operator.getTags().contains('preserve_ships')) {
    event.setCanceled(true)
  }
})
```

## 着陆后输送燃料

用 `flightControl().fuelStatus()` 读取 `layout()`、当前级剩余真空 `deltaV()`（m/s）、`segments()` 和 `order()`。空闲时 `order()` 返回 `null`。段的 `id()` 与界面一样从 1 开始，`separationStage()` 从 0 开始，`-1` 表示无分离级。段的 `fuel()` 和 `capacity()` 单位为 kg。

例子在着陆时从第二段向第一段补油，并将成功的请求写入服务端日志。脚本可用同一份布局编号调用 `stopFuelTransfer(layout)`。启停都返回是否接受请求。对接或分级后重新读取布局和段号。

```js
const LandingEvent = Java.loadClass('io.github.jxt159753.blockspaceprogram.assembly.ShipFlightEvent')

NativeEvents.onEvent(LandingEvent, event => {
  if (String(event.kind()) !== 'LANDED') return
  const flight = event.ship().flightControl()
  if (flight == null) return
  const reading = flight.fuelStatus()
  const segments = reading.segments()
  if (segments.size() < 2) return
  const source = segments.get(1).id()
  const target = segments.get(0).id()
  if (flight.startFuelTransfer(reading.layout(), source, target)) {
    console.info(`[BSP] Fuel transfer started ship=${event.shipId()} from=${source} to=${target}`)
  }
})
```
