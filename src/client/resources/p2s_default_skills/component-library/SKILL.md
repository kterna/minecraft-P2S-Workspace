---
name: "组件库与高级示例"
description: "建筑组件与几何模板库。通过 ls/read 读取 skills/component-library/subdocs/ 下的 [[part]] 片段与 geo.* 脚本示例。"
---

# 组件库与高级示例

## 使用方式
1. 先用 `ls skills/component-library/subdocs` 查看全部子文档。
2. 按需调用 `read("skills/component-library/subdocs/<name>.md")` 读取具体组件或几何模板。
3. 在模板基础上替换 `[palette]` 键或方块 ID，通过 `set_part`、`write`、`edit` 写入 `[[part]]` / `[[part.action]]`，或用 `script`（`geo.*` + `ws.load` / `ws.save`）生成并平移实例化。

## 脚本参数化构件 `parts.*`
每次 `script` 运行前都会先加载 `subdocs/parts.js`，再按文件名顺序加载 `subdocs/parts-*.js`。每个函数返回动作数组，可直接交给 `set_part`、塞进 `ws.load` 得到的 part，或先用 `geo.translate` / `geo.rotateY` 变换。

```js
const doc = ws.load('workspace/house.toml');
const roof = parts.gableRoof({from: [0, 6, 0], to: [10, 6, 8], block: 'minecraft:spruce_stairs',
  ridgeBlock: 'minecraft:spruce_slab', gable: 'minecraft:spruce_planks', overhang: 1});
const front = [].concat(
  parts.door({at: [5, 1, 0], facing: 'north', block: 'minecraft:spruce_door', lintel: 'minecraft:stripped_spruce_log'}),
  parts.window({at: [2, 2, 0], facing: 'north', width: 2, height: 2, glass: 'minecraft:glass_pane',
    sill: 'minecraft:spruce_stairs', shutters: 'minecraft:spruce_trapdoor'}));
doc.parts.push({name: 'roof', priority: 30, actions: roof});
doc.parts.push({name: 'front_openings', priority: 40, actions: front});
ws.save('workspace/house.toml', doc);
```

| 函数 | 作用 |
|---|---|
| `parts.gableRoof({from, to, block, ridge?, overhang?, ridgeBlock?, gable?})` | 双坡楼梯屋顶；`ridge` 为 `'x'`/`'z'`（默认长边），奇数宽度用 `ridgeBlock`（半砖）封脊，`gable` 填山墙三角 |
| `parts.hipRoof({from, to, block, overhang?, top?})` | 四坡屋顶，每层一圈朝内的楼梯，`top` 收顶；转角形状在应用时自动修正 |
| `parts.window({at, facing, width?, height?, glass, frame?, sill?, shutters?})` | 窗：`at` 为从外面看左下角的玻璃格；可选窗框、倒置楼梯窗台、两侧打开的活板门百叶 |
| `parts.door({at, facing, block, double?, frame?, lintel?})` | 门（含上下两半与铰链），`double` 为对开门；`facing` 为从门里走出去时看的方向 |
| `parts.wallWithOpenings({from, length, height, facing, block, openings:[{offset, width, height, sill?, fill?}]})` | 带门洞/窗洞的直墙，洞口默认填空气 |
| `parts.stairs({from, dir, height, block, width?, support?})` | 直跑楼梯，向 `dir` 方向每格升高 1，`support` 填实下方 |
| `parts.chimney({at, height, block, size?, top?})` | 烟囱，`top` 可放营火冒烟或台阶封顶 |
| `parts.floor({from, to, block, border?})`、`parts.pillars({from, to, every, height, block})` | 地板（可加边框）、等间距立柱 |
| `parts.withProps(block, 'half=top')`、`parts.DIRS` / `RIGHT` / `OPPOSITE` | 拼方块状态、方向工具 |

注意：
- 方向参数一律用 `'north'`/`'south'`/`'west'`/`'east'`；朝向通过动作的 `facing` 字段设置，所以楼梯可以传色板键。门、倒置楼梯等需要额外状态的必须传完整方块 ID（如 `minecraft:oak_door`），色板键加 `[...]` 在工作区文件里无效。
- 不要在脚本里把局部变量命名为 `parts`，否则会遮住构件库。
- 想改某个构件的默认做法：玩家可以直接编辑 `subdocs/parts.js`；Agent 不能改内置脚本，应写 `subdocs/parts-<名字>.js`（`skill_upsert_subdoc`），它在 `parts.js` 之后加载，可新增构件或重新定义同名函数。加载失败的文件会被跳过，并在脚本输出里给出警告。

## 从参考建筑收割组件
玩家想要精致、细节多的组件，或对现有组件库不满意时，不要凭空堆。先用 `list_structures` / `import_structure` 导入玩家下载的存档或原版结构模板，近看后用 `confirm_variants` 请玩家挑选，再用 `extract_prefab`（带 `front_facing`、`anchor`）提取。完整流程见 `subdocs/harvest-from-structures.md`。

