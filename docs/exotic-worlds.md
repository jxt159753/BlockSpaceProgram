# 母星东西环绕

在 Minecraft 1.21.1、NeoForge 21.1.267 上安装 Exotic Worlds `1.4.6+mc1.21.1`。专用服及所有客户端使用同一版本。驾驶飞船需要 Sable 2.0.6。已有存档不能转换成环绕世界。 [Exotic Worlds 1.4.6 下载](https://modrinth.com/mod/exotic-worlds/version/J0AlHSdN) · [飞船驾驶](flight.md)

## 新建存档

单人游戏在「世界」页选择「BlockSpaceProgram 母星」后，还要检查 Exotic Worlds 的「世界形状」。在 1.4.6 中，形状选「普通」会创建不环绕的世界。要分别指定各维度的形状，选「自定义」，按下表配置以 0 为中心、仅 X 轴环绕的圆柱面。星系设置只调整天体和轨道，不切换世界形状。

专用服在首次启动前编辑 `server.properties`。已有其他存档的服务器也可以换一个新的 `level-name`。

```properties
level-type=blockspaceprogram\:planet
```

| 维度 | X 轴区块范围 | 周长 |
| --- | --- | --- |
| 母星 `minecraft:overworld` | `[−11784, 11784)` | 23,568 区块，377,088 格 |
| 下界 `minecraft:the_nether` | `[−1473, 1473)` | 2,946 区块，47,136 格 |
| 末地 `minecraft:the_end` | `[−256, 256)` | 512 区块，8,192 格 |
| 卫星 `blockspaceprogram:moon` | `[−2356, 2356)` | 4,712 区块，75,392 格 |
| 轨道空间 `blockspaceprogram:orbital_space` | 不环绕 | — |

在启动日志中查找 `Exotic Worlds geometry for minecraft:overworld` 和 `Exotic Worlds geometry for blockspaceprogram:moon`。包含 `BlockSpaceProgram seam handling enabled` 表示该天体的接缝处理已启用。

## 飞行与轨道地图

母星的接缝位于 `x = ±188544`。飞控终端与 `/bsp_ship position` 使用 `[−188544, 188544)` 内的坐标。轨道地图和网页预览使用对应的球面经度。母星和卫星的对接距离按最近的坐标副本计算。

本模组在天体的 X 轴为以 `0` 为中心且周长匹配的圆柱时启用接缝处理。沿 Z 轴环绕不受支持。天体的形状不匹配时，启动日志会记录实际范围，飞船的坐标比较沿用默认规则。

母星默认宽 377,088 格。安装 Exotic Worlds 后，在[星系设置](orbit.md#单人游戏的星系设置)中修改半径会保留原有宽度，环绕接缝位置不变。未安装时，修改半径会按新周长取整到最接近的 16 格。

母星预设令轨道空间保持非环绕。用 Exotic Worlds 的自定义世界形状建档时，请为 `blockspaceprogram:orbital_space` 选择不环绕。其他数据包维度默认按其坐标比例继承母星的环绕形状。候选维度池原型使用比例为 1 的维度，会得到母星的 X 轴范围。候选维度没有对应的天体，轨道计算仍使用母星和卫星各自的周长。 [候选维度池原型](../experiments/candidate-dimensions/README.md)
