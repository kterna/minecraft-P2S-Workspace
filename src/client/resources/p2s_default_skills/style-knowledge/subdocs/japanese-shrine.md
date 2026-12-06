---
name: "日式神社与寺院"
description: "神社、寺院的屋顶曲线、朱红构件的使用范围、山花、脊、鸟居与参道、灯笼的方块做法。"
---

# 日式神社与寺院

尺度：1 格 ≈ 1 m。民居做法看 `japanese-vernacular.md`，这里只写神社和寺院不同的地方。

## 和民居的区别
- **屋顶占立面一半以上**：大黑屋顶、厚重的屋脊、从檐口到屋脊“下缓上陡”的曲线、白色或红色的山花。（Morse Ch.I 开篇）
- **朱红只用在这里**：柱 `stripped_mangrove_log`、`stripped_crimson_stem` 或 `red_terracotta`；横梁同色，墙面 `white_concrete` / `calcite`。民居、町屋不用朱红。
- 台基比民居高（1.5–2 格），正面宽踏步，外廊 2–3 格宽并加 `spruce_fence` 或朱红栏杆。

## 屋顶做法
- 曲线剖面（从檐口往上，每步水平 1 格）：上半砖（升 0.5）→ 上半砖 → 楼梯（升 1）→ 楼梯 → 整块（升 1–1.5）→ 脊。不要整坡一种 1:1 楼梯。
- 出檐 2–3 格，檐下一排倒置楼梯做斗栱的意象，椽头用上半活板门。
- 入母屋山花：三角面用 `white_concrete` 或 `red_terracotta`，加 `spruce_trapdoor` 格纹；山花顶部一条深色封檐（倒置楼梯）。
- 屋脊 2 格厚 `deepslate_tiles`，两端用 `deepslate_tile_wall` 加倒置楼梯翘起作鬼瓦，脊身可夹一条白灰（`calcite`）。
- 屋面材料：`deepslate_tile_stairs` / `_slab`；铜屋顶（年代久的神社）用 `oxidized_cut_copper_stairs` / `_slab`，加 `waxed_` 前缀防止继续氧化。

## 鸟居与参道
- 鸟居：两根朱红柱（高 5–7 格，间距 4–6 格），上面两道横梁。**两道横梁之间留 1 格空**，中间立一块铭牌（`*_wall_sign` 或一块深色方块）；上梁（笠木）两端各外伸 1 格并用楼梯微微上翘，下梁（贯）只穿出柱外 1 格。横梁紧贴会远看成一整块红板。
- 柱脚一圈黑色基座（`polished_blackstone_wall` 或 `black_concrete`），柱下 1 格。
- 参道：鸟居到拜殿是一条 3 格宽的直道，`gravel` 底上铺 `smooth_stone_slab` 或 `polished_andesite_slab` 石板，两侧每隔 4–6 格对称一座石灯笼（`stone_brick_wall` 柱 + `lantern` + 楼梯或半砖做笠）。
- 手水舍：参道一侧的小亭（四柱、小屋顶），下面一个 `water_cauldron` 或石槽。

## 寺院附加
- 山门、钟楼（四柱亭 + `bell`）、多层塔（每层屋顶外挑 2 格、逐层内收 1 格，塔刹用 `iron_bars` 或 `lightning_rod` 竖立）。
- 寺院整体对称，门 → 中门 → 主殿沿轴线；庭院铺白砂（`white_concrete_powder` 不稳定会掉落，改用 `sand` 或 `smooth_sandstone`）。

## 常见错误
- 鸟居两道横梁贴在一起，或横梁两端没有外伸。
- 朱红色扩散到整片村庄的民居。
- 神社屋顶用直坡、没有曲线和厚脊。
- 参道不对称、灯笼随意摆。
