# 命令与权限

权限等级 0 表示无需管理员权限。表中的驾驶员、船主、单人存档房主和在线玩家限制依然适用。尖括号表示必填参数，方括号表示可选参数。

| 命令 | 权限等级 | 用途 |
| --- | --- | --- |
| `/bsp_dock` | 0，当前驾驶员 | 列出正在驾驶的飞船的对接连接编号 |
| `/bsp_dock arm` | 0，船主驾驶时。其他驾驶员需要 2 | 重新启用该船上暂停的对接口 |
| `/bsp_dock release <编号>` | 0，船主驾驶时。其他驾驶员需要 2 | 解除指定连接，编号从 1 开始 |
| `/bsp_dock ship <飞船UUID>` | 2 | 列出当前维度内指定飞船的连接 |
| `/bsp_dock ship <飞船UUID> arm` | 2 | 重新启用指定飞船上暂停的对接口 |
| `/bsp_dock ship <飞船UUID> release <编号>` | 2 | 解除指定飞船的对应连接 |
| `/bsp_facility get` | 0，玩家 | 查看自己的设施等级与上限 |
| `/bsp_facility get <玩家>` | 2 | 查看指定在线玩家所用的设施等级与上限 |
| `/bsp_facility set <玩家> <设施> <等级>` | 2 | 设置指定在线玩家所属队伍或个人的等级 |
| `/bsp_bench render <场景> [预热秒数] [采样秒数]` | 2，在线玩家 | 测量渲染性能 |
| `/bsp_bench ships <船数> <每船零件数> <状态> [预热秒数] [采样秒数]` | 2，在线玩家 | 生成并测量飞船压力场景 |
| `/bsp_bench station <格数> [采样刻数]` | 2，创造模式玩家 | 建造 16000、32000 或 64000 格参考空间站并测量耗时，需要 Sable |
| `/bsp_bench station stop` | 2 | 提前结束空间站测量 |
| `/bsp_bench clear` | 2，在线玩家 | 取消测量、清理场景并恢复玩家 |
| `/bsp_warp` | 0，未开放联机的单人存档房主 | 显示当前时间加速倍率 |
| `/bsp_warp faster` | 0，未开放联机的单人存档房主 | 提高一档。5 倍及以上需要站在地面、坐在已着陆且静止的飞船内，或随船在轨滑行 |
| `/bsp_warp slower` | 0，未开放联机的单人存档房主 | 降低一个档位 |
| `/bsp_warp stop` | 0，未开放联机的单人存档房主 | 立即恢复常速 |
| `/bsp_warp to <轨道秒>` | 0，未开放联机的单人存档房主 | 满足轨道时钟加速条件时，快进到指定的未来时刻 |
| `/bsp_ship position <飞船UUID> <x> <y> <z> <vx> <vy> <vz>` | 2 | 将无人飞船放到当前维度内的指定位置和速度 |
| `/bsp_ship orbit <飞船UUID> <天体ID> <半通径m> <偏心率> <倾角> <升交点经度> <近地点幅角> <平近点角>` | 2 | 将无人飞船放入指定轨道，角度用度 |
| `/bsp_ship remove <飞船UUID>` | 2 | 删除已加载的飞船或按轨道数据运行的飞船。不返还物品 |
| `/bsp_star_system` | 2，单人存档房主无需权限等级 | 查看当前天体配置、种子、卫星轨道根数和转移时间 |
| `/bsp_surface_map regenerate [<维度>]` | 2 | 后台重建指定维度的地表颜色图。省略维度时重建所有符合条件的维度 |
| `/bsp_surface_map cell <x> <z>` | 2 | 查询当前维度颜色图对应网格的生物群系 ID |
| `/bsp_web_preview <飞船UUID> public` | 0，船主 | 允许网页预览公开飞船 |
| `/bsp_web_preview <飞船UUID> private` | 0，船主 | 撤回飞船的公开标记 |

`/bsp_dock`、`/bsp_warp to`、`/bsp_ship position` 和 `/bsp_ship orbit` 需要服务端安装 Sable。`/bsp_dock` 的船主权限以当前整船的记录为准。网页预览的实际可见范围还受服务端配置约束。 [飞船对接](flight.md#对接与解除对接) · [时间加速](orbit.md#时间加速) · [无人飞船调试](flight.md#调试命令) · [网页轨道预览](web-orbit-preview.md)

`/bsp_ship remove` 可以查找各维度内已加载的飞船，也能删除没有实体的轨道记录。座位上有玩家时会拒绝删除。命令直接执行，服务端脚本可以取消。未安装 Sable 时也可以删除静态飞船。 [删除飞船](vab.md#删除飞船) · [删除事件](flight-kubejs.md#飞船删除事件)

设施 ID 为 `assembly_table` 和 `launch_pad`，等级从 1 开始。基准场景为 `empty`、`armor_stands`、`parts` 和 `all`。飞船状态为 `landed` 或 `drifting`，后者需要 Sable。 [设施等级与上限](facility.md) · [性能基准命令](benchmark.md) · [地表颜色图](sky.md)
