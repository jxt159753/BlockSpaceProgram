# 火箭鼻锥原型

本目录保留 #359 的原型和验收记录。要运行下文的原型命令，请使用原型提交。当前构建已包含 #373 的鼻锥。 [原型提交](https://github.com/jxt159753/BlockSpaceProgram/tree/74f7bc821a8988c196058da834e01854feb5beac/experiments/nose-cones)

在构建时加上 `-PnoseCones`，注册 `blockspaceprogram:nose_cone` 并生成 `build/libs/blockspaceprogram-0.2.0-nose-cones.jar`。把标记方块放在船体顶层中央。组装后，外壳作为 `nose_cone` 节点保存，经刚性连接挂在下方船体节点上。标记方块保留原有状态，外壳承担全部质量。 [设计讨论 #359](https://github.com/jxt159753/BlockSpaceProgram/issues/359)

奇数截面用中心格，偶数截面可用中心四格之一，轴线经过四格交界。识别使用组装的平面切割截断同层截面。截面缺格或呈非正方形、标记偏离中心、同层有多个标记时使用 1 m 直径，并在预览提示。鼻锥内有船体方块或已放置的烘焙零件时，组装会被拒绝。预览用红框标出受阻格。

世界渲染器跟踪已加载区块的标记。识别依赖的格子或区块发生变化、服务端重载样式时，重新识别外壳。Sable 子层级内由飞船实体绘制外壳。手持造船扳手，在外形或查看模式下对准标记，会勾出中心落在旋转体内的格子。各样式使用原创的 16×16 像素贴图，沿剖面和周向平铺。底环、尖头、球头、板缝和铆钉按尺寸生成。

样式在 `data/blockspaceprogram/nose_cone_style/<样式>.json` 中配置。`length_ratio` 沿轴向调整轮廓高度，`drag_coefficient` 随样式保存。材料文件 `data/blockspaceprogram/shell_material/nose_cone.json` 的面密度默认为 5 kg/m²，耐热值默认沿用服务端设置。保存时记录两个控制环、样式、颜色和飞行参数。读档后按同一轮廓生成 48 个周向分段和 16 个纵向分段。

## 复测

```sh
./gradlew build
./gradlew -PnoseCones build
./gradlew -PnoseCones -PnoseConeRun=trial runNoseConeServer
./gradlew -PnoseCones -PnoseConeRun=trial -PnoseConeJoin=127.0.0.1:25565 runNoseConeClient
```

用 Java 21 启动。把 Sable 2.0.6 放进 `runs/noseCones/trial/server/mods` 和 `runs/noseCones/trial/client/mods`。启动专用服前配置测试存档并接受 EULA。给测试玩家指令权限。无 Sable 的复测使用另一个运行名，两个 `mods` 目录均留空。光影客户端另装 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。

| Gradle 参数 | JVM 属性 | 用途 |
| --- | --- | --- |
| `-PnoseConeDiameter=inscribed` | `bsp.noseCones.diameter=inscribed` | 默认值，直径为边长。 |
| `-PnoseConeDiameter=circumscribed` | `bsp.noseCones.diameter=circumscribed` | 直径为边长乘 √2。 |
| `-PnoseConeWorld=full` | `bsp.noseCones.world=full` | 默认值，世界绘制完整鼻锥。 |
| `-PnoseConeWorld=ghost` | `bsp.noseCones.world=ghost` | 本格内绘制小鼻锥。持扳手对准标记时用半透明网格显示完整尺寸。 |
| `-PnoseConeWorld=off` | `bsp.noseCones.world=off` | 关闭世界中的鼻锥绘制及区块跟踪，用于帧间隔对照。 |
| `-PnoseConeCollision=false` | `bsp.noseCones.collision=false` | 飞船只保留标记方块的碰撞。 |
| `-PnoseConeMetrics` | `bsp.noseCones.metrics=true` | 日志记录每组 240 个帧间隔、重算耗时和网格顶点数。 |
| `-PnoseConeSamples=60` | `bsp.noseCones.samples=60` | 调整每组帧间隔的采样数。 |

以下命令的执行坐标是试件座椅。用造船扳手的组装模式右击座椅可打开预览。站到座椅附近也可以执行 `preview`。样式和颜色用 `/setblock` 修改。

```mcfunction
/execute positioned 8 74 8 run bsp_nose_cones column 3 rounded ogive white
/execute positioned 8 74 8 run bsp_nose_cones inspect
/execute positioned 8 74 8 run bsp_nose_cones widen
/setblock 8 77 8 blockspaceprogram:nose_cone[style=cone,color=red]
```

- `fixture rectangle`、`fixture off_center` 和 `fixture multiple` 分别放置矩形、偏心和同层双标记试件。
- `fixture boosters` 放置带两根同高侧挂助推器的芯级。`fixture blocked` 在壳内放入整格方块。`fixture baked` 在壳内放入烘焙零件。
- `field 1` 和 `field 40` 放置 5×5 尖拱储箱柱。交替移除和补回一块紧贴鼻锥的储箱，可测重算。两组放在互相超出视距的位置。
- `rocket 3 <样式>` 放置 3×3 试验火箭。`rocket 1 <样式>` 放置文档示例火箭。传入 `none` 比较无鼻锥的读数。两种火箭的座椅坐标由命令返回。 [第一枚火箭](../../wiki/第一枚火箭.md)
- `blueprint` 把当前位置试件的布局写进蓝图。备齐试件使用的材料，用蓝图激活发射台，可复测无 Sable 的静态飞船。

## 专用服实测

基线为 `a111581`。使用 Minecraft 1.21.1、NeoForge 21.1.267、Java 21.0.13 和 Sable 2.0.6。按 1280×720 分辨率测试普通渲染及 Iris 1.8.14-beta.1、Sodium 0.8.13、Complementary Reimagined r5.5.1 的 Potato 预设。客户端用 Mesa llvmpipe 软件渲染。

### 截面与预览

| 截面 | 直径 / 高度 | 轴线距标记格西北角 | 方形储箱 | 圆角储箱 |
| --- | --- | --- | --- | --- |
| 1×1 | 1 / 1.5 m | X、Z 各 0.5 m | [世界](evidence/world-square-1.webp) · [预览](evidence/preview-square-1.webp) | [世界](evidence/world-rounded-1.webp) · [预览](evidence/preview-rounded-1.webp) |
| 2×2 | 2 / 3 m | X、Z 各 1 m | [世界](evidence/world-square-2.webp) · [预览](evidence/preview-square-2.webp) | [世界](evidence/world-rounded-2.webp) · [预览](evidence/preview-rounded-2.webp) |
| 3×3 | 3 / 4.5 m | X、Z 各 0.5 m | [世界](evidence/world-square-3.webp) · [预览](evidence/preview-square-3.webp) | [世界](evidence/world-rounded-3.webp) · [预览](evidence/preview-rounded-3.webp) |
| 5×5 | 5 / 7.5 m | X、Z 各 0.5 m | [世界](evidence/world-square-5.webp) · [预览](evidence/preview-square-5.webp) | [世界](evidence/world-rounded-5.webp) · [预览](evidence/preview-rounded-5.webp) |

矩形、偏心和同层双标记均使用 1 m 直径并有提示。同高的芯级和两根助推器分别得到 3、1、1 m。保持原标记，将 3×3 柱加宽到 5×5 后，世界中的尖拱由 4.5 m 增高到 7.5 m。 [矩形](evidence/preview-rectangle.webp) · [偏心](evidence/preview-off_center.webp) · [双标记](evidence/preview-multiple.webp) · [助推器](evidence/preview-boosters.webp) · [加宽前](evidence/world-widen-before.webp) · [加宽后](evidence/world-widen-after.webp) · [服务端轴线读数](evidence/fits.csv)

鼻锥内放入铁块或独立的烘焙零件时，预览分别标出 1 个受阻格。 [方块阻挡](evidence/preview-blocked.webp) · [烘焙零件阻挡](evidence/preview-baked.webp)

同机位分别观察 3×3 方形与圆角储箱。内切圆方案的尖拱直径 3.00 m，高 4.50 m。外接圆方案的直径 4.24 m，高 6.36 m，侧面中心外伸 0.62 m。 [方形内切](evidence/diameter-square-inscribed.webp) · [方形外接](evidence/diameter-square-circumscribed.webp) · [圆角内切](evidence/diameter-rounded-inscribed.webp) · [圆角外接](evidence/diameter-rounded-circumscribed.webp)

### 样式

| 样式 | D=1、3、5 m 时的顶点数 | D=1、3、5 m 的外观 | D=3 m 平视与斜上 45° |
| --- | --- | --- | --- |
| 尖拱 | 4,064 / 5,216 / 6,512 | [小](evidence/plain-ogive-1.webp) · [中](evidence/plain-ogive-3-side.webp) · [大](evidence/plain-ogive-5.webp) | [原版斜上](evidence/plain-ogive-3-angle.webp) · [Iris 平视](evidence/iris-ogive-3-side.webp) · [Iris 斜上](evidence/iris-ogive-3-angle.webp) |
| 锥形 | 4,288 / 5,152 / 6,016 | [小](evidence/plain-cone-1.webp) · [中](evidence/plain-cone-3-side.webp) · [大](evidence/plain-cone-5.webp) | [原版斜上](evidence/plain-cone-3-angle.webp) · [Iris 平视](evidence/iris-cone-3-side.webp) · [Iris 斜上](evidence/iris-cone-3-angle.webp) |
| 钝头 | 4,704 / 5,696 / 6,464 | [小](evidence/plain-blunt-1.webp) · [中](evidence/plain-blunt-3-side.webp) · [大](evidence/plain-blunt-5.webp) | [原版斜上](evidence/plain-blunt-3-angle.webp) · [Iris 平视](evidence/iris-blunt-3-side.webp) · [Iris 斜上](evidence/iris-blunt-3-angle.webp) |
| 圆顶 | 4,096 / 5,152 / 5,824 | [小](evidence/plain-dome-1.webp) · [中](evidence/plain-dome-3-side.webp) · [大](evidence/plain-dome-5.webp) | [原版斜上](evidence/plain-dome-3-angle.webp) · [Iris 平视](evidence/iris-dome-3-side.webp) · [Iris 斜上](evidence/iris-dome-3-angle.webp) |

顶点数包含贴图平铺边界和装饰拆分。三色对照均为 3 m 尖拱。 [白](evidence/paint-white.webp) · [红](evidence/paint-red.webp) · [黑](evidence/paint-black.webp)

同机位比较完整外壳和本格内的小鼻锥。两次都持查看模式的扳手对准标记。完整外壳显示格子轮廓，小鼻锥同时显示半透明的完整轮廓。 [完整鼻锥](evidence/outline-full.webp) · [小鼻锥与虚影](evidence/alternative-ghost.webp)

### 世界渲染

试件使用同一机位，视距 6 区块，关闭垂直同步。区块稳定后在普通渲染下，每组取 240 个帧间隔。重算耗时用一次移除和一次补回交替采样，单位为 ms。数值来自软件渲染环境。Iris 验证了两组世界场景与重算。

| 5×5 尖拱 | 关闭世界鼻锥，中位数 / P95 | 开启世界鼻锥，中位数 / P95 | 原版重算中位数 | Iris 重算中位数 |
| --- | ---: | ---: | ---: | ---: |
| 1 个 | 74.78 / 141.31 | 52.97 / 75.24 | 0.41 | 1.09 |
| 40 个 | 65.29 / 103.22 | 82.17 / 137.73 | 4.99 | 12.96 |

[原版单柱](evidence/plain-field-1.webp) · [原版 40 柱](evidence/plain-field-40.webp) · [Iris 单柱](evidence/iris-field-1.webp) · [Iris 40 柱](evidence/iris-field-40.webp) · [帧间隔原始数据](evidence/world-frame-times.csv) · [重算原始数据](evidence/world-updates.csv)

### 质量与气动

外壳使用 5 kg/m² 的面密度。下表的质量单位为 kg。 [质量和碰撞格原始读数](evidence/mass.csv)

| 样式 | D=1 m | D=3 m | D=5 m |
| --- | ---: | ---: | ---: |
| 尖拱 | 16.71 | 150.41 | 417.79 |
| 锥形 | 9.23 | 83.07 | 230.75 |
| 钝头 | 8.51 | 76.56 | 212.66 |
| 圆顶 | 8.91 | 80.18 | 222.72 |

火箭满油、竖直摆放。两种试验火箭使用同一段服务端操作。第一刻请求点火并把节流阀设到 100%，第 60 刻关闭主发动机。逐刻记录质心高度，直到竖直速度转为负值。3×3 火箭的座椅在中轴上。海平面阻力按密度 1.225 kg/m³、空速 200 m/s 和服务端六向投影计算。 [发射原始读数](evidence/launch.csv)

| 样式 | 示例火箭最高升高 | 示例火箭阻力 | 3×3 火箭最高升高 | 3×3 火箭阻力 |
| --- | ---: | ---: | ---: | ---: |
| 无鼻锥 | 135.44 m | 24.50 kN | 1,230.84 m | 220.50 kN |
| 尖拱 | 135.35 m | 11.64 kN | 2,167.91 m | 100.45 kN |
| 锥形 | 135.90 m | 13.48 kN | 1,967.20 m | 117.60 kN |
| 钝头 | 135.75 m | 15.31 kN | 1,779.59 m | 134.75 kN |
| 圆顶 | 135.45 m | 17.15 kN | 1,624.44 m | 151.90 kN |

### 子层级、碰撞与加热

普通渲染用组装预览的确认按钮生成红色尖拱飞船。原地标记方块被消耗。相隔 10 个模拟刻的两张图中，Sable 飞船各显示一只鼻锥。Iris 试件下落约 1.97 m，两张图中的外壳完整。Iris 图后方另有一只未组装的地面试件。 [组装预览](evidence/preview-flight-confirm.webp) · [原版](evidence/flight-plain.webp) · [原版后续帧](evidence/flight-plain-later.webp) · [Iris](evidence/flight-iris.webp) · [Iris 后续帧](evidence/flight-iris-later.webp)

带 5 m 尖拱的飞船在平地侧倒后，截图中鼻锥保持在地面上方。该外壳内共有 87 个整格中心，其中 1 格由标记方块提供碰撞。方案 A 增加 86 个碰撞格。方案 B 增加 0 格。 [侧倒截图](evidence/collision-side.webp) · [碰撞方案读数](evidence/collision.csv)

将面朝地面的 5 m 尖拱以 450 m/s 送入大气。数据包将鼻锥材料的耐热值降到 293.3 K。首个模拟刻后，鼻锥达到 462.64 K 并损坏，外壳从画面消失。船体迎风面积从 5.25 m² 增至 25.00 m²，船体温度从 293.15 K 升到 345.15 K。 [损坏前](evidence/reentry-before.webp) · [损坏后](evidence/reentry-after.webp) · [逐刻读数](evidence/reentry.csv)

### 存档和静态飞船

红色钝头鼻锥随 Sable 飞船保存。完全停止并重启专用服后，读取原有飞船，外壳仍记录 `style=blunt` 和 `color=red`。

红色圆顶飞船着陆并静止后，执行拆回。落地船体原位置恢复 `nose_cone[style=dome,color=red]`。重新读取组装布局时，生成直径 3 m、高 1.8 m 的鼻锥。 [拆回前](evidence/disassembly-before.webp) · [拆回后](evidence/disassembly-restored.webp)

客户端和专用服均未安装 Sable。发射台消耗 18 块储箱、1 个座椅和 1 个鼻锥标记，生成静态飞船，显示 3 m 的红色钝头鼻锥。 [静态飞船](evidence/static-without-sable.webp)
