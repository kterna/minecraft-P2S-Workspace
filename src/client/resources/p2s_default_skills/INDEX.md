# Skills 索引

每行：什么情况下读 → 文档路径。新增或修正 Skills 文档时，用 skill_upsert_subdoc 的 index_line 同步这一行。

## 开工前
- 任何建造：TOML 动作协议、工具流程、验收规则 → skills/default-builder/SKILL.md
- 设计体量、立面、屋顶、配色前的 12 条核心规则与新手错误速查 → skills/design-principles/SKILL.md
- 开间模数、奇数开间、比例、主次体量、剪影与韵律 → skills/design-principles/subdocs/composition.md
- 立面太平没阴影、门窗乱、窗台窗楣腰线、采光院落与天井 → skills/design-principles/subdocs/facade-and-depth.md
- 屋顶太薄不出挑、坡度选择、屋脊轮廓、山墙、女儿墙 → skills/design-principles/subdocs/roofs-and-eaves.md
- 材料太多、颜色打架、明度对比、渐变、装饰分级与收边 → skills/design-principles/subdocs/ornament-and-color.md
- 把需求换算成占地、层数、开间与进深 → skills/size-planner/SKILL.md
- 不知道该做多大：常见建筑的尺寸配方 → skills/size-planner/subdocs/quick-size-recipes.md
- 选占地尺寸与长宽比 → skills/size-planner/subdocs/footprint-presets.md
- 定层高（住宅主层净高 4、卧室 3）、楼板厚度与总高 → skills/size-planner/subdocs/floor-height.md
- 体量看起来别扭、头重脚轻 → skills/size-planner/subdocs/proportion-rules.md
- 划分房间、开间与功能区 → skills/size-planner/subdocs/zoning-grids.md
- 方案超出选区，需要缩放或裁剪 → skills/size-planner/subdocs/scaling-and-fit.md
- 大型建造要拆给子 Agent 并行 → skills/subagent-orchestrator/SKILL.md
- audit_build 的检查项与参数、写自定义审查检查、脚本里用 world.scan 读世界 → skills/build-audit/SKILL.md

## 风格
- 确定风格的体块、材料、屋顶与开窗语汇 → skills/style-knowledge/SKILL.md
- 中世纪乡村、木框架民居、上层出挑、街屋店面 → skills/style-knowledge/subdocs/medieval-rustic.md
- 城堡、城墙、塔楼与防御工事 → skills/style-knowledge/subdocs/medieval-castle.md
- 教堂、尖拱、阶梯扶壁、哥特各期部件 → skills/style-knowledge/subdocs/medieval-gothic.md
- 暗黑哥特、阴森宅邸 → skills/style-knowledge/subdocs/gothic-noir.md
- 农舍、谷仓、田园住宅 → skills/style-knowledge/subdocs/rustic-farmhouse.md
- 北欧维京长屋 → skills/style-knowledge/subdocs/nordic-viking.md
- 古典柱式、神庙、古罗马 → skills/style-knowledge/subdocs/classical-roman.md
- 沙漠、埃及、金字塔神庙 → skills/style-knowledge/subdocs/desert-egyptian.md
- 和风民居、庭院通用做法 → skills/style-knowledge/subdocs/japanese-general.md
- 日式民居、町屋、榻榻米模数、障子外廊深檐、草顶瓦顶 → skills/style-knowledge/subdocs/japanese-vernacular.md
- 日式神社、寺院、鸟居与参道 → skills/style-knowledge/subdocs/japanese-shrine.md
- 日式天守、城郭 → skills/style-knowledge/subdocs/japanese-castle.md
- 中式宫殿、寺庙殿堂：开间、斗栱、举折曲线、屋顶等级 → skills/style-knowledge/subdocs/chinese-royal.md
- 中式民居：北方合院、徽派马头墙天井、吊脚楼 → skills/style-knowledge/subdocs/chinese-vernacular.md
- 中式园林（园冶）：曲廊、洞门漏窗、叠山理水、借景 → skills/style-knowledge/subdocs/chinese-garden.md
- 现代极简住宅 → skills/style-knowledge/subdocs/modern-minimalist.md
- 高层、写字楼、玻璃幕墙 → skills/style-knowledge/subdocs/modern-skyscraper.md
- 生态建筑、屋顶绿化 → skills/style-knowledge/subdocs/modern-eco.md
- 赛博朋克、霓虹街区 → skills/style-knowledge/subdocs/cyberpunk.md
- 蒸汽朋克、工厂、管道与齿轮 → skills/style-knowledge/subdocs/steampunk-industrial.md
- 浮空岛、天空建筑 → skills/style-knowledge/subdocs/fantasy-floating.md
- 法师塔、魔法建筑 → skills/style-knowledge/subdocs/fantasy-magic.md
- 精灵树屋、自然融合建筑 → skills/style-knowledge/subdocs/fantasy-nature.md
- 水下城市、亚特兰蒂斯 → skills/style-knowledge/subdocs/underwater-atlantis.md
- 树、山、湖泊、洞穴等自然景观 → skills/style-knowledge/subdocs/type-landscape.md
- 雕像、人物与动物等有机造型 → skills/style-knowledge/subdocs/type-statue.md
- 车、船、飞艇等载具与机械 → skills/style-knowledge/subdocs/type-vehicle.md

