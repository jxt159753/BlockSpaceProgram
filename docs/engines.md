# 发动机

## 拼装发动机

燃烧室可以用一个熔炉、一个铁锭和一个铜锭无序合成。一个铁锭和一个铜锭可无序合成四个喷管段。

1. 放置燃烧室。它的喷口朝向放置它的玩家。从下方仰视放置，喷口就会朝下。
2. 对着燃烧室的喷口放第一段喷管。沿第一段的侧面继续摆放，可在同一平面内拼出 `2×2` 或 `3×3` 的喷管。各段会接合成一个喷口，推力方向与排气方向相反。
3. 按下表摆放燃烧室。每个燃烧室都要紧贴喷管段背面，排气方向与喷管相同。`2×2` 铺满四格，`3×3` 放在正中或铺满九格。铺满时用同一种燃烧室方块。
4. 用烘焙台烘焙整个结构，也可以把发动机搭进方块船体后用造船扳手组装。一个零件可以有多台发动机。每个合法阵列合成一台发动机，推力和满推力耗电按燃烧室个数相加，比冲按喷管段数选择。

| 圆口喷管 | 燃烧室 | 额定推力（kN） | 真空比冲（s） | 海平面比冲（s） |
| --- | --- | ---: | ---: | ---: |
| `1×1` | 1 个 | 40 | 260 | 235 |
| `2×2` | 铺满 4 个 | 160 | 330 | 200 |
| `3×3` | 正中 1 个 | 40 | 400 | 160 |
| `3×3` | 铺满 9 个 | 360 | 400 | 160 |

零件提示显示额定推力与比冲。装配台的分级卡片显示各级开始点火时的合推力方向。同一零件的发动机在同一级点火，并使用同一燃料组。在装配台和世界内组装时，喷口正前方一格内有其他零件会显示遮挡提示，放置仍会成功。检查距离随零件比例缩放。 [装配与发射](vab.md)

### 数据映射

在数据包的 `data/blockspaceprogram/data_maps/block/engine_performance.json` 里配置燃烧室。键为燃烧室的方块 ID。下面是内置配置。

```json
{
  "values": {
    "blockspaceprogram:combustion_chamber": {
      "thrust": 40000,
      "electric_power": 0,
      "tiers": [
        { "segments": 1, "vacuum_specific_impulse": 260, "sea_level_specific_impulse": 235 },
        { "segments": 4, "vacuum_specific_impulse": 330, "sea_level_specific_impulse": 200 },
        { "segments": 9, "vacuum_specific_impulse": 400, "sea_level_specific_impulse": 160 }
      ]
    }
  }
}
```

- `thrust` 是每个燃烧室提供的额定推力，单位为 N。
- `electric_power` 是每个燃烧室的满推力耗电，单位为 W，省略时为 `0.0`。
- `tiers` 按 `segments` 由小到大排列，从 `1` 开始。烘焙时取阈值不超过实际段数的最高一档。两种比冲的单位均为秒。

燃烧室和喷管段的干质量分别为 40 kg 和 10 kg，由 `part_properties` 配置。执行 `/reload` 后，新烘焙的零件使用更新后的数值。已烘焙的零件、蓝图与飞船保存烘焙时的发动机数据。 [零件属性数据包](part-properties.md)

同一平面内朝向相同、面相连的喷管段正好拼成完整的 `1×1`、`2×2` 或 `3×3`，并配好表中的燃烧室时，才会显示圆口。铺满的内置燃烧室会拼成一根铜色圆柱，下端收进圆口的喉部。数据包定义的其他燃烧室使用自己的方块模型。

圆口内径为边长减去 0.12 格。烘焙和世界内组装都按 `π × ((边长 − 0.12) ÷ 2)²` 记录 `exit_area`，三种尺寸分别约为 0.608、2.776 和 6.514 m²。尾焰从圆口中心喷出。L 形等其他形状显示方盒，出口面积每段计 1 m²，可以在任意一段背后接一个燃烧室。

与喷管方向错开或没有配对的燃烧室可作装饰。没有燃烧室的喷管组也可作装饰，外观为方盒。如果圆口背后有同向燃烧室，布局却与表中任一组合不符，喷管会显示方盒，烘焙台和造船扳手会拒绝并提示正确摆法。已有零件、蓝图和飞船继续使用保存的发动机数据，外观按新规则显示。旧式单喷口和缺少面积字段的旧零件按 1 m² 显示。

