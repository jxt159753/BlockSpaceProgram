# 三维轨道地图原型

先在 Minecraft 的 `Screen` 内试验方案 A。左侧三维视图使用独立的颜色和深度缓冲。球体与轨道条带使用同一套透视投影，天体背后的轨道线保留 30% 的亮度，只把颜色复制到主缓冲。右侧的飞行计划、按钮和提示继续用 Minecraft 的 GUI 绘制。[设计决策 #274](https://github.com/jxt159753/BlockSpaceProgram/issues/274)

母星直接使用 `SurfaceMapClient` 已上传的纹理。星球使用与天空相同的地表坐标和程序化图案。原型有三个固定工况。卫星转移采用拼接圆锥。轨道和节点工况可测试拾取与拖动。负载工况显示 3 个天体、20 艘飞船和 8 个节点。原型内的编辑只影响当前示例的预测。

## 布局提案

上方切换视角。左侧在轨道线上放置节点，拖动六个手柄改变 Δv，悬停查看轨道标记。右侧给当前节点预留三个精确输入框、点火时长、分级余量和时间加速按钮。图中的读数用于示意布局。布局等待维护者在 #274 的「决定」中确认。

![轨道地图布局草图](evidence/layout.png)

## 复测

1. 使用 Minecraft 1.21.1、NeoForge 21.1.267 和 Java 21。在 `runs/orbitMap3d/server` 准备测试存档。`eula.txt` 写入 `eula=true`。本机测试设置 `server-ip=127.0.0.1`、`server-port=25674`、`online-mode=false`、`level-seed=89`、`view-distance=4` 和 `simulation-distance=4`。
2. 启动测试服。客户端加入后输入 `/bsp_orbit_map_3d` 打开原型。拖动空白处旋转，滚轮缩放，双击飞船或天体聚焦，悬停卫星查看影响球。
3. 复测光影时，将 Iris 1.8.14-beta.1 和 Sodium 0.8.13 的 NeoForge JAR 放入 `runs/orbitMap3d/iris/mods`，将 Complementary Reimagined r5.5.1 放入 `runs/orbitMap3d/iris/shaderpacks`，在 Iris 中选中并启用该光影包。
4. 添加 `-PorbitMap3dVerify` 自动测量。首次进游戏出现辅助功能引导时选择继续。客户端关闭垂直同步并限制到 40 FPS，依次测量 GUI 缩放 2、3 的拾取、卫星转移和负载。数据写到 `logs/latest.log`，截图写到 `screenshots/`，均位于对应的客户端实例目录。

```powershell
.\gradlew.bat -PorbitMap3d runOrbitMap3dServer
.\gradlew.bat -PorbitMap3d -PorbitMap3dRun=vanilla '-PorbitMap3dJoin=127.0.0.1:25674' -PorbitMap3dVerify runOrbitMap3dClient
.\gradlew.bat -PorbitMap3d -PorbitMap3dRun=iris '-PorbitMap3dJoin=127.0.0.1:25674' -PorbitMap3dVerify runOrbitMap3dClient
```

## 实测

截图和帧时间采集使用 issue 开立时的 `45a4382` 基线。两组均连接本机 Minecraft 1.21.1、NeoForge 21.1.267 专用服，测试实例未安装 Sable。客户端使用 Windows 11、Java 21.0.11、RTX 5070 Laptop GPU 和 OpenGL 4.6 Core，分辨率 1920×1080，关闭垂直同步，帧率上限 40 FPS。光影组使用 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。

### 深度、球面和线宽

- 两组均显示了母星的颜色图、昼夜明暗、大气光晕和六向手柄。同机位的 GUI 缩放 2 截图 SHA-256 一致。飞行计划、顶部按钮和原版提示正常叠加。转移截图中，穿过母星背面的琥珀色线段像素为 `#4c391f`，可见部分为 `#ffbf68`。[原版 GUI 2](evidence/vanilla-picking-2.png) · [Iris GUI 2](evidence/iris-picking-2.png) · [深度与转移](evidence/vanilla-transfer.png)
- 专用服生成 1024×512 颜色图用时 11.99 s。客户端生成 11 级 mipmap 的用时分别为 104.04 ms 和 496.45 ms，上传调用分别为 1.97 ms 和 1.88 ms。纹理按 RGBA8 和实际 mip 尺寸计算为 2,796,204 B（2.67 MiB）。地图直接使用同一纹理 ID，新增地表纹理开销为 0 B。
- 轨道线是屏幕空间四边形条带。在两个 1080p 原版截图的近水平弧段逐像素检查，GUI 缩放 2 时第 656 列的第 169、170 行着色，GUI 缩放 3 时第 560 列的第 213、214 行着色。坐标从 0 起算，两处相邻行均为背景色。[GUI 2](evidence/vanilla-picking-2.png) · [GUI 3](evidence/vanilla-picking-3.png)

### 拾取

使用实际界面的拾取函数。轨道样本来自可见线段的中点，沿法线偏移。手柄样本来自六个端点，分别沿横向和纵向偏移。容差为 6 个物理像素。容差内取 0、±2、±4、±6 px。容差外取 ±8、±10 px。轨道样本以命中轨道为准，手柄样本要求命中对应方向。容差外的误点是命中邻近的轨道、节点、标记或手柄。

| 渲染与 GUI 缩放 | 轨道命中 | 轨道容差外误点 | 手柄命中 | 手柄容差外误点 |
| --- | ---: | ---: | ---: | ---: |
| 原版 2、原版 3、Iris 2、Iris 3，各组结果相同 | 182/182 | 8/104（7.69%） | 84/84 | 8/48（16.67%） |

### 负载

3 个天体、20 艘飞船、8 个串联节点和 2,694 个条带。预热 80 帧后连续取 240 帧。整帧以相邻渲染帧的时间间隔计，地图 CPU 用时以 `Screen.render` 调用计。两组的整帧 P95 均超过 40 FPS 对应的 25 ms。[负载工况](evidence/vanilla-load.png)

| 渲染 | 整帧 P50 | 整帧 P95 | 整帧最大值 | 地图 CPU P50 | 地图 CPU P95 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 原版 | 25.93 ms | 33.16 ms | 274.46 ms | 2.55 ms | 3.50 ms |
| Iris | 25.48 ms | 30.15 ms | 175.69 ms | 2.70 ms | 3.40 ms |

### 远档卫星转移

母星停车轨道高度 9 km，卫星轨道半径 590 km。霍曼加速量为 241.8 m/s，起算后 65 s 点火。卫星相位相对正面交会偏移 −0.24 rad，使轨迹从卫星后方飞掠并返回母星。预测复用现有 `OrbitalSystem` 的拼接圆锥求解器，切换影响球的相邻段端点连续。

| 事件 | 起算后时间 |
| --- | ---: |
| 进入卫星影响球 | 3,704.70 s |
| 离开卫星影响球 | 4,670.80 s |
| 预测撞击母星 | 6,801.73 s |

琥珀色为出发段，青色为卫星影响球内的飞掠段，紫色为返回段。总览同时显示三段。卫星在图中取飞掠近点时的位置。[转移总览](evidence/vanilla-transfer.png) · [卫星飞掠局部](evidence/vanilla-flyby.png)

## 构建

```powershell
.\gradlew.bat --offline build
.\gradlew.bat --offline -PorbitMap3d build
```
