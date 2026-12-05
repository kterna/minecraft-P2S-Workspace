// world.scan(): decodes one scan_region response into a queryable grid. Installed only when the sandbox has
// world access (agent scripts and audit_build). Plain ES5 on purpose: it runs without the source rewriter.
var world = (function () {
  var ALPHA = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-_';
  var DIGIT = {};
  for (var a = 0; a < ALPHA.length; a++) { DIGIT[ALPHA.charAt(a)] = a; }

  function decode(str, width, n) {
    var out = new Array(n);
    var p = 0;
    if (width === 1) {
      for (var j = 0; j < n; j++) { out[j] = DIGIT[str.charAt(j)]; }
      return out;
    }
    for (var i = 0; i < n; i++) {
      var v = 0;
      for (var d = 0; d < width; d++) { v = v * 64 + DIGIT[str.charAt(p++)]; }
      out[i] = v;
    }
    return out;
  }

  function Scan(raw) {
    this.raw = raw;
    this.from = raw.from;
    this.to = raw.to;
    this.size = raw.size;
    this.pad = raw.pad || 0;
    this.coreFrom = raw.core_from;
    this.coreTo = raw.core_to;
    this.palette = raw.palette;
    this.unloaded = raw.unloaded;
    this.dx = raw.size[0]; this.dy = raw.size[1]; this.dz = raw.size[2];
    this.plane = this.dx * this.dz;
    this.count = this.plane * this.dy;
    this.cells = decode(raw.cells, raw.width, this.count);
    this.unsupportedCells = raw.unsupported || [];
    this.unsupportedCount = raw.unsupported_count || 0;
    var bad = {};
    for (var i = 0; i < this.unsupportedCells.length; i++) { bad[this.unsupportedCells[i]] = true; }
    this._bad = bad;
    this._light = raw.light || null;
    this.owners = raw.owners || null;
    this._owner = raw.owner ? decode(raw.owner, raw.owner_width, this.count) : null;
    this.overlaps = raw.overlaps || [];
    this.overlapCount = raw.overlap_count || 0;
    /** Scratch space shared by the checks of one audit run. */
    this.memo = {};
  }

  /** Cell index of world (x, y, z), or -1 outside the scanned box. */
  Scan.prototype.index = function (x, y, z) {
    var lx = x - this.from[0], ly = y - this.from[1], lz = z - this.from[2];
    if (lx < 0 || ly < 0 || lz < 0 || lx >= this.dx || ly >= this.dy || lz >= this.dz) { return -1; }
    return (ly * this.dz + lz) * this.dx + lx;
  };
  /** World [x, y, z] of a cell index. */
  Scan.prototype.pos = function (i) {
    var ly = (i / this.plane) | 0;
    var rem = i - ly * this.plane;
    var lz = (rem / this.dx) | 0;
    return [this.from[0] + rem - lz * this.dx, this.from[1] + ly, this.from[2] + lz];
  };
  /** Palette entry {state, id, air, collision, full, fluid, props, unloaded} of a cell index. */
  Scan.prototype.cell = function (i) { return i < 0 ? null : this.palette[this.cells[i]]; };
  Scan.prototype.at = function (x, y, z) { return this.cell(this.index(x, y, z)); };
  /** Index of the cell offset by (ox, oy, oz), or -1 outside the box. */
  Scan.prototype.offset = function (i, ox, oy, oz) {
    var ly = (i / this.plane) | 0;
    var rem = i - ly * this.plane;
    var lz = (rem / this.dx) | 0;
    var lx = rem - lz * this.dx + ox;
    ly += oy; lz += oz;
    if (lx < 0 || ly < 0 || lz < 0 || lx >= this.dx || ly >= this.dy || lz >= this.dz) { return -1; }
    return (ly * this.dz + lz) * this.dx + lx;
  };
  Scan.prototype._core = function (lx, ly, lz) {
    var p = this.pad;
    return lx >= p && ly >= p && lz >= p && lx < this.dx - p && ly < this.dy - p && lz < this.dz - p;
  };
  /** True for cells inside the requested region (not the pad ring around it). */
  Scan.prototype.inCore = function (i) {
    var ly = (i / this.plane) | 0;
    var rem = i - ly * this.plane;
    var lz = (rem / this.dx) | 0;
    return this._core(rem - lz * this.dx, ly, lz);
  };
  /** False when the block cannot survive where it is (missing support / invalid attachment). */
  Scan.prototype.survives = function (i) { return !this._bad[i]; };
  /** Block light 0..15 (scan with light: true), or -1. */
  Scan.prototype.light = function (i) { return this._light ? parseInt(this._light.charAt(i), 16) : -1; };
  /** Workspace path whose block wins at this cell (scan with owners: true), or null. */
  Scan.prototype.owner = function (i) {
    if (!this._owner) { return null; }
    var o = this._owner[i];
    return o > 0 ? this.owners[o - 1] : null;
  };
  /** Calls fn(index, entry) for every non-air loaded cell of the core (all cells of the box when all is true). */
  Scan.prototype.forEach = function (fn, all) {
    var cells = this.cells, palette = this.palette, dx = this.dx, dz = this.dz, i = 0;
    for (var ly = 0; ly < this.dy; ly++) {
      for (var lz = 0; lz < dz; lz++) {
        for (var lx = 0; lx < dx; lx++, i++) {
          var e = palette[cells[i]];
          if (e.air || (!all && !this._core(lx, ly, lz))) { continue; }
          fn(i, e);
        }
      }
    }
  };
  /**
   * 6-connected components of core cells where member(index, entry) is true. Each component is
   * {cells, size, from, to, sample, touches}: touches lists neighbours that are not members and are either
   * outside the core (the pad ring) or non-air.
   */
  Scan.prototype.components = function (member) {
    var n = this.count, dx = this.dx, dy = this.dy, dz = this.dz, plane = this.plane;
    var cells = this.cells, palette = this.palette, self = this;
    var state = new Array(n); // undefined = unvisited, 1 = member queued, 2 = rejected
    var out = [];
    function accept(q, lx, ly, lz) {
      var qe = palette[cells[q]];
      return !qe.air && self._core(lx, ly, lz) && member(q, qe);
    }
    for (var s = 0; s < n; s++) {
      if (state[s] !== undefined) { continue; }
      var sly = (s / plane) | 0, srem = s - sly * plane, slz = (srem / dx) | 0, slx = srem - slz * dx;
      if (!accept(s, slx, sly, slz)) { state[s] = 2; continue; }
      var queue = [s], head = 0, touches = [], touched = {};
      state[s] = 1;
      var mnx = slx, mny = sly, mnz = slz, mxx = slx, mxy = sly, mxz = slz;
      while (head < queue.length) {
        var c = queue[head++];
        var ly = (c / plane) | 0, rem = c - ly * plane, lz = (rem / dx) | 0, lx = rem - lz * dx;
        if (lx < mnx) { mnx = lx; } if (lx > mxx) { mxx = lx; }
        if (ly < mny) { mny = ly; } if (ly > mxy) { mxy = ly; }
        if (lz < mnz) { mnz = lz; } if (lz > mxz) { mxz = lz; }
        for (var d = 0; d < 6; d++) {
          var nx = lx, ny = ly, nz = lz, q;
          if (d === 0) { if (lx + 1 >= dx) { continue; } nx++; q = c + 1; }
          else if (d === 1) { if (lx === 0) { continue; } nx--; q = c - 1; }
          else if (d === 2) { if (ly + 1 >= dy) { continue; } ny++; q = c + plane; }
          else if (d === 3) { if (ly === 0) { continue; } ny--; q = c - plane; }
          else if (d === 4) { if (lz + 1 >= dz) { continue; } nz++; q = c + dx; }
          else { if (lz === 0) { continue; } nz--; q = c - dx; }
          if (state[q] === 1) { continue; }
          if (state[q] === undefined && accept(q, nx, ny, nz)) {
            state[q] = 1;
            queue.push(q);
            continue;
          }
          if (state[q] === undefined && !this._core(nx, ny, nz)) {
            // Pad cells are never members; leave them unvisited so other components can touch them too.
          } else if (state[q] === undefined) {
            state[q] = 2;
          }
          if (!touched[q] && (!this._core(nx, ny, nz) || !palette[cells[q]].air)) {
            touched[q] = true;
            touches.push(q);
          }
        }
      }
      out.push({
        cells: queue,
        size: queue.length,
        from: [this.from[0] + mnx, this.from[1] + mny, this.from[2] + mnz],
        to: [this.from[0] + mxx, this.from[1] + mxy, this.from[2] + mxz],
        sample: this.pos(s),
        touches: touches
      });
    }
    return out;
  };

  return {
    /**
     * Scans a world box. opts: {path} | {from, to} | {} (all workspace files), plus pad (0..1, ring of
     * outside cells), light (block light per cell), owners (which workspace file wrote each cell).
     */
    scan: function (opts) {
      var raw = __worldScan(opts || {});
      if (!raw || !raw.ok) { throw new Error((raw && raw.error) || 'world.scan failed'); }
      return new Scan(raw);
    }
  };
})();
