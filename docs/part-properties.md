# 零件属性数据包

在存档的 `datapacks/` 下创建数据包。Minecraft 1.21.1 的 `pack.mcmeta` 可以写成 `{"pack":{"pack_format":48,"description":"零件属性"}}`。

在数据包内创建 `data/blockspaceprogram/data_maps/block/part_properties.json`，用方块 ID 或带 `#` 的方块标签指定方块属性。以下示例给全部木板配置质量，并给切制铜块配置功能属性。

```json
{
  "values": {
    "#minecraft:planks": {
      "mass": 45.0
    },
    "minecraft:cut_copper": {
      "mass": 75.0,
      "fuel_capacity": {
        "blockspaceprogram:fuel": 66.0
      },
      "thrust": 12000.0,
      "vacuum_specific_impulse": 320.0,
      "sea_level_specific_impulse": 270.0,
      "drag_coefficient": 0.25,
      "heat_resistance": 900.0,
      "electric_capacity": 1500.0,
      "electric_power": 300.0,
      "impact_resistance": 12.0
    }
  }
}
```

| 字段 | 含义 | 默认值 |
| --- | --- | --- |
| `mass` | 干质量，kg | `1.0` |
| `fuel_capacity` | 按燃料 ID 配置的容量，每种以 kg 计 | `{}` |
| `thrust` | 推力，N | `0.0` |
| `vacuum_specific_impulse` | 真空比冲，s | `0.0` |
| `sea_level_specific_impulse` | 海平面比冲，s | `0.0` |
| `drag_coefficient` | 方块迎风面的阻力系数，无量纲 | `1.0` |
| `heat_resistance` | 耐热温度，K。0 表示未配置 | `0.0` |
| `electric_capacity` | 电量容量，J | `0.0` |
| `electric_power` | 满推力时的耗电功率，W | `0.0` |
| `generator_power` | 持续发电功率，W | `0.0` |
| `impact_resistance` | 耐冲击速度，m/s | `6.0` |
| `wheel_torque` | 反作用轮扭矩，N·m | `0.0` |
| `wheel_power` | 反作用轮满扭矩时的耗电功率，W | `0.0` |
| `control_power` | 无人控制核心的额定功耗，W | `0.0` |

