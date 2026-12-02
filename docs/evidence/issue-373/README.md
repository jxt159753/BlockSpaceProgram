# 火箭鼻锥验收

Minecraft 1.21.1，NeoForge 21.1.267，Java 21.0.13。除无 Sable 的发射台复测外，专用服和客户端均装 Sable 2.0.6。光影使用 Iris 1.8.14-beta.1、Sodium 0.8.13、Complementary Reimagined r5.5.1 的 Potato 预设。白天截图的太阳位于相机一侧。

## 截面

| 储箱外形 | 直径／高度 | 世界 | 组装预览 |
| --- | --- | --- | --- |
| 方形 | 1／1.5 m | [截图](plain/world-square-1.webp) | [截图](plain/preview-square-1.webp) |
| 方形 | 2／3 m | [截图](plain/world-square-2.webp) | [截图](plain/preview-square-2.webp) |
| 方形 | 3／4.5 m | [截图](plain/world-square-3.webp) | [截图](plain/preview-square-3.webp) |
| 方形 | 5／7.5 m | [截图](plain/world-square-5.webp) | [截图](plain/preview-square-5.webp) |
| 圆角 | 1／1.5 m | [截图](plain/world-rounded-1.webp) | [截图](plain/preview-rounded-1.webp) |
| 圆角 | 2／3 m | [截图](plain/world-rounded-2.webp) | [截图](plain/preview-rounded-2.webp) |
| 圆角 | 3／4.5 m | [截图](plain/world-rounded-3.webp) | [截图](plain/preview-rounded-3.webp) |
| 圆角 | 5／7.5 m | [截图](plain/world-rounded-5.webp) | [截图](plain/preview-rounded-5.webp) |

矩形、偏心和同层双标记都回退到 1 m。同高芯级和侧挂助推器分别是 3、1、1 m。保留原鼻锥，把 3×3 储箱柱扩到 5×5，直径随之变成 5 m。铁块和烘焙零件各阻挡一格，预览标红并拒绝组装。 [矩形](plain/preview-rectangle.webp) · [偏心](plain/preview-off_center.webp) · [双标记](plain/preview-multiple.webp) · [侧挂助推器](plain/preview-boosters.webp) · [加宽前](plain/widen-before.webp) · [加宽后](plain/widen-after.webp) · [铁块阻挡](plain/preview-blocked.webp) · [烘焙零件阻挡](plain/preview-baked.webp) · [服务端读数](inspection.txt)

## 扳手、飞行和存档

「外形」循环尖拱、锥形、钝头、圆顶。「涂装」改成红色。3 m 尖拱的查看读数是 150.41 kg、0.300。3×3 火箭以海平面密度计算 200 m/s 的竖直阻力，装尖拱为 100.45 kN，无鼻锥为 220.50 kN。 [扳手和轮廓](plain/wrench-readout.webp) · [服务端读数](inspection.txt)

5 m 尖拱生成 86 个额外碰撞格。试件侧倒后以零速度停在平地上。把鼻锥耐热温度调到 293.3 K，以鼻锥朝前、450 m/s 再入。外壳损坏后从画面消失，船体迎风面积由 5.25 m² 增至 25.00 m²，温度由 293.15 K 升至 408.41 K。 [侧倒](iris/collision-side.webp) · [损坏前](iris/reentry-before.webp) · [损坏后](iris/reentry-after.webp) · [物理读数](flight-readouts.txt)

完全停止并重启专用服，飞船保留红色圆顶和原剖面。子层级内的方块为 `hidden=true`。落地拆回后，原位置恢复 `hidden=false` 的红色圆顶，下次组装重新生成直径 3 m、高 1.8 m 的外壳。样式数据包重载后，未组装圆顶从 1.8 m 增高到 2.4 m。 [重启前后](save-restart.txt) · [拆回读数](flight-readouts.txt) · [重载前](iris/reload-before.webp) · [重载后](iris/reload-after.webp)

关闭世界外壳后，未组装的鼻锥显示本格内的小鼻锥。飞船外壳保持完整。 [小鼻锥](plain/world-config-off.webp) · [飞船](plain/flight-config-off.webp)

## 外观

