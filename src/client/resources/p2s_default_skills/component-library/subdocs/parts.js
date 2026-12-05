// Parametric building components, loaded into every `script` run as `parts.*`.
// Each function returns an action array (box / plane / line / points) in workspace coordinates, ready for
// set_part, ws.save or geo.* transforms. Edit this file to change a component for all future builds; add your own
// components in subdocs/parts-<name>.js (loaded after this file, so they may also replace a function here).
//
// Block arguments: a palette key or a block state. Facing is set with the action's `facing` field, so palette keys
// work for stairs; extra state (door halves, upside-down stairs) needs a full block id such as minecraft:oak_door.
// Directions: 'north' (-z), 'south' (+z), 'west' (-x), 'east' (+x).

parts.DIRS = { north: [0, 0, -1], south: [0, 0, 1], west: [-1, 0, 0], east: [1, 0, 0] };
parts.OPPOSITE = { north: 'south', south: 'north', west: 'east', east: 'west' };
// Walking along a wall that faces `facing`, "right" as seen from outside.
parts.RIGHT = { north: 'west', south: 'east', west: 'south', east: 'north' };

parts._dir = function (name, what) {
  var d = parts.DIRS[name];
  if (!d) throw new Error((what || 'direction') + " must be 'north', 'south', 'west' or 'east', got " + name);
  return d;
};

parts._add = function (p, d, n) {
  return [p[0] + d[0] * n, p[1] + d[1] * n, p[2] + d[2] * n];
};

parts._need = function (o, keys, fn) {
  if (!o) throw new Error('parts.' + fn + ' needs an options object');
  for (var i = 0; i < keys.length; i++) {
    if (o[keys[i]] === undefined || o[keys[i]] === null) throw new Error('parts.' + fn + ': missing ' + keys[i]);
  }
};

/** Adds block-state properties: withProps('minecraft:oak_door', 'half=upper'). Needs a block id, not a palette key. */
parts.withProps = function (block, props) {
  if (!props) return block;
  var b = String(block);
  return b.charAt(b.length - 1) === ']' ? b.substring(0, b.length - 1) + ',' + props + ']' : b + '[' + props + ']';
};

parts.line = function (from, to, block, facing) {
  var a = { type: 'line', block: block, from: from, to: to };
  if (facing) a.facing = facing;
  return a;
};

parts.box = function (from, to, block, mode) {
  var a = { type: 'box', block: block, from: from, to: to };
  if (mode) a.mode = mode;
  return a;
};

/**
 * A flat floor or ceiling: floor({from:[x0,y,z0], to:[x1,y,z1], block, border?}).
 * border (optional) draws the outline in another block, e.g. a darker plank rim.
 */
parts.floor = function (o) {
  parts._need(o, ['from', 'to', 'block'], 'floor');
  var out = [{ type: 'plane', axis: 'y', mode: 'solid', block: o.block, from: o.from, to: [o.to[0], o.from[1], o.to[2]] }];
  if (o.border) {
    out.push({ type: 'plane', axis: 'y', mode: 'outline', block: o.border, from: o.from, to: [o.to[0], o.from[1], o.to[2]] });
  }
  return out;
};

/**
 * Evenly spaced pillars along a straight line: pillars({from, to, every, height, block}).
 * from/to are the bases of the first and last pillar (same y, same x or z).
 */
parts.pillars = function (o) {
  parts._need(o, ['from', 'to', 'height', 'block'], 'pillars');
  var every = Math.max(1, o.every || 4);
  var alongX = o.from[0] !== o.to[0];
  var a = alongX ? o.from[0] : o.from[2];
  var b = alongX ? o.to[0] : o.to[2];
  var step = a <= b ? every : -every;
  var out = [];
  for (var t = a; step > 0 ? t <= b : t >= b; t += step) {
    var base = alongX ? [t, o.from[1], o.from[2]] : [o.from[0], o.from[1], t];
    out.push(parts.line(base, [base[0], base[1] + o.height - 1, base[2]], o.block));
  }
  return out;
};

