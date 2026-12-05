// Cells written by more than one workspace file. Overlap is allowed (the later / higher-priority file wins),
// so this is off by default; turn it on with checks: ['default', 'file_overlaps'] when files should not fight.
check('file_overlaps', {
  default: false,
  needs: ['owners'],
  description: 'cells written by several workspace files (the last one listed wins)'
}, function (scan) {
  var groups = {}, order = [];
  scan.overlaps.forEach(function (item) {
    var cell = item[0];
    if (!scan.inCore(cell)) { return; }
    var files = item.slice(1).map(function (o) { return scan.owners[o]; });
    var key = files.join(' > ');
    var g = groups[key];
    if (!g) {
      g = groups[key] = { files: files, winner: files[files.length - 1], cells: 0, sample: scan.pos(cell) };
      order.push(key);
    }
    g.cells++;
  });
  var out = order.map(function (k) { return groups[k]; }).sort(function (a, b) { return b.cells - a.cells; });
  if (scan.overlapCount > scan.overlaps.length) {
    out.forEach(function (g) { g.note = 'counts cover the first ' + scan.overlaps.length + ' overlapping cells'; });
  }
  return out;
});
