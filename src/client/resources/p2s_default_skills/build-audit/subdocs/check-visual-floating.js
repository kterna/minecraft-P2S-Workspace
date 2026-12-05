// Parts that are technically connected but look like they float: they reach the rest of the build or the
// ground only through blocks without collision (torches, plants, signs, buttons, vines) or through water.
// floating_islands already reports parts with no contact at all, so those are skipped here.

// Blocks that are meant to rest on water or hang free; edit to taste.
var VISUAL_FLOAT_OK = ['minecraft:lily_pad'];

check('visual_floating', {
  default: true,
  description: 'parts held only by torches, plants, signs, water or other blocks without collision'
}, function (scan) {
  var structural = structuralComponents(scan);
  var structuralOf = scan.memo.structuralOf;
  var solid = scan.components(function (i, e) { return e.collision; });
  if (!solid.length) { return []; }
  var anyAnchored = false, largest = null;
  solid.forEach(function (c) {
    c.anchored = c.touches.some(function (q) {
      var e = scan.cell(q);
      return !scan.inCore(q) && e.collision && !e.unloaded;
    });
    if (c.anchored) { anyAnchored = true; }
    if (!largest || c.size > largest.size) { largest = c; }
  });
  var out = [];
  solid.forEach(function (c) {
    if (c.anchored || (!anyAnchored && c === largest)) { return; }
    var whole = structural[structuralOf[c.cells[0]]];
    if (!whole || whole.floating) { return; }
    var allOk = c.cells.every(function (i) { return VISUAL_FLOAT_OK.indexOf(scan.cell(i).id) >= 0; });
    if (allOk) { return; }
    var held = [];
    c.touches.forEach(function (q) {
      var e = scan.cell(q);
      if (!e.air && !e.collision && held.indexOf(e.id) < 0 && held.length < 4) { held.push(e.id); }
    });
    out.push({
      size: c.size, from: c.from, to: c.to, sample: c.sample, held_by: held,
      reason: 'Only connected through blocks without collision' + (held.length ? ' (' + held.join(', ') + ')' : '')
        + '; it looks like it floats. Add a solid support or connect it to the structure'
    });
  });
  return out.sort(function (a, b) { return b.size - a.size; });
});