/**
 * A straight wall with openings: wallWithOpenings({from:[x,y,z], length, height, facing, block,
 *   openings:[{offset, width, height, sill?, fill?}]}).
 * The wall starts at `from` and runs `length` blocks to the right of an observer outside looking at it
 * (facing = the direction the wall's outer face looks). Each opening starts `offset` blocks along the wall and
 * `sill` blocks (default 1) above the base; fill is the block put in the opening (default air).
 */
parts.wallWithOpenings = function (o) {
  parts._need(o, ['from', 'length', 'height', 'facing', 'block'], 'wallWithOpenings');
  parts._dir(o.facing, 'facing');
  var run = parts._dir(parts.RIGHT[o.facing]);
  var end = parts._add(o.from, run, o.length - 1);
  var out = [{ type: 'box', mode: 'solid', block: o.block, from: o.from, to: [end[0], o.from[1] + o.height - 1, end[2]] }];
  var openings = o.openings || [];
  for (var i = 0; i < openings.length; i++) {
    var op = openings[i];
    var sill = op.sill === undefined ? 1 : op.sill;
    var start = parts._add(o.from, run, op.offset);
    start = [start[0], start[1] + sill, start[2]];
    var stop = parts._add(start, run, (op.width || 1) - 1);
    stop = [stop[0], start[1] + (op.height || 2) - 1, stop[2]];
    out.push({ type: 'box', mode: 'solid', block: op.fill || 'minecraft:air', from: start, to: stop });
  }
  return out;
};

/**
 * A window set into a wall: window({at:[x,y,z], facing, width?, height?, glass, frame?, sill?, shutters?}).
 * at = lower-left glass block as seen from outside; facing = direction the window looks out.
 * frame: block for a ring around the glass (in the wall plane). sill: stairs block id placed upside down
 * one block outside under the glass. shutters: trapdoor block id hung open beside the frame.
 */
parts.window = function (o) {
  parts._need(o, ['at', 'facing', 'glass'], 'window');
  var out = [];
  var out_ = parts._dir(o.facing, 'facing');
  var run = parts._dir(parts.RIGHT[o.facing]);
  var w = o.width || 2;
  var h = o.height || 2;
  var topRight = parts._add(o.at, run, w - 1);
  topRight = [topRight[0], o.at[1] + h - 1, topRight[2]];
  if (o.frame) {
    var f0 = parts._add(o.at, run, -1);
    var f1 = parts._add(topRight, run, 1);
    var axis = run[0] !== 0 ? 'z' : 'x';
    out.push({ type: 'plane', axis: axis, mode: 'outline', block: o.frame,
      from: [f0[0], o.at[1] - 1, f0[2]], to: [f1[0], topRight[1] + 1, f1[2]] });
  }
  out.push(parts.box(o.at, topRight, o.glass));
  if (o.sill) {
    var s0 = parts._add(o.at, out_, 1);
    var s1 = parts._add(s0, run, w - 1);
    out.push(parts.line([s0[0], o.at[1] - 1, s0[2]], [s1[0], o.at[1] - 1, s1[2]],
      parts.withProps(o.sill, 'half=top'), parts.OPPOSITE[o.facing]));
  }
  if (o.shutters) {
    var left = parts._add(parts._add(o.at, run, o.frame ? -2 : -1), out_, 1);
    var right = parts._add(parts._add(topRight, run, o.frame ? 2 : 1), out_, 1);
    var block = parts.withProps(o.shutters, 'open=true');
    out.push(parts.line([left[0], o.at[1], left[2]], [left[0], topRight[1], left[2]], block, o.facing));
    out.push(parts.line([right[0], o.at[1], right[2]], [right[0], topRight[1], right[2]], block, o.facing));
  }
  return out;
};

/**
 * A door in a wall: door({at:[x,y,z], facing, block:'minecraft:oak_door', double?, frame?, lintel?}).
 * at = lower block of the (left, seen from outside) door; facing = direction a player walking out looks.
 * double: two doors with mirrored hinges. frame: block ring around the doorway. lintel: block above the door(s).
 */