所有数值须为有限非负数。内置燃料 ID 为 `blockspaceprogram:fuel`。当前飞行计算将容量表中的各项合计为可用燃料。未配置的非空气方块使用表中的默认值，空气的属性为零。可以用优先级更高的数据包覆盖内置属性。同一方块匹配多条条目时，后加载的记录整体覆盖先加载的记录，省略的字段取默认值。 [NeoForge Data Maps](https://docs.neoforged.net/docs/1.21.1/resources/server/datamaps/)

`part_properties`、`engine_performance`、`rcs_performance`、`parachute_performance` 和 `tank_wall` 会同步到客户端。修改数据包后在服务端执行 `/reload`，在线玩家按住 Shift 查看对应方块时即可看到新数值。

建立飞行状态时，系统按当前数据映射读取烘焙零件与船体方块的阻力系数。生成、读档、分离和对接都会触发投影计算。修改数据包并执行 `/reload` 后，下次重建飞行状态时会应用新值。设为 0 的方块仍有迎风面积并遮挡后方。 [遮挡与压心](flight.md#气动阻力)

烘焙零件时取组成方块最低的非零耐热温度，并随零件保存。要让旧零件采用数据包调整后的耐热温度，需重新烘焙。船体节点在建立飞行状态时按当前数据映射取同样的最小值。节点没有非零值时，使用 `blockspaceprogram-server.toml` 的 `[reentry].default_heat_resistance`，默认 650 K。 [再入加热](flight.md#再入加热)

| 内置材料 | 耐热温度 |
| --- | ---: |
| 木板 | 450 K |
| 指令舱座椅、降落伞 | 650 K |
| 储箱观察窗 | 600 K |
| 铁块、粗铁块、铁矿石、空炼药锅、连接接口、整流罩板、储箱壁、无人控制核心、电池 | 800 K |
| 燃烧室 | 900 K |
| 喷管段 | 1,000 K |
| 核电池 | 1,200 K |
| 隔热罩 | 1,600 K |

烘焙时将各方块的电量容量相加。没有燃烧室时，零件的 `electric_power` 取有推力方块的功率加权平均值，权重为各方块的推力。汇总功率与汇总推力一起平分给各个带标签的喷口。有燃烧室时，推力、比冲和耗电由 `engine_performance` 提供。内置燃烧室的额定推力为 40,000 N。拼装发动机的功率按台记录，功率大于零的发动机同时消耗燃料和电力。 [拼装发动机](engines.md)

建立或重建飞行状态时，系统从当前 `part_properties` 逐块读取船体的耐冲击速度。烘焙零件保存烘焙时取到的最低值。省略该字段的零件使用默认值 6 m/s。 [着陆和撞击损坏](flight.md#着陆)

| 方块 | 耐冲击速度 |
| --- | ---: |
| 整块燃料储箱 `fuel_tank`、分离储箱 `separator_tank`、储箱壁 `tank_wall`、储箱观察窗 `tank_window` | 4 m/s |
| 整流罩板 `fairing_panel`、级间遮罩 `interstage_shroud` | 4 m/s |
| 燃烧室 `combustion_chamber`、喷管段 `nozzle_segment`、四向 RCS `rcs_quad`、降落伞 `parachute` | 6 m/s |
| 指令舱座椅 `command_seat`、无人控制核心 `probe_core` | 7 m/s |
| 着陆支架 `landing_leg`、隔热罩 `heat_shield` | 10 m/s |
| 五种内置成品发动机模板、核电池 `radioisotope_generator` | 8 m/s |
| 原版方块及其他未配置的方块 | 6 m/s |

## 电池和发电

烘焙和组装船体时分别相加 `electric_capacity`、`generator_power`、`wheel_torque` 和 `wheel_power`。零件模板也可在 `properties` 中指定这些值。汇总随节点保存。数据包重载后的数值用于新节点，旧汇总省略的字段取表中的默认值。

| 方块 | 干质量 | 容量 | 发电 | 反作用轮满出力 |
| --- | ---: | ---: | ---: | ---: |
| 电池 `battery` | 40 kg | 200,000 J | 0 W | 0 W |
| 核电池 `radioisotope_generator` | 80 kg | 0 J | 100 W | 0 W |
| 指令舱座椅 `command_seat` | 25 kg | 50,000 J | 0 W | 默认 200 W／有座椅的节点 |
| 无人控制核心 `probe_core` | 10 kg | 20,000 J | 0 W | 25 W |

飞行时只有完好节点提供电力和扭矩。每个含指令座椅的完好节点再加一次服务端配置 `[flight].command_pod_wheel_torque` 和 `[flight].command_pod_wheel_power`。电池和核电池都可直接装进船体或烘焙进零件。 [飞行电力结算](flight.md#电力)

## 太阳能板性能

`data/blockspaceprogram/data_maps/block/solar_panel_performance.json` 以方块 ID 为键，并同步到客户端。内置方块 `blockspaceprogram:solar_panel` 的干质量为 15 kg，耐热温度为 800 K，耐冲击速度为 4 m/s。这三个值由 `part_properties` 提供。

| 字段 | 默认值 | 含义 |
| --- | ---: | --- |
| `power` | 300 | 单块全展开、正对阳光且无遮挡时的功率，单位 W |
| `length` | 3.0 | 翼面从铰链伸出的长度，单位 m |
| `deploy_time` | 3.0 | 完整收起或展开所需时间，单位 s |
| `max_dynamic_pressure` | 2,000 | 收放途中或展开时允许的最大动压，单位 Pa |

长度和收放时间须大于 0。功率和动压上限可取 0。翼宽为 1 m。烘焙零件的翼宽和长度随零件规格缩放，额定功率沿用烘焙时的值。

烘焙和船体组装把朝向、几何和性能写入节点的 `solar_panels` 列表。成品模板也可填写此列表。每项的 `root` 是未缩放坐标中的翼根，`facing` 指向翼面伸出的方向，`axis` 是翼面法向轴，`performance` 填写上表中的字段。法向轴须与伸出方向垂直。数据包重载会更新物品提示，新建的节点使用新数值。已保存的节点沿用制作时的数值。 [太阳能发电](flight.md#太阳能板)

## 无人控制核心

`blockspaceprogram:probe_core` 默认干质量为 10 kg，耐热温度为 800 K，耐冲击速度为 7 m/s。内置电量为 20,000 J。反作用轮的扭矩为 500 N·m，满出力功率为 25 W。远程驾驶期间另有 `control_power`，默认 20 W。

烘焙和组装船体时，累加属于 `#blockspaceprogram:control_cores` 且未列入 `#blockspaceprogram:command_seats` 的方块的 `control_power`。汇总保存在节点的 `properties` 中。数据包重载只影响新烘焙或新组装的节点。缺少该字段的旧汇总按 0 W 读取。远程驾驶期间按虚拟驾驶位所在节点的功耗参与全船结算。 [遥控失电](flight.md#远程驾驶)

## 整块燃料储箱

`blockspaceprogram:fuel_tank` 和 `blockspaceprogram:separator_tank` 在 `part_properties.json` 中的默认值为 `mass: 15`、`fuel_capacity: {"blockspaceprogram:fuel": 50}` 和 `heat_resistance: 800`，单位分别为 kg、kg 和 K。烘焙零件和直接组装的船体逐块累加燃料容量。发射时装满，飞行中只在各自的分离段内供给燃料。

方形、圆角和光滑三档外形均按方块计算容量、质量、碰撞、气动和耐热。用造船扳手可按单块、一层或整组查看容量、换形和涂装。整组操作与空手查看整组共用服务端 `[hull] maxBlocks` 上限，默认 8,192 块。跨区块时请先加载所选范围所在的区块。 [造船扳手](vab.md#造船扳手) · [燃料舱示例](part-baking.md#燃料舱示例)

## 整流罩板

`blockspaceprogram:fairing_panel` 的默认干质量为 10 kg，迎风阻力系数为 0.30，耐热温度为 800 K。空手右击显示整组质量，造船扳手的「查看」模式显示所选范围的质量。两种读数都按当前数据映射逐块累加。方形、圆角、斜面和染色是显示效果。碰撞和气动投影按整格计算。Sable 将 `#blockspaceprogram:fairings` 方块的接触摩擦设为 0，让抛离的罩瓣沿所贴段滑开。 [整流罩搭法](vab.md#直接用方块搭整流罩)

## 空腔燃料舱

在 `data/blockspaceprogram/data_maps/block/tank_wall.json` 中按方块 ID 或标签设置储箱壁的性能。方块须在 `#blockspaceprogram:tank_walls` 中。内置标签包含储箱壁和观察窗，整合包可在 `data/blockspaceprogram/tags/block/tank_walls.json` 加入其他方块。

```json
{
  "values": {
    "#blockspaceprogram:tank_walls": {
      "fuel": "blockspaceprogram:fuel",
      "capacity_per_cell": 50.0
    }
  }
}
```

`fuel` 是燃料 ID。`capacity_per_cell` 是空腔每格可储存的燃料质量，单位为 kg。沿六个面与空腔相邻的方块都须为已配置的储箱壁，且使用同一种燃料。容量等于空气格数乘以壁块中最低的每格容量。同一节点内的多个空腔按燃料 ID 累加。燃料只在各自的分离段内供应。

修改数据包并执行 `/reload` 后，新的烘焙零件和新组装的船体使用更新后的数值。整合包仍可通过 `part_properties.fuel_capacity` 给方块直接配置容量。内置炼药锅只有 50 kg 干质量和 800 K 耐热值，已烘焙零件保留原容量。 [燃料舱示例](part-baking.md#燃料舱示例)

## RCS 性能

在数据包的 `data/blockspaceprogram/data_maps/block/rcs_performance.json` 中按方块配置。数值按单个喷口计。下面是四向 RCS 推力块的内置条目。

```json
{
  "values": {
    "blockspaceprogram:rcs_quad": {
      "thrust": 350,
      "isp": 220,
      "electric_power": 0
    }
  }
}
```

`thrust` 为额定推力，单位 N。`isp` 为比冲，单位 s。两者都须大于 0。`electric_power` 为额定耗电功率，单位 W，默认 0。烘焙时将喷口位置、排气方向和性能写入 `part_data.rcs`。执行 `/reload` 后，新烘焙的零件使用更新的数值。已烘焙的零件保留原来的喷口列表。 [成品模板](engines.md#零件模板)

## 降落伞性能

`data/blockspaceprogram/data_maps/block/parachute_performance.json` 以方块为键。每个匹配的方块提供一顶伞，挂点位于该方块中心。内置条目适用于 `blockspaceprogram:parachute`。

| 字段 | 内置值 | 含义 |
| --- | ---: | --- |
| `semi_drag_area` | 20 | 半开的阻力面积，单位 m² |
| `drag_area` | 400 | 全开的阻力面积，单位 m²，至少等于半开值 |
| `min_relative_density` | 0.02 | 半开所需的最低相对大气密度 |
| `max_deploy_speed` | 250 | 允许半开的最大空速，单位 m/s |
| `full_deploy_height` | 500 | 全开所需的最大离地高度，单位 m |
| `opening_time` | 2 | 每段展开时长，单位 s。阻力面积在这段时间内线性增加 |

烘焙时，挂点和六个参数随零件写入 `part_data`。挂点随零件缩放和旋转，阻力面积沿用烘焙时的数值。 [飞行中的开伞条件](flight.md#降落伞)

## 着陆支架性能

`data/blockspaceprogram/data_maps/block/landing_leg_performance.json` 以支架方块为键。用 `#blockspaceprogram:landing_legs` 标签标记支架方块。内置标签只有 `blockspaceprogram:landing_leg`。

| 字段 | 默认值 | 含义 |
| --- | ---: | --- |
| `travel` | 1.5 | 最大行程，单位 m。烘焙规格按零件比例缩放 |
| `max_touchdown_speed` | 8 | 允许的最大接地速度，单位 m/s。按脚点沿接触法线的速度分量计算 |
| `reach` | 3.0 | 侧装完全伸出且未压缩时，铰点到脚垫底面的距离，单位 m。随零件缩放 |
| `splay` | 25 | 侧装完全展开时支柱与船体下方轴的夹角，单位 ° |
| `deploy_time` | 1.5 | 完整收起或展开所需时间，单位 s |

`splay` 可取大于等于 0°、小于 90° 的值。其他值须大于 0。底装使用 `travel` 作为伸出长度。支架的干质量为 40 kg，安装座的耐冲击速度为 10 m/s，耐热温度为 800 K，由 `part_properties` 配置。

烘焙或组装船体时，安装位置、方向和性能存入节点的 `landing_legs` 列表。成品模板也可填写该列表。每项的 `foot` 是侧装铰点或底装伸出口，`down` 是零件坐标中的下方轴，通常为 `down`。底装的 `direction` 与 `down` 相同。侧装的 `direction` 指向船外，与 `down` 垂直。`performance` 填写上表中的参数。

性能映射会同步至客户端。改值后执行 `/reload` 会刷新物品栏里的数值。新烘焙或新组装的飞船使用新值，已保存的支腿沿用制作时的数值。 [放置与调平](vab.md#着陆支架)

## 零件类型

`command_seats` 默认含 `blockspaceprogram:command_seat`。`engine_nozzles` 的内置内容为空。例如可在 `engine_nozzles.json` 写入 `{"values":["minecraft:cut_copper"]}`，让上例的切制铜块充当测试用喷管。要替换内置座椅，用优先级更高的数据包提供同名标签，写入 `"replace": true` 和所需的 `values`。

- 没有燃烧室时，`data/blockspaceprogram/tags/block/engine_nozzles.json` 中的方块可充当喷口。有汇总推力和真空比冲时，每个喷口算一台发动机，结构具备 `ENGINE` 类型。有燃烧室的零件按相连的喷管段识别发动机。
- `#blockspaceprogram:control_cores` 默认包含 `#blockspaceprogram:command_seats` 和 `blockspaceprogram:probe_core`。结构含有该标签中的座椅时具备 `COMMAND_POD` 类型，含有该标签中的非座椅方块时具备 `PROBE_CORE` 类型。两类都能作为指令节点。实际座位使用 `#blockspaceprogram:command_seats`。
- `data/blockspaceprogram/tags/block/landing_legs.json` 中的方块使结构具备着陆支架类型 `LANDING_LEG`。
- 有 `parachute_performance` 条目的方块使结构具备降落伞类型 `PARACHUTE`。同一零件可以同时具备 `ENGINE` 和 `PARACHUTE`。
- 含正容量的空腔或方块时，结构具备燃料舱类型 `FUEL_TANK`。
- 一个结构可以同时具备多种功能类型。无功能类型的结构归为 `STRUCTURAL`。

执行 `/reload` 后，新烘焙的零件使用更新后的属性和标签。已烘焙的零件保留当时的属性及发动机、RCS、降落伞和着陆支架列表。 [烘焙与拆解](part-baking.md)
