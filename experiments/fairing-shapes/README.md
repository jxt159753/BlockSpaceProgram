# 整流罩流线外形原型

本原型随 #505 归档。复测请使用提交 `e1f01bdf1c7b3b17d27b6444d7725143049749dc`。

对比 0.3.0 的底座罩和圆角整流罩板，以及贴合底座、平滑放大段、四种罩头和光滑罩板。基线为 8f577d0。 [设计决策 #395](https://github.com/jxt159753/BlockSpaceProgram/issues/395)

截图为 1920×1080 离屏网格图。全部试件使用白色光滑储箱，以 44 px/m 的比例从同一方位角拍摄。两个机位的仰角分别为 0° 和 30°。左侧是组装状态，右侧隐藏近侧半罩以显示载荷。基线底座罩来自现行 `EnvelopeFairings`，基线罩板来自现行方块模型的烘焙网格。 [底座罩](../../src/main/java/io/github/jxt159753/blockspaceprogram/assembly/EnvelopeFairings.java) · [罩板模型](../../src/main/java/io/github/jxt159753/blockspaceprogram/client/FairingPanelModel.java)

## 1. 底座贴合

三个试件都在直径 3 m 的储箱柱顶面放置一个底座。载荷为正对轴线的 1×1、2×2 和 3×3 方块柱，高 3 m。基线底座半径取方块层的角点，均为 2.121 m，比储箱多 0.621 m。2×2 载荷的包络半径约 1.664 m，基线半径由底座决定。3×3 载荷触发放大段，载荷底面与底座顶面齐平，放大段退化成水平肩部。

建议采用 A。同轴的光滑层和实心正方形取层宽的一半，偏心或不完整的截面取角点。试件的底座单独高出储箱一格，用 1 m 高的同径裙边覆盖底座的高度，使外壳一直贴到储箱顶面。

## 2. 放大段与净空

放大段使用三次曲线，端点斜率为 0。以半径差 `Δr` 计算，过渡高度为 `1.5 × Δr / tan(20°)`，曲线的最大斜度为 20°。剖面用 12 个区间绘制。罩壁半径按 48 边形的实际面计算，给载荷角点留出 0.25 m。过渡末端与罩头起点各留出轴向净空，以涵盖邻近的斜面。

试件在放大段上方留 0.25 m，再把载荷底面向上对齐到 0.25 m 的装配网格。图中灰色的 1×1 柱表示这段支撑空间。载荷抬升量从底座顶面量起。以下对照沿用四分之一椭圆罩头，以观察第 1、2 项的影响。

| 载荷 | 基线底座 / 最大半径 | 原型底座 / 最大半径 | 原型放大段高度 | 载荷抬升量 | 原型净空下界 | 基线截图 | 原型截图 |
| --- | ---: | ---: | ---: | ---: | ---: | --- | --- |
| 1×1 | 2.121 / 2.121 m | 1.500 / 1.500 m | 0 m | 0 m | 0.791 m | [侧视](evidence/base-before-1-side.png) · [30°](evidence/base-before-1-above.png) | [侧视](evidence/base-fit-1-side.png) · [30°](evidence/base-fit-1-above.png) |
| 2×2 | 2.121 / 2.121 m | 1.500 / 1.665 m | 0.679 m | 1.000 m | 0.250 m | [侧视](evidence/base-before-2-side.png) · [30°](evidence/base-before-2-above.png) | [侧视](evidence/base-fit-2-side.png) · [30°](evidence/base-fit-2-above.png) |
| 3×3 | 2.121 / 2.371 m | 1.500 / 2.372 m | 3.593 m | 4.000 m | 0.250 m | [侧视](evidence/base-before-3-side.png) · [30°](evidence/base-before-3-above.png) | [侧视](evidence/base-fit-3-side.png) · [30°](evidence/base-fit-3-above.png) |

净空取每个罩壳四边形与载荷包围盒在坐标轴及该面法向上的分离距离下界。带支撑柱的试件也校验了支撑柱。基线 3×3 的载荷底角与罩壳内缘共用一个点，实测净空为 0 m。其余基线试件和全部候选试件的下界至少为 0.25 m。 [逐场景净空](evidence/measurements.csv)

建议采用 A，并在装配预览中显示宽载荷需要的过渡高度。2×2 和 3×3 试件分别需要 1 m 和 4 m 的载荷支撑空间。当前位置缺少这段空间时，提示玩家调整布局。

## 3. 罩头

四种罩头复用现行 `NoseConeProfile` 及数据包中的 `length_ratio` 和 `drag_coefficient`，共用 3×3 载荷、放大段和圆柱段。罩头高度为长径比乘以罩的直径。六向投影沿用飞船的 0.25 m 网格和遮挡规则。表内面积和有效阻力系数为全船值，罩壳阻力系数直接取样式。 [样式配置](../../src/main/resources/data/blockspaceprogram/nose_cone_style) · [六向原始投影](evidence/projections.csv)

| 罩头 | 罩头高度 | 罩壳阻力系数 | ±X、±Z 面积 | ±Y 面积 | ±X、±Z 有效阻力系数 | +Y / −Y 有效阻力系数 | 截图 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 尖拱 | 7.116 m | 0.30 | 68.125 m² | 17.250 m² | 0.423 | 0.300 / 0.665 | [侧视](evidence/nose-ogive-side.png) · [30°](evidence/nose-ogive-above.png) |
| 锥形 | 4.744 m | 0.40 | 57.250 m² | 17.250 m² | 0.526 | 0.400 / 0.713 | [侧视](evidence/nose-cone-side.png) · [30°](evidence/nose-cone-above.png) |
| 钝头 | 3.466 m | 0.50 | 55.875 m² | 17.250 m² | 0.607 | 0.500 / 0.761 | [侧视](evidence/nose-blunt-side.png) · [30°](evidence/nose-blunt-above.png) |
| 圆顶 | 2.846 m | 0.60 | 55.625 m² | 17.250 m² | 0.686 | 0.600 / 0.809 | [侧视](evidence/nose-dome-side.png) · [30°](evidence/nose-dome-above.png) |

建议采用 A，默认尖拱。让造船扳手的「外形」模式循环样式，并在零件图保存样式、尺寸和阻力系数。原型将这些输入做了 JSON 往返，重新生成的剖面完全一致。游戏内扳手和蓝图待正式接入后复测。

## 4. 光滑罩板

3×3 试件用 0.5 m 宽的载荷，5×5 用 2 m 宽的载荷。圆角基线按手搭规则封住顶层，承接层铺实并用一格收尖。光滑原型将同轴、相邻的实心或空心正方形识别为一段回转面。5×5 的宽层向 3×3 收锥。两种试件以完整的 3×3 顶层给尖拱定尺寸。载荷所在各层仅生成外壁。 [手搭规则](https://github.com/jxt159753/BlockSpaceProgram/blob/e1f01bdf1c7b3b17d27b6444d7725143049749dc/docs/vab.md#直接用方块搭整流罩)

| 罩板 | 基线 | 光滑罩与鼻锥 | 两瓣分开 |
| --- | --- | --- | --- |
| 3×3 | [侧视](evidence/panel-before-3-side.png) · [30°](evidence/panel-before-3-above.png) | [侧视](evidence/panel-smooth-3-side.png) · [30°](evidence/panel-smooth-3-above.png) | [侧视](evidence/panel-smooth-3-ejected-side.png) · [30°](evidence/panel-smooth-3-ejected-above.png) |
| 5×5 | [侧视](evidence/panel-before-5-side.png) · [30°](evidence/panel-before-5-above.png) | [侧视](evidence/panel-smooth-5-side.png) · [30°](evidence/panel-smooth-5-above.png) | [侧视](evidence/panel-smooth-5-ejected-side.png) · [30°](evidence/panel-smooth-5-ejected-above.png) |

分瓣使用 #247 的分组与抛离方向。截图中每瓣沿该方向平移 2 m，平移前后的局部顶点和法线逐一一致。3×3 每瓣有 1,632 个顶点，5×5 每瓣有 1,824 个。平移后净空下界分别为 1.647 m 和 1.203 m。两种尺寸也验证了切换接缝后改为沿东西方向分开。Sable 飞行中的抛离待复测。 [分瓣读数](evidence/separation.csv)

建议采用 A。先按完整截面生成外壁和罩头，再沿同一条接缝交给两瓣，这样抛离后仍能使用各自组装时的网格。

## 顶点数与组装耗时

顶点数为两瓣四边形网格的顶点总和，含三角四边形的重复顶点。计数涵盖罩壳和罩头。生产渲染器的纹理分条和双面提交会另外增加顶点。计时包括固定试件的船体捕获、整流罩分组或包络拟合和剖面生成。方块收集、六向投影、网格烘焙和画面绘制在计时区间之外。

在 Debian 13、Intel Xeon Platinum 8573C、Eclipse Temurin Java 21.0.13 和 NeoForge 21.1.267 的 Minecraft 1.21.1 类路径中运行。每个场景先做 150 次预热，再交错测量 11 组，每组 30 次。CSV 包含每组均值的中位数和第 90 百分位。 [逐场景原始读数](evidence/measurements.csv)

| 对照场景 | 顶点数（基线 → 原型） | 单次组装中位数（基线 → 原型） |
| --- | ---: | ---: |
| 1×1 载荷 | 3,264 → 3,456 | 0.261 → 0.212 ms |
| 2×2 载荷 | 3,264 → 5,760 | 0.168 → 0.091 ms |
| 3×3 载荷 | 3,456 → 5,760 | 0.116 → 0.086 ms |
| 3×3 载荷，四种罩头 | 3,456 → 5,760 | 0.116 → 0.091–0.139 ms |
| 3×3 罩板 | 1,348 → 3,264 | 0.293 → 0.317 ms |
| 5×5 罩板 | 2,100 → 3,648 | 1.416 → 1.963 ms |

## 复测

用 Java 21 在仓库根目录运行。

~~~sh
./gradlew build
./gradlew -PfairingShapes test --tests '*FairingShapeProfileTest'
./gradlew -PfairingShapes runFairingShapes
~~~

截图和 CSV 输出至 `build/fairing-shapes/`。探针会检查全部试件的净空，核对基线 3×3 的已知接触点，并验证两瓣位移前后的局部网格。建议供维护者拍板。
