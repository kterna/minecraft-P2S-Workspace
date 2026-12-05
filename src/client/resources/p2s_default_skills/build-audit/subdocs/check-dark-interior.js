// Walkable roofed spots with block light 0, where hostile mobs can spawn. Off by default; turn on with
// checks: ['default', 'dark_interiors'] or check_lighting: true.
check('dark_interiors', {
  default: false,
  needs: ['light'],
  description: 'walkable roofed air with block light 0 (mob spawning)'
}, function (scan) {
  var dx = scan.dx, dz = scan.dz, dy = scan.dy, p = scan.pad;
  // Highest non-air core cell per column.
  var top = new Array(dx * dz);
  scan.forEach(function (i) {
    var ly = (i / scan.plane) | 0, col = i - ly * scan.plane;
    if (top[col] === undefined || ly > top[col]) { top[col] = ly; }
  });
  var dark = {};
  for (var ly = p; ly < dy - p; ly++) {
    for (var lz = p; lz < dz - p; lz++) {
      for (var lx = p; lx < dx - p; lx++) {
        var col = lz * dx + lx, i = ly * scan.plane + col;
        if (!scan.cell(i).air || top[col] === undefined || top[col] < ly + 2) { continue; }
        var head = scan.cell(i + scan.plane), floor = ly > 0 ? scan.cell(i - scan.plane) : null;
        if (!head || !head.air || head.unloaded || !floor || floor.air || !floor.full) { continue; }
        if (scan.light(i) === 0) { dark[i] = true; }
      }
    }
  }
  var seen = {}, zones = [];
  Object.keys(dark).forEach(function (key) {
    var s = Number(key);
    if (seen[s]) { return; }
    seen[s] = true;
    var queue = [s], head = 0, mn = scan.pos(s), mx = mn.slice();
    while (head < queue.length) {
      var c = queue[head++], pc = scan.pos(c);
      if (pc[0] < mn[0]) { mn[0] = pc[0]; } if (pc[0] > mx[0]) { mx[0] = pc[0]; }
      if (pc[2] < mn[2]) { mn[2] = pc[2]; } if (pc[2] > mx[2]) { mx[2] = pc[2]; }
      [[1, 0], [-1, 0], [0, 1], [0, -1]].forEach(function (d) {
        var q = scan.offset(c, d[0], 0, d[1]);
        if (q >= 0 && dark[q] && !seen[q]) { seen[q] = true; queue.push(q); }
      });
    }
    zones.push({ y: mn[1], cells: queue.length, from: mn, to: [mx[0], mn[1], mx[2]], sample: scan.pos(s) });
  });
  return zones.sort(function (a, b) { return b.cells - a.cells || a.y - b.y; });
});
