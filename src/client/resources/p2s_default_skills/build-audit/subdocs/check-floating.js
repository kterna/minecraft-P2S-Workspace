// Groups of blocks that touch nothing else: no face contact with the rest of the build or the ground
// (any non-air block counts, including water). Diagonal-only contact counts as floating.
check('floating_islands', {
  default: true,
  description: 'disconnected block groups with no face contact to the build or the ground'
}, function (scan) {
  return structuralComponents(scan).filter(function (c) { return c.floating; })
    .sort(function (a, b) { return a.size - b.size || a.from[1] - b.from[1] || a.from[0] - b.from[0]; })
    .map(function (c) { return { size: c.size, from: c.from, to: c.to, sample: c.sample }; });
});