## 构件
- 组件库总览、geo.* 脚本示例、脚本构件 parts.*（屋顶、门窗、楼梯、烟囱、带洞墙） → skills/component-library/SKILL.md
- 实心块、空心壳、只要四面墙 → skills/component-library/subdocs/box-modes.md
- 地板、墙面、只画轮廓的平面 → skills/component-library/subdocs/plane-modes.md
- 梁、柱、轮廓线与零散点位 → skills/component-library/subdocs/line-and-points.md
- 只有棱边的线框框架 → skills/component-library/subdocs/hollow-frame.md
- 有厚度的梁柱框架、工业风结构 → skills/component-library/subdocs/solid-frame.md
- 开窗：窗框、玻璃板连接、窗台、花盆托板、门灯 → skills/component-library/subdocs/window-module.md
- 开门：门洞、门框、门楣 → skills/component-library/subdocs/door-module.md
- 双坡屋顶、楼梯朝向、山墙收口 → skills/component-library/subdocs/roof-gable.md
- 四坡屋顶 → skills/component-library/subdocs/roof-hip.md
- 圆锥顶、穹顶、多边形屋顶 → skills/component-library/subdocs/roof-poly.md
- 螺旋楼梯、塔内楼梯 → skills/component-library/subdocs/stairs-spiral.md
- 吊灯、铁链、藤蔓等悬挂装饰 → skills/component-library/subdocs/hanging-decor.md
- 圆柱、塔身、圆形水池 → skills/component-library/subdocs/geometry-cylinder.md
- 球体、圆顶 → skills/component-library/subdocs/geometry-sphere.md
- 椭球、蛋形体 → skills/component-library/subdocs/geometry-ellipsoid.md
- 金字塔、阶梯式收分 → skills/component-library/subdocs/geometry-pyramid.md
- 多边形底面拉伸（六角亭、八角塔） → skills/component-library/subdocs/geometry-polygon.md
- 圆环、环形结构 → skills/component-library/subdocs/geometry-torus.md
- 曲线、弧线、拱的离散 → skills/component-library/subdocs/curve-bezier.md
- 植被、碎石、小装饰的随机散布 → skills/component-library/subdocs/scatter-patterns.md
- 从下载的存档或原版结构里挑选、提取精致组件（import_structure） → skills/component-library/subdocs/harvest-from-structures.md

## 室内
- 布置室内与家具的通用做法、朝向速记 → skills/interior-furniture/SKILL.md
- 房间怎么排：进门端景、动线、工位、比例、门窗对位、壁炉焦点、各类房间 → skills/interior-furniture/subdocs/room-planning.md
- 摆饰品、做桌面窗台门灯：半砖、活板门、花盆、地毯、蜡烛、灯笼的贴合与支撑 → skills/interior-furniture/subdocs/support-rules.md
- 桌子：边几、窗下薄桌、餐桌、工作台、吧台 → skills/interior-furniture/subdocs/table.md
- 椅子、凳子 → skills/interior-furniture/subdocs/chair.md
- 沙发、卡座 → skills/interior-furniture/subdocs/sofa.md
- 床、卧室 → skills/interior-furniture/subdocs/bed.md
- 衣柜、书架、箱子、展示柜 → skills/interior-furniture/subdocs/storage.md
- 厨房、灶台、橱柜 → skills/interior-furniture/subdocs/kitchen.md
- 卫生间、浴缸、洗手台 → skills/interior-furniture/subdocs/bathroom.md
- 照明与壁炉：吊灯、壁灯、落地灯、蜡烛、光照等级 → skills/interior-furniture/subdocs/lighting.md
- 庭院：野餐桌、躺椅、凉亭、花箱、喷泉、水井 → skills/interior-furniture/subdocs/outdoor.md
