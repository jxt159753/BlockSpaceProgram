# 居中方阵燃烧室原型

原型验证圆口与燃烧室的居中拼合规则，并提供 A、B 两种外观供维护者确认。使用 `-PchamberSquares` 启用。 [Issue #340](https://github.com/jxt159753/BlockSpaceProgram/issues/340)

- 方案 A 使用铜色推力室、钢色喷注器、涡轮泵和镂空推力框架。2×2 的推力室直径为 0.564 格，配一台泵。3×3 的直径为 0.864 格，配两台对置的泵。
- 方案 B 使用一根铜色圆柱，直径为喷管边长减 0.2 格。下端以锥面接到喉部。
- 两种外观都沿用半径 0.17 格的喉部。1×1 和 3×3 中央单室沿用 `chamber.obj`。

## 截图

环境为 Windows、Java 21.0.11、Minecraft 1.21.1、NeoForge 21.1.267 和 Sable 2.0.6 专用服。光影组使用 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。

每组含四种合法组合。机位是侧面平视、斜下 45° 和正下方。Sable 飞船在一级点火后升空，飞行照片以飞船自身坐标取景。 [A / B 并排对比](evidence/compare.webp)

| 方案与渲染器 | 普通区块 | 组装预览 | 烘焙零件 | Sable 飞船 |
| --- | --- | --- | --- | --- |
| A · 原版 | [截图](evidence/a-vanilla-world.webp) | [截图](evidence/a-vanilla-preview.webp) | [截图](evidence/a-vanilla-baked.webp) | [截图](evidence/a-vanilla-sable.webp) |
| A · Iris | [截图](evidence/a-iris-world.webp) | [截图](evidence/a-iris-preview.webp) | [截图](evidence/a-iris-baked.webp) | [截图](evidence/a-iris-sable.webp) |
| B · 原版 | [截图](evidence/b-vanilla-world.webp) | [截图](evidence/b-vanilla-preview.webp) | [截图](evidence/b-vanilla-baked.webp) | [截图](evidence/b-vanilla-sable.webp) |
| B · Iris | [截图](evidence/b-iris-world.webp) | [截图](evidence/b-iris-preview.webp) | [截图](evidence/b-iris-baked.webp) | [截图](evidence/b-iris-sable.webp) |

## 拼装与区块刷新

- 单室 2×2 显示方盒。烘焙台和造船扳手均拒绝，并提示需要四个同种燃烧室。补齐四室后显示圆口，可烘焙成一台 160 kN 发动机。四段 L 形喷管仍显示方盒，单室烘焙的出口面积为 4.0 m²。 [布局和提示](evidence/validation.webp)
- 把 3×3 喷管放在 `(30,95,30)` 至 `(32,95,32)`，在其上铺满 3×3 燃烧室。移除 `(30,96,30)` 后，修复前的远端区块残留圆口分块。原型在喷管段或燃烧室更新时复用 `ClientLevelMixin` 的刷新路径，标记两格内涉及的区块段。原版和 Iris 均随拆装整组切换。模型按两格内邻接关系和喷管已有的连接位选择。
  [跨区块修复前后](evidence/cross-chunk.webp)
- 1、0.5、0.25 倍烘焙件均能显示 A、B 头部。燃烧室角部旁的实心石头仍绘制朝向燃烧室的侧面。 [三档缩放](evidence/scales.webp) · [邻面截图](evidence/static-and-legacy.webp)
- 用 #303 写入单室 2×2 烘焙件和蓝图。切换原型后完整重启无 Sable 专用服，两者仍读到 40 kN，烘焙件保持 2.775911 m² 的存档面积并显示方盒。用发射台生成了带圆口的静态飞船。 [旧烘焙件和静态飞船](evidence/static-and-legacy.webp)

`engine_performance` 为自定义方块定义燃烧室时，同种方块和朝向检查仍然生效。A、B 的分块模型应用于内置燃烧室。

## 装配台读数

四个试件分别装一块满油 `fuel_tank` 和一个指令座椅。数据取自装配台首级的真空估算。每个试件均生成一台发动机，出口在喷管正中。

| 喷管 | 燃烧室 | 发动机干质量（kg） | 推力（kN） | 真空 / 海平面比冲（s） | 出口（m²） | Δv（m/s） |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 1×1 | 1 | 50 | 40 | 260 / 235 | 0.608 | 993.0 |
| 2×2 | 2×2 | 200 | 160 | 330 / 200 | 2.776 | 579.4 |
| 3×3 | 中央 1 个 | 130 | 40 | 400 / 160 | 6.514 | 938.4 |
| 3×3 | 3×3 | 450 | 360 | 400 / 160 | 6.514 | 370.3 |

芯级用 `fuel_tank` 填满整个截面，上方放一个指令座椅。2×2×20 含 80 个储箱，装 4,000 kg 燃料。3×3×30 含 270 个储箱，装 13,500 kg 燃料。起飞推重比取分级区的满油读数。

| 芯级 | 拼装规则与燃烧室 | 满油质量（kg） | Δv（m/s） | 起飞推重比 |
| --- | --- | ---: | ---: | ---: |
| 2×2×20 | #303 单室 | 6,505 | 3,088.2 | 0.6270 |
| 2×2×20 | #340 四室 | 6,625 | 2,996.0 | 2.4627 |
| 3×3×30 | #303 / #340 中央单室 | 21,755 | 3,801.2 | 0.1875 |
| 3×3×30 | #340 九室 | 22,075 | 3,709.2 | 1.6630 |

两种完整方阵的起飞推重比都超过 1。3×3 芯级用中央单室时，原型和 #303 读数相同。 [原始读数](evidence/measurements.txt)

## 顶点数

位置顶点按裁切后每个 OBJ 的 `v` 行求和。渲染顶点取客户端烘焙头部网格的顶点数，六个朝向、原版和 Iris 的读数一致。两种方案的所有分块顶点都落在各自方格内。

| 方案 | 2×2 OBJ 位置顶点 | 2×2 渲染顶点 | 3×3 OBJ 位置顶点 | 3×3 渲染顶点 |
| --- | ---: | ---: | ---: | ---: |
| A | 482 | 1,456 | 665 | 2,136 |
| B | 88 | 240 | 233 | 768 |

## 复测

先检出原型 PR #345 合并时的提交 `0b46817b62751b16961d2419ca7cc3217310d6d3`。下列 Gradle 开关和模型生成参数适用于该提交。 [原型合并提交](https://github.com/jxt159753/BlockSpaceProgram/commit/0b46817b62751b16961d2419ca7cc3217310d6d3)

1. 在仓库根目录运行 `.\gradlew.bat --offline -PchamberSquares build`。原型构建运行 358 项测试。用 `python models/engine_bells/generate.py --chamber-squares` 重新生成网格。
2. 用 `.\gradlew.bat -PchamberSquares runServer` 和 `.\gradlew.bat -PchamberSquares -PchamberHead=A runClient` 启动原型。服务端和客户端分别使用 `runs/chamber-squares/server` 和 `runs/chamber-squares/client`。两端加入 Sable 2.0.6。第二轮客户端使用 `-PchamberHead=B`。
3. 按上表搭建四个试件，所有喷口均朝下。给每组加储箱和指令座椅，用造船扳手打开组装预览。推力和比冲取该节点的发动机数据，Δv 取首级。烘焙时单独保留发动机方块，用铜锭操作烘焙台。试飞时给发动机分级点火。
4. 用 `/fill 30 95 30 32 95 32 blockspaceprogram:nozzle_segment[facing=down]` 放置跨区块喷管，在上一层铺满同朝向燃烧室。移除并补回 `(30,96,30)` 的燃烧室，从另一侧观察是否残留分块。

维护者选定方案 B。 [正式实现 #346](https://github.com/jxt159753/BlockSpaceProgram/issues/346)