parts.door = function (o) {
  parts._need(o, ['at', 'facing', 'block'], 'door');
  parts._dir(o.facing, 'facing');
  var run = parts._dir(parts.RIGHT[o.facing]);
  var count = o.double ? 2 : 1;
  var out = [];
  // A door's facing points out of the doorway; seen from outside, its left hinge sits on the observer's left.
  var facing = parts.OPPOSITE[o.facing];
  for (var i = 0; i < count; i++) {
    var p = parts._add(o.at, run, i);
    var hinge = i === 0 ? 'left' : 'right';
    var lower = parts.withProps(o.block, 'half=lower,hinge=' + hinge);
    var upper = parts.withProps(o.block, 'half=upper,hinge=' + hinge);
    out.push({ type: 'points', block: lower, facing: facing, at: [p] });
    out.push({ type: 'points', block: upper, facing: facing, at: [[p[0], p[1] + 1, p[2]]] });
  }
  var last = parts._add(o.at, run, count - 1);
  if (o.frame) {
    var a = parts._add(o.at, run, -1);
    var b = parts._add(last, run, 1);
    out.push(parts.line(a, [a[0], a[1] + 2, a[2]], o.frame));
    out.push(parts.line(b, [b[0], b[1] + 2, b[2]], o.frame));
    out.push(parts.line([a[0], a[1] + 3, a[2]], [b[0], b[1] + 3, b[2]], o.frame));
  }
  if (o.lintel) {
    out.push(parts.line([o.at[0], o.at[1] + 2, o.at[2]], [last[0], last[1] + 2, last[2]], o.lintel));
  }
  return out;
};

/**
 * A straight staircase: stairs({from:[x,y,z], dir, height, block, width?, support?}).
 * Climbs `height` steps in direction dir starting at `from` (lowest step). width extends to the right of
 * someone walking up. support fills under each step down to from.y - 1 (omit for open stairs).
 */
parts.stairs = function (o) {
  parts._need(o, ['from', 'dir', 'height', 'block'], 'stairs');
  var d = parts._dir(o.dir, 'dir');
  var side = parts._dir(parts.RIGHT[parts.OPPOSITE[o.dir]]);
  var width = o.width || 1;
  var out = [];
  for (var i = 0; i < o.height; i++) {
    var p = parts._add(o.from, d, i);
    p = [p[0], o.from[1] + i, p[2]];
    var q = parts._add(p, side, width - 1);
    out.push(parts.line(p, q, o.block, o.dir));
    if (o.support && i > 0) {
      out.push(parts.box([p[0], o.from[1], p[2]], [q[0], p[1] - 1, q[2]], o.support));
    }
  }
  return out;
};

/**
 * A chimney: chimney({at:[x,y,z], height, block, size?, top?}). size 1 or 2 (square); top is placed on the
 * highest block, e.g. 'minecraft:campfire' for smoke or a slab cap.
 */
parts.chimney = function (o) {
  parts._need(o, ['at', 'height', 'block'], 'chimney');
  var s = Math.max(1, o.size || 1);
  var to = [o.at[0] + s - 1, o.at[1] + o.height - 1, o.at[2] + s - 1];
  var out = [parts.box(o.at, to, o.block)];
  if (o.top) {
    out.push(parts.box([o.at[0], to[1] + 1, o.at[2]], [to[0], to[1] + 1, to[2]], o.top));
  }
  return out;
};

/**
 * A gable (two-slope) roof of stairs: gableRoof({from:[x0,y,z0], to:[x1,_,z1], block, ridge?, overhang?,
 *   ridgeBlock?, gable?}).
 * from/to are the corners of the wall top the roof sits on (y = first roof layer). ridge 'x' or 'z' is the
 * ridge direction (default: the longer side). ridgeBlock caps an odd-width ridge (default: same stairs block
 * cannot cap, so give a slab). gable fills the triangular end walls.
 */
