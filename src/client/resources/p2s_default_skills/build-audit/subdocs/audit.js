// build-audit core. audit_build runs: this file, then every subdocs/check-*.js (built-in first, then yours),
// then `return runAudit(ARGS)`. Checks call check(name, meta, fn); fn(scan, args) returns a list of issues.
// A check registered again under the same name replaces the earlier one.

var CHECKS = {};
var CHECK_ORDER = [];

/**
 * Registers a check.
 *   name : result key, e.g. 'visual_floating'
 *   meta : { default: true|false, description: '...', needs: ['light'] | ['owners'] }
 *   fn   : function (scan, args) -> [issue objects]; keep each issue small (pos/from/to/sample + reason)
 */
function check(name, meta, fn) {
  if (typeof meta === 'function') { fn = meta; meta = {}; }
  if (!CHECKS[name]) { CHECK_ORDER.push(name); }
  CHECKS[name] = { name: name, meta: meta || {}, run: fn };
}

/** Shared by checks: the partner problem of a door / tall plant / bed half at cell i, or null. */
function partnerProblem(scan, i) {
  var e = scan.cell(i);
  var props = e && e.props;
  if (!props) { return null; }
  var off = null, key = null, want = null;
  if (props.half === 'lower') { off = [0, 1, 0]; key = 'half'; want = 'upper'; }
  else if (props.half === 'upper') { off = [0, -1, 0]; key = 'half'; want = 'lower'; }
  else if ((props.part === 'foot' || props.part === 'head') && props.facing) {
    var f = { north: [0, 0, -1], south: [0, 0, 1], east: [1, 0, 0], west: [-1, 0, 0] }[props.facing];
    if (!f) { return null; }
    off = props.part === 'foot' ? f : [-f[0], 0, -f[2]];
    key = 'part'; want = props.part === 'foot' ? 'head' : 'foot';
  }
  if (!off) { return null; }
  var q = scan.offset(i, off[0], off[1], off[2]);
  if (q < 0) { return null; }
  var p = scan.cell(q);
  if (p.unloaded) { return null; }
  if (p.air || p.id !== e.id) {
    return 'Missing matching partner ' + e.id + '[' + key + '=' + want + '] (found ' + (p.air ? 'air' : p.id) + ')';
  }
  var actual = p.props ? p.props[key] : undefined;
  if (actual !== want) {
    return 'Partner block has mismatched ' + key + '=' + actual + ' (expected ' + want + ')';
  }
  return null;
}

/**
 * Shared by checks: 6-connected components of all non-air core cells, with `anchored` = touches a non-air,
 * loaded cell outside the region. When nothing is anchored (a sky build), the largest one counts as the main
 * structure. Adds `floating` to each component and scan.memo.structuralOf[cell] = component index.
 */
function structuralComponents(scan) {
  if (scan.memo.structural) { return scan.memo.structural; }
  var comps = scan.components(function () { return true; });
  var of = new Array(scan.count), anyAnchored = false, largest = null;
  for (var c = 0; c < comps.length; c++) {
    var comp = comps[c];
    comp.anchored = comp.touches.some(function (q) {
      var e = scan.cell(q);
      return !scan.inCore(q) && !e.air && !e.unloaded;
    });
    if (comp.anchored) { anyAnchored = true; }
    if (!largest || comp.size > largest.size) { largest = comp; }
    for (var k = 0; k < comp.cells.length; k++) { of[comp.cells[k]] = c; }
  }
  for (var j = 0; j < comps.length; j++) {
    comps[j].floating = anyAnchored ? !comps[j].anchored : (comps.length > 1 && comps[j] !== largest);
  }
  scan.memo.structural = comps;
  scan.memo.structuralOf = of;
  return comps;
}

function selectChecks(args) {
  var wanted = args.checks;
  var names = [];
  function add(n) { if (names.indexOf(n) < 0) { names.push(n); } }
  if (!wanted || !wanted.length) { wanted = ['default']; }
  for (var i = 0; i < wanted.length; i++) {
    var w = String(wanted[i]);
    if (w === 'default' || w === 'all') {
      for (var j = 0; j < CHECK_ORDER.length; j++) {
        if (w === 'all' || CHECKS[CHECK_ORDER[j]].meta.default) { add(CHECK_ORDER[j]); }
      }
    } else if (CHECKS[w]) {
      add(w);
    } else {
      throw new Error('Unknown check "' + w + '". Available: ' + CHECK_ORDER.join(', '));
    }
  }
  if (args.check_lighting && CHECKS.dark_interiors) { add('dark_interiors'); }
  return names;
}

function runAudit(args) {
  args = args || {};
  var limit = Math.max(1, Math.min(50, Number(args.max_issues_per_category) || 12));
  var names = selectChecks(args);
  var needs = {};
  names.forEach(function (n) { (CHECKS[n].meta.needs || []).forEach(function (x) { needs[x] = true; }); });
  var opts = { pad: 1, light: !!needs.light, owners: !!needs.owners };
  if (args.path) { opts.path = args.path; }
  if (args.from) { opts.from = args.from; }
  if (args.to) { opts.to = args.to; }
  var scan = world.scan(opts);

  var nonAir = 0;
  scan.forEach(function () { nonAir++; });
  var size = [scan.coreTo[0] - scan.coreFrom[0] + 1, scan.coreTo[1] - scan.coreFrom[1] + 1, scan.coreTo[2] - scan.coreFrom[2] + 1];
  var result = {
    ok: true, tool: 'audit_build', from: scan.coreFrom, to: scan.coreTo,
    volume: size[0] * size[1] * size[2], non_air: nonAir, checks: names
  };
  if (scan.unloaded > 0) { result.unloaded_blocks = scan.unloaded; }
  var counts = {}, total = 0, errors = {}, failed = false, parts = [];
  for (var i = 0; i < names.length; i++) {
    var c = CHECKS[names[i]];
    var issues;
    try {
      issues = c.run(scan, args) || [];
    } catch (e) {
      errors[c.name] = String(e && e.message ? e.message : e);
      failed = true;
      continue;
    }
    counts[c.name] = issues.length;
    total += issues.length;
    result[c.name] = issues.slice(0, limit);
    if (issues.length > limit) { result[c.name + '_omitted'] = issues.length - limit; }
    parts.push(issues.length + ' ' + c.name.replace(/_/g, ' '));
  }
  result.issue_count = total;
  result.category_counts = counts;
  result.healthy = total === 0 && !failed && !(scan.unloaded > 0);
  if (failed) { result.check_errors = errors; }
  var summary = total === 0 ? 'No defects detected by: ' + names.join(', ') : 'Detected ' + total + ' issue(s): ' + parts.join(', ');
  if (failed) { summary += '; checks that failed: ' + Object.keys(errors).join(', '); }
  if (scan.unloaded > 0) { summary += ' (' + scan.unloaded + ' blocks in unloaded chunks skipped)'; }
  result.summary = summary;
  result.other_checks = CHECK_ORDER.filter(function (n) { return names.indexOf(n) < 0; }).map(function (n) {
    return n + (CHECKS[n].meta.description ? ': ' + CHECKS[n].meta.description : '');
  });
  return result;
}