| 样式 | 原版平视／45° | Iris 平视／45° |
| --- | --- | --- |
| 尖拱 | [平视](plain/style-ogive-side.webp) · [45°](plain/style-ogive-angle.webp) | [平视](iris/style-ogive-side.webp) · [45°](iris/style-ogive-angle.webp) |
| 锥形 | [平视](plain/style-cone-side.webp) · [45°](plain/style-cone-angle.webp) | [平视](iris/style-cone-side.webp) · [45°](iris/style-cone-angle.webp) |
| 钝头 | [平视](plain/style-blunt-side.webp) · [45°](plain/style-blunt-angle.webp) | [平视](iris/style-blunt-side.webp) · [45°](iris/style-blunt-angle.webp) |
| 圆顶 | [平视](plain/style-dome-side.webp) · [45°](plain/style-dome-angle.webp) | [平视](iris/style-dome-side.webp) · [45°](iris/style-dome-angle.webp) |

[白色](plain/paint-white.webp) · [红色](plain/paint-red.webp) · [黑色](plain/paint-black.webp) · [各尺寸网格顶点数](mesh-vertices.csv)

原版、Sodium 和 Iris 的鼻锥底环与圆角储箱相接。两帧飞行截图中的红色圆顶保持完整。 [原版接缝](plain/world-rounded-3.webp) · [Sodium 接缝](sodium/world-rounded-3.webp) · [Iris 接缝](iris/world-rounded-3.webp) · [原版飞行](plain/flight-plain.webp) · [原版后续帧](plain/flight-plain-later.webp) · [Iris 飞行](iris/flight-iris.webp) · [Iris 后续帧](iris/flight-iris-later.webp)

## 性能

1280×720，6 区块视距，关闭垂直同步，每组 240 帧。测试机使用 Mesa llvmpipe 软件渲染。帧间隔以 ms 计。

| 环境 | 5 m 尖拱数量 | 小鼻锥中位数／P95 | 完整外壳中位数／P95 |
| --- | ---: | ---: | ---: |
| 原版 | 1 | 20.875／48.365 | 17.650／34.852 |
| 原版 | 40 | 70.216／92.970 | 75.989／106.465 |
| Iris | 1 | 167.100／224.857 | 167.839／225.305 |
| Iris | 40 | 208.179／278.693 | 213.942／298.493 |

40 只的场景中，提交绘制的 CPU 耗时中位数为 0.292 ms（原版）和 0.412 ms（Iris）。Java 渲染线程的测量扣除了 OpenGL 绘制调用内部执行软件光栅化的 CPU 时间。整段绘制含驱动的 CPU 中位数分别为 18.923 ms 和 35.269 ms。硬件渲染器下的整段 CPU 门槛尚待复测。 [原版 CPU 采样](plain/cpu-40.csv) · [Iris CPU 采样](iris/cpu-40.csv)

在 40 只场景中交替移除和放回同一格储箱，共 8 次。按客户端收到方块更新的帧计，截面和网格缓存更新耗时中位数为 0.847 ms（原版）和 0.502 ms（Iris）。 [原版更新](plain/updates-tagged.csv) · [Iris 更新](iris/updates-tagged.csv)

[原版单只小鼻锥](plain/frames-1-false.csv) · [原版单只完整外壳](plain/frames-1-true.csv) · [原版 40 只小鼻锥](plain/frames-40-false.csv) · [原版 40 只完整外壳](plain/frames-40-true.csv) · [Iris 单只小鼻锥](iris/frames-1-false.csv) · [Iris 单只完整外壳](iris/frames-1-true.csv) · [Iris 40 只小鼻锥](iris/frames-40-false.csv) · [Iris 40 只完整外壳](iris/frames-40-true.csv)

## 无 Sable 专用服

客户端和专用服均只装本模组。世界显示直径 3 m 的红色钝头。把一块铁块放在蓝图鼻锥的外壳范围内，发射台拒绝生成。移除从发射台上数第 5 格的铁块后，发射台生成一艘静态飞船，保留红色钝头外壳。 [世界外壳](no-sable/world-without-sable.webp) · [阻挡提示](no-sable/launch-obstructed.webp) · [静态飞船](no-sable/static-without-sable.webp)
