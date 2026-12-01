# #270 再入火焰验收

Windows、Java 21.0.11、Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 专用服。截图由连入专用服的客户端采集，分辨率为 960×560。
沿用 #148 的固定位置、受控来流方法，向服务器现有热计算输入约 554 m/s 来流和 1.15 kg/m³ 大气密度。截图时热量比例高于 80%。同一试件、角度和机位使用相同的位置、姿态和镜头。

| 试件 | 来流 | 机位 | [改动前](before) | [改动后](after) | [Iris 光影](iris) |
| --- | ---: | --- | --- | --- | --- |
| 返回舱 | 0° | 侧视 | [截图](before/capsule-000-side.png) | [截图](after/capsule-000-side.png) | [截图](iris/capsule-000-side.png) |
| 返回舱 | 0° | 迎风斜视 | [截图](before/capsule-000-oblique.png) | [截图](after/capsule-000-oblique.png) | [截图](iris/capsule-000-oblique.png) |
| 返回舱 | 45° | 侧视 | [截图](before/capsule-045-side.png) | [截图](after/capsule-045-side.png) | — |
| 返回舱 | 45° | 迎风斜视 | [截图](before/capsule-045-oblique.png) | [截图](after/capsule-045-oblique.png) | — |
| 返回舱 | 90° | 侧视 | [截图](before/capsule-090-side.png) | [截图](after/capsule-090-side.png) | [截图](iris/capsule-090-side.png) |
| 返回舱 | 90° | 迎风斜视 | [截图](before/capsule-090-oblique.png) | [截图](after/capsule-090-oblique.png) | [截图](iris/capsule-090-oblique.png) |
| 返回舱 | 180° | 侧视 | [截图](before/capsule-180-side.png) | [截图](after/capsule-180-side.png) | — |
| 返回舱 | 180° | 迎风斜视 | [截图](before/capsule-180-oblique.png) | [截图](after/capsule-180-oblique.png) | — |
| 细长火箭 | 0° | 侧视 | [截图](before/rocket-000-side.png) | [截图](after/rocket-000-side.png) | [截图](iris/rocket-000-side.png) |
| 细长火箭 | 0° | 迎风斜视 | [截图](before/rocket-000-oblique.png) | [截图](after/rocket-000-oblique.png) | [截图](iris/rocket-000-oblique.png) |
| 细长火箭 | 45° | 侧视 | [截图](before/rocket-045-side.png) | [截图](after/rocket-045-side.png) | — |
| 细长火箭 | 45° | 迎风斜视 | [截图](before/rocket-045-oblique.png) | [截图](after/rocket-045-oblique.png) | — |
| 细长火箭 | 90° | 侧视 | [截图](before/rocket-090-side.png) | [截图](after/rocket-090-side.png) | [截图](iris/rocket-090-side.png) |
| 细长火箭 | 90° | 迎风斜视 | [截图](before/rocket-090-oblique.png) | [截图](after/rocket-090-oblique.png) | [截图](iris/rocket-090-oblique.png) |
| 细长火箭 | 180° | 侧视 | [截图](before/rocket-180-side.png) | [截图](after/rocket-180-side.png) | — |
| 细长火箭 | 180° | 迎风斜视 | [截图](before/rocket-180-oblique.png) | [截图](after/rocket-180-oblique.png) | — |
| 宽着陆器 | 0° | 侧视 | [截图](before/lander-000-side.png) | [截图](after/lander-000-side.png) | [截图](iris/lander-000-side.png) |
| 宽着陆器 | 0° | 迎风斜视 | [截图](before/lander-000-oblique.png) | [截图](after/lander-000-oblique.png) | [截图](iris/lander-000-oblique.png) |
| 宽着陆器 | 45° | 侧视 | [截图](before/lander-045-side.png) | [截图](after/lander-045-side.png) | — |
| 宽着陆器 | 45° | 迎风斜视 | [截图](before/lander-045-oblique.png) | [截图](after/lander-045-oblique.png) | — |
| 宽着陆器 | 90° | 侧视 | [截图](before/lander-090-side.png) | [截图](after/lander-090-side.png) | [截图](iris/lander-090-side.png) |
| 宽着陆器 | 90° | 迎风斜视 | [截图](before/lander-090-oblique.png) | [截图](after/lander-090-oblique.png) | [截图](iris/lander-090-oblique.png) |
| 宽着陆器 | 180° | 侧视 | [截图](before/lander-180-side.png) | [截图](after/lander-180-side.png) | — |
| 宽着陆器 | 180° | 迎风斜视 | [截图](before/lander-180-oblique.png) | [截图](after/lander-180-oblique.png) | — |

光影组使用 Iris 1.8.14-beta.1、Sodium 0.8.13 和 Complementary Reimagined r5.5.1。

转向录屏记录细长火箭从 0° 到 90° 的过渡，每秒采集 20 帧。 [录屏](turn.mp4)

帧时间场景包含 10 艘细长火箭。每轮预热约 1 秒，采集约 4 秒。 [开火焰](stress-on.png) · [关火焰](stress-off.png) · [帧时间](frame-times.txt)
