package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic server-side building health auditor ({@code audit_build}).
 * <p>
 * Uses Minecraft's native BlockState rules ({@code canSurvive}, blockstate properties,
 * block light, collision shapes) and pure 3D BFS clustering without hardcoded block tables.
 */
final class BuildAuditor {
    static final int MAX_AUDIT_VOLUME = 262_144;
    static final int DEFAULT_MAX_ISSUES = 12;
    static final int MAX_ISSUES_CAP = 50;

    private BuildAuditor() {
    }

    static JsonObject audit(ServerPlayer player, ProjectPersistence.ProjectRecord project, JsonObject args) {
        if (project == null) {
            return error("No project is open");
        }
        String playerDim = P2SGameCompat.dimensionId(player);
        if (project.dimension != null && !P2SBackport.isBlank(project.dimension)
                && !P2SBackport.isBlank(playerDim) && !project.dimension.equals(playerDim)) {
            return error("Dimension mismatch: project belongs to '" + project.dimension + "', but you are in '" + playerDim + "'");
        }
        Region region;
        try {
            region = resolveRegion(project, args);
        } catch (IllegalArgumentException ex) {
            return error(ex.getMessage());
        }
        int minX = region.minX;
        int minY = region.minY;
        int minZ = region.minZ;
        int maxX = region.maxX;
        int maxY = region.maxY;
        int maxZ = region.maxZ;
        long dxL = (long) maxX - (long) minX + 1L;
        long dyL = (long) maxY - (long) minY + 1L;
        long dzL = (long) maxZ - (long) minZ + 1L;
        int dx = (int) dxL;
        int dy = (int) dyL;
        int dz = (int) dzL;
        int totalCells = dx * dy * dz;

        boolean checkLighting = args != null && args.has("check_lighting") && !args.get("check_lighting").isJsonNull()
                && args.get("check_lighting").getAsBoolean();
        int maxIssues = DEFAULT_MAX_ISSUES;
        if (args != null && args.has("max_issues_per_category") && !args.get("max_issues_per_category").isJsonNull()) {
            try {
                maxIssues = Math.max(1, Math.min(MAX_ISSUES_CAP, args.get("max_issues_per_category").getAsInt()));
            } catch (RuntimeException ignored) {
                maxIssues = DEFAULT_MAX_ISSUES;
            }
        }

        ServerLevel level = P2SGameCompat.serverLevel(player);
        if (level == null) {
            return error("Server world is unavailable");
        }

        boolean[] occupied = new boolean[totalCells];
        boolean[] anchored = new boolean[totalCells];
        boolean[] darkCells = checkLighting ? new boolean[totalCells] : null;
        int[] highestSolidY = checkLighting ? new int[dx * dz] : null;
        if (highestSolidY != null) {
            for (int i = 0; i < highestSolidY.length; i++) {
                highestSolidY[i] = -1;
            }
        }

        List<BlockIssue> brokenMultiblocks = new ArrayList<>();
        List<BlockIssue> unsupportedBlocks = new ArrayList<>();
        Set<Long> multiblockCoords = new HashSet<>();
        int nonAir = 0;
        int unloaded = 0;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();

        // Pass 1: Scan region for non-air blocks, multiblock integrity, canSurvive, and boundary anchors.
        for (int ly = 0; ly < dy; ly++) {
            int wy = minY + ly;
            for (int lz = 0; lz < dz; lz++) {
                int wz = minZ + lz;
                for (int lx = 0; lx < dx; lx++) {
                    int wx = minX + lx;
                    pos.set(wx, wy, wz);
                    if (!level.isLoaded(pos)) {
                        unloaded++;
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) {
                        continue;
                    }
                    int idx = index(lx, ly, lz, dx, dz);
                    occupied[idx] = true;
                    nonAir++;
                    if (highestSolidY != null) {
                        highestSolidY[lz * dx + lx] = ly;
                    }

                    // Check if this cell touches an outside loaded non-air world block (ground / adjacent structure anchor).
                    if (isAnchoredOutside(level, neighborPos, wx, wy, wz, lx, ly, lz, dx, dy, dz)) {
                        anchored[idx] = true;
                    }

                    // Check 2: Multiblock pair integrity (doors, tall plants, beds).
                    String blockId = P2SGameCompat.blockId(state);
                    Map<String, String> props = P2SGameCompat.statePropertyValues(state);
                    String multiReason = checkMultiblockPartner(level, neighborPos, wx, wy, wz, blockId, props);
                    if (multiReason != null) {
                        multiblockCoords.add(packCoord(wx, wy, wz));
                        brokenMultiblocks.add(new BlockIssue(wx, wy, wz, P2SGameCompat.serializeBlockState(state), multiReason));
                        continue;
                    }

                    // Check 1: Native Minecraft attachment / survival check.
                    if (!P2SGameCompat.canSurvive(state, level, pos)) {
                        unsupportedBlocks.add(new BlockIssue(wx, wy, wz, P2SGameCompat.serializeBlockState(state),
                                "Block cannot survive at this position (missing support or invalid attachment)"));
                    }
                }
            }
        }

        // Check 3: Floating island connected components (6-neighbor BFS).
        List<FloatingCluster> floatingIslands = findFloatingClusters(occupied, anchored, dx, dy, dz, minX, minY, minZ);

        // Check 4 (optional): Dark interior walkable zones (blockLight == 0 under a roof inside the box).
        List<DarkZone> darkZones = Collections.emptyList();
        if (checkLighting && darkCells != null && highestSolidY != null) {
            for (int ly = 0; ly < dy; ly++) {
                int wy = minY + ly;
                for (int lz = 0; lz < dz; lz++) {
                    int wz = minZ + lz;
                    for (int lx = 0; lx < dx; lx++) {
                        int idx = index(lx, ly, lz, dx, dz);
                        if (occupied[idx]) {
                            continue;
                        }
                        // Must have a roof/non-air block at least 2 blocks above inside the region.
                        if (highestSolidY[lz * dx + lx] < ly + 2) {
                            continue;
                        }
                        int wx = minX + lx;
                        // Headroom (wy + 1) must be air.
                        if (ly + 1 < dy) {
                            if (occupied[index(lx, ly + 1, lz, dx, dz)]) {
                                continue;
                            }
                        } else {
                            neighborPos.set(wx, wy + 1, wz);
                            if (!level.isLoaded(neighborPos) || !level.getBlockState(neighborPos).isAir()) {
                                continue;
                            }
                        }
                        // Floor (wy - 1) must be a full solid collision block.
                        neighborPos.set(wx, wy - 1, wz);
                        if (!level.isLoaded(neighborPos)) {
                            continue;
                        }
                        BlockState floorState = level.getBlockState(neighborPos);
                        if (floorState.isAir() || !P2SGameCompat.isFullCollisionBlock(floorState, level, neighborPos)) {
                            continue;
                        }
                        pos.set(wx, wy, wz);
                        if (level.isLoaded(pos) && P2SGameCompat.blockLight(level, pos) == 0) {
                            darkCells[idx] = true;
                        }
                    }
                }
            }
            darkZones = clusterDarkCells(darkCells, dx, dy, dz, minX, minY, minZ);
        }

        return buildPayload(minX, minY, minZ, maxX, maxY, maxZ, (long) totalCells, nonAir, unloaded,
                checkLighting, maxIssues, unsupportedBlocks, brokenMultiblocks, floatingIslands, darkZones);
    }

