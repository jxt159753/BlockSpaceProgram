# 平面分离器与级间遮罩原型

原型验证 #230 的整片接触面切割和级间遮罩归属。#243 将功能并入正式构建。下面的原型复测命令在 `e2191c8` 使用。 [原型提交](https://github.com/jxt159753/BlockSpaceProgram/tree/e2191c8a2de4431c9eacb6e1038ab3cffc2ae73d/experiments/plane-separation)

## 切割与归属

- 标示面沿同一平面向四个方向扩散。每个经过的面两侧都须有结构方块。空气格和对角接触会截断扩散。
- 遮罩记录放置时所贴的面。面相连的遮罩保持在一起，和贴住的结构形成刚性连接。遮罩接触另一段时，只有两段之间已有分离连接，接触面才并入该连接。整圈遮罩没有接入任何分离连接时，额外触碰船体会在预览中以橙色提示。
- `HullAssembly.split` 保持原有输入和输出。组装预览直接画出最终写入 `ShipDesign.Link` 的 `CutFace`。蓝图和飞船读档按保存的方块位置和节点归属校验这些面。
- 储箱默认干质量 30 kg，装 50 kg 燃料。遮罩质量 10 kg。捕获船体时按节点重算储箱连接状态，把分离后的封口一起存入快照。

## 构建与复测

```powershell
.\gradlew.bat build
.\gradlew.bat -PplaneSeparation build planeSeparationBenchmark
```

把带开关构建出的 JAR 放入 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 的测试客户端和专用服。在空旷区域使用 `execute positioned <x> 80 <z> run bsp_plane_separation <样例>`。指令座椅在 `(x, 80 + 表中高度, z)`。手持飞船组装工具右击座椅打开预览。

| 样例 | 座椅高度 | 专用服组装预览 |
| --- | ---: | --- |
| `plane` | 2 | 2 节点，25 个切面。 [截图](evidence/preview-plane.png) |
| `moat` | 2 | 1 节点，外圈的接触绕过了空气环内侧的切面，报告旁路。 [截图](evidence/preview-moat.png) |
| `bay` | 7 | 2 节点，17 个切面，24 块遮罩随下一级。 [截图](evidence/preview-bay.png) |
| `bypass` | 7 | 1 节点，喷管直接压在储箱上，报告旁路。 [截图](evidence/preview-bypass.png) |
| `booster` | 4 | 2 节点，竖直面上有 12 个切面。 [截图](evidence/preview-booster.png) |
| `crossing` | 4 | 4 节点，4 条连接，共 27 个切面，助推器在同一高度被切开。 [截图](evidence/preview-crossing.png) |
| `legacy` | 2 | 2 节点，25 个切面。JUnit 对照确认节点、连接和有序 `CutFace` 与基线相等。 [截图](evidence/preview-legacy.png) |
| `caps` | 4 | 2 节点，15 个切面，分级后两端各封住 15 格。 [截图](evidence/preview-caps.png) |

`bay` 的下级有 4 个燃烧室，上级有 1 个。可用发射台方块在底端下方支撑样例。组装后起飞，执行一次分级。`caps` 可在空中组装后立即执行一次分级。

## 飞行与读档

- `bay` 起飞时下级推力为 24,000 N。分级前垂直速度为 3.388 m/s。分级后下级保留 24 块遮罩，上级保留 0 块遮罩。上级推力为 6,000 N，燃料从 450.000 kg 降至 447.145 kg，截图中可见喷流。
- `legacy` 组装后用空白蓝图右击座椅保存。完全停止并重启 Sable 专用服后，飞船 UUID 一致，飞船和蓝图均保留同一条连接的 25 个切面。JUnit 对照验证 `ShipDesign.CODEC` 和 `FLIGHT_CODEC` 都读取存下来的列表。
- `caps` 分级后，上段底面和下段顶面各显示 15 块封口。 [分级后双侧封口](evidence/caps-both.png)
- 不装 Sable 的同版本专用服能加载原型和放置样例。用组装工具右击座椅时显示现有的 Sable 依赖提示。

| 分级前 | 分级后 |
| --- | --- |
| ![上级喷口在遮罩中](evidence/flight-before.png) | ![上级喷口露出并点火](evidence/flight-after.png) |

## 圆角轮廓

`profiles` 并排生成 2×2、3×3、5×5 三座样例，另加一个去掉上方储箱的 2×2 遮罩，可从上方看内壁。原型用 `shape` 和 `color` 状态记录外形和染色。遮罩贴到储箱时沿用其外轮廓，内壁向内缩进 1/16 格。遮罩和参考储箱调用同一个 OBJ 轮廓生成器，位于 [`models/generate.py`](models/generate.py)。参考储箱用于对齐 #229 的提案参数。生成资源已随原型保存，只有编辑模型后重新生成资源时才需要 Python 和 Pillow。

截图里的 2×2、3×3、5×5 外轮廓连续。开口样例能看到一圈深色内壁，观感待维护者确认。 [外轮廓](evidence/profiles.png) · [内壁](evidence/profiles-interior.png)

烘焙样件的 0.25、0.5、1 倍缩放保留了储箱端盖和遮罩轮廓。 [三档缩放](evidence/three-scales.png)

Iris 1.8.14-beta.1、Sodium 0.8.13 和 BSL 10.1.3 下，三个截面的相邻面没有漏出背景，外壁和阴影连续。 [光影对比](evidence/profiles-iris.png)

两端封口的圆角储箱角块有 120 个烘焙顶点，同轮廓遮罩有 64 个。1×1 圆柱轮廓分别有 320 和 256 个顶点，含 NeoForge 将三角形扩成四边形时重复的顶点。原型的碰撞仍按整格计算。

## 划分用时

Windows、Intel Core Ultra 9 275HX、Microsoft OpenJDK 21.0.11。输入为 16×32×16 的实心船体，共 8,192 块，10 个朝上的分离器各在不同高度。预热 300 次，交替采样 500 次。旧版合为 1 个节点，原型划出 11 个节点。基线为 `d367363`。

| 规则 | 中位数 |
| --- | ---: |
| 原有单面切割 | 2.598 ms |
| 平面扩散 | 4.553 ms |
| 原型与基线比值 | 1.75 倍 |

默认构建和带原型的构建均通过，原型构建共运行 213 项 JUnit 测试。游戏实测使用 `789cd77` 基线上的原型，构建和性能复测在合入 `d367363` 后完成。
