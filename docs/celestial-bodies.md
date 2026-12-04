# 天体数据包

文件 `data/<命名空间>/celestial_body/<路径>.json` 定义 ID 为 `<命名空间>:<路径>` 的天体。模组自带 `minecraft:overworld` 和 `blockspaceprogram:moon` 两份定义。数据包可以用同 ID 的文件覆盖它们。大气、地表外观和飞行交接高度在对应维度的 `ship_flight` 文件中定义。 [轨道数据](orbit.md) · [天体外观](sky.md)

## 字段

| 字段 | 含义 |
| --- | --- |
| `parent` | 父天体 ID。根天体省略此项。 |
| `radius` | 天体半径，单位为米，须为有限正数。 |
| `gravitational_parameter` | 引力参数 μ，单位为 m³/s²，须为有限正数。 |
| `dimension` | 可选的维度 ID，默认使用天体 ID。缺少对应维度时，开服日志会提示，天体仍参与轨道计算并显示在轨道地图上。 |
| `rotation` | 写 `{"period_seconds": 1200}` 指定相对惯性系的自转周期，单位为秒。绕父天体运动的天体也可写 `{"tidally_locked": true}`，使零度经线朝向父天体。两种写法选其一。 |
| `world_width` | 可选的正整数，表示维度东西方向的方块数。默认将周长 2πr 四舍五入到最近的 16 格。母星指定为 377,088 格。 |
| `orbit.semi_major_axis` | 有父天体时必填。用 `near`、`medium`、`far` 为三个档位各指定一个 `[最小值, 最大值]`，单位为米。端点须为有限正数，且最小值可等于最大值。根天体省略 `orbit`。 |

## 校验与存档

服务端在打开存档时读取天体文件。系统须有且只有一个根天体，父天体必须存在，父子关系不能成环。每个维度 ID 对应一个天体。卫星的影响球半径须大于卫星半径，整颗影响球须位于父天体地表之外，且落在父天体的影响球内。

服务端按先父后子的顺序给缺少轨道的天体抽样，使用存档中的种子、`orbit_spacing` 和 `orbit_shape`。每颗天体的抽样由种子和天体 ID 决定。原有的卫星沿用旧版抽样序列。定义无法读取或校验失败时，日志记录错误，系统退回模组自带的两颗天体。

轨道根数保存在 `data/blockspaceprogram_orbits.dat` 的 `star_system.orbits` 中，按天体 ID 索引。旧存档按原有种子、档位和形状重新生成卫星轨道。删除数据包后，下一次启动会在日志中记录并丢弃已经不存在的天体轨道和以它为中心的在轨飞船。天体改动须重启服务器，`/reload` 继续使用本次启动时的天体表。

## 新增一颗卫星

1. 在数据包中创建 `data/example/celestial_body/outer_moon.json`。下列定义添加 `example:outer_moon`，围绕母星运行，三个档位的轨道均在默认卫星外侧。

   ```json
   {
     "parent": "minecraft:overworld",
     "radius": 1000,
     "gravitational_parameter": 3528000,
     "rotation": {"tidally_locked": true},
     "orbit": {
       "semi_major_axis": {
         "near": [850000, 900000],
         "medium": [900000, 950000],
         "far": [950000, 1000000]
       }
     }
   }
   ```

2. 启用数据包并重启服务器。登录后，轨道地图会显示母星和两颗卫星。
3. 如果要为新天体提供地表，定义 `example:outer_moon` 维度，或用 `dimension` 指定一个维度。该维度的近地飞行参数和外观由同 ID 的 `ship_flight` 文件提供。 [飞行参数](flight.md)