    /** An inclusive world box chosen for an audit or scan. */
    static final class Region {
        final int minX, minY, minZ, maxX, maxY, maxZ;
        final boolean defaultRegion;

        Region(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean defaultRegion) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.defaultRegion = defaultRegion;
        }

        int volume() {
            return (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        }
    }

    /**
     * Resolves {@code path} (one workspace file box), {@code from}/{@code to}, or by default the union of all
     * workspace boxes (falling back to the project bounds); checks the project bounds and the volume limit.
     *
     * @throws IllegalArgumentException with a message meant for the model
     */
    static Region resolveRegion(ProjectPersistence.ProjectRecord project, JsonObject args) {
        int[] from;
        int[] to;
        boolean defaultRegion = false;
        try {
            if (args != null && args.has("path") && !args.get("path").isJsonNull()
                    && !P2SBackport.isBlank(args.get("path").getAsString())) {
                String rawPath = args.get("path").getAsString();
                ProjectPersistence.WorkspaceFileRecord workspace = project.workspaceFiles.get(
                        ProjectPersistence.normalizeWorkspacePath(rawPath));
                if (workspace == null || workspace.origin == null || workspace.size == null) {
                    throw new IllegalArgumentException("Workspace file not found or has no origin/size: " + rawPath);
                }
                from = new int[]{workspace.origin.x, workspace.origin.y, workspace.origin.z};
                to = new int[]{workspace.origin.x + workspace.size.x - 1,
                        workspace.origin.y + workspace.size.y - 1,
                        workspace.origin.z + workspace.size.z - 1};
            } else if (args != null && (args.has("from") || args.has("to"))) {
                from = vec(args, "from");
                to = vec(args, "to");
            } else {
                // Default to what was actually built (union of workspace boxes); the selection is often far larger.
                defaultRegion = true;
                int[] union = workspaceUnionBounds(project);
                if (union != null) {
                    from = new int[]{union[0], union[1], union[2]};
                    to = new int[]{union[3], union[4], union[5]};
                } else if (project.boundsOrigin != null && project.boundsSize != null) {
                    from = new int[]{project.boundsOrigin.x, project.boundsOrigin.y, project.boundsOrigin.z};
                    to = new int[]{project.boundsOrigin.x + project.boundsSize.x - 1,
                            project.boundsOrigin.y + project.boundsSize.y - 1,
                            project.boundsOrigin.z + project.boundsSize.z - 1};
                } else {
                    throw new IllegalArgumentException("Project has no bounds or workspace files; provide path or from/to world coordinates [x, y, z]");
                }
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Invalid region: " + ex.getMessage());
        }

        int minX = Math.min(from[0], to[0]);
        int minY = Math.min(from[1], to[1]);
        int minZ = Math.min(from[2], to[2]);
        int maxX = Math.max(from[0], to[0]);
        int maxY = Math.max(from[1], to[1]);
        int maxZ = Math.max(from[2], to[2]);

        if (project.boundsOrigin != null && project.boundsSize != null) {
            int bx = project.boundsOrigin.x;
            int by = project.boundsOrigin.y;
            int bz = project.boundsOrigin.z;
            if (minX < bx || minY < by || minZ < bz || maxX >= bx + project.boundsSize.x
                    || maxY >= by + project.boundsSize.y || maxZ >= bz + project.boundsSize.z) {
                throw new IllegalArgumentException("Region is outside the project bounds " + bx + "," + by + "," + bz + " size "
                        + project.boundsSize.x + "x" + project.boundsSize.y + "x" + project.boundsSize.z);
            }
        }

        long dxL = (long) maxX - (long) minX + 1L;
        long dyL = (long) maxY - (long) minY + 1L;
        long dzL = (long) maxZ - (long) minZ + 1L;
        if (dxL <= 0L || dyL <= 0L || dzL <= 0L || dxL > MAX_AUDIT_VOLUME || dyL > MAX_AUDIT_VOLUME || dzL > MAX_AUDIT_VOLUME
                || dxL * dyL > MAX_AUDIT_VOLUME || (dxL * dyL) * dzL > MAX_AUDIT_VOLUME) {
            String message = "Region " + dxL + "x" + dyL + "x" + dzL + " exceeds the limit of " + MAX_AUDIT_VOLUME
                    + " blocks. Use a smaller from/to box or one workspace path at a time";
            if (defaultRegion) {
                message += auditablePathsHint(project);
            }
            throw new IllegalArgumentException(message);
        }
        return new Region(minX, minY, minZ, maxX, maxY, maxZ, defaultRegion);
    }

    private static boolean isAnchoredOutside(ServerLevel level, BlockPos.MutableBlockPos tmp,
                                             int wx, int wy, int wz,
                                             int lx, int ly, int lz, int dx, int dy, int dz) {
        if (ly == 0 && isLoadedNonAir(level, tmp, wx, wy - 1, wz)) return true;
        if (ly == dy - 1 && isLoadedNonAir(level, tmp, wx, wy + 1, wz)) return true;
        if (lx == 0 && isLoadedNonAir(level, tmp, wx - 1, wy, wz)) return true;
        if (lx == dx - 1 && isLoadedNonAir(level, tmp, wx + 1, wy, wz)) return true;
        if (lz == 0 && isLoadedNonAir(level, tmp, wx, wy, wz - 1)) return true;
        if (lz == dz - 1 && isLoadedNonAir(level, tmp, wx, wy, wz + 1)) return true;
        return false;
    }

    private static boolean isLoadedNonAir(ServerLevel level, BlockPos.MutableBlockPos tmp, int x, int y, int z) {
        tmp.set(x, y, z);
        if (!level.isLoaded(tmp)) {
            return false;
        }
        return !level.getBlockState(tmp).isAir();
    }

    private static String checkMultiblockPartner(ServerLevel level, BlockPos.MutableBlockPos tmp,
                                                 int wx, int wy, int wz,
                                                 String blockId, Map<String, String> props) {
        if (props == null || props.isEmpty()) {
            return null;
        }
        PartnerExpectation expected = expectedMultiblockPartner(props);
        if (expected == null) {
            return null;
        }
        tmp.set(wx + expected.dx, wy + expected.dy, wz + expected.dz);
        if (!level.isLoaded(tmp)) {
            return null;
        }
        BlockState partner = level.getBlockState(tmp);
        String partnerId = partner.isAir() ? "minecraft:air" : P2SGameCompat.blockId(partner);
        Map<String, String> partnerProps = partner.isAir() ? Collections.<String, String>emptyMap()
                : P2SGameCompat.statePropertyValues(partner);
        return validateMultiblockPartner(blockId, expected, partnerId, partnerProps);
    }

    // ---------------------------------------------------------------- Pure testable algorithms

    static final class PartnerExpectation {
        final int dx;
        final int dy;
        final int dz;
        final String propertyName;
        final String expectedValue;

        PartnerExpectation(int dx, int dy, int dz, String propertyName, String expectedValue) {
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
            this.propertyName = propertyName;
            this.expectedValue = expectedValue;
        }
    }

    static PartnerExpectation expectedMultiblockPartner(Map<String, String> props) {
        if (props == null || props.isEmpty()) {
            return null;
        }
        String half = props.get("half");
        if ("lower".equals(half)) {
            return new PartnerExpectation(0, 1, 0, "half", "upper");
        }
        if ("upper".equals(half)) {
            return new PartnerExpectation(0, -1, 0, "half", "lower");
        }
        String part = props.get("part");
        String facing = props.get("facing");
        if (("foot".equals(part) || "head".equals(part)) && facing != null) {
            int fx = 0;
            int fz = 0;
            if ("north".equals(facing)) fz = -1;
            else if ("south".equals(facing)) fz = 1;
            else if ("east".equals(facing)) fx = 1;
            else if ("west".equals(facing)) fx = -1;
            else return null;
            if ("foot".equals(part)) {
                return new PartnerExpectation(fx, 0, fz, "part", "head");
            }
            return new PartnerExpectation(-fx, 0, -fz, "part", "foot");
        }
        return null;
    }

    static String validateMultiblockPartner(String blockId, PartnerExpectation expected,
                                            String partnerBlockId, Map<String, String> partnerProps) {
        if (expected == null) {
            return null;
        }
        if (partnerBlockId == null || !blockId.equals(partnerBlockId)) {
            return "Missing matching partner " + blockId + "[" + expected.propertyName + "=" + expected.expectedValue
                    + "] (found " + (partnerBlockId == null ? "air" : partnerBlockId) + ")";
        }
        String actual = partnerProps == null ? null : partnerProps.get(expected.propertyName);
        if (!expected.expectedValue.equals(actual)) {
            return "Partner block has mismatched " + expected.propertyName + "=" + actual
                    + " (expected " + expected.expectedValue + ")";
        }
        return null;
    }

    static final class BlockIssue {
        final int x;
        final int y;
        final int z;
        final String block;
        final String reason;

        BlockIssue(int x, int y, int z, String block, String reason) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.block = block;
            this.reason = reason;
        }
    }

