# 光滑整流罩板验收

Minecraft 1.21.1、NeoForge 21.1.267、Sable 2.0.6 专用服，Java 21.0.13。客户端使用 Mesa llvmpipe。光影组使用 Sodium 0.8.13、Iris 1.8.14-beta.1 和 Complementary Reimagined r5.5.1 的 Potato 预设。

## 外形

截图为 1920×1080。各组使用相同的侧面平视和 30° 俯视机位。圆角对照用罩板收尖。光滑试件的顶层宽 3 m，接长 4.5 m 的尖拱罩头。5×5 试件在宽层内从 5 m 收到 3 m。两种实测试件都用 0.5 m 宽的金块载荷。

| 试件 | 原版平视／俯视 | Iris 平视／俯视 |
| --- | --- | --- |
| 3×3 圆角 | [平视](plain/before-3-side.webp) · [俯视](plain/before-3-above.webp) | [平视](iris/before-3-side.webp) · [俯视](iris/before-3-above.webp) |
| 3×3 光滑 | [平视](plain/smooth-3-side.webp) · [俯视](plain/smooth-3-above.webp) | [平视](iris/smooth-3-side.webp) · [俯视](iris/smooth-3-above.webp) |
| 5×5 圆角 | [平视](plain/before-5-side.webp) · [俯视](plain/before-5-above.webp) | [平视](iris/before-5-side.webp) · [俯视](iris/before-5-above.webp) |
| 5×5 光滑 | [平视](plain/smooth-5-side.webp) · [俯视](plain/smooth-5-above.webp) | [平视](iris/smooth-5-side.webp) · [俯视](iris/smooth-5-above.webp) |

从 5×5 罩内可以看到完整的金块载荷。中空层没有生成内壁或封口。按原型的 2 m 宽、3 m 高的载荷也做了罩内复测。 [罩内截图](plain/smooth-5-interior.webp) · [2 m 载荷](plain/smooth-5-payload.webp)

## 组装与分级

在 AMD EPYC 9V74 的专用服上预热 12 次后测量 31 次组装预览。耗时包含船体捕获、分组、剖面生成和布局校验。顶点数为客户端提交的四边形顶点数。生产网格按层生成，以便沿用罩板贴图并保留各层颜色。

| 试件 | 圆角预览中位数 | 光滑预览中位数 | 光滑预览 P90 | 每瓣顶点数 | 原型每瓣顶点数 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 3×3 | 2.132 ms | 1.683 ms | 3.748 ms | 2,016 | 1,632 |
| 5×5 | 1.292 ms | 1.254 ms | 3.938 ms | 2,112 | 1,824 |

3×3 的 0.5 m 宽载荷组沿南北抛离，5×5 的 2 m 宽载荷组切换为东西。服务端逐片比较抛离前后的剖面、切面、罩头和颜色。两瓣数据完全相同。客户端收到残骸子层级后仍按保存的局部网格绘制。 [南北抛离](plain/stage-north-south.mp4) · [东西抛离](plain/stage-east-west.mp4)

## 存档与拆回

3×3 蓝图从发射台生成后，通过 `/bsp_ship orbit` 将飞船写入轨道存档。通过 `/bsp_ship position` 恢复为同 UUID 的飞船实体。完整停止专用服并重启后，飞船的 41 块有效罩板仍为 `hidden`，两瓣的剖面、切面和颜色校验值一致。

拆回另一艘停稳的 3×3 试件后，41 块罩板都恢复为 `smooth`。重新组装的两瓣数据与原来一致。单独放到世界内的 `hidden` 罩板也会恢复为 `smooth`。 [拆回方块](plain/dismantled-3.webp) · [重新组装](plain/rebuilt-3.webp)

客户端和专用服都只装本模组时，发射台生成的静态飞船仍显示光滑外壳。从修改前的 `492fe7d` 构建保存的圆角飞船实体和蓝图均可载入。 [光滑静态飞船](no-sable/static-3-above.webp) · [旧蓝图发射](no-sable/legacy-static-5-side.webp) · [旧飞船读档](no-sable/legacy-save-492fe7d.webp)
