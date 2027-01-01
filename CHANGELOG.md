# Changelog

## 0.5.1

### English

**Back up your world and remove standalone Sable JARs from both sides before upgrading.** BlockSpaceProgram now includes Sable 2.0.6. Install the same BlockSpaceProgram JAR on the client and server. [Third-party notices and sources](https://github.com/jxt159753/BlockSpaceProgram/blob/v0.5.1/licenses/Sable-NOTICES.txt)

- **Suit up before leaving your seat in Survival.** In vacuum you need all four spacesuit pieces and oxygen. The jacket includes a jetpack and holds 10 minutes of oxygen by default. Sit in a pilot or passenger seat to refill it. [Spacewalks](https://github.com/jxt159753/BlockSpaceProgram/pull/714)
- **Share a ship across worlds.** Export a `.bspcraft` file or copy a share code at the Assembly Table. Preview an imported design and keep it in your local library. [Blueprints](https://github.com/jxt159753/BlockSpaceProgram/pull/721)
- **Configure a new star system.** Adjust planetary radii, surface gravity and orbits when creating a singleplayer world. Explore new terrain and biomes on Rime and Cinder. The orbital map now makes it easier to frame planets and read markers.
- Fit Radial Landing Thrusters and retractable Heavy Landing Legs to large ships. High-speed impacts damage a wider area. Launches now have water vapour, lighter camera shake and a smoke trail fix for shaders.
- Fixed a crash when leaving a world, ship saves and orbital handoffs, and cases where leaving a seat placed you outside a cabin with room to stand. Placing and breaking hull blocks no longer incurs a fixed delay. [All changes since 0.5.0](https://github.com/jxt159753/BlockSpaceProgram/compare/v0.5.0...v0.5.1)

### 简体中文

**升级前请备份存档，并移走客户端和服务端单独安装的 Sable JAR。** 本版已内置 Sable 2.0.6。两端安装同一版 BlockSpaceProgram 即可飞行。 [随包声明和源码下载](https://github.com/jxt159753/BlockSpaceProgram/blob/v0.5.1/licenses/Sable-NOTICES.txt)

- **生存模式下，在真空中离座前请穿齐四件宇航服，检查剩余氧气。** 上衣内置喷气背包，默认满氧可用 10 分钟。坐进驾驶位或乘客位即可补氧。 [舱外活动](https://github.com/jxt159753/BlockSpaceProgram/wiki/驾驶飞船#舱外活动)
- **跨存档分享飞船。** 在装配台导出 `.bspcraft` 文件或复制分享码。导入时可以预览设计，再另存到本地蓝图库。 [离线分享蓝图](https://github.com/jxt159753/BlockSpaceProgram/wiki/装配台与蓝图#离线分享蓝图)
- **自定义新星系。** 创建单人世界时可以调整星球半径、地表重力和轨道。霜棱和烁岩新增地形与生物群系。轨道地图改进了天体取景和标记布局。 [星系设置](https://github.com/jxt159753/BlockSpaceProgram/wiki/安装#新建世界时调整星系)
- 大型飞船可选侧挂式着陆推进器和可收放的重型着陆腿。高速坠地时船体损伤范围扩大。点火时新增水汽，飞行镜头震动减轻，并修复了光影下烟迹消失的问题。
- 修复退出世界时崩溃、飞船存盘和轨道交接异常，以及舱内有站立空间时离座仍被传送到船外的问题。在船体上放置和挖掘方块时取消了固定延迟。 [相对 0.5.0 的全部改动](https://github.com/jxt159753/BlockSpaceProgram/compare/v0.5.0...v0.5.1)

## 0.5.0

### English

**Back up your world before upgrading.** Install the same build on the client and server. Flight requires Sable 2.0.6 on both. Rebuild old ground tanks with Ground Fuel Tank blocks (`blockspaceprogram:storage_tank`). This version removes `tank_wall` and `tank_window` without converting them. [Ground tanks](https://github.com/jxt159753/BlockSpaceProgram/pull/536)

- **Fly the upper stage while the booster lands.** Set a fuel reserve and choose a return to the launch site or a downrange landing beacon. Stage when the fuel gauge reaches the white line. Refuel the landed booster at the pad, stack a new upper stage and launch again. [Recovery and reuse](https://github.com/jxt159753/BlockSpaceProgram/wiki/火箭回收)
- **Build in orbit.** Dock crewed modules, walk through iris hatches and use a jetpack to work outside. Add or remove hull blocks in orbit or after landing. Large ships now assemble over multiple ticks. [Station flight](https://github.com/jxt159753/BlockSpaceProgram/tree/main/docs/evidence/issue-668/station)
- **Make ships move.** Use bearings, hinges, telescopic struts and rails to build rotating rings, folding arms and sliding doors. Set presets and control groups, then operate them from the ship panel or a CC:Tweaked terminal. [Mechanisms](https://github.com/jxt159753/BlockSpaceProgram/wiki/运动机构)
- **Explore a star system.** Plan transfers to icy Rime and volcanic Cinder. The star's position determines daylight. Look for the Milky Way in orbit or on a clear night. [Planetary transfers](https://github.com/jxt159753/BlockSpaceProgram/wiki/航天基础#前往霜棱和烁岩)
- **Supply the launch pad.** Pipe fuel from ground tanks and charge ships through a Ground Power Port. AE2 can supply the port and charge jetpacks. Instant refuelling with the Ship Wrench is now Creative-only. Titanium from the home planet is used in four rocket recipes.
- **Learn to fly.** The English and Simplified Chinese Patchouli guide now offers Creative and Survival routes, illustrated entries for every block and item, and troubleshooting by symptom. The flight instruments, camera and ship sounds have also been updated. [First rocket](https://github.com/jxt159753/BlockSpaceProgram/wiki/第一枚火箭)
- Fixed crew seat placement after docking and reboarding, reentry transitions during burns, and a half-block offset when opening a hinge by 90°. [All changes since 0.4.4](https://github.com/jxt159753/BlockSpaceProgram/compare/v0.4.4...v0.5.0)

### 简体中文

**升级前请备份存档。** 客户端和服务端请安装相同版本。飞行需要两端安装 Sable 2.0.6。旧式地面燃料罐的 `tank_wall` 和 `tank_window` 已移除，不会自动转换。请用地面燃料罐方块 `blockspaceprogram:storage_tank` 重建。 [地面燃料罐](https://github.com/jxt159753/BlockSpaceProgram/pull/536)

- **驾驶上面级入轨，让无人一级自己着陆。** 选好返场或下游着陆标，设定回收预留量。燃料降到白线时手动分级。一级在发射台停稳后，补油、堆叠新上面级，就能再次发射。 [火箭回收](https://github.com/jxt159753/BlockSpaceProgram/wiki/火箭回收)
- **出舱扩建空间站。** 载人舱段对接后可穿过光圈舱门。穿上喷气背包就能出舱施工。在轨或着陆停稳后可增减船体方块。大型飞船分多刻完成组装。 [空间站联飞](https://github.com/jxt159753/BlockSpaceProgram/tree/main/docs/evidence/issue-668/station)
- **给飞船装上活动机构。** 用轴承、铰链、伸缩杆和滑轨搭转环、折叠臂或推拉门。设好预设位和控制组后，可从飞船面板或 CC:Tweaked 飞控终端操作。 [运动机构](https://github.com/jxt159753/BlockSpaceProgram/wiki/运动机构)
- **飞往霜棱和烁岩。** 在恒星系里规划转移，探索霜棱的冰山和烁岩的熔岩台地。昼夜随恒星位置变化，在轨道和晴朗的夜空能看到银河。 [行星转移](https://github.com/jxt159753/BlockSpaceProgram/wiki/航天基础#前往霜棱和烁岩)
- **在发射台补给。** 从地面燃料罐接管供油，用地面供电口给飞船充电。AE2 可以给供电口供电，也能给喷气背包充电。造船扳手的「加满」仅限创造模式。四种火箭零件的配方改用母星出产的钛。
- **从第一枚火箭学起。** 中英文 Patchouli 手册新增创造和生存路线、全方块与物品图鉴，以及按现象查找的排错指引。同步更新飞行仪表、镜头和飞船音效。 [第一枚火箭](https://github.com/jxt159753/BlockSpaceProgram/wiki/第一枚火箭)
- 修复对接换座和重新登船时的乘员定位、点火期间的再入交接，以及铰链转动 90° 后偏移半格的问题。 [相对 0.4.4 的全部改动](https://github.com/jxt159753/BlockSpaceProgram/compare/v0.4.4...v0.5.0)

## 0.4.4

### English

- The bilingual Patchouli guide expands the seven training chapters with material lists, checks and troubleshooting. It adds an interface reference, frequently asked questions, illustrated spaceflight basics and seven advanced missions covering topics such as uncrewed satellites, docking and Moon landings. [#599](https://github.com/jxt159753/BlockSpaceProgram/pull/599) · [#600](https://github.com/jxt159753/BlockSpaceProgram/pull/600) · [#601](https://github.com/jxt159753/BlockSpaceProgram/pull/601)
- Click or drag manoeuvre nodes to snap them to apoapsis, periapsis or an ascending or descending node. The map shows predicted apoapsis and periapsis after the burn, and the node panel reports predicted impacts or escape. [#590](https://github.com/jxt159753/BlockSpaceProgram/pull/590)
- Set a target apoapsis or periapsis altitude in kilometres, or use Circularize at the selected manoeuvre node. Both controls work for crewed and uncrewed ships. [#593](https://github.com/jxt159753/BlockSpaceProgram/pull/593)
- Build hull docking ports from 1×1 to 5×5. Two matching hollow rings form a passage between the ships after docking. The Docking Interface recipe now yields four blocks. [#594](https://github.com/jxt159753/BlockSpaceProgram/pull/594)
- Assembly now follows full-face connections through template engines that bridge two hull sections. When a separator faces the upper-stage engine, the lower stage takes the separator with it and the upper stage keeps the engine. The Ship Wrench can also assemble static ships without Sable. [#591](https://github.com/jxt159753/BlockSpaceProgram/pull/591)
- While piloting remotely, use the scroll wheel to zoom in both ship camera modes. The hotbar selection stays locked. Engine sounds remain audible at low throttle for onboard and remote pilots, including when the camera is zoomed out. [#589](https://github.com/jxt159753/BlockSpaceProgram/pull/589) · [#592](https://github.com/jxt159753/BlockSpaceProgram/pull/592)

### 简体中文

- 扩写 Patchouli 双语手册的七章新手训练，补充材料用量、核对读数和出错处理。新增界面速查、常见问题、带示意图的航天基础，以及七个进阶任务，涵盖无人卫星、交会对接和月面着陆等内容。 [#599](https://github.com/jxt159753/BlockSpaceProgram/pull/599) · [#600](https://github.com/jxt159753/BlockSpaceProgram/pull/600) · [#601](https://github.com/jxt159753/BlockSpaceProgram/pull/601)
- 点击或拖动机动节点时，可吸附到远点、近点、升交点或降交点。地图显示点火后预计的远点和近点高度，节点面板也会提示预计撞击或逃逸。 [#590](https://github.com/jxt159753/BlockSpaceProgram/pull/590)
- 可在机动节点输入以 km 为单位的目标远点或近点高度，也可在节点处直接圆化。载人和无人飞船均可使用。 [#593](https://github.com/jxt159753/BlockSpaceProgram/pull/593)
- 可在船体上搭建 1×1 到 5×5 的对接接口。两艘飞船用同尺寸的中空环对接后，洞口可供跨船通行。对接接口配方每次产出 4 块。 [#594](https://github.com/jxt159753/BlockSpaceProgram/pull/594)
- 组装时可沿两面整面贴合的成品发动机识别相连的两段船体。分离器朝向上级发动机时，分级后下级带走分离器，上级保留发动机。未安装 Sable 时，也可用造船扳手组装静态飞船。 [#591](https://github.com/jxt159753/BlockSpaceProgram/pull/591)
- 远程驾驶时，两种载具视角均可用滚轮缩放，快捷栏选中格保持锁定。乘员和远程驾驶员在低节流或拉远镜头时也能听到本船发动机。 [#589](https://github.com/jxt159753/BlockSpaceProgram/pull/589) · [#592](https://github.com/jxt159753/BlockSpaceProgram/pull/592)

## 0.4.3

### English

- With Patchouli installed, open a new in-game guide in English or Simplified Chinese. Seven chapters cover building and piloting your first rocket, staging, reaching orbit, returning to the surface and flying to the Moon. [#573](https://github.com/jxt159753/BlockSpaceProgram/pull/573)
- Each player receives one guide on their first login to a world with Patchouli installed, including existing worlds. Find it in the BlockSpaceProgram Creative tab or craft a copy with a book and a copper ingot. [#573](https://github.com/jxt159753/BlockSpaceProgram/pull/573)

### 简体中文

- 加装 Patchouli 后可在游戏内阅读中英双语新手手册。七章涵盖搭建和驾驶第一枚火箭、分级、入轨、返回地面和前往月球。 [#573](https://github.com/jxt159753/BlockSpaceProgram/pull/573)
- 安装 Patchouli 后，每位玩家首次进入存档时会收到一本手册，已有存档也会发放。可在 BlockSpaceProgram 创造标签页取用，也可用一本书和一块铜锭补领。 [#573](https://github.com/jxt159753/BlockSpaceProgram/pull/573)

## 0.4.2

### English

- Switch between Appearance and Segments in the Assembly Table and hull assembly preview. The Segments view colours ship sections, and hovering over a staging action highlights the affected sections. [#559](https://github.com/jxt159753/BlockSpaceProgram/pull/559)
- Assembly diagnostics mark affected blocks and faces in the viewport. Cycle through issues and use Locate to focus the camera. If a fairing needs more clearance, the preview shows how many blocks to raise the payload. [#560](https://github.com/jxt159753/BlockSpaceProgram/pull/560)
- All six built-in engine templates are now available in the BlockSpaceProgram Creative tab. [#558](https://github.com/jxt159753/BlockSpaceProgram/pull/558)
- Fix ships passing through terrain on high-speed impact. If a ship falls below the world, its crew is moved to a safe location. [#565](https://github.com/jxt159753/BlockSpaceProgram/pull/565)
- Ship markers move more smoothly on the orbital map, including when the camera is focused on a ship. [#566](https://github.com/jxt159753/BlockSpaceProgram/pull/566)
- Fix orbital reference frame changes on near-radial trajectories. Players leaving a seat in orbit inherit the velocity at the seat. [#567](https://github.com/jxt159753/BlockSpaceProgram/pull/567)
- Orbital tracks around a moon stay aligned with the moon on the map. Predicted encounter tracks line up with the moon's outline at the encounter. [#570](https://github.com/jxt159753/BlockSpaceProgram/pull/570)

### 简体中文

- 装配台和船体组装预览可切换「外观」和「分段」视图。分段视图为各船段着色。将鼠标移到分级动作上可高亮受影响的船段。 [#559](https://github.com/jxt159753/BlockSpaceProgram/pull/559)
- 组装诊断会在视口标出涉及的方块和面。可以切换诊断，并用「定位」将镜头移到问题位置。整流罩空间不足时，预览会提示载荷需要抬高多少格。 [#560](https://github.com/jxt159753/BlockSpaceProgram/pull/560)
- BlockSpaceProgram 创造标签页现在提供全部六款内置发动机模板。 [#558](https://github.com/jxt159753/BlockSpaceProgram/pull/558)
- 修复飞船高速撞击时穿过地形的问题。飞船掉出维度下界时，乘员会被送到安全位置。 [#565](https://github.com/jxt159753/BlockSpaceProgram/pull/565)
- 轨道地图上的飞船标记移动更平滑。聚焦飞船时，镜头也会平滑跟随。 [#566](https://github.com/jxt159753/BlockSpaceProgram/pull/566)
- 修复近径向飞行时的轨道参考系切换。在轨离座时，乘员继承座位所在位置的飞船速度。 [#567](https://github.com/jxt159753/BlockSpaceProgram/pull/567)
- 绕卫星的当前轨迹与地图上的卫星对齐。预计相遇的轨迹段与相遇时的卫星轮廓对齐。 [#570](https://github.com/jxt159753/BlockSpaceProgram/pull/570)

## 0.4.1

### English

- The flight HUD now has an attitude sphere with heading, pitch and roll. It also shows height above terrain, orbital speed, dynamic pressure and reentry heating when relevant. [#551](https://github.com/jxt159753/BlockSpaceProgram/pull/551)
- See the remaining delta-v and burn time for upcoming stages in the flight HUD. The fuel bars show the fuel remaining in each section separated by staging. [#550](https://github.com/jxt159753/BlockSpaceProgram/pull/550)
- Hohmann transfers to a moon now aim for a flyby with a configurable periapsis. The orbital map draws the moon and its sphere of influence at the predicted encounter. [#552](https://github.com/jxt159753/BlockSpaceProgram/pull/552)
- After an automatic manoeuvre burn is interrupted, you can resume thrust manually. The HUD shows when the current stage has no available thrust, and automatic burns can continue after staging. [#553](https://github.com/jxt159753/BlockSpaceProgram/pull/553)
- Right-click the hull of a nearby uncrewed ship with a working Probe Core to pilot it remotely. Sneak to end the session and return to where you started. [#546](https://github.com/jxt159753/BlockSpaceProgram/pull/546)
- Creative-mode players can launch a blueprint without supplying materials. Combustion chambers and nozzle segments now default to pointing down when placed on their own. [#541](https://github.com/jxt159753/BlockSpaceProgram/pull/541) · [#545](https://github.com/jxt159753/BlockSpaceProgram/pull/545)
- Nose cones display in the Assembly Table preview. Nose cones and fairings retain correct lighting after booster separation or fairing jettison. [#534](https://github.com/jxt159753/BlockSpaceProgram/pull/534) · [#533](https://github.com/jxt159753/BlockSpaceProgram/pull/533)

### 简体中文

- 飞行仪表新增姿态球和航向、俯仰、滚转读数。在相应飞行阶段可查看离地高度、轨道速度、动压和再入加热。 [#551](https://github.com/jxt159753/BlockSpaceProgram/pull/551)
- 飞行时可在分级面板查看各级剩余 Δv 和预计燃烧时间。燃料条分别显示各分离段的燃料余量。 [#550](https://github.com/jxt159753/BlockSpaceProgram/pull/550)
- 以卫星为目标的霍曼转移现在瞄准一个近点高度可配置的飞掠轨道。轨道地图会标出预计相遇时的卫星轮廓和影响球。 [#552](https://github.com/jxt159753/BlockSpaceProgram/pull/552)
- 自动机动点火中断后可以手动恢复推力。当前级没有可用推力时，仪表会提示。分级后如果恢复推力，自动点火可继续。 [#553](https://github.com/jxt159753/BlockSpaceProgram/pull/553)
- 右击附近带完好无人控制核心的无人飞船船身，即可远程驾驶。按潜行键结束遥控并返回开始遥控的位置。 [#546](https://github.com/jxt159753/BlockSpaceProgram/pull/546)
- 创造模式从蓝图发射飞船时无需提供材料。单独放置燃烧室和喷管段时，喷口默认朝下。 [#541](https://github.com/jxt159753/BlockSpaceProgram/pull/541) · [#545](https://github.com/jxt159753/BlockSpaceProgram/pull/545)
- 修复装配台预览不显示鼻锥的问题。助推器分离或整流罩抛离后，鼻锥和整流罩的光照正常。 [#534](https://github.com/jxt159753/BlockSpaceProgram/pull/534) · [#533](https://github.com/jxt159753/BlockSpaceProgram/pull/533)

## 0.4.0

### English

- Back up your world before upgrading. Template parts replace baked parts. The Baking Table, baked parts, stack interface blocks, attachment face blocks, fairing panels and interstage shrouds have been removed. Older ships and blueprints that use them may need to be rebuilt.
- Build hulls directly in the Assembly Table using placement, replacement, symmetry and undo. Join blueprints with 90° rotation and save subassemblies without a command seat or probe core. Insert them into a flight-ready blueprint before launching.
- Store electricity in batteries and generate it with radioisotope generators or deployable solar panels. The ion engine uses both fuel and electricity. The flight instruments show net power and remaining charge.
- Build uncrewed ships with the Probe Core and take control from the orbital map. Hold **J** or **K** to open the attitude or throttle wheel. The new flight instruments bring together attitude, speed, altitude, resources and burn progress.
- Open the ship panel with **U** to transfer fuel, switch individual engines on and off, set thrust limits or choose a different control reference. Engines that were already ignited can keep running after docking.
- Match orbital planes and preview closest approach on the orbital map. Manoeuvre nodes can execute burns automatically. Use relative speed and port alignment readouts to rendezvous, then let docking ports pull the ships into alignment at close range.
- In private singleplayer worlds, use 2× to 4× physics time warp or skip ahead while on the ground or coasting in orbit. The orbital map can warp to a node, an apsis, a sphere-of-influence transition or a closest approach.
- Move or delete ships with the Ship Wrench. Use its temporary Refuel mode to top up fuel and charge on a stationary ship. The Fairing Base shapes the payload fairing, and assembly generates smooth interstages.
- Improve terrain and weather transitions during ascent and keep background music playing during live orbital handoffs. [Player Wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki)

### 简体中文

- 升级前请备份存档。模板零件取代烘焙零件。烘焙台、烘焙零件、堆叠接口方块、附着面方块、方块整流罩和级间遮罩已移除。用到这些内容的旧飞船和蓝图可能需要重建。
- 可在装配台直接搭建船体，支持放置、替换、对称和撤销。可按 90° 旋转后插入另一张蓝图，也可保存不含指令舱座椅或无人控制核心的部件蓝图。发射前把部件拼入可发射的蓝图。
- 用电池储电，用核电池或可展开的太阳能板发电。电推进发动机同时消耗燃料和电力。飞行仪表显示净功率和剩余电量。
- 用无人控制核心造船，从轨道地图接管。按住 **J** 或 **K** 打开姿态或节流轮盘。新的飞行仪表集中显示姿态、速度、海拔、资源余量和点火进度。
- 按 **U** 打开飞船面板，在各段之间输油，为单台发动机设置开关和推力上限，或切换控制参考。已点火的发动机在对接后可继续工作。
- 在轨道地图匹配轨道面并预览最近接近点。可让机动节点自动点火。交会时查看相对速度和对接接口的偏移，近距离接触前由接口吸附并拉近两船。
- 未开放联机的单人存档支持 2 到 4 倍物理加速，在地面或随船在轨滑行时可用更高倍率快进。轨道地图可跳到机动节点、远近点、进出影响球或最近接近点附近。
- 用造船扳手搬运或删除飞船，也可用过渡功能「加满」为静止的飞船补充燃料和电量。整流罩由底座按载荷定形，光滑级间段在装配时自动生成。
- 改善升空时的地形和天气衔接，随船实时入轨和再入时继续播放背景音乐。 [玩家 Wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki)

## 0.3.0

### English

- Back up your world before updating. Registry IDs and save formats can change during alpha. The single-nozzle RCS thruster (`blockspaceprogram:rcs_thruster`) has been removed. Use the Quad RCS Block, which has an updated recipe.
- Build with Fuel Tank and Separator Tank blocks. Each holds 50 kg of fuel and weighs 15 kg dry by default. Smooth square tank layers can join into cylindrical shells in the world and on the ship. Sealed cavities now hold 50 kg per enclosed air block by default.
- Cut entire staging planes with separator blocks or separator tanks. Cover the gap with an interstage shroud or let assembly generate a smooth interstage shell. Build fairings from panels or use a fairing base that shapes its shell around the payload. Fairings split into two halves when staged.
- Generate smooth fuel tanks with custom end diameters and length at the Assembly Table. Add a nose cone that sizes itself to the square hull beneath it. Choose from four profiles and paint it with the Ship Wrench.
- Craft five distinct bell-engine designs. Build modular engines with round nozzles and centred square banks of combustion chambers. The assembly preview warns when thrust is too low for liftoff.
- Use the Ship Wrench wheel to assemble or dismantle ships, inspect parts, and change their shape, colour or orientation. Edit hull blueprints at the Assembly Table. Improved depth and picking make it easier to select parts in the preview.
- Pilot with adaptive attitude control. In assisted modes, pitch, yaw and roll inputs command a rotation rate and releasing the key brakes the turn. Press **U** to transfer fuel between sections of a ship.
- Increase the built-in reaction wheel torque per command pod from 1,500 to 4,000 N·m. Existing worlds keep their configured value. To adopt the new default, manually set `[flight].command_pod_wheel_torque` to `4000.0` in the server config used by the world.
- Plan linked manoeuvres in a 3D orbital map. Rotate the view and focus on a body or ship. Track the time and remaining delta-v for a burn, use the manoeuvre attitude mode, and warp to before the burn in private singleplayer worlds.
- Keep the live camera view and engine audio through spacecraft dimension transitions. Distant Horizons 3.3.3 blends distant terrain into the planet during ascent. With Iris shaders, the planet's colour follows the shaded terrain and airless worlds hide shader clouds and cloud shadows.
- Deploy side-mounted or underside landing legs with **Y**. Landing detection now works on block hulls, and parachutes animate through deployment and collapse after touchdown. Improve impact damage placement, reentry effects and recovery of intact ships on uneven terrain.
- See flight milestones as captions and use them as events in KubeJS. Block and item tooltips explain what each part does and show relevant values. The Simplified Chinese player wiki covers the first launch, construction, orbit, landing and multiplayer. [Player Wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki)
- BlockSpaceProgram now uses the PolyForm Perimeter License 1.0.1. The license permits use, modification and redistribution subject to its limits on competing products. Version 0.2.0 and earlier remain available under MIT. [License](https://github.com/jxt159753/BlockSpaceProgram/blob/v0.3.0/LICENSE)

### 简体中文

- 升级前请备份存档。Alpha 阶段的注册 ID 和存档格式可能变化。单向 RCS 推力器（`blockspaceprogram:rcs_thruster`）已移除，可改用四向 RCS 推力块。四向推力块的配方已更新。
- 新增整块燃料储箱和分离储箱。默认每块可装 50 kg 燃料，干重为 15 kg。实心方形的光滑储箱层可在世界和船体中连成圆柱外壳。封闭空腔的默认容量调整为每格 50 kg。
- 用分离接口或分离储箱切开整片分级接触面。可以加装级间遮罩，也可在组装时自动生成光滑级间段。整流罩可以用罩板搭建，或用底座按载荷外形生成。分级时整流罩会分成两瓣抛离。
- 在装配台按两端直径和长度生成光滑储箱。鼻锥会根据下方实心方形截面定尺寸，可用造船扳手切换四种样式并涂装。
- 新增五款成品钟形发动机。拼装发动机可用圆形喷口和居中的方阵燃烧室。组装预览会提示起飞推力不足。
- 造船扳手轮盘支持组装、拆回、查看、换形、涂装与旋转。装配台可编辑带船体的蓝图，并改进预览的遮挡和点选。
- 内置飞控按飞船可用扭矩自适应。辅助模式下，俯仰、偏航和滚转按键控制转速，松键时制动。按 **U** 可以在同一艘船的各段间输送燃料。
- 将每个指令舱的内置反作用轮扭矩从 1,500 提高到 4,000 N·m。已有存档保留原配置值。要使用新的默认值，请手动将该存档使用的服务端配置中的 `[flight].command_pod_wheel_torque` 改为 `4000.0`。
- 在三维轨道地图中旋转视角、切换天体或飞船焦点，并串联规划机动节点。驾驶时可查看点火时间和剩余 Δv，使用机动节点姿态模式，并在未开放联机的单人存档中快进到点火前。
- 随飞船换维度时保留实时视角和发动机声音。Distant Horizons 3.3.3 可在升空时把远景融入球面。使用 Iris 光影时，球面跟随光影包的地形色调，无大气天体隐藏光影云与云影。
- 按 **Y** 收放侧装或底装着陆支架。改进方块船的着陆判定，降落伞会在飞行中展开并在触地后收拢。修复撞击损坏位置、再入特效和不平地面上的飞船拆回。
- 新增飞行里程碑字幕与 KubeJS 事件。方块和物品提示会标明用途及相关数值。简体中文玩家 Wiki 涵盖首次发射、造船、入轨、着陆和多人玩法。 [玩家 Wiki](https://github.com/jxt159753/BlockSpaceProgram/wiki)
- 本版本使用 PolyForm Perimeter 1.0.1 许可证。可在许可证对竞争产品的限制范围内使用、修改和再分发。0.2.0 及更早的版本仍可按 MIT 使用。 [许可证](https://github.com/jxt159753/BlockSpaceProgram/blob/v0.3.0/LICENSE)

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