## RCS 推力器

在工作台四角各放一个铜锭，四条边的中央各放一个铁锭，正中放一个铁粒，合成一个四向 RCS 推力块。也可以从创造模式的 BlockSpaceProgram 标签页取出。

四向推力块的底座贴在点击的方块面上。装在火箭的东侧面时，四个喷口朝上、下、南、北。推力与排气方向相反。每个喷口默认额定推力为 350 N，比冲为 220 s。四向推力块的质量为 20 kg，耐热温度为 800 K。

以一个横截面为 `3×3` 的芯级为例，在质心高度的四个侧面中央各装一个四向推力块，再与芯级一起烘焙。保持喷口前方畅通，并为芯级所在分离段供油。用装配台检查船体 ±X、±Y、±Z 六个方向的纯平移推力。 [飞行控制](flight.md#rcs-平移) · [性能数据映射](part-properties.md#rcs-性能)

## 成品发动机

在工作台或合成器中，用表中的材料无序合成。创造模式下也可以从 BlockSpaceProgram 标签页取出大型发动机。每款顶面有一个覆盖整个顶面的堆叠接口，喷口朝下。

| 成品 | 尺寸（格） | 额定推力（kN） | 真空 / 海平面比冲（s） | 干质量（kg） | 单口直径（格） | 单口面积（m²） | 合成材料 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | --- |
| 小型发动机 | 1×1×1 | 12 | 320 / 250 | 25 | 0.8 | 0.503 | 高炉、铜锭 |
| 海平面发动机 | 1×2×1 | 45 | 300 / 275 | 70 | 0.85 | 0.567 | 高炉、铁锭 |
| 中型发动机 | 2×3×2 | 150 | 310 / 280 | 280 | 1.8 | 2.545 | 高炉、铁块 |
| 真空发动机 | 3×6×3 | 70 | 390 / 150 | 160 | 2.8 | 6.158 | 高炉、铜块 |
| 大型发动机 | 3×2×3 | 4 × 20 | 350 / 235 | 220 | 1.2 | 1.131 | 高炉、避雷针、铜锭 |
| 电推进发动机 | 1×1×1 | 1 | 4,000 / 100 | 60 | 0.8 | 0.503 | 铁块、铜块、红石块、紫水晶碎片各 2 件 |

电推进发动机同时消耗所在分离段的燃料和全船电量。满推力耗电 3,000 W，适合在真空中长时间点火。电推进发动机的抗冲击速度为 6 m/s。表中五款化学发动机的抗冲击速度为 8 m/s。 [电力结算](flight.md#电力)

新制作的大型发动机有四个喷口，点火时合计 80 kN。旧单喷口零件也显示四燃烧室模型，仍按存档数据从底部中心喷出一股尾焰。

制作成品时不受烘焙台尺寸上限限制。装配台的零件数上限和发射台的满油质量上限按常规检查。用成品右击烘焙台会看到拆解提示，物品会保留。

### 零件模板

把模板放在 `data/<命名空间>/part_template/<名称>.json`。下面是内置大型发动机的模板。

```json
{
  "name": {"translate": "part_template.blockspaceprogram.large_engine", "fallback": "Large Engine"},
  "size": [3, 2, 3],
  "connectors": [
    {"kind": "stack", "center": [1.5, 2, 1.5], "normal": "up", "width": 3, "height": 3}
  ],
  "engines": [
    {
      "outlet": {"position": [0.75, 0, 0.75], "face": "down"},
      "performance": {"thrust": 20000, "vacuum_specific_impulse": 350, "sea_level_specific_impulse": 235},
      "exit_area": 1.1309733552923256
    },
    {
      "outlet": {"position": [2.25, 0, 0.75], "face": "down"},
      "performance": {"thrust": 20000, "vacuum_specific_impulse": 350, "sea_level_specific_impulse": 235},
      "exit_area": 1.1309733552923256
    },
    {
      "outlet": {"position": [0.75, 0, 2.25], "face": "down"},
      "performance": {"thrust": 20000, "vacuum_specific_impulse": 350, "sea_level_specific_impulse": 235},
      "exit_area": 1.1309733552923256
    },
    {
      "outlet": {"position": [2.25, 0, 2.25], "face": "down"},
      "performance": {"thrust": 20000, "vacuum_specific_impulse": 350, "sea_level_specific_impulse": 235},
      "exit_area": 1.1309733552923256
    }
  ],
  "properties": {"mass": 220, "impact_resistance": 8},
  "display_model": "blockspaceprogram:part/large_engine"
}
```

- `name` 是物品名称的文本组件。把 `translate` 对应的文字写入资源包的语言文件，`fallback` 用于缺少对应翻译时显示。
- `size` 是未缩放的 `[x, y, z]` 尺寸，每边为 1 到 9 格。原点位于包围盒的最小角，碰撞格填满整个包围盒。
- `connectors` 是接口列表，可为空。`kind` 支持 `stack`、`separation`、`docking` 和 `surface`。`center` 是接口中心，`normal` 是所在面的外法线。`width` 和 `height` 为未缩放的整格尺寸，接口须完全落在所在面上，堆叠类接口须为正方形。
- `engines` 是发动机列表，可为空。`outlet.position` 是喷口在未缩放零件坐标中的位置，须落在 `outlet.face` 指定的面上。`face` 是排气方向，推力方向与它相反。`performance.thrust` 的单位为 N，`performance.vacuum_specific_impulse` 和 `performance.sea_level_specific_impulse` 的单位为 s。`electric_power` 是满推力耗电功率，单位为 W，省略时为 0。
- `exit_area` 是未缩放的喷口出口面积，单位为 m²，省略时为 1。尾焰出口半径为 `sqrt(exit_area / π) × 零件缩放比例`。大型发动机的每个圆口直径为 1.2 格，面积为 `π × 0.6²` m²。
- `rcs` 是独立的 RCS 列表，省略时为空。每项使用相同的 `outlet` 结构，`position` 须位于零件包围盒内或边界上。`performance` 包含 `thrust`、`isp` 和可选的 `electric_power`。
- `properties` 沿用 `part_properties` 的字段和默认值。`mass`、`fuel_capacity`、`electric_capacity`、`heat_resistance`、`impact_resistance` 和 `wheel_torque` 写入零件。`thrust`、`vacuum_specific_impulse`、`sea_level_specific_impulse` 和 `electric_power` 的零件级读数从 `engines` 汇总。飞行时从填充模板的铁块读取阻力系数。 [零件属性数据包](part-properties.md)
- `display_model` 可省略。省略时成品按填充包围盒的铁块结构渲染。

`normal` 和 `face` 接受 `down`、`up`、`north`、`south`、`west` 和 `east`。制作时选择接口尺寸配置允许的最大比例。

模型 ID `<命名空间>:part/<名称>` 指向 `assets/<命名空间>/models/part/<名称>.json`。内置钟形喷管使用 `neoforge:obj` 加载器，OBJ 坐标在 0–1 内，贴图放在 `textures/block/engine_bells/`。

使用 Blockbench 导出的原版方块模型时，把模型坐标限制在 0–16 内。渲染时各轴独立转换为 `模型坐标 × size ÷ 16`，再应用零件比例。例如模板尺寸为 `[3, 2, 3]` 时，模型坐标 `[8, 16, 8]` 对应未缩放的 `[1.5, 2, 1.5]`。

### 合成配方

把配方放在 `data/<命名空间>/recipe/<名称>.json`。`ingredients` 使用普通无序配方的材料写法，`template` 写完整的模板 ID。也可以用 `category` 和 `group` 设置配方书分类和分组。用 `/recipe give <玩家> blockspaceprogram:large_engine` 可解锁内置配方。

```json
{
  "type": "blockspaceprogram:part_template",
  "category": "equipment",
  "template": "blockspaceprogram:large_engine",
  "ingredients": [
    {"item": "minecraft:blast_furnace"},
    {"item": "minecraft:lightning_rod"},
    {"item": "minecraft:copper_ingot"}
  ]
}
```

数据包覆盖同 ID 的模板后，执行 `/reload` 即可让新合成的零件使用新数值。已制作的零件以及包含这些零件的蓝图和飞船保存原来的数值、名称组件和模型 ID。
