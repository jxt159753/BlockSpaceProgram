# 已合并功能补测

2026-12-26 验证 [#668](https://github.com/jxt159753/BlockSpaceProgram/issues/668) 的前五项。本轮使用合并 #690 时的代码。基线为 [`c9c3c51b`](https://github.com/jxt159753/BlockSpaceProgram/commit/c9c3c51ba7acf8da32946382c538dd6b83603ca0)，构建产物名为 `blockspaceprogram-0.4.4.jar`。Minecraft 1.21.1、NeoForge 21.1.267、Java 21.0.11、Sable 2.0.6。飞控终端另装 CC:Tweaked 1.120.2。未装 Create 和光影。

除地图快进外，实测均使用本地专用服与联机客户端。测试探针摆放船体、设置场景初始位置、操作界面和记录数据。按原始 JAR 核对，探针未替换模组的任何类。转角来自两段实际姿态。漂移取两段各自变换后的关节原点距离。截图均由游戏客户端输出，分辨率为 1600×900，发布时转换为 WebP。 [取样记录](samples.md)

## 组装、预览、飞行与着陆（#486、#487）

- 在草地搭 3×3 的铁块底层和蓝色混凝土上层。上层放一块探测核心，另一侧边沿放朝上、轴沿 X 的铰链。顶层铺一层 3×3 盖板。手持造船扳手，右击打开组装预览。单铰链和三个共轴铰链都显示 2 个刚体段、1 号转轴和活动段着色。三个铰链的扭矩上限合为 300,000 N·m。改一个铰链为 Z 轴时拒绝组装。
- 贴边的齐平两格竖柱按现行连续切面规则通过。把竖柱向外移一格，分别从两侧错开接回底座和盖板，预览标出了旁路，组装按钮不可用。 [切面规则](https://github.com/jxt159753/BlockSpaceProgram/blob/c9c3c51ba7acf8da32946382c538dd6b83603ca0/docs/joints.md) · [三铰链](images/hinge-combined.webp) · [错轴](images/hinge-axis.webp) · [旁路](images/hinge-bypass.webp)
- 在预览中点击「组装成飞船」，执行 `/bsp_ship joint <UUID> 1 90`。第 60 刻为 89.2490°，第 61 刻停稳于 89.99999°。停稳 2 秒后至下次命令的最大偏差为 0.00017°。调至 60°，用扳手拆回时提示先回零，船体保留。回零后再次按提示确认拆回，27 个方块全部回到原坐标，方块状态逐一相同。 [拒绝拆回](images/hinge-rejected.webp) · [拆回后](images/hinge-back.webp)
- 铰链翻盖打开 90° 后翻转飞船，让盖板先接触草地。分别从 1.2 m 和 20 m 释放。第三艘初始向下速度 30 m/s。按三艘船的 UUID 分别监听 `ShipFlightEvent`，每艘都仅收到一次 `LANDED`。20 m 和高速样本的两个节点均损坏，关节锁住。再次发送回零命令，20 m 样本仍在 90.0000°，高速样本仍在 89.9347°。 [20 m 下落](images/land-fall.webp) · [着地](images/land-impact.webp)
- 点火试验使用 4 组 2×2 喷管和燃烧室、175 个储箱，满载 19,962 kg。侧面铰链挂 1,001 kg 悬臂，质心距轴 1.499 m。转到 45° 并保持航向。启动发动机，每刻按当前整船质量和可用推力设节流。连续 600 刻，推力由 587.28 kN 降至 423.84 kN，海拔由 −55.45 m 升至 5,811.63 m。发动机推力除以同刻质量，得到的加速度为 3.00136–3.00225 g，取 1 g = 9.80665 m/s²。飞行仪表上的读数还受阻力影响。铰链最大角度偏差 0.2133°，最大漂移 0.787 mm。 [点火飞行](images/rocket-ascent.webp) · [关节读数](images/rocket-panel.webp) · [接近 30 秒](images/rocket-end.webp)

### 半径 6 m 的在轨转环

在母星 10 km 圆轨道的局部物理区，指令座椅所在核心通过朝上的轴承连接铁块环。执行 `/bsp_ship joint <UUID> 1 spin 2`。手动姿态下加速 210 刻后开启保持航向，连续测 12,000 刻。按相对转角增量（°）除以经过的物理秒数，再除以 6，算出转速（rpm）。误差上限按单刻和每个连续 20 刻窗口分别统计。

| 样本 | 核心 / 转环 | 平均 rpm | 单刻最大误差 | 1 秒最大误差 | 60 秒时核心角速度 | 最大漂移 |
| --- | --- | --- | --- | --- | --- | --- |
| A，5×5×4 铁块，11 个探测核心 | 20,603 / 9,625 kg | 2.00000085 | 2.993% | 0.186% | 0.50514°/s | 0.00037 mm |
| B，7×7×2 铁块，4 个探测核心 | 20,048 / 10,023 kg | 1.99999854 | 2.799% | 0.223% | 0.22259°/s | 0.08245 mm |

A 在 6.95 秒时首次低于 0.5°/s，21.3 秒起首次连续 1 秒低于该值。第 60 秒前 5 秒均值 0.4983°/s，后续 9 分钟均值 0.4325°/s，峰值 0.7185°/s。A 有短时波动。B 的 60 秒读数为 0.22259°/s，后续 9 分钟最大值为 0.42042°/s。 [A 转动](images/ring-spin.webp) · [A 机构页](images/ring-mechanism.webp) · [B 舱内](images/balanced-ring-flight.webp) · [B 机构页](images/balanced-ring-mechanism.webp)

## 地图 10 倍快进（#488）

快进只在未公开的单人世界启用。使用与 A 相同的转环。按 `M` 打开轨道地图，点击五次「+」，观察倍率依次升到 2、3、4、5、10 倍。5 倍起物理暂停。保持 10 倍 60.45 秒后，在地图中点「停止」。暂停共 1,217 刻，其中 1,209 刻为 10 倍，关节 1 始终为 135.4081966°。恢复 1 倍后首刻 136.0081856°，100 刻后 195.4063636°，相当于继续以约 2 rpm 转动。 [10 倍地图](images/warp-map.webp) · [暂停前段](images/warp-position1.webp) · [暂停末段](images/warp-position2.webp) · [停止后地图](images/warp-stop.webp) · [恢复转动](images/warp-after.webp)

## 关节脚本、多人权限与声音（#490）

1. 把飞控终端绑定到同维度无乘员的自有船。船体中间装 1 号轴承，控制组 1，预设 60°，速度 15°/s。旁边的 CC 高级电脑用 `peripheral.find("bsp_flight_terminal")` 获取外设。运行 [Lua 脚本](joints.lua)，`setJoint(1,45)` 后等待 `getJoints()[1].moving` 为假，读到 45.0000°。开启和关闭 `setJointGroup`，分别到达 60° 和 0°。`spinJoint(1,2)` 连续旋转，`stopJoint(1)` 后停止。无效的 99 号关节返回 `false`。 [电脑输出](images/cc-results.webp)
2. 另一艘船装两个座椅和 1 号铰链，两名联机玩家依次登船。乘客按 `U` 可见燃料页，机构页签不可用。乘客直接发送目标 30° 的 `joint_command`，服务端输出 `Ignored joint command`，目标仍为 0°。驾驶员点「机构」→「预设位」到达 60°。两人离座后，船主用探测核心远程驾驶同一艘船，在面板点「回零」后实测 −0.00565°。 [乘客](images/roles-passenger.webp) · [驾驶员](images/roles-pilot-settled.webp) · [远程驾驶](images/roles-remote.webp) · [回零](images/roles-owner-settled.webp)
3. 两个客户端使用 OpenAL Soft 的 `No Output` 设备。监听实际创建的 `PlaySoundSourceEvent`，记录提交到音源的初始音量和音高。地面驾驶座的电机循环声和停止声分别为 0.198868 和 0.55，音高 1.00。轨道真空同座椅分别为 0.059660 和 0.165，均为地面值的 30%，音高 0.88。另一个玩家在约 7.6 m 外，客户端同步到持续转动，随船判定为假，未收到循环声或停止声音源。测量未经过真实扬声器或人工听辨。 [舱内](images/roles-sound.webp) · [舱外](images/roles-vacuum.webp)

## 对接后的座椅充电（#527）

将两个舱段置于同一 10 km 圆轨道的局部物理区。上段带生存模式驾驶员，下段带 200 kJ 电池。两个座椅各有 50 kJ 储电。接口朝向相反，沿轴相隔 2.5 m，以 0.40 m/s 接近。实测接口相距 0.9706 m 时软捕获，再过 19 刻合并。原被动船移除，主船从 1 个节点变为 2 个，生成对接连接，两个空闲接口均消失。 [对接前](images/dock-before.webp) · [合并后](images/dock-joined.webp)

合并后给仍在座椅上的驾驶员穿上 0 J 背包。每刻充入 20 J，第 900 刻为 18,000 J，第 1,800 刻为 36,000 J，用时 90 秒。空间站总储电由 300,000 J 降至 264,000 J，满电后充电负载从 400 W 回到 0。取下背包后，舱内可保持飞行，移到舱外 5 刻后失去飞行权限。截图调用原版物品提示显示客户端同步的胸甲栏读数。 [开始充电](images/dock-empty.webp) · [半程](images/dock-half.webp) · [充满](images/dock-full.webp)

## 移动中的光圈舱门（#531）

使用当前对接接口的舱门模式。将 9 个 `docking_interface` 在同一平面拼成 3×3，朝北，组装时 `mode=closed`。在门旁的铁块正面装拉杆，另一侧放橙色方块作为通行标记。

- 在地面空手右击，9 格均开启。执行 `save-all flush`，正常关服后完整重启。9 格均恢复到组装时的关闭状态。再次打开，登船后从母星转入 10 km 轨道。飞船 UUID 不变，换维度后 9 格均关闭。 [地面开启](images/hatch-ground-open.webp) · [地面读档](images/hatch-reload.webp) · [换维度后](images/hatch-crossed.webp)
- 在轨道局部物理区让船体以约 0.21 m/s 平移并绕 Y 轴以约 3.04°/s 旋转。联机客户端空手右击舱门，每次均切换 9 格，动画随船运动。拨动拉杆后，9 格随信号同时开关，零件图始终为 9 格关闭。 [叶片开合中](images/hatch-manual-open-transition.webp) · [拉杆开](images/hatch-powered.webp) · [拉杆关](images/hatch-unpowered.webp)
- 从同一地面存档复测通行。以飞船局部坐标为准，门占 Z=0 到 Z=1。客户端悬浮在门前约 3.4 m，两次都按住前进键 22 刻。关闭时玩家从 Z=−3.396 移至 −0.3001，遇到阻挡。拉杆打开后，从 Z=−3.383 经 0.204、0.616 前进到 3.6999。 [穿过后回望](images/hatch-passed.webp)
- 在轨道中以开门、拉杆通电状态再次存盘，完整重启。9 格关闭，拉杆复位，均与组装时一致。空手再次打开成功。 [轨道读档](images/hatch-orbit-reload.webp)

## 加载和日志

原始 JAR 独立开服，不装 Sable 和探针。日志显示 `BlockSpaceProgram loaded`、`Done (1.557s)!`，关服后所有维度均已保存，未见错误。原始 JAR 的 SHA-256 为 `578be2897eed70df7951d5858de5334e8c601f025ba220341d399d74a2a8e786`。

安装 Sable 的试验中，未装 Create 时 Sable 记录 `Unknown block: create:flywheel`。部分客户端在创建或移除子层级附近还会收到未知子层级的移动包或移除包，Sable 将它们记为 `ERROR`。未观察到由此造成的崩溃或上述操作失败。此处只覆盖本次补测范围，未在整合包中实测。这五项的截图均未启用光影。另三项流程的光影截图见[总表](../README.md)。
