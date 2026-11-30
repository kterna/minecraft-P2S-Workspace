---
name: "组件库与高级示例"
description: "建筑组件与几何模板库。通过 ls/read 读取 skills/component-library/subdocs/ 下的 [[part]] 片段与 geo.* 脚本示例。"
---

# 组件库与高级示例

## 使用方式
1. 先用 `ls skills/component-library/subdocs` 查看全部子文档。
2. 按需调用 `read("skills/component-library/subdocs/<name>.md")` 读取具体组件或几何模板。
3. 在模板基础上替换 `[palette]` 键或方块 ID，通过 `set_part`、`write`、`edit` 写入 `[[part]]` / `[[part.action]]`，或用 `script`（`geo.*` + `ws.load` / `ws.save`）生成并平移实例化。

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

## 约束
- 动作仅使用 `box` / `plane` / `line` / `points`（禁止 `fill` / `frame` / `set`）。
- 示例坐标均为局部坐标；在 `script` 中可通过 `geo.translate`、`geo.rotateY`、`geo.mirror` 变换后由 `ws.save` 写回工作区文件。
