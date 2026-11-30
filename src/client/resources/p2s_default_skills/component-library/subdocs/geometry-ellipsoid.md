---
name: "椭球体近似"
description: "通过多层变半径环形轮廓近似椭球体（三轴半径不同的球）。"
---

# 椭球体近似

以下示例采用标准工作区 `[[part]]` / `[[part.action]]` 片段，可用于 `workspace/*.toml`（`write`）、`set_part` 或 `script`（`ws.load` / `ws.save` / `geo.*`）。

## 与球体的区别
- 球体三轴相等 `rx = ry = rz`
- 椭球体三轴可不同：`ry < rx,rz` 扁平穹顶，`ry > rx,rz` 高蛋形
- 每层环形点位的半径按椭圆公式缩放

## 扁平穹顶（rx=5, ry=3, rz=5）分层思路
- `y=0`：最大环 r=5
- `y=±1`：r≈4.7
- `y=±2`：r≈3.3
- `y=±3`：顶点

## 示例（扁平穹顶，节选）
```toml
[[part]]
name = "ellipsoid_flat_dome"
priority = 0

[[part.action]]
type = "points"
block = "shell"
at = [[5, 0, 0], [0, 0, 5], [-5, 0, 0], [0, 0, -5], [4, 0, 3], [3, 0, 4], [-4, 0, 3], [-3, 0, 4], [4, 0, -3], [3, 0, -4], [-4, 0, -3], [-3, 0, -4]]

[[part.action]]
type = "points"
block = "shell"
at = [[5, 1, 0], [0, 1, 5], [-5, 1, 0], [0, 1, -5], [4, 1, 3], [3, 1, 4], [-4, 1, 3], [-3, 1, 4]]

[[part.action]]
type = "points"
block = "shell"
at = [[3, 2, 0], [0, 2, 3], [-3, 2, 0], [0, 2, -3], [2, 2, 2], [-2, 2, 2], [2, 2, -2], [-2, 2, -2]]

[[part.action]]
type = "points"
block = "shell"
at = [[0, 3, 0]]
```

## 高蛋形（rx=3, ry=6, rz=3）示例（节选）
```toml
[[part]]
name = "ellipsoid_tall_egg"
priority = 0

[[part.action]]
type = "points"
block = "shell"
at = [[3, 0, 0], [0, 0, 3], [-3, 0, 0], [0, 0, -3], [2, 0, 2], [-2, 0, 2], [2, 0, -2], [-2, 0, -2]]

[[part.action]]
type = "points"
block = "shell"
at = [[3, 1, 0], [0, 1, 3], [-3, 1, 0], [0, 1, -3]]

[[part.action]]
type = "points"
block = "shell"
at = [[3, 2, 0], [0, 2, 3], [-3, 2, 0], [0, 2, -3]]

[[part.action]]
type = "points"
block = "shell"
at = [[2, 3, 0], [0, 3, 2], [-2, 3, 0], [0, 3, -2]]

[[part.action]]
type = "points"
block = "shell"
at = [[2, 4, 0], [0, 4, 2], [-2, 4, 0], [0, 4, -2]]

[[part.action]]
type = "points"
block = "shell"
at = [[1, 5, 0], [0, 5, 1], [-1, 5, 0], [0, 5, -1]]

[[part.action]]
type = "points"
block = "shell"
at = [[0, 6, 0]]
```

## v2 script（推荐）
可用体素采样加 `geo.fromVoxels(...)` 生成平滑椭球外壳（`rx, ry, rz` 可不同）：
```javascript
var pts = [];
var rx = 5, ry = 3, rz = 5;
for (var y = 0; y <= ry; y++) {
  for (var x = -rx; x <= rx; x++) {
    for (var z = -rz; z <= rz; z++) {
      var d = (x*x)/(rx*rx) + (y*y)/(ry*ry) + (z*z)/(rz*rz);
      if (d <= 1.0 && d >= 0.55) pts.push([10 + x, 6 + y, 10 + z]);
    }
  }
}
var actions = geo.fromVoxels(pts, "shell");
```

## 迁移说明
- 对应外部项目 `drawEllipsoid` 的近似思想。
- 相比球体，需按三轴独立缩放每层半径。
