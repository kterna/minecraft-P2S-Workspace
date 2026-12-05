// Blocks the game itself says cannot stay where they are (canSurvive): torches on air, flowers on stone,
// signs and lanterns without support. Door/bed/tall-plant halves are left to broken_multiblocks.
check('unsupported_blocks', {
  default: true,
  description: 'blocks that cannot survive at their position (missing support or invalid attachment)'
}, function (scan) {
  var out = [];
  scan.unsupportedCells.forEach(function (i) {
    if (!scan.inCore(i) || partnerProblem(scan, i)) { return; }
    out.push({
      pos: scan.pos(i),
      block: scan.cell(i).state,
      reason: 'Block cannot survive at this position (missing support or invalid attachment)'
    });
  });
  return out;
});
