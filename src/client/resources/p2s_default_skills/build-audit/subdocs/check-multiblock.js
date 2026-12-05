// Doors, tall plants and beds whose other half is missing or does not match.
check('broken_multiblocks', {
  default: true,
  description: 'doors, tall plants and beds with a missing or mismatched other half'
}, function (scan) {
  var out = [];
  scan.forEach(function (i, e) {
    if (!e.props) { return; }
    var reason = partnerProblem(scan, i);
    if (reason) { out.push({ pos: scan.pos(i), block: e.state, reason: reason }); }
  });
  return out;
});
