# Changelog

## Unreleased

### English

- BlockSpaceProgram is now licensed under the PolyForm Perimeter License 1.0.1 instead of MIT. You may still use, modify and redistribute the mod, but not to provide others with a product that competes with it. Version 0.2.0 and earlier remain available under MIT.
- Increase the built-in reaction wheel torque per command pod from 1,500 to 4,000 N·m. Existing worlds keep their configured value. To adopt the new default, manually set `[flight].command_pod_wheel_torque` to `4000.0` in the server config used by the world.

### 简体中文

- 许可证由 MIT 改为 PolyForm Perimeter 1.0.1。仍可使用、修改和再分发本模组，但不能用它向他人提供与本模组竞争的产品。0.2.0 及更早的版本仍可按 MIT 使用。
- 将每个指令舱的内置反作用轮扭矩从 1,500 提高到 4,000 N·m。已有存档保留原配置值。要使用新的默认值，请手动将该存档使用的服务端配置中的 `[flight].command_pod_wheel_torque` 改为 `4000.0`。

## 0.2.0

### English

- Build flyable ships directly from blocks with Sable. Install command seats, engines, RCS and parachutes in the hull, then use the assembly preview to review the default staging, fuel capacity and delta-v before building. Servers can set hull block limits by facility tier.
- Disassemble a landed, stationary ship back into undamaged blocks and baked parts. Edit the structure in place and assemble it again.
- Build sealed fuel tanks from tank walls and windows, either in baked parts or directly in a hull. The default capacity is 100 kg per enclosed air block. Right-click a tank wall with an empty hand to check capacity or locate a leak. Newly baked cauldrons no longer add fuel by default. Previously baked parts keep their capacity.
- Craft four-way RCS thruster blocks alongside the existing single-nozzle thrusters.
- The assembly table saves each player's design across sessions. Undo and redo up to 64 edits while the table is open. Placement previews and depth clipping are more reliable.
- Follow the crewed ship's predicted trajectory on the orbit map from launch. Preview manoeuvres during flight and keep the map and selected target through orbital handoffs.
- See new chemical and electric engine plumes, RCS jets, smoke trails, ground dust and steam. Hear engines, reentry and staging. Camera shake can be adjusted or disabled in the client config.
- Impacts or overheating now trigger explosions when ship nodes take damage for the first time. Servers can opt into entity damage and terrain destruction.
- Soften the edges of coastlines and biomes on the home planet's surface map. Fix high-altitude lighting and keep passengers visible during staging.

### 简体中文

- 加装 Sable 后可直接用方块建造飞船。把指令座椅、发动机、RCS 和降落伞装进船体，在组装预览中查看默认分级、燃料容量和 Δv。服务器可按设施等级限制船体方块数。
- 飞船落地停稳后，可将完好的船体方块和烘焙零件拆回世界。原地修改结构后可再次组装。
- 用储箱壁和观察窗围出封闭空腔，可在烘焙零件和船体中储存燃料。默认每格空腔储存 100 kg。空手右击储箱壁可查看容量或查找漏点。新烘焙的炼药锅默认不再提供燃料容量。已烘焙的零件保留原容量。
- 新增四向 RCS 推力块，单向推力器仍可制作。
- 装配台会保存每位玩家的设计，重新进入游戏后可继续编辑。界面打开时支持撤销和重做最近 64 步，并修复了放置预览和视口裁切问题。
- 从发射起即可在轨道地图查看载人飞船的预测轨迹，并在飞行中预览机动。进出轨道时保留打开的地图和已选目标。
- 新增化学与电推进尾焰、RCS 喷流、烟迹、触地烟尘和水面蒸汽，以及发动机、再入和分级音效。可在客户端配置中调整或关闭镜头震动。
- 撞击或过热首次损坏飞船节点时会触发爆炸。服务器可选择启用实体伤害和地形破坏。
- 平滑母星颜色图上的海岸线和生物群系边缘。修复高空光照异常，以及分级时乘员模型短暂消失的问题。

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
