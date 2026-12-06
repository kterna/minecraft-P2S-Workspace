---
name: "内饰与家具"
description: "房间规划、家具真实方块配方（桌椅床沙发收纳厨卫照明户外）与饰品贴合规则。做任何室内或庭院细节前先读。"
---

# 内饰与家具

## 先读哪份
1. `subdocs/room-planning.md`：房间怎么排，包括进门端景、动线、工位、比例、门窗对位、壁炉焦点和各类房间的组织。**先定布局，再选家具。**
2. `subdocs/support-rules.md`：半砖、活板门、花盆、地毯、蜡烛、灯笼、玻璃板的贴合和连接规则。**摆任何饰品前必读**，这里都是玩家纠正过的错误。
3. 按家具类别读配方：
   - `subdocs/table.md`：边几、窗下薄桌、餐桌、工作台、吧台、茶几
   - `subdocs/chair.md`：楼梯椅、扶手椅、长凳、吧凳、王座、卡座
   - `subdocs/bed.md`：单人床、双人床、窗下组合床、床龛
   - `subdocs/sofa.md`：沙发、L 形沙发、壁炉前起居角、阅读角
   - `subdocs/storage.md`：书架墙、衣柜、橱柜、货架、展示柜、工位带
   - `subdocs/kitchen.md`：中世纪灶台、现代厨房、中岛、餐边柜
   - `subdocs/bathroom.md`：洗手台、浴缸、淋浴、马桶
   - `subdocs/lighting.md`：吊灯、壁灯、落地灯、地灯、蜡烛、壁炉
   - `subdocs/outdoor.md`：野餐桌、躺椅、秋千、凉亭、花箱、喷泉、烤架、水井

## 配方约定
- 配方都是真实的方块 ID 和状态（`minecraft:...[...]`），片段可以直接放进同一个 `[[part]]`。坐标是局部坐标，`y=0` 是成品地面上方第一格；摆放时用 `script` 里的 `geo.translate` / `geo.rotateY(actions, quarterTurns, pivot)` / `geo.mirror` 搬到房间里。
- 旋转和镜像以 90° 为单位，并同步修正 `facing`、`hinge`、`shape`、玻璃板的四向连接；半砖的 `type` 和楼梯、活板门的 `half` 只有上下翻转时才互换。
- Minecraft 没有冰箱、微波炉这种方块：用轮廓、材质和水让人认出用途，不要编造方块名。版本敏感的方块（`iron_chain`/`chain`、`chiseled_bookshelf`、`decorated_pot`、`candle`、`*_shelf`、铜灯）不确定时先 `describe_block_state`。

## 朝向速记
- 楼梯 `facing` 指向高的靠背一侧；坐的人面朝相反方向。
- 打开的活板门贴在与 `facing` 相反的边缘（`facing=north,open=true` 贴南边）。
- 床的 `facing` 指向床头，`part=head` 在 `facing` 那一端。
- 墙上的方块（`wall_torch`、`*_wall_sign`、拉杆 `face=wall`）贴在与 `facing` 相反方向的那格墙上。

## 预制件和配方的分工
- 手工费时、换个房间还能原样摆的小件（1–3 格宽：壁炉、洗手台、写字台、灶台、灯具、雕塑）存成预制件，用 `place_prefab` 摆放。
- 随房间尺寸变化的东西（整段柜台、书架墙、长桌、床组）按配方现场生成，不存固定尺寸的预制件。
- 想要更精致的件：先从参考建筑里收割（`skills/component-library/subdocs/harvest-from-structures.md`）。

## 完成前检查
- 每个房间：主景清楚、动线通畅、门内外各留 1 格、箱子上方是空气、床能走到床侧。
- 每件饰品：下方支撑面贴合（`support-rules.md` 的速查表）。
- 夜间：地面方块光照 ≥ 8，楼梯和门口有灯，灯不在通行净空里。
- 自动审查只代表结构规则通过；外观和通行要看实景近景。
