# 0.5.0 联飞与旧存档复测

这次复测覆盖发射台供油、一级复用、双人空间站和从 0.4.4 升级存档。维护者已人工验收双人联飞。转环稳定运行 7 分 17.65 秒后结束本轮，完整重启数据来自独立预演。各项截图、取样和复测方法见表中链接。 [任务 #668](https://github.com/jxt159753/BlockSpaceProgram/issues/668)

## 环境

- Minecraft 1.21.1、NeoForge 21.1.267、Java 21。飞行使用 Sable 2.0.6，按表加装 Create 6.0.10 和 CC:Tweaked 1.120.2。各测试使用独立世界。
- 前五项在 [`b985d642`](https://github.com/jxt159753/BlockSpaceProgram/commit/b985d642468d714dcb1b977169e06fb51bf1b8a2) 对应的版本实测。旧档升级也在该版本上完成。一级复用和双人联飞使用 #665 合入后的 [`26a791a2`](https://github.com/jxt159753/BlockSpaceProgram/commit/26a791a20170e6956e0a8f4ad4e1ccec309c1f19)。这些开发版的 JAR 文件名都沿用 0.4.4。旧档由 0.4.4 发布版创建。
- 联飞原始 JAR 的 SHA-256 为 `3256eeb25adb78c7e4b30e4bffa183f224fadf8c476aba20bfb975797db235f9`。同一份产物用于无 Sable 的独立开服检查。
- 试飞通过探针准备场景、代为操作和取样。各记录区分初始放置、游戏内输入和驾驶接口。截图来自实际运行的客户端，以原分辨率转换为 WebP。

## 结果

| 任务 | 实测环境 | 结果 | 记录与截图 |
| --- | --- | --- | --- |
| #486、#487 机构 | 专用服 | 三铰链同轴组装成功，错轴和旁路被拒绝。发动机推力除以实时质量得到 3.00136–3.00225 g，持续 600 刻。两个半径 6 m 的转环各转 12,000 刻，平均 2.00000085 和 1.99999854 rpm。扳手拆回 27/27 格，三次落地各发一次 `LANDED`。 | [数据与方法](systems/README.md) · [实机图](systems/images/hinge-combined.webp) · [点火](systems/images/rocket-panel.webp) · [转环](systems/images/balanced-ring-mechanism.webp) |
| #488 快进 | 未开放局域网的单人存档 | 私人单人存档从地图调到 10 倍，持续 60.45 秒。暂停的 1,217 刻保持 135.4081966°，恢复 100 刻后为 195.4063636°。 | [数据与方法](systems/README.md) · [实机图](systems/images/warp-map.webp) |
| #490 权限与声音 | 专用服、双客户端、CC:Tweaked 1.120.2 | CC:Tweaked 1.120.2 实测 5 个关节函数。驾驶员和遥控者可操作，乘客被拒绝。真空同船音源音量为地面的 30%，舱外未触发。记录 OpenAL 音源参数，未做主观听音。 | [数据与方法](systems/README.md) · [实机图](systems/images/cc-results.webp) · [脚本](systems/joints.lua) |
| #527 座椅充电 | 专用服、生存模式 | 在 10 km 圆轨道上捕获后 19 刻合并。背包 90 秒内由 0 充至 36 kJ，船上储电由 300 降至 264 kJ。 | [数据与方法](systems/README.md) · [实机图](systems/images/dock-full.webp) |
| #531 光圈舱门 | 专用服、地面和在轨读档 | 移动中手动、拉杆均能切换 9 格。相同的 22 刻前进输入，关门时停在门前，开门时穿过。换维度和两次重启后均恢复组装时的关闭状态。 | [数据与方法](systems/README.md) · [实机图](systems/images/hatch-passed.webp) |
| 一级复用（#661、#665） | 专用服、Create、光影，`launch_fuel = "supply"` | 首次加注 1,400 kg 用 28 秒。玩家在座入轨，一级在无人母星停稳，偏差小于 1 mm。补至 1,100 kg 再堆叠上面级，预留 650 kg 保留。补满后第二次起飞，5 秒时质心距台面 264.81 m。 | [数据与方法](reuse/README.md) · [实机图](reuse/images/recovered.webp) · [堆叠](reuse/images/stack.webp) · [再发射](reuse/images/relaunch.webp) |
| 空间站（#666、#667） | 专用服、Create、双客户端，驾驶员开光影 | 两艘各 1,004 格的载人舱段对接。驾驶员穿过三道舱门往返，船主出舱加装 3 格转环，合计 2,011 格。稳定运行 437.65 秒，平均 2.000000005 rpm。维护者已人工验收通过，本轮未续跑至 10 分钟，完整重启在预演中完成。 | [数据与方法](station/README.md) · [实机图](station/images/lifting.webp) · [舱门](station/images/hatchA-28.webp) · [转环](station/images/mechanism.webp) |
| 0.4.4 存档（#662、#664） | 专用服、Create、光影，原档副本 | 在 #690 合入版本上用副本开服、完整重启。月面 281 格、箱内 8 格蓝图和 44 个铜锭保留。在轨船仍为 10 km，倾角 2°，船体和轨道数据一致，日志无错误。 | [数据与方法](upgrade/README.md) · [实机图](upgrade/images/base.webp) · [蓝图](upgrade/images/blueprint.webp) · [轨道](upgrade/images/pioneer.webp) |
| 光影截图 | Iris 1.8.14-beta.1、Sodium 0.8.13、Complementary Reimagined r5.10.1 | 已记录一级复用、双人联飞和旧存档升级。前五项现有截图为无光影画面，未补拍指定组合。 | [发射台](reuse/images/launch-pad.webp) · [空间站](station/images/lifting.webp) · [卫星基地](upgrade/images/base.webp) |

## 对接时的两处修复

- 换座期间，客户端曾将子层级的远坐标用于世界中的玩家查询。修复后保留有效的世界位置，继续接收正常的位置更新。 [#694](https://github.com/jxt159753/BlockSpaceProgram/issues/694) · [PR #696](https://github.com/jxt159753/BlockSpaceProgram/pull/696)
- 座位表晚于乘客包到达时，副座乘员曾短暂移到相距 11 m 的主座。修复后等到正确的座位信息再放置。 [#695](https://github.com/jxt159753/BlockSpaceProgram/issues/695) · [PR #697](https://github.com/jxt159753/BlockSpaceProgram/pull/697)
- 两项都在单独的修复分支处理。对照默认 3,000 格和 1,000 格的分帧门槛。本次联飞使用 1,000 格门槛。两个客户端合并后各 37 个位置样本均与服务端座位一致。

## 重启的验证范围

双人联飞预演已完成关服和重启。2,011 格、4 个节点、3 个新增方块、两位乘员及转动状态保留，27 格舱门恢复组装时的关闭状态。重启后连续 187 刻转过 112.200018°，折合 2.00000033 rpm。本次合入 #665 后的联飞只完成保存。两次的结果分开记录。

## 不装 Sable

全新专用服的 `mods/` 中只放联飞原始 JAR，未加入探针、Sable、Create 或 CC:Tweaked。日志显示 `Done (1.871s)!`。发送 `stop` 后出现 `All dimensions are saved`，进程退出码为 0。全程 0 条 `ERROR`、0 条 `FATAL`。带 Sable 的客户端日志按各项记录单独列出。
