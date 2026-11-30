---
name: "内饰与桌椅组件"
description: "内饰、桌椅与功能家具的可组合模板。基于 [[part]] / [[part.action]] 与 geo.* 变换实例化局部构件。"
---

# 内饰与桌椅组件

## 使用目标
- 处理室内细节：桌、椅、床、收纳、灯具、厨卫与户外家具点位。
- 输出“可重复实例化”的局部构件 `[[part.action]]` 片段，配合 `set_part` 或 `script`（`geo.translate` / `geo.rotateY` / `geo.mirror`）摆放到目标房间。

## 读取方式
1. 先确认目标家具类别，再用 `ls skills/interior-furniture/subdocs` 确认文件。
2. 通过 `read("skills/interior-furniture/subdocs/<name>.md")` 读取具体模板。
3. 按工作区局部坐标平移/旋转后，通过 `set_part`、`edit` 或 `script`（`ws.load` / `ws.save`）写入当前文件。

## 子文档索引
- `subdocs/table.md`
- `subdocs/chair.md`
- `subdocs/bed.md`
- `subdocs/sofa.md`
- `subdocs/storage.md`
- `subdocs/kitchen.md`
- `subdocs/bathroom.md`
- `subdocs/lighting.md`
- `subdocs/outdoor.md`

## 组件复用规范
- 组件先按局部坐标定义（原点为组件锚点）。
- 摆放多套同款家具时优先使用 `script` + `geo.translate` / `geo.rotateY(actions, quarterTurns, pivot)` / `geo.mirror`。
- 旋转以 90 度离散处理，并同步修正 `facing`（以及方块状态中的朝向属性）。

## 联动建议
- 若需要更复杂框架、曲线或几何体组件，读取 `skills/component-library/SKILL.md` 及对应 `subdocs/*.md`。