parts.gableRoof = function (o) {
  parts._need(o, ['from', 'to', 'block'], 'gableRoof');
  var x0 = Math.min(o.from[0], o.to[0]), x1 = Math.max(o.from[0], o.to[0]);
  var z0 = Math.min(o.from[2], o.to[2]), z1 = Math.max(o.from[2], o.to[2]);
  var y = o.from[1];
  var ov = o.overhang === undefined ? 1 : o.overhang;
  var ridge = o.ridge || ((x1 - x0) >= (z1 - z0) ? 'x' : 'z');
  var out = [];
  // u runs along the ridge, v across it; the two slopes rise from v=lo and v=hi toward the middle.
  var uLo = (ridge === 'x' ? x0 : z0) - ov, uHi = (ridge === 'x' ? x1 : z1) + ov;
  var lo = (ridge === 'x' ? z0 : x0) - ov, hi = (ridge === 'x' ? z1 : x1) + ov;
  var at = function (u, v, yy) { return ridge === 'x' ? [u, yy, v] : [v, yy, u]; };
  var upFromLo = ridge === 'x' ? 'south' : 'east';   // stairs on the low-v slope climb toward +v
  var upFromHi = ridge === 'x' ? 'north' : 'west';
  var gableLo = ridge === 'x' ? x0 : z0, gableHi = ridge === 'x' ? x1 : z1;
  for (var i = 0; ; i++) {
    var a = lo + i, b = hi - i, yy = y + i;
    if (a > b) break;
    if (a === b) {
      out.push(parts.line(at(uLo, a, yy), at(uHi, a, yy), o.ridgeBlock || o.block));
      break;
    }
    out.push(parts.line(at(uLo, a, yy), at(uHi, a, yy), o.block, upFromLo));
    out.push(parts.line(at(uLo, b, yy), at(uHi, b, yy), o.block, upFromHi));
    if (o.gable && b - a >= 2) {
      var ga = Math.max(a + 1, lo + ov), gb = Math.min(b - 1, hi - ov);
      if (ga <= gb) {
        out.push(parts.line(at(gableLo, ga, yy), at(gableLo, gb, yy), o.gable));
        out.push(parts.line(at(gableHi, ga, yy), at(gableHi, gb, yy), o.gable));
      }
    }
  }
  return out;
};

/**
 * A hip (four-slope) roof of stairs: hipRoof({from:[x0,y,z0], to:[x1,_,z1], block, overhang?, top?}).
 * Each layer is a ring of stairs facing inward; corner shapes are fixed when the build is applied.
 * top fills what is left at the peak (a ridge line or single block), e.g. a slab.
 */
parts.hipRoof = function (o) {
  parts._need(o, ['from', 'to', 'block'], 'hipRoof');
  var ov = o.overhang === undefined ? 1 : o.overhang;
  var x0 = Math.min(o.from[0], o.to[0]) - ov, x1 = Math.max(o.from[0], o.to[0]) + ov;
  var z0 = Math.min(o.from[2], o.to[2]) - ov, z1 = Math.max(o.from[2], o.to[2]) + ov;
  var y = o.from[1];
  var out = [];
  for (var i = 0; ; i++) {
    var a0 = x0 + i, a1 = x1 - i, b0 = z0 + i, b1 = z1 - i, yy = y + i;
    if (a0 > a1 || b0 > b1) break;
    if (a0 === a1 || b0 === b1) {
      out.push(parts.box([a0, yy, b0], [a1, yy, b1], o.top || o.block));
      break;
    }
    out.push(parts.line([a0, yy, b0], [a1, yy, b0], o.block, 'south'));
    out.push(parts.line([a0, yy, b1], [a1, yy, b1], o.block, 'north'));
    if (b1 - b0 >= 2) {
      out.push(parts.line([a0, yy, b0 + 1], [a0, yy, b1 - 1], o.block, 'east'));
      out.push(parts.line([a1, yy, b0 + 1], [a1, yy, b1 - 1], o.block, 'west'));
    }
  }
  return out;
};
