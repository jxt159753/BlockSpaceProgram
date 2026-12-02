# 方块储箱光滑外形原型

以下是原型的复测记录。运行原型时使用提交 `cad33b2b`。正式实现见 #361。

在构建时加上 `-PsmoothBlockTanks`，为燃料储箱和分离储箱添加 `shape=smooth`。世界中的方块沿用圆角外观。组装预览和飞船的网格根据船体节点里的储箱状态生成。储箱继续提供整格的碰撞、质量、容量、气动投影和耐热。 [设计讨论 #325](https://github.com/jxt159753/BlockSpaceProgram/issues/325)

同一层中面相连、占满正方形的光滑储箱构成一个截面。上下接触且同轴的截面连成一个外壳，半径取边长的一半。相触而不同轴的方形截面、缺角或非正方形的截面用圆角绘制。层内混用染料时，原型取西北角方块的颜色。外壳默认把锥面放在宽层。当同一个宽层两侧都需要收窄时，两段锥面在层中点相接。每层交界保留一道焊缝，两个端部用浅色窄环。

## 复测

```powershell
.\gradlew.bat build
.\gradlew.bat -PsmoothBlockTanks build
```

第二条命令生成 `build/libs/blockspaceprogram-0.2.0-smooth-block-tanks.jar`。将它装进空白测试实例的客户端和专用服。使用 Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6。光影环境加 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。移除客户端、服务端的 Sable 可复测静态飞船。

从 Gradle 启动时，将 Sable 放进 `runs/smoothBlockTanks/default/server/mods` 和 `runs/smoothBlockTanks/default/client/mods`，接受测试服 EULA 后运行下列命令。客户端和服务端用同一个 `smoothTankVisibility` 值。

```powershell
.\gradlew.bat -PsmoothBlockTanks runSmoothTankServer
.\gradlew.bat -PsmoothBlockTanks "-PsmoothTankJoin=127.0.0.1:25565" runSmoothTankClient
```

| Gradle 参数 | JVM 属性 | 用途 |
| --- | --- | --- |
| `-PsmoothTankVisibility=context` | `-Dbsp.smoothTanks.visibility=context` | 默认值。模型从区块编译的视图判断方块是否在 Sable 子层级。 |
| `-PsmoothTankVisibility=state` | `-Dbsp.smoothTanks.visibility=state` | 子层级中的有效光滑方块采用内部 `shape=hidden` 状态。 |
| `-PsmoothTankTransition=taper` | `-Dbsp.smoothTanks.transition=taper` | 默认方案 A，在宽层内部收窄。 |
| `-PsmoothTankTransition=step` | `-Dbsp.smoothTanks.transition=step` | 方案 B，在交界处画平面台阶。 |
| `-PsmoothTankTransition=midpoints` | `-Dbsp.smoothTanks.transition=midpoints` | 方案 C，从两层的中高处相连。 |
| `-PsmoothTankWorld` | `-Dbsp.smoothTanks.world=true` | 客户端从已加载区块生成世界外壳。 |

在造船扳手中选「外形」与「一层」，右击燃料储箱或分离储箱。外形按方形、圆角、光滑的顺序循环。级间遮罩和整流罩板使用方形和圆角两档。组装前可在扳手里切到「组装」模式。

在空白区域用 `/execute positioned 8 74 8 run bsp_smooth_tanks fixture column` 放置试件。命令回报座椅坐标。用造船扳手右击座椅打开预览。以该座椅坐标执行 `bsp_smooth_tanks inspect` 可读取船体节点、分离连接、起飞推重比、真空 Δv 和剖面。替换试件名可测试 `odd`、`even`、`cut`、`invalid`、`transition`、`stripes` 和 `rocket`。

可以用 `/setblock ~ ~ ~ blockspaceprogram:fuel_tank[shape=smooth,color=red]` 单独指定方块和颜色。执行 `bsp_smooth_tanks states` 读取注册状态数。`bsp_smooth_tanks columns 1` 和 `bsp_smooth_tanks columns 20` 分别放置一根及二十根 3×3×16 光滑柱。测试更新时移除一根柱中间的一块储箱，再按原样放回。

## 剖面和组装预览

剖面用 `(距壳底的高度, 半径)` 表示，单位为 m。各试件从专用服读取环数，再用飞船组装器打开预览。分离储箱试件产生 1 条分离连接，共 9 个切面。

| 试件 | 外壳与剖面 | 环数 | 截图 |
| --- | --- | ---: | --- |
| `column`，3×3×6 | `(0, 1.5) → (6, 1.5)` | 2 | [预览](evidence/preview-column.webp) |
| `odd`，5×5 → 3×3 → 1×1 | `(0, 2.5) → (1, 2.5) → (2, 1.5) → (3, 1.5) → (4, 0.5) → (6, 0.5)` | 6 | [预览](evidence/preview-odd.webp) |
| `even`，4×4 → 2×2 | `(0, 2) → (1, 2) → (2, 1) → (4, 1)` | 4 | [预览](evidence/preview-even.webp) |
| `cut`，3×3×3 两段 | 两个外壳均为 `(0, 1.5) → (3, 1.5)` | 各 2 | [预览](evidence/preview-cut.webp) |
| `invalid`，中间一层是 3×4 | 该层按圆角绘制。上下分别为 `(0, 1.5) → (3, 1.5)` 和 `(0, 1.5) → (2, 1.5)` | 各 2 | [预览](evidence/preview-invalid.webp) |

5×5 接 3×3 的试件使用同一机位。方案 A 在 1 m 高的宽层内将半径收小 1 m，坡度为 45°。方案 B 在交界面保留 1 m 宽的环形台阶。方案 C 在交界处的半径为 2 m，超出窄层侧面中心线 0.5 m。 [A 宽层锥面](evidence/transition-taper.webp) · [B 平面台阶](evidence/transition-step.webp) · [C 中高相连](evidence/transition-midpoints.webp)

三色试件从壳底向上为红、白、蓝。每色各两层，层间保留焊缝。外壳两端使用浅色环。 [三色组装预览](evidence/preview-stripes.webp)

## Sable 模型隐藏

用实际的组装确认流程生成三色飞船。两个方案各测普通客户端和 Iris 光影。每组从同一相对机位拍一张初始图，再以约 125 ms 间隔连续取 10 帧。四组飞船都下落约 10 m。采样中的外壳、焊缝和座椅持续可见，原有储箱模型保持隐藏。 [下落序列](evidence/flight-sequence.webp)

| 方案 | 子层级内的 54 格储箱 | 普通客户端 | Iris + Sodium |
| --- | --- | --- | --- |
| 区块上下文 | 保留 `smooth`。绘制模型时使用 Sable 的区块视图接口判断子层级。 | [截图](evidence/flight-context-plain.webp) | [截图](evidence/flight-context-iris.webp) |
| 隐藏状态 | 使用同一方块 ID 的 `hidden`，整格碰撞和原质量照常生效。 | [截图](evidence/flight-state-plain.webp) | [截图](evidence/flight-state-iris.webp) |

| 注册状态数 | 燃料储箱 | 分离储箱 | 级间遮罩 | 整流罩板 |
| --- | ---: | ---: | ---: | ---: |
| 加档前 | 32 | 192 | 192 | 32 |
| 区块上下文 | 48 | 288 | 192 | 32 |
| 隐藏状态 | 64 | 384 | 192 | 32 |

## 干重

在同一艘示例火箭上重读组装数据。火箭有 4 块储箱、1 台拼装发动机和 200 kg 燃料。第二次读数前用测试数据包把 `fuel_tank` 和 `separator_tank` 的 `part_properties.mass` 设为 15 kg，再执行 `/reload`。 [第一枚火箭](../../wiki/第一枚火箭.md)

| 单箱干重 | 满油总质量 | 第一级起飞推重比 | 真空 Δv |
| ---: | ---: | ---: | ---: |
| 30 kg | 436 kg | 9.3552 | 1,565.0503 m/s |
| 15 kg | 376 kg | 10.8480 | 1,935.5124 m/s |

## 启动开销

两种构建各启动 3 次，轮流采样。使用 Microsoft OpenJDK 21.0.11、Intel Core Ultra 9 275HX、RTX 5070 Laptop GPU，分辨率 1280×720。客户端装 Sable，选用普通渲染，关闭世界外壳。耗时从启动 JVM 到主菜单可见。内存取同一时刻的 Windows 进程工作集。 [六次原始采样](evidence/startup.csv)

| 构建 | 耗时中位数 | 耗时范围 | 工作集中位数 | 工作集范围 |
| --- | ---: | ---: | ---: | ---: |
| 加档前 | 35.53 s | 35.26–55.93 s | 1,120.20 MiB | 1,115.24–1,227.02 MiB |
| 区块上下文 | 37.48 s | 35.22–38.85 s | 1,158.56 MiB | 1,155.18–1,194.80 MiB |

## 世界渲染器

普通客户端使用 1280×720 分辨率、6 区块视距，关闭垂直同步。世界外壳开启和关闭时用同一机位。每次等区块稳定 3 秒，再取 240 个相邻渲染帧的间隔。重算时间包括扫描待处理区块、识别已加载的标记层、替换可见性快照和标记需重编的区段。每组做 8 次更新，交替移除和放回一块储箱。 [帧间隔原始采样](evidence/world-frame-times.csv) · [重算原始采样](evidence/world-updates.csv)

| 3×3×16 光滑柱 | 关闭世界外壳，中位数 / P95 | 开启世界外壳，中位数 / P95 | 重算中位数 | 截图 |
| --- | ---: | ---: | ---: | --- |
| 1 根 | 1.121 / 2.315 ms | 0.708 / 1.675 ms | 0.348 ms | [单柱](evidence/world-1.webp) |
| 20 根 | 0.694 / 1.862 ms | 1.099 / 2.688 ms | 6.356 ms | [20 柱](evidence/world-20.webp) |

20 柱场景的重算耗时为 4.863–7.649 ms。客户端在两个场景间传送后，缓存里的外壳数分别回到 1 和 20。删去一块储箱时所在柱分为两个外壳，放回后重新接合。

## 无 Sable 的静态飞船

专用服和客户端均只装原型。手持三色试件的蓝图右击发射台，消耗 54 块燃料储箱和 1 个指令舱座椅。发射台生成的静态飞船显示原有三色外壳、焊缝和封口。 [静态飞船截图](evidence/static.webp)

## 验证基线

剖面、渲染对照和性能采样使用以 `2c37e7f` 为基线的原型。验收期间主分支合入造船扳手，原型随后同步到 `48f6aa2`。

同步后，在 Sable 专用服用扳手以「一层」为范围连续切换。在两层 3×3 储箱中，下层 9 格按方形、圆角、光滑循环，上层 9 格保持方形。同层遮罩只采用它支持的两种外形。下层为光滑时生成一个高 1 m、半径 1.5 m 的外壳。同步后的区块上下文方案也通过了三色飞船下落复测。默认构建和原型构建均通过，原型增加 5 项剖面测试。 [单层预览](evidence/wrench-layer.webp)
