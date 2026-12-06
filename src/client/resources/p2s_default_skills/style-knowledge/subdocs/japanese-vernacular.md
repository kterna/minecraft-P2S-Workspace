---
name: "日式民居"
description: "日式民居、町屋、农家的结构、榻榻米模数、障子、外廊、深檐、草顶与瓦顶、玄关、床之间、土蔵与庭园（依据 Morse《Japanese Homes and Their Surroundings》）。"
---

# 日式民居

尺度：1 格 ≈ 1 m，门洞 1×2。括号里是 Morse 原书章节。

## 一眼要认出的特征
- 地板架高 1 格、柱立在础石上；深檐盖住外廊；推拉屏代替墙和窗；屋脊做得最用心。
- 木料只用本色或黑色，**民居不用朱红**（朱红只属于神社、寺院、宫殿）。

## 结构与平面
- **础石 + 架空地板**：每根柱下一块础石（`cobblestone`、`andesite` 或露出半格的 `polished_andesite_slab`），柱间留空或用竖排 `spruce_trapdoor` 封裙，不砌连续石墙。室内地面比室外高 1 格，大宅和寺院 1.5–2 格，前面 1–2 级踏步。（Ch.I）
- **柱网就是房间网**：每个房间转角都露一根柱，用 `stripped_spruce_log` / `stripped_oak_log`，乡野风用带皮 `spruce_log`。柱距 2–4 格，按榻榻米模数取。（Ch.I）
- **榻榻米模数**：1 叠 = 1×2 格。四叠半约 3×3，六叠 3×4，八叠 4×4，十叠 4×5。房间做成矩形，尺寸是叠数的倍数。席面用 `hay_block` 或 `bamboo_mosaic`，边框一圈 `spruce_slab` 或深色木。（Ch.I、Ch.III）
- **室内低矮**：横楣（鸭居）高 2 格，正好是门洞；天花在地板上方 3 格。楣与天花之间那一格做欄間：`bamboo_fence`、半开的 `spruce_trapdoor` 格子。不要做 4–5 格高的西式房间。（Ch.III、Ch.IV）
- **木料本色、构件外露**：梁、椽露明，可以横放一根带皮的 `oak_log` 当弯梁。（Ch.I、Ch.III）

## 推拉屏与外廊
- 一扇屏 ≈ 1 宽 × 2 高。
  - 障子（外侧，白纸透光）：`white_stained_glass_pane`，或白墙外贴一排竖立的 `spruce_trapdoor` 做格栅，或竖排 `birch_trapdoor`。
  - 襖（内侧，厚纸）：`white_concrete` / `smooth_quartz` 墙面加 `spruce_trapdoor` 边框，可挂画。
  - 不用整面玻璃窗、铁栏窗和摆动木门；室内的“门”是敞开的 1×2 洞或活板门。（Ch.I、Ch.III）
- **外廊（缘側）必不可少**：民居宽 1 格，寺院和大宅 2–3 格；廊面与室内同高，或用下半砖低半格。普通住宅不加栏杆。（Ch.V）
- **障子必须退在檐内**；廊外缘可以加一排雨户（`spruce_trapdoor`，白天打开）。（Ch.V）

## 屋顶
- **深檐**：檐口超出墙线 2–3 格（廊宽 + 再出 1 格）。椽头用上半 `spruce_trapdoor` 或横排 `spruce_fence` 表现。主檐下面可以再加一道单坡小披檐（庇），用 `spruce_slab` 或 `spruce_stairs`，下面立细柱或用倒置楼梯斜撑。（Ch.I、Ch.II）
- **三种屋面**：
  - 瓦葺（町屋、城镇）：`deepslate_tile_stairs` / `deepslate_tile_slab`，下面 1–2 排用半砖（缓），往上用楼梯，整体偏缓。
  - 板葺：`spruce_slab` 或 `dark_oak_slab` 做缓坡。
  - 草葺（农家）：屋面厚 2 格的 `hay_block`，坡度陡于 45°；脊下的上 1/3 做成小山墙三角（入母屋），往下融进四坡。不做折线（孟莎）屋顶。（Ch.II）
- **屋脊是外观重点**：脊高 1 格（大屋 1–2 格）。草顶脊压一排 `deepslate_tile_slab` 或横放 `bamboo_block`；瓦脊用 `deepslate_tiles`，两侧加 `calcite` / `white_concrete` 白灰条，两端用 `deepslate_tile_wall` 或倒置楼梯翘起作鬼瓦。屋脊不能只是两坡楼梯的交线。（Ch.II、Ch.V）
- **滴水石带**：沿屋檐投影线在地面铺 1 格宽的 `gravel`、`cobblestone` 或 `tuff`，外侧用石半砖收边。（Ch.II）

## 外墙与附属建筑
- 上段 `white_concrete` / `calcite`，下段 1–1.5 格 `dark_oak_planks` 竖板（焼杉）或深色石；海鼠壁 = `deepslate_tiles` 与白墙交错。（Ch.I）
- **临街朴素、庭园精致**：临街一面用竖板墙、格子窗（竖排 `spruce_trapdoor`），少开口；大外廊、障子和床之间朝后院或侧院。（Ch.I）
- **玄关**：进门是一块 2×2 以上、比室内低 1 格的土间（`packed_mud`、`coarse_dirt`、`mud_bricks`），用 1 级 `spruce_slab` 上到木地板。大宅入口外凸 2–3 格，自带小山墙屋顶。（Ch.V）
- **床之间**：在客厅侧墙（与外廊垂直的那面）外凸 1 格深、2+2 格宽的龛：一半是床之间（地面半砖抬高，挂一幅画，放一个盆栽），一半是违棚（上下错位的半砖搁板 + 下方活板门柜门），中间立一根带皮的 `cherry_log` 或 `oak_log` 当床柱。（Ch.I、Ch.III）
- **土蔵**：独立的 5×7 或 5×9 小楼，墙厚 2 格，白墙配海鼠壁下段，1×1 小窗用 `iron_trapdoor`，厚重瓦顶白脊。比主屋更“实”，形成虚实对比。（Ch.I）

## 围墙与庭园
- 竹篱 `bamboo_fence`（1.5–2 格高），或 2 格高土墙（`mud_bricks` / 白墙）顶上加 `deepslate_tile_stairs` 双坡小瓦顶。正式门：两根粗柱 + 横梁 + 小瓦顶，门洞 2–3 格宽。（Ch.I、Ch.V）
- **庭园贵在克制**：不规则小池（岸用 `mossy_cobblestone`、`tuff`），小池也要一座桥，2–3 格高的小土山，石灯笼（`stone_brick_wall` 柱 + `lantern` + 楼梯或半砖做笠），苔地上间隔 1 格的踏石，常绿为主、樱花只点缀。（Ch.VI）
- 茶室 3×3 或 4×4，入口是 1×1 的躙口（活板门），屋顶草葺或木板，柱用带皮原木。（Ch.VI）

## 常见错误
- 民居用朱红柱；鸟居放在民宅门口（鸟居属于神社）。
- 四坡都是同一种 1:1 楼梯、没有出檐、没有屋脊。
- 层高 4–5 格、整面玻璃窗、摆动木门。
- 石砌连续墙基、地板贴地。
- 房间不规则，尺寸不是 1×2 的倍数；障子暴露在檐外；床之间开在面向外廊的墙上。
- 庭园里樱花、鸟居、红桥一股脑堆满；套用中式彩画、龙吻、高翘翼角。
