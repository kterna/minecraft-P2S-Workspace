---
name: "建筑风格规则"
description: "不同建筑风格的体块特征、材料倾向与屋顶/开窗语汇。用于风格化约束。"
---

# 建筑风格规则

## 使用目标
- 给出“风格 -> 形体与材料约束”的可执行映射。
- 在统一工作区 `[[part]]` / `[[part.action]]` 协议的前提下，控制风格一致性。

## 读取方式
1. 先确定目标风格关键词。
2. 用 `read("skills/style-knowledge/subdocs/<name>.md")` 读取对应风格卡片。
3. 再结合 `skills/size-planner/` 输出尺寸，和 `skills/interior-furniture/` 输出室内细节。

## 子文档索引
- `subdocs/modern-minimalist.md`
- `subdocs/modern-skyscraper.md`
- `subdocs/modern-eco.md`
- `subdocs/medieval-castle.md`
- `subdocs/medieval-rustic.md`：木框架民居、村舍、店面
- `subdocs/medieval-gothic.md`：教堂、修道院（Parker）
- `subdocs/japanese-general.md`
- `subdocs/japanese-shrine.md`：神社、寺院、鸟居与参道
- `subdocs/chinese-royal.md`：宫殿、寺庙、殿堂（官式）
- `subdocs/chinese-vernacular.md`：北方合院、徽派、吊脚楼
- `subdocs/chinese-garden.md`：《园冶》要点
- `subdocs/nordic-viking.md`
- `subdocs/cyberpunk.md`
- `subdocs/steampunk-industrial.md`
- `subdocs/desert-egyptian.md`
- `subdocs/rustic-farmhouse.md`
- `subdocs/gothic-noir.md`
- `subdocs/classical-roman.md`
- `subdocs/japanese-castle.md`
- `subdocs/japanese-vernacular.md`：民居、町屋、农家（Morse）
- `subdocs/fantasy-floating.md`
- `subdocs/fantasy-magic.md`
- `subdocs/fantasy-nature.md`
- `subdocs/underwater-atlantis.md`
- `subdocs/type-landscape.md`
- `subdocs/type-statue.md`
- `subdocs/type-vehicle.md`

## 风格一致性检查
- 同一建筑主要材质不超过 3–4 种（1 主 + 1 辅 + 1 点缀），框架与填充明度至少差两档。
- 立面开窗节奏保持一致，避免随机孔洞；门窗落在开间中线上。
- 屋顶形式与主体风格一致，不混用冲突语汇（见 `skills/design-principles/SKILL.md` 第 12 条）。
- 风格卡里写了“常见错误”的，动工前和完工后各对照一遍。

## 与其他 skill 的关系
- 通用构图、立面进深、屋顶、配色由 `skills/design-principles/` 提供；风格卡只写这个风格特有的东西。
- 尺度由 `skills/size-planner/` 提供。
- 家具和内饰由 `skills/interior-furniture/` 提供。
- 复杂几何与构件模板由 `skills/component-library/` 提供（通过 `ls` / `read` 按需读取）。
