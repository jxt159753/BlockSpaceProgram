# 无大气天体升空画面对照

基线为 `main` 的 `be20013`。两版均使用 Minecraft 1.21.1、NeoForge 21.1.267、Java 21 和 Sable 2.0.6 专用服，种子为 `346169`。客户端原版视距为 12 区块，视角为 70°，原图为 1088×608。光影组使用 Iris 1.8.14-beta.1、Sodium 0.8.13 和默认设置的 Complementary Reimagined r5.5.1。DH 组使用 Distant Horizons 3.3.3，远景视距为 256 区块。两版 DH 客户端加载同一份专用服预生成的卫星远景缓存。 [Issue #364](https://github.com/jxt159753/BlockSpaceProgram/issues/364)

## 固定机位

相机位于 `x=19.5, z=3.5`。原版时间固定在 6,000。卫星轨道时钟固定在 1,364.000 s，太阳高度约 45°，偏航 −89.98327°。母星轨道时钟固定在 448.000 s，偏航 −89.99659°。发射台顶部为 Y=70，第一组相机位于 Y=72。 [#319 的机位](https://github.com/jxt159753/BlockSpaceProgram/tree/fcd046e638a3ffe887153b0f4f64cf423c19764e/experiments/distant-horizons/evidence/issue-319)

| 场景 | 海拔与俯仰 | 对照 |
| --- | --- | --- |
| 卫星，无光影和 DH | 发射台上方 2 m，以及海拔 50、100、150、300、500 m | [0°](moon-vanilla-0.webp) · [25°](moon-vanilla-25.webp) · [60°](moon-vanilla-60.webp) |
| 卫星，Iris | 100、150、300 m，25° | [光影对照](moon-iris.webp) |
| 卫星，DH 256 区块 | 100、150、300 m，25° | [DH 对照](moon-dh256.webp) |
| 母星，无光影和 DH | 150、300 m，25° | [母星对照](overworld-vanilla.webp) |

对原始帧采用亮度 `0.2126 R + 0.7152 G + 0.0722 B`。采样区域为没有原版深度且视线落在球面地平线以下的像素。分母为零时，占比留空。母星对照通过两张图的深度缓冲识别共同的天空区域。 [固定机位、亮度和像素计数](fixed-views.csv) · [母星 RGB 对照](overworld-pixels.csv)

无光影和 DH 的修复版 18 张截图中，采样区域内亮度低于 12 的像素数均为 0。发射台俯仰 60° 和海拔 50 m 俯仰 60° 的视野由地形覆盖，采样区域为空。海拔 100 m、俯仰 25° 的基线为 184,223 / 185,119，修复后为 0 / 185,119。

Iris 和 DH 各三个修复后机位的暗像素数也均为 0。配有相同远景缓存的两版 DH 客户端都显示了远景地形。

母星 150 m 和 300 m 的共同天空区域逐像素一致。两张整帧分别有 3,095 和 112 个像素存在色差，均位于两版都绘制了地形的区域。

## 升空录像

从发射台启动 Sable 飞船，保持飞行直到轨道交接。录像共 185 帧，采集约 13.8 s。第 11.7 s 进入 `blockspaceprogram:orbital_space`，交接首帧的轨道时钟为 1,362.710 s。交接后仍能读取飞船的动力和剩余燃料。轨道交接前的 149 帧使用独立的 GPU 地平线遮罩和原版深度取样，共检查 42,510,288 个像素，亮度低于 12 的像素数始终为 0。地平线以上仍可见星空。 [升空录像](moon-ascent.mp4) · [逐帧计数及相机轨迹](ascent-frames.csv)

## 构建

`./gradlew build` 和 374 项 JUnit 测试均通过。 [GitHub CI](https://github.com/jxt159753/BlockSpaceProgram/actions/runs/46834816840)
