# Changelog

## 0.1.1

### English

- Blend the terrain into the curved planet surface during ascent and descent. Terrain fog and block clouds fade with altitude. Loaded chunks preserve the detail of rivers, forests and buildings on the home planet and the Moon.
- Keep terrain below the ship visible for longer during ascent and descent. Fix mountains and valleys briefly disappearing just after launch.
- Hold the last flight frame while entering or leaving orbit, then resume from the previous view. Show a loading hint if the transition takes more than 0.75 seconds.
- Keep ship lighting and Iris shadow direction consistent when entering and leaving orbit. In orbit, lighting follows the local horizon beneath the ship.
- Add the optional Exotic Worlds 1.4.6 integration and the BlockSpaceProgram Planet preset. Dock across the east–west seam and use wrapped coordinates for surface telemetry and orbital handoffs.

### 简体中文

- 升降时平滑衔接地形与星球球面，地形雾和方块云随海拔逐渐淡出。母星和月球的球面会保留已加载区块里的河流、树林和建筑细节。
- 延长升降时脚下地形的可见范围，修复刚起飞时雪山和河谷短暂消失的问题。
- 随船进出轨道时保留最后一帧飞行画面，交接后接续原来的视线。等待超过 0.75 秒时显示加载提示。
- 进出轨道时衔接船体光照和 Iris 阴影方向。在轨道中，光照随飞船下方的当地地平线变化。
- 新增 Exotic Worlds 1.4.6 联动和 BlockSpaceProgram 母星预设。飞船可以跨东西接缝对接，地表遥测和轨道交接按环绕坐标计算。

## 0.1.0

### English

- Bake block structures into reusable parts with scaled models, connection points and collision shapes. Assemble and stage ships at the assembly table or build ships in the world. Save blueprints and spawn ships from a launch pad.
- Craft a Command Seat from iron, copper and wool, then bake it into a command pod to use as the root of a ship.
- With Sable 2.0.6, fly by hand or with onboard flight assistance. Manage chemical propellant and electric power, stage engines and boosters, and translate with RCS. Build modular engines or craft the large engine template.
- Fly between local physics and the orbital layer. Use the orbit map to plan manoeuvres and lunar transfers, accelerate time in private singleplayer, and land on or leave the Moon. The sky and orbit map follow the selected star system, with sampled surface maps for supported bodies.
- Recover ships with aerodynamic drag, detachable fairings, parachutes and heat shields. Dock and undock ships and walk through aligned hatches in assembled stations.
- Run multiplayer on a dedicated server. Configure facility tiers per player or FTB Teams team, script flight events with KubeJS, and use a CC:Tweaked flight terminal to control ships remotely. Enable the browser orbit preview to share orbital data.
- Find the mod's blocks and tools in its creative tab. The launch pad spawns a static ship when Sable is absent.

### 简体中文

- 把方块结构烘焙为可重复使用的零件，缩放模型、接口和碰撞体。在装配台编排分级，也可在世界内组装船体。保存蓝图后在发射台生成飞船。
- 用铁锭、铜锭和羊毛合成指令舱座椅，将它烘焙进指令舱即可用作飞船的根零件。
- 加装 Sable 2.0.6 后可手动驾驶或使用内置飞控。管理化学推进剂和电量，按级点火和分离，用 RCS 平移。可以拼装模块化发动机，也可以制作成品大型发动机。
- 在局部物理和轨道层之间交接。在轨道地图规划机动和月球转移，在未开放联机的单人存档中加速时间，并在月球着陆和再起飞。可选天体配置同步到天空和轨道地图，支持采样地表颜色图。
- 飞行中可抛掉整流罩，返回时使用气动阻力、降落伞和隔热罩。飞船可以对接和解除对接，接口对齐后可在空间站舱段间通行。
- 支持专用服联机。设施等级可按玩家或 FTB Teams 队伍设置。可用 KubeJS 订阅飞行事件，用 CC:Tweaked 连接飞控终端遥控飞船，或开启网页轨道预览共享轨道数据。
- 方块和工具有独立的创造模式标签页。未安装 Sable 时，发射台生成静态飞船。
