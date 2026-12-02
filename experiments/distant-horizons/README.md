# Distant Horizons 升空原型

联动已在 #319 移入正式版。下方的编译命令和复测步骤适用于原型提交。 [正式版联动](../../docs/sky.md#distant-horizons) · [第一轮图集与录像](evidence/issue-319) · [第二轮对照与录像](evidence/issue-319/round-2) · [原型提交](https://github.com/jxt159753/BlockSpaceProgram/tree/3b13ca9abd4567abb5bf375c6403d0ac71f8a2fd/experiments/distant-horizons)

验证行星曲率、云雾联动和远景向球面的交叉淡化。 [#298](https://github.com/jxt159753/BlockSpaceProgram/issues/298) · [PR #308](https://github.com/jxt159753/BlockSpaceProgram/pull/308)

## 编译和运行

```powershell
.\gradlew.bat build
.\gradlew.bat -PdistantHorizons build
.\gradlew.bat -PdistantHorizons runClient
.\gradlew.bat -PdistantHorizons -PdistantHorizonsFade=off runClient
```

原型构建输出 `build/libs/blockspaceprogram-0.2.0-distant-horizons.jar`。用 Gradle 启动时，把 DH 模组放进 `runs/client/mods`。用其他启动器时，安装原型 JAR 和 DH 模组。默认启用交叉淡化。用 `-Dblockspaceprogram.distantHorizons=off` 可运行同一原型 JAR 的 DH 基线。

原型客户端检测到 `distanthorizons` 后注册联动。Gradle 通过 `compileOnly` 引用 DH API 7.2.0，坐标为 `maven.modrinth:Xs0XTOVv:LTP8vW3B`，许可为 LGPL-3.0-only。运行时由 DH 3.3.3 的模组 JAR 提供 API。 [DH 3.3.3](https://modrinth.com/mod/distanthorizons/version/9w34y8ai) · [DH API 7.2.0](https://modrinth.com/mod/distanthorizonsapi/version/LTP8vW3B)

## 云雾和曲率

先在无光影的 DH 基线上一次改变一项。母星 1,000 m、卫星 1,000 m 的白色十字块随 DH 云消失。母星 3,000 m、卫星 1,000 m 的连续暗斑随 DH 雾消失。母星雾色从 1,000 m 的 RGB `153/176/215` 降到 3,000 m 的 `28/33/40`，3,975 m 为 `0/0/0`。卫星在 1,000 m 为 `0/0/0`。这些对照修正了首轮对斑块的归因。 [独立开关和三种雾处理对照](evidence/round-2/diagnosis.webp) · [诊断机位及雾色](evidence/round-2/diagnosis-cameras.csv)

| 雾处理 | 固定机位结果 |
| --- | --- |
| 真空和大气层较高处停用雾 | 卫星暗斑消失。阈值取大气层顶的 75% 时，母星 3,000 m 仍有暗斑。 |
| 按 `AscentSky.fogOffset` 把远雾的起止距离外推 | 母星 3,000 m 和卫星 1,000 m 均去掉连续暗斑。 |
| `USE_SKY_COLOR` | 母星高空雾色变为亮蓝，部分远景呈一片蓝。卫星仍返回黑色。 |

原型选择逐帧外推，按 DH 的视距把 `AscentSky.fogOffset` 换算为雾的距离比例。无大气时外推四倍 DH 视距。在有 `ship_flight` 的维度海平面以上，雾色的最大 RGB 分量低于或等于 40 时，远雾和高度雾的厚度设为 0。最大分量从 40 到 64 时，厚度由 0 线性恢复至原值。

DH 云随 `cloudOpacity` 为 0 时关闭，无大气的天体始终关闭。曲率取 `round(6,371,000 / radius)`，在 DH 可用的正曲率范围 50 到 5,000 内应用。母星和卫星分别读回 106 和 531。

飞入轨道空间时，DH 仍会绘制自己的云，在无光影的视野边缘形成黑块。只关 DH 云的对照确认了来源。轨道空间按 `DistantHorizons:Clouds` 取消这组云的绘制，离开天体时照常清除 API 覆盖。

## 交叉淡化

令 `D` 为 DH 视距（区块数乘 16），`T` 为大气层顶海拔，`R` 为天体半径。淡化结束海拔 `end = min(1.25 × D, 0.90 × T)`，无大气时用 `0.10 × R` 代替 `0.90 × T`。开始海拔 `start = 0.55 × end`。按相机海拔 `h` 计算 `t = clamp((h - start) / (end - start), 0, 1)`，球面合成不透明度为 `t² × (3 - 2t)`。

| 天体 | DH 视距 | 淡化开始 | 停绘 |
| --- | ---: | ---: | ---: |
| 母星 | 128 区块 | 1,408 m | 2,560 m |
| 母星 | 256 区块 | 1,980 m | 3,600 m |
| 卫星 | 128 或 256 区块 | 660 m | 1,200 m |

母星 1,000 m 保留云雾修正后的地貌，2,000 m 的 128 区块样本已让球面参与混合，3,975 m 两档均切到球面。结束高度留在大气层顶以下。卫星在 1,000 m 处混合，1,475 m 时停绘。JUnit 覆盖曲率、两档母星淡化区间及卫星淡化区间的起点、中点和终点。

无光影和 Iris 共用一条曲线。在逐帧合成时，球面覆盖在 DH 上，只写入原版深度没有写入的像素。随淡化推进，天空计算用的视距从 DH 与原版中的较大值过渡到原版视距。淡化完成才取消 DH 主渲染及延迟渲染事件。

## 配置读回

原型通过 `setValue()` 覆盖 `earthCurvatureRatio()` 和 `cloudRenderingEnabled()`，离开适用维度或断连时用 `clearValue()` 恢复。两项的 `getTrueValue()` 在游戏中一直为 `0` 和 `true`。飞入轨道空间时，两项的 `getApiValue()` 都恢复为 `null`。退出后 `DistantHorizons.toml` 的 `earthCurveRatio` 和 `enableCloudRendering` 仍是 0 和 true。

独立对照也读回了云、`enableDhFog()` 和雾 `color()` 的覆盖值及清除后的原值。退出后 `enableDhFog = true`、`colorMode = "USE_WORLD_FOG_COLOR"`。Iris 接管时自行临时覆盖 `enableDhFog` 为 false。首轮试验的 `renderingEnabled().setValue(false)` 会写回 `rendererMode = "DISABLED"`，本轮用渲染事件停绘。

## 卫星蓝点

卫星噪声设置使用 `default_fluid = minecraft:air`，并关闭含水层。DH 3.3.3 的 `DhRoughSurfaceGenerator` 快速生成路径在海平面下的低处用 `minecraft:water` 生成 LOD。抽查 1,000 m 俯视画面覆盖区域附近的 936 个 `DetailLevel=0` 单元。专用服和客户端的卫星 `FullData.Mapping` 在相同的 6 个位置包含 `minecraft:water`。蓝点在 DH 远景的边缘可见，停绘 DH 后消失。

本原型的覆盖发生在渲染阶段。要修复写入 LOD 的地貌，需要 DH 的快速生成遵循维度的默认流体，或从真实区块重建相关缓存。DH 的 `CHUNKS_ONLY` 是后一路径使用的生成选项，本轮保留默认的 `SURFACE_THEN_CHUNKS` 复现蓝点。 [卫星噪声设置](../../src/main/resources/data/blockspaceprogram/worldgen/noise_settings/moon.json) · [蓝点对照](evidence/round-2/moon-vanilla-down.webp)

## 固定机位

Minecraft 1.21.1、NeoForge 21.1.267、Java 21、Sable 2.0.6、DH 3.3.3。光影组用 Sodium 0.8.13、Iris 1.8.14-beta.1、Complementary Reimagined r5.5.1。专用服种子为 `346169`，客户端原版视距为 12 区块，视角 70°。原始帧为 1088×608。

用 `/gamerule doDaylightCycle false` 和 `/time set 6000` 固定游戏时间。测试工具冻结客户端用于渲染的轨道时钟。两组机位均为 `x=19.5, z=3.5`，太阳位于水平视线身后。母星为 448.000 s、偏航 −89.99659°、太阳高度 45.5814°。卫星为 1,364.000 s、偏航 −89.98327°、太阳高度 45.0229°。相机绝对高度为海拔加 63，俯视和水平机位的俯仰角分别为 90° 和 0°。

先在 256 区块预热机位附近的 LOD，再取各档截图。海拔 300 m 的 DH 俯视对照未再出现首轮的 X 形空缺。关闭 DH 云后采样 DH 的深度缓冲，两种渲染器在母星、卫星的两档视距下均有 100% 画面覆盖。每个机位连续取样三次。 [LOD 深度取样](evidence/round-2/lod-coverage.csv)

每张图记下原版游戏时间、供光影使用的时间、轨道秒数和相机位置。Iris 组供光影包使用的时间在母星为 9,738、卫星为 9,779。一次基线启动因 `dhProjection` 编译错误退回了无光影渲染。该组已重拍，并核对了成片的每个机位。无 DH 的同一列供两档比较。 [308 张对照帧的机位记录](evidence/round-2/cameras.csv)

| 维度 | 无光影 | Iris 与 Complementary |
| --- | --- | --- |
| 母星 | [俯视](evidence/round-2/overworld-vanilla-down.webp) · [水平](evidence/round-2/overworld-vanilla-horizon.webp) | [俯视](evidence/round-2/overworld-shader-down.webp) · [水平](evidence/round-2/overworld-shader-horizon.webp) |
| 卫星 | [俯视](evidence/round-2/moon-vanilla-down.webp) · [水平](evidence/round-2/moon-vanilla-horizon.webp) | [俯视](evidence/round-2/moon-shader-down.webp) · [水平](evidence/round-2/moon-shader-horizon.webp) |

Iris 原型组在低空保留远景地貌。光影包仍可在近处产生浅色云块。无 DH 的卫星 300 m 俯视帧也能看到这类云块。

## 升空录像

在同一版本的 Sable 专用服用 Wiki 的两级火箭发射。火箭由 25 个方块组成，发射质量为 1,758 kg，燃料为 800 kg。两段录像均用 256 区块视距，原版游戏时间固定为 6,000，客户端使用实时同步的服务端轨道时钟。拍摄开始时太阳高度约 45°。 [火箭搭建](../../wiki/第一次入轨.md)

逐帧查看海拔 3,600 m 附近的画面，两段都未见停绘跳变。停绘点附近 1.4 秒内，缩至 64×36 的相邻帧每通道平均绝对差最大为 1.91/255 和 2.15/255。无光影的轨道边缘云块在最终录像中消失。两次交接均保持飞船 UUID，并保留上级的 300 kg 燃料。

| 渲染方式 | 录像长度 | 交接后首次采样的质心海拔 | 录像和遥测 |
| --- | ---: | ---: | --- |
| 无光影 | 36.2 s | 6,076 m | [录像](evidence/round-2/ascent-vanilla.mp4) · [遥测](evidence/round-2/ascent-vanilla.csv) |
| Iris 与 Complementary | 36.1 s | 6,004 m | [录像](evidence/round-2/ascent-shader.mp4) · [遥测](evidence/round-2/ascent-shader.csv) |

## 构建

同步 `1640859` 后，默认构建和 `-PdistantHorizons` 构建均通过。JUnit 分别通过 311 项和 314 项测试。联动类和交叉淡化着色器随原型 JAR 打包，DH API 由运行时的 DH 提供。

## 首轮记录

单人和专用服的组装、着陆、轨道往返，Exotic Worlds 1.4.6 跨接缝标记，以及 Sable plot 的 DH 缓存记录见首轮验收。 [首轮原型与图集](https://github.com/jxt159753/BlockSpaceProgram/blob/4e52553a7084c433ec18bbe51c04837c1d0f1d11/experiments/distant-horizons/README.md)