    static final class FloatingCluster {
        final int size;
        final int minX, minY, minZ;
        final int maxX, maxY, maxZ;
        final int sampleX, sampleY, sampleZ;
        final boolean grounded;

        FloatingCluster(int size, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                        int sampleX, int sampleY, int sampleZ, boolean grounded) {
            this.size = size;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.sampleX = sampleX;
            this.sampleY = sampleY;
            this.sampleZ = sampleZ;
            this.grounded = grounded;
        }
    }

    static final class DarkZone {
        final int y;
        final int count;
        final int minX, minZ, maxX, maxZ;
        final int sampleX, sampleZ;

        DarkZone(int y, int count, int minX, int minZ, int maxX, int maxZ, int sampleX, int sampleZ) {
            this.y = y;
            this.count = count;
            this.minX = minX;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxZ = maxZ;
            this.sampleX = sampleX;
            this.sampleZ = sampleZ;
        }
    }

    /**
     * Finds disconnected floating block clusters inside the box using 6-neighbor BFS.
     * If at least one component is anchored to the outside world, every unanchored component is flagged.
     * If no component touches outside blocks (e.g. a sky-island build), the largest component is treated
     * as the main structure and all other disconnected components are flagged as floating debris.
     */
    static List<FloatingCluster> findFloatingClusters(boolean[] occupied, boolean[] anchored,
                                                      int dx, int dy, int dz,
                                                      int originX, int originY, int originZ) {
        int total = dx * dy * dz;
        boolean[] visited = new boolean[total];
        int[] queue = new int[total];
        int plane = dx * dz;

        List<FloatingCluster> allComponents = new ArrayList<>();
        boolean anyAnchored = false;

        for (int start = 0; start < total; start++) {
            if (!occupied[start] || visited[start]) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            visited[start] = true;

            int count = 0;
            boolean isGrounded = false;
            int cMinX = Integer.MAX_VALUE, cMinY = Integer.MAX_VALUE, cMinZ = Integer.MAX_VALUE;
            int cMaxX = Integer.MIN_VALUE, cMaxY = Integer.MIN_VALUE, cMaxZ = Integer.MIN_VALUE;
            int sX = 0, sY = 0, sZ = 0;

            while (head < tail) {
                int cur = queue[head++];
                int ly = cur / plane;
                int rem = cur - ly * plane;
                int lz = rem / dx;
                int lx = rem - lz * dx;

                int wx = originX + lx;
                int wy = originY + ly;
                int wz = originZ + lz;
                if (count == 0) {
                    sX = wx;
                    sY = wy;
                    sZ = wz;
                }
                count++;
                if (wx < cMinX) cMinX = wx;
                if (wy < cMinY) cMinY = wy;
                if (wz < cMinZ) cMinZ = wz;
                if (wx > cMaxX) cMaxX = wx;
                if (wy > cMaxY) cMaxY = wy;
                if (wz > cMaxZ) cMaxZ = wz;
                if (anchored != null && anchored[cur]) {
                    isGrounded = true;
                }

                // 6-neighbor expansion
                if (lx > 0) {
                    int n = cur - 1;
                    if (occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
                }
                if (lx + 1 < dx) {
                    int n = cur + 1;
                    if (occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
                }
                if (lz > 0) {
                    int n = cur - dx;
                    if (occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
                }
                if (lz + 1 < dz) {
                    int n = cur + dx;
                    if (occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
                }
                if (ly > 0) {
                    int n = cur - plane;
                    if (occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
                }
                if (ly + 1 < dy) {
                    int n = cur + plane;
                    if (occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
                }
            }
            if (isGrounded) {
                anyAnchored = true;
            }
            allComponents.add(new FloatingCluster(count, cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ, sX, sY, sZ, isGrounded));
        }

        if (allComponents.isEmpty()) {
            return Collections.emptyList();
        }

        List<FloatingCluster> floating = new ArrayList<>();
        if (anyAnchored) {
            for (FloatingCluster c : allComponents) {
                if (!c.grounded) {
                    floating.add(c);
                }
            }
        } else if (allComponents.size() > 1) {
            FloatingCluster largest = allComponents.get(0);
            for (int i = 1; i < allComponents.size(); i++) {
                if (allComponents.get(i).size > largest.size) {
                    largest = allComponents.get(i);
                }
            }
            for (FloatingCluster c : allComponents) {
                if (c != largest) {
                    floating.add(c);
                }
            }
        }

        Collections.sort(floating, new Comparator<FloatingCluster>() {
            @Override
            public int compare(FloatingCluster a, FloatingCluster b) {
                int cmp = Integer.compare(a.size, b.size);
                if (cmp != 0) return cmp;
                cmp = Integer.compare(a.minY, b.minY);
                if (cmp != 0) return cmp;
                return Integer.compare(a.minX, b.minX);
            }
        });
        return floating;
    }

    static List<DarkZone> clusterDarkCells(boolean[] darkCells, int dx, int dy, int dz,
                                           int originX, int originY, int originZ) {
        int total = dx * dy * dz;
        boolean[] visited = new boolean[total];
        int[] queue = new int[dx * dz];
        int plane = dx * dz;
        List<DarkZone> zones = new ArrayList<>();

        for (int ly = 0; ly < dy; ly++) {
            int base = ly * plane;
            int wy = originY + ly;
            for (int lz = 0; lz < dz; lz++) {
                for (int lx = 0; lx < dx; lx++) {
                    int start = base + lz * dx + lx;
                    if (!darkCells[start] || visited[start]) {
                        continue;
                    }
                    int head = 0;
                    int tail = 0;
                    queue[tail++] = lz * dx + lx;
                    visited[start] = true;

                    int count = 0;
                    int zMinX = Integer.MAX_VALUE, zMinZ = Integer.MAX_VALUE;
                    int zMaxX = Integer.MIN_VALUE, zMaxZ = Integer.MIN_VALUE;
                    int sX = 0, sZ = 0;

                    while (head < tail) {
                        int cell2d = queue[head++];
                        int cz = cell2d / dx;
                        int cx = cell2d - cz * dx;
                        int wx = originX + cx;
                        int wz = originZ + cz;
                        if (count == 0) {
                            sX = wx;
                            sZ = wz;
                        }
                        count++;
                        if (wx < zMinX) zMinX = wx;
                        if (wz < zMinZ) zMinZ = wz;
                        if (wx > zMaxX) zMaxX = wx;
                        if (wz > zMaxZ) zMaxZ = wz;

                        if (cx > 0) {
                            int n2d = cell2d - 1;
                            if (darkCells[base + n2d] && !visited[base + n2d]) {
                                visited[base + n2d] = true;
                                queue[tail++] = n2d;
                            }
                        }
                        if (cx + 1 < dx) {
                            int n2d = cell2d + 1;
                            if (darkCells[base + n2d] && !visited[base + n2d]) {
                                visited[base + n2d] = true;
                                queue[tail++] = n2d;
                            }
                        }
                        if (cz > 0) {
                            int n2d = cell2d - dx;
                            if (darkCells[base + n2d] && !visited[base + n2d]) {
                                visited[base + n2d] = true;
                                queue[tail++] = n2d;
                            }
                        }
                        if (cz + 1 < dz) {
                            int n2d = cell2d + dx;
                            if (darkCells[base + n2d] && !visited[base + n2d]) {
                                visited[base + n2d] = true;
                                queue[tail++] = n2d;
                            }
                        }
                    }
                    zones.add(new DarkZone(wy, count, zMinX, zMinZ, zMaxX, zMaxZ, sX, sZ));
                }
            }
        }

        Collections.sort(zones, new Comparator<DarkZone>() {
            @Override
            public int compare(DarkZone a, DarkZone b) {
                int cmp = Integer.compare(b.count, a.count);
                return cmp != 0 ? cmp : Integer.compare(a.y, b.y);
            }
        });
        return zones;
    }

    static JsonObject buildPayload(int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                                   long volume, int nonAir, int unloaded,
                                   boolean checkLighting, int maxIssues,
                                   List<BlockIssue> unsupportedBlocks,
                                   List<BlockIssue> brokenMultiblocks,
                                   List<FloatingCluster> floatingIslands,
                                   List<DarkZone> darkZones) {
        int totalIssues = unsupportedBlocks.size() + brokenMultiblocks.size()
                + floatingIslands.size() + darkZones.size();

        JsonObject payload = new JsonObject();
        payload.addProperty("ok", true);
        payload.addProperty("tool", "audit_build");
        payload.add("from", arr(minX, minY, minZ));
        payload.add("to", arr(maxX, maxY, maxZ));
        payload.addProperty("volume", volume);
        payload.addProperty("non_air", nonAir);
        if (unloaded > 0) {
            payload.addProperty("unloaded_blocks", unloaded);
        }
        payload.addProperty("check_lighting", checkLighting);
        payload.addProperty("issue_count", totalIssues);
        payload.addProperty("healthy", totalIssues == 0 && unloaded == 0);

        StringBuilder summary = new StringBuilder();
        if (totalIssues == 0) {
            summary.append("No structural defects detected");
        } else {
            summary.append("Detected ").append(totalIssues).append(" issue(s): ")
                    .append(unsupportedBlocks.size()).append(" unsupported, ")
                    .append(brokenMultiblocks.size()).append(" broken multiblock, ")
                    .append(floatingIslands.size()).append(" floating island(s)");
            if (checkLighting) {
                summary.append(", ").append(darkZones.size()).append(" dark interior zone(s)");
            }
        }
        if (unloaded > 0) {
            summary.append(" (").append(unloaded).append(" blocks in unloaded chunks skipped)");
        }
        payload.addProperty("summary", summary.toString());

        JsonObject counts = new JsonObject();
        counts.addProperty("unsupported_blocks", unsupportedBlocks.size());
        counts.addProperty("broken_multiblocks", brokenMultiblocks.size());
        counts.addProperty("floating_islands", floatingIslands.size());
        if (checkLighting) {
            counts.addProperty("dark_interiors", darkZones.size());
        }
        payload.add("category_counts", counts);

        payload.add("unsupported_blocks", serializeBlockIssues(unsupportedBlocks, maxIssues));
        payload.add("broken_multiblocks", serializeBlockIssues(brokenMultiblocks, maxIssues));
        payload.add("floating_islands", serializeFloatingClusters(floatingIslands, maxIssues));
        if (checkLighting) {
            payload.add("dark_interiors", serializeDarkZones(darkZones, maxIssues));
        }
        return payload;
    }

    private static JsonArray serializeBlockIssues(List<BlockIssue> issues, int limit) {
        JsonArray out = new JsonArray();
        int n = Math.min(issues.size(), limit);
        for (int i = 0; i < n; i++) {
            BlockIssue item = issues.get(i);
            JsonObject obj = new JsonObject();
            obj.add("pos", arr(item.x, item.y, item.z));
            obj.addProperty("block", item.block);
            obj.addProperty("reason", item.reason);
            out.add(obj);
        }
        return out;
    }

    private static JsonArray serializeFloatingClusters(List<FloatingCluster> clusters, int limit) {
        JsonArray out = new JsonArray();
        int n = Math.min(clusters.size(), limit);
        for (int i = 0; i < n; i++) {
            FloatingCluster c = clusters.get(i);
            JsonObject obj = new JsonObject();
            obj.addProperty("size", c.size);
            obj.add("from", arr(c.minX, c.minY, c.minZ));
            obj.add("to", arr(c.maxX, c.maxY, c.maxZ));
            obj.add("sample", arr(c.sampleX, c.sampleY, c.sampleZ));
            out.add(obj);
        }
        return out;
    }

    private static JsonArray serializeDarkZones(List<DarkZone> zones, int limit) {
        JsonArray out = new JsonArray();
        int n = Math.min(zones.size(), limit);
        for (int i = 0; i < n; i++) {
            DarkZone z = zones.get(i);
            JsonObject obj = new JsonObject();
            obj.addProperty("y", z.y);
            obj.addProperty("cells", z.count);
            obj.add("from", arr(z.minX, z.y, z.minZ));
            obj.add("to", arr(z.maxX, z.y, z.maxZ));
            obj.add("sample", arr(z.sampleX, z.y, z.sampleZ));
            out.add(obj);
        }
        return out;
    }

    private static int index(int lx, int ly, int lz, int dx, int dz) {
        return (ly * dz + lz) * dx + lx;
    }

    private static long packCoord(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    private static String auditablePathsHint(ProjectPersistence.ProjectRecord project) {
        if (project.workspaceFiles == null || project.workspaceFiles.isEmpty()) {
            return "";
        }
        StringBuilder hint = new StringBuilder();
        int listed = 0;
        for (java.util.Map.Entry<String, ProjectPersistence.WorkspaceFileRecord> entry : project.workspaceFiles.entrySet()) {
            ProjectPersistence.WorkspaceFileRecord ws = entry.getValue();
            if (ws == null || ws.size == null) {
                continue;
            }
            long volume = (long) ws.size.x * ws.size.y * ws.size.z;
            if (volume <= 0L || volume > MAX_AUDIT_VOLUME) {
                continue;
            }
            if (listed == 20) {
                hint.append(", ...");
                break;
            }
            hint.append(listed == 0 ? "" : ", ").append(entry.getKey());
            listed++;
        }
        return listed == 0 ? "" : ". Auditable paths: " + hint;
    }

    private static int[] workspaceUnionBounds(ProjectPersistence.ProjectRecord project) {
        if (project == null || project.workspaceFiles == null || project.workspaceFiles.isEmpty()) {
            return null;
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean found = false;
        for (ProjectPersistence.WorkspaceFileRecord ws : project.workspaceFiles.values()) {
            if (ws == null || ws.origin == null || ws.size == null) {
                continue;
            }
            found = true;
            minX = Math.min(minX, ws.origin.x);
            minY = Math.min(minY, ws.origin.y);
            minZ = Math.min(minZ, ws.origin.z);
            maxX = Math.max(maxX, ws.origin.x + ws.size.x - 1);
            maxY = Math.max(maxY, ws.origin.y + ws.size.y - 1);
            maxZ = Math.max(maxZ, ws.origin.z + ws.size.z - 1);
        }
        return found ? new int[]{minX, minY, minZ, maxX, maxY, maxZ} : null;
    }

    private static int[] vec(JsonObject args, String key) {
        JsonArray a = args.getAsJsonArray(key);
        if (a == null || a.size() != 3) {
            throw new IllegalArgumentException(key + " must be [x, y, z]");
        }
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()};
    }

    private static JsonArray arr(int x, int y, int z) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    private static JsonObject error(String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", false);
        payload.addProperty("tool", "audit_build");
        payload.addProperty("error", message);
        return payload;
    }
}