## 什么值得做成预制件
- **存细节，不存主体**：墙长、屋顶跨度、楼梯层差会随房子变，用 `parts.*` 按尺寸生成。值得存成预制件的是手工费时、换个房间还能原样摆的小件：1–3 格宽、1–2 格深的家具、灯具、饰品、雕塑、招牌、设施接口。
- **按覆盖面选件，不按件数**：先列用途（导向、照明、收纳补给、设备、连接收口、生态、叙事）和安装方式（落地、靠墙、顶挂、嵌地、水下），优先做能跨三个以上领域使用的件；换色不算新件。
- **外观先过关**：不看标签也能认出用途（推车要有轮毂和把手，水泵出水嘴对着水盆）。至少看一个正面近景和一个侧前近景。

## 预制件验收
- 提取时写明 `front_facing` 和 `anchor`（落地件用底面中心，靠墙件用贴墙一侧的底部中心）；描述里写安装面、前向、需要的净空，以及哪些是真实可用的方块、哪些只是造型。
- 提取范围只框组件本身，不带展台、测试地板和支撑墙；需要的承托（托架、台座）随组件一起提取。
- **吊挂和依附件要带上吊点**：洞穴藤蔓、垂泪藤、锁链、`hanging=true` 的灯笼、悬挂告示牌、孢子花的支撑在它们上方；框到吊点下面就截断了，复摆时植物会直接掉落。包围盒往上多框一格，或在描述里写明“需上方整面承托”。
- **复摆后少了方块，重放不会补回**：工作区文件没变时 `place_prefab` / `set_part` 会返回 “Identical to the committed version”，不改世界。先删掉这个部件（或删除试摆文件）再放一次；同时把缺的承托补进预制件。
- 换个位置复摆，至少做一次 `rotate=90`，一次 `mirror`，一次 `palette_override`：检查门的上下半和铰链、床头尾、`hanging=true`、楼梯和活板门的朝向。
- 视觉接触比结构审查更重要：墙块叠在下半砖上、花盆放在下半砖上都会露缝，审查不一定报。
- 有通行接口的件（门、楼梯、院门）单独检查净空：入口、每个踏步、落脚点上方 2 格不能有灯或饰品。
- 栅栏、玻璃板、石墙的连接和楼梯转角在应用到世界时按实际邻居重算，所以预制件里存的连接只是源快照；拼接后看实景确认。

## 子文档索引
- `subdocs/box-modes.md`：实心、空壳、四面墙。
- `subdocs/plane-modes.md`：平面与轮廓面。
- `subdocs/line-and-points.md`：线段与点集细节。
- `subdocs/hollow-frame.md`：线框框架（仅棱边）。
- `subdocs/solid-frame.md`：实心框架（有厚度梁柱）。
- `subdocs/window-module.md`：窗组件模板。
- `subdocs/door-module.md`：门洞组件模板。
- `subdocs/roof-gable.md`：双坡屋顶模板。
- `subdocs/roof-hip.md`：四坡屋顶模板。
- `subdocs/stairs-spiral.md`：螺旋楼梯（`[[part]]` + `geo.spiral`）。
- `subdocs/geometry-cylinder.md`：圆柱体（`[[part]]` + `geo.cylinder`）。
- `subdocs/geometry-sphere.md`：球体/穹顶（`[[part]]` + `geo.sphere` / `geo.dome`）。
- `subdocs/geometry-pyramid.md`：金字塔模板。
- `subdocs/geometry-polygon.md`：多边形体模板。
- `subdocs/geometry-torus.md`：环形体（`[[part]]` + `geo.torus`）。
- `subdocs/curve-bezier.md`：贝塞尔曲线与拱门（`geo.bezier` / `geo.arch`）。
- `subdocs/scatter-patterns.md`：散布点位模板。
- `subdocs/geometry-ellipsoid.md`：椭球体（`[[part]]` + `geo.fromVoxels`）。
- `subdocs/hanging-decor.md`：悬挂装饰模板（单点/环形）。
- `subdocs/roof-poly.md`：多边形/圆锥/穹顶屋顶（`[[part]]` + `geo.cone` / `geo.dome`）。
- `subdocs/parts.js`：脚本参数化构件库（见上文 `parts.*`）。
- `subdocs/harvest-from-structures.md`：从存档和原版结构里挑选、提取精致组件。

## 约束
- 动作仅使用 `box` / `plane` / `line` / `points`（禁止 `fill` / `frame` / `set`）。
- 示例坐标均为局部坐标；在 `script` 中可通过 `geo.translate`、`geo.rotateY`、`geo.mirror` 变换后由 `ws.save` 写回工作区文件。
