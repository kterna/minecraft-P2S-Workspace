package com.p2s;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class StructurePatchEngine {
    private StructurePatchEngine() {
    }

    // ── Result wrapper ──────────────────────────────────────────────────

    public static final class PatchApplyResult {
        public final boolean ok;
        public final StructureBuilder.VbsScriptV2 result;
        public final PatchModels.VerificationError error;

        private PatchApplyResult(StructureBuilder.VbsScriptV2 result) {
            this.ok = true;
            this.result = result;
            this.error = null;
        }

        private PatchApplyResult(PatchModels.VerificationError error, StructureBuilder.VbsScriptV2 snapshot) {
            this.ok = false;
            this.result = snapshot;
            this.error = error;
        }

        public static PatchApplyResult success(StructureBuilder.VbsScriptV2 script) {
            return new PatchApplyResult(script);
        }

        public static PatchApplyResult fail(PatchModels.VerificationError error, StructureBuilder.VbsScriptV2 snapshot) {
            return new PatchApplyResult(error, snapshot);
        }
    }

    // ── Main entry point ────────────────────────────────────────────────

    public static PatchApplyResult applyPatchToModel(StructureBuilder.VbsScriptV2 base, PatchModels.StructurePatch patch) {
        StructureBuilder.VbsScriptV2 working = copyScript(base);
        if (working == null) {
            working = new StructureBuilder.VbsScriptV2();
        }
        if (working.palette == null) {
            working.palette = new LinkedHashMap<>();
        }
        if (working.structures == null) {
            working.structures = new ArrayList<>();
        }
        if (patch == null || patch.operations == null) {
            return PatchApplyResult.success(working);
        }

        LinkedHashMap<String, StructureBuilder.StructurePart> parts = new LinkedHashMap<>();
        for (StructureBuilder.StructurePart part : working.structures) {
            if (part == null || part.name == null || P2SBackport.isBlank(part.name)) {
                continue;
            }
            parts.put(part.name, copyPart(part));
        }

        for (int i = 0; i < patch.operations.size(); i++) {
            PatchModels.PatchOperation op = patch.operations.get(i);
            if (op == null || op.op == null || P2SBackport.isBlank(op.op)) {
                continue;
            }
            String opName = op.op.trim().toLowerCase();
            if (P2SMod.DEBUG) {
                P2SMod.LOGGER.info("[DEBUG] PatchEngine operation: op={}, part={}, priority={}", opName, op.part, op.priority);
            }

            PatchModels.VerificationError err;
            switch (opName) {
                case "insert_part":
                    err = applyInsertPart(parts, op, i);
                    break;
                case "delete_part":
                    err = applyDeletePart(parts, op, i);
                    break;
                case "replace_part":
                    err = applyReplacePart(parts, op, i);
                    break;
                case "insert_actions":
                    err = applyInsertActions(parts, op, i);
                    break;
                case "delete_actions":
                    err = applyDeleteActions(parts, op, i);
                    break;
                case "replace_actions":
                    err = applyReplaceActions(parts, op, i);
                    break;
                case "move_actions":
                    err = applyMoveActions(parts, op, i);
                    break;
                case "update_palette":
                    err = applyUpdatePalette(working, op, i);
                    break;
                default:
                {

                    P2SMod.LOGGER.warn("Unknown patch operation: {}", op.op);
                    err = null;
                                }
                    break;
            }

            if (err != null) {
                working.structures = new ArrayList<>(parts.values());
                return PatchApplyResult.fail(err, working);
            }
        }

        working.structures = new ArrayList<>(parts.values());
        return PatchApplyResult.success(working);
    }

    // ── Exact matching ──────────────────────────────────────────────────

    static boolean actionsExactEqual(StructureBuilder.VbsAction a, StructureBuilder.VbsAction b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        if (!Objects.equals(normalize(a.type), normalize(b.type))) return false;
        String blockA = a.block == null ? "" : a.block.trim();
        String blockB = b.block == null ? "" : b.block.trim();
        if (!Objects.equals(blockA, blockB)) return false;
        if (!Objects.equals(normalize(a.mode), normalize(b.mode))) return false;
        if (!Objects.equals(normalize(a.axis), normalize(b.axis))) return false;
        if (!Objects.equals(normalize(a.facing), normalize(b.facing))) return false;
        if (!Objects.equals(a.from, b.from)) return false;
        if (!Objects.equals(a.to, b.to)) return false;
        if (!Objects.equals(a.at, b.at)) return false;
        return true;
    }

    /**
     * Ordered full match: old_actions must equal part.actions element-by-element.
     * Returns null on success, or an error message on failure.
     */
    private static String exactOrderedMatch(List<StructureBuilder.VbsAction> oldActions,
                                            List<StructureBuilder.VbsAction> partActions) {
        int expected = oldActions == null ? 0 : oldActions.size();
        int actual = partActions == null ? 0 : partActions.size();
        if (expected != actual) {
            return "Action count mismatch: old_actions has " + expected + " but part has " + actual;
        }
        for (int i = 0; i < expected; i++) {
            if (!actionsExactEqual(oldActions.get(i), partActions.get(i))) {
                return "Action mismatch at index " + i;
            }
        }
        return null;
    }

    /**
     * Subset match: each old_actions[i] must find a unique exact match in partActions.
     * Returns matched indices on success, or null on failure (caller checks).
     */
    private static int[] subsetExactMatch(List<StructureBuilder.VbsAction> oldActions,
                                          List<StructureBuilder.VbsAction> partActions) {
        if (oldActions == null || oldActions.isEmpty()) {
            return new int[0];
        }
        if (partActions == null || partActions.isEmpty()) {
            return null;
        }
        boolean[] used = new boolean[partActions.size()];
        int[] indices = new int[oldActions.size()];

        for (int i = 0; i < oldActions.size(); i++) {
            StructureBuilder.VbsAction needle = oldActions.get(i);
            int found = -1;
            for (int j = 0; j < partActions.size(); j++) {
                if (!used[j] && actionsExactEqual(needle, partActions.get(j))) {
                    found = j;
                    break;
                }
            }
            if (found < 0) {
                return null;
            }
            used[found] = true;
            indices[i] = found;
        }
        return indices;
    }

    private static String describeAction(StructureBuilder.VbsAction a) {
        if (a == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append(a.type == null ? "?" : a.type);
        if (a.mode != null && !P2SBackport.isBlank(a.mode)) {
            sb.append(" mode=").append(a.mode);
        }
        if (a.axis != null && !P2SBackport.isBlank(a.axis)) {
            sb.append(" axis=").append(a.axis);
        }
        sb.append(" ").append(a.block == null ? "?" : a.block);
        if (a.from != null) sb.append(" ").append(a.from);
        if (a.to != null) sb.append("->").append(a.to);
        if (a.at != null) sb.append(" at ").append(a.at.size()).append(" points");
        return sb.toString();
    }

    // ── Coordinate translation ──────────────────────────────────────────

    private static StructureBuilder.VbsAction translateAction(StructureBuilder.VbsAction action, List<Integer> offset) {
        if (action == null || offset == null || offset.size() < 3) {
            return action == null ? null : copyAction(action);
        }
        StructureBuilder.VbsAction copy = copyAction(action);
        int dx = offset.get(0);
        int dy = offset.get(1);
        int dz = offset.get(2);

        if (copy.from != null && copy.from.size() >= 3) {
            copy.from.set(0, copy.from.get(0) + dx);
            copy.from.set(1, copy.from.get(1) + dy);
            copy.from.set(2, copy.from.get(2) + dz);
        }
        if (copy.to != null && copy.to.size() >= 3) {
            copy.to.set(0, copy.to.get(0) + dx);
            copy.to.set(1, copy.to.get(1) + dy);
            copy.to.set(2, copy.to.get(2) + dz);
        }
        if (copy.at != null) {
            for (List<Integer> point : copy.at) {
                if (point != null && point.size() >= 3) {
                    point.set(0, point.get(0) + dx);
                    point.set(1, point.get(1) + dy);
                    point.set(2, point.get(2) + dz);
                }
            }
        }
        return copy;
    }

    // ── 8 operation handlers ────────────────────────────────────────────

    private static PatchModels.VerificationError applyInsertPart(
            LinkedHashMap<String, StructureBuilder.StructurePart> parts,
            PatchModels.PatchOperation op, int opIndex) {
        String partName = normalizePartName(op.part);
        if (partName == null) return null;

        if (parts.containsKey(partName)) {
            StructureBuilder.StructurePart existing = parts.get(partName);
            List<StructureBuilder.VbsAction> actual = existing.actions == null ? new ArrayList<>() : existing.actions;
            return new PatchModels.VerificationError(opIndex, "insert_part", partName,
                    "Part '" + partName + "' already exists with " + actual.size() + " actions",
                    null, copyActions(actual));
        }

        StructureBuilder.StructurePart next = new StructureBuilder.StructurePart();
        next.name = partName;
        next.priority = op.priority == null ? 10 : op.priority;
        next.actions = copyActions(op.actionsAdd);
        parts.put(partName, next);
        return null;
    }

    private static PatchModels.VerificationError applyDeletePart(
            LinkedHashMap<String, StructureBuilder.StructurePart> parts,
            PatchModels.PatchOperation op, int opIndex) {
        String partName = normalizePartName(op.part);
        if (partName == null) return null;

        StructureBuilder.StructurePart existing = parts.get(partName);
        if (existing == null) {
            return new PatchModels.VerificationError(opIndex, "delete_part", partName,
                    "Part '" + partName + "' does not exist",
                    op.oldActions, new ArrayList<>());
        }

        List<StructureBuilder.VbsAction> actual = existing.actions == null ? new ArrayList<>() : existing.actions;
        String matchErr = exactOrderedMatch(op.oldActions, actual);
        if (matchErr != null) {
            return new PatchModels.VerificationError(opIndex, "delete_part", partName,
                    matchErr, op.oldActions, copyActions(actual));
        }

        parts.remove(partName);
        return null;
    }

    private static PatchModels.VerificationError applyReplacePart(
            LinkedHashMap<String, StructureBuilder.StructurePart> parts,
            PatchModels.PatchOperation op, int opIndex) {
        String partName = normalizePartName(op.part);
        if (partName == null) return null;

        StructureBuilder.StructurePart existing = parts.get(partName);
        if (existing == null) {
            return new PatchModels.VerificationError(opIndex, "replace_part", partName,
                    "Part '" + partName + "' does not exist",
                    op.oldActions, new ArrayList<>());
        }

        List<StructureBuilder.VbsAction> actual = existing.actions == null ? new ArrayList<>() : existing.actions;
        String matchErr = exactOrderedMatch(op.oldActions, actual);
        if (matchErr != null) {
            return new PatchModels.VerificationError(opIndex, "replace_part", partName,
                    matchErr, op.oldActions, copyActions(actual));
        }

        StructureBuilder.StructurePart next = new StructureBuilder.StructurePart();
        next.name = partName;
        next.priority = op.priority != null ? op.priority : existing.priority;
        next.actions = copyActions(op.newActions);
        parts.put(partName, next);
        return null;
    }

    private static PatchModels.VerificationError applyInsertActions(
            LinkedHashMap<String, StructureBuilder.StructurePart> parts,
            PatchModels.PatchOperation op, int opIndex) {
        String partName = normalizePartName(op.part);
        if (partName == null) return null;

        StructureBuilder.StructurePart existing = parts.get(partName);
        if (existing == null) {
            PatchModels.VerificationError error = new PatchModels.VerificationError(opIndex, "insert_actions", partName,
                    "Part '" + partName + "' does not exist; insert_actions only appends to an existing part",
                    null, new ArrayList<>());
            error.hint = "Use insert_part with [[operation.actions_add]] when creating a brand-new part, or read_workspace_file again and target an existing part.";
            return error;
        }

        StructureBuilder.StructurePart part = copyPart(existing);
        if (part.actions == null) {
            part.actions = new ArrayList<>();
        }
        part.actions.addAll(copyActions(op.actionsAdd));
        parts.put(partName, part);
        return null;
    }

    private static PatchModels.VerificationError applyDeleteActions(
            LinkedHashMap<String, StructureBuilder.StructurePart> parts,
            PatchModels.PatchOperation op, int opIndex) {
        String partName = normalizePartName(op.part);
        if (partName == null) return null;

        StructureBuilder.StructurePart existing = parts.get(partName);
        if (existing == null) {
            return new PatchModels.VerificationError(opIndex, "delete_actions", partName,
                    "Part '" + partName + "' does not exist",
                    op.oldActions, new ArrayList<>());
        }

        List<StructureBuilder.VbsAction> actual = existing.actions == null ? new ArrayList<>() : existing.actions;
        int[] matched = subsetExactMatch(op.oldActions, actual);
        if (matched == null) {
            StructureBuilder.VbsAction notFound = findFirstUnmatched(op.oldActions, actual);
            return new PatchModels.VerificationError(opIndex, "delete_actions", partName,
                    "Action not found in part '" + partName + "': " + describeAction(notFound),
                    op.oldActions, copyActions(actual));
        }

        StructureBuilder.StructurePart part = copyPart(existing);
        // Remove matched indices in reverse order to preserve indices
        boolean[] toRemove = new boolean[part.actions.size()];
        for (int idx : matched) {
            toRemove[idx] = true;
        }
        List<StructureBuilder.VbsAction> remaining = new ArrayList<>();
        for (int j = 0; j < part.actions.size(); j++) {
            if (!toRemove[j]) {
                remaining.add(part.actions.get(j));
            }
        }
        part.actions = remaining;
        parts.put(partName, part);
        return null;
    }

    private static PatchModels.VerificationError applyReplaceActions(
            LinkedHashMap<String, StructureBuilder.StructurePart> parts,
            PatchModels.PatchOperation op, int opIndex) {
        String partName = normalizePartName(op.part);
        if (partName == null) return null;

        StructureBuilder.StructurePart existing = parts.get(partName);
        if (existing == null) {
            return new PatchModels.VerificationError(opIndex, "replace_actions", partName,
                    "Part '" + partName + "' does not exist",
                    op.oldActions, new ArrayList<>());
        }

        int oldSize = op.oldActions == null ? 0 : op.oldActions.size();
        int newSize = op.newActions == null ? 0 : op.newActions.size();
        if (oldSize != newSize) {
            return new PatchModels.VerificationError(opIndex, "replace_actions", partName,
                    "old_actions length (" + oldSize + ") must equal new_actions length (" + newSize + ")",
                    op.oldActions, existing.actions == null ? new ArrayList<>() : copyActions(existing.actions));
        }

        List<StructureBuilder.VbsAction> actual = existing.actions == null ? new ArrayList<>() : existing.actions;
        int[] matched = subsetExactMatch(op.oldActions, actual);
        if (matched == null) {
            StructureBuilder.VbsAction notFound = findFirstUnmatched(op.oldActions, actual);
            return new PatchModels.VerificationError(opIndex, "replace_actions", partName,
                    "Action not found in part '" + partName + "': " + describeAction(notFound),
                    op.oldActions, copyActions(actual));
        }

        StructureBuilder.StructurePart part = copyPart(existing);
        // Replace matched actions 1:1
        for (int i = 0; i < matched.length; i++) {
            part.actions.set(matched[i], copyAction(op.newActions.get(i)));
        }
        parts.put(partName, part);
        return null;
    }

    private static PatchModels.VerificationError applyMoveActions(
            LinkedHashMap<String, StructureBuilder.StructurePart> parts,
            PatchModels.PatchOperation op, int opIndex) {
        String partName = normalizePartName(op.part);
        if (partName == null) return null;

        StructureBuilder.StructurePart existing = parts.get(partName);
        if (existing == null) {
            return new PatchModels.VerificationError(opIndex, "move_actions", partName,
                    "Part '" + partName + "' does not exist",
                    op.oldActions, new ArrayList<>());
        }

        List<StructureBuilder.VbsAction> actual = existing.actions == null ? new ArrayList<>() : existing.actions;
        int[] matched = subsetExactMatch(op.oldActions, actual);
        if (matched == null) {
            StructureBuilder.VbsAction notFound = findFirstUnmatched(op.oldActions, actual);
            return new PatchModels.VerificationError(opIndex, "move_actions", partName,
                    "Action not found in part '" + partName + "': " + describeAction(notFound),
                    op.oldActions, copyActions(actual));
        }

        // Translate actions
        List<StructureBuilder.VbsAction> translated = new ArrayList<>();
        for (int i = 0; i < op.oldActions.size(); i++) {
            translated.add(translateAction(op.oldActions.get(i), op.offset));
        }

        String targetPartName = op.targetPart == null || P2SBackport.isBlank(op.targetPart) ? null : op.targetPart.trim();

        if (targetPartName == null || targetPartName.equals(partName)) {
            // In-place move: replace matched actions with translated versions
            StructureBuilder.StructurePart part = copyPart(existing);
            for (int i = 0; i < matched.length; i++) {
                part.actions.set(matched[i], translated.get(i));
            }
            parts.put(partName, part);
        } else {
            // Cross-part move: remove from source, add to target
            StructureBuilder.StructurePart sourcePart = copyPart(existing);
            boolean[] toRemove = new boolean[sourcePart.actions.size()];
            for (int idx : matched) {
                toRemove[idx] = true;
            }
            List<StructureBuilder.VbsAction> remaining = new ArrayList<>();
            for (int j = 0; j < sourcePart.actions.size(); j++) {
                if (!toRemove[j]) {
                    remaining.add(sourcePart.actions.get(j));
                }
            }
            sourcePart.actions = remaining;
            parts.put(partName, sourcePart);

            StructureBuilder.StructurePart target = parts.get(targetPartName);
            if (target == null) {
                return new PatchModels.VerificationError(opIndex, "move_actions", partName,
                        "Target part '" + targetPartName + "' does not exist",
                        op.oldActions, copyActions(actual));
            }
            StructureBuilder.StructurePart targetCopy = copyPart(target);
            if (targetCopy.actions == null) {
                targetCopy.actions = new ArrayList<>();
            }
            targetCopy.actions.addAll(translated);
            parts.put(targetPartName, targetCopy);
        }

        return null;
    }

    private static PatchModels.VerificationError applyUpdatePalette(
            StructureBuilder.VbsScriptV2 working,
            PatchModels.PatchOperation op, int opIndex) {
        if (op.entries == null || op.entries.isEmpty()) {
            return null;
        }
        if (working.palette == null) {
            working.palette = new LinkedHashMap<>();
        }

        for (PatchModels.PaletteEntry entry : op.entries) {
            if (entry == null || entry.key == null || P2SBackport.isBlank(entry.key)) {
                continue;
            }
            String key = entry.key.trim();
            String currentValue = working.palette.get(key);
            boolean exists = working.palette.containsKey(key);

            if (entry.oldValue == null) {
                // Add new entry: key must not exist
                if (exists) {
                    List<StructureBuilder.VbsAction> hint = new ArrayList<>();
                    return new PatchModels.VerificationError(opIndex, "update_palette", key,
                            "Palette key '" + key + "' already exists with value '" + currentValue
                                    + "' (old_value=null means add-new, but key exists)",
                            null, hint);
                }
                if (entry.newValue != null && !P2SBackport.isBlank(entry.newValue)) {
                    working.palette.put(key, entry.newValue.trim());
                }
            } else if (entry.newValue == null) {
                // Delete entry: old_value must match
                if (!exists) {
                    return new PatchModels.VerificationError(opIndex, "update_palette", key,
                            "Palette key '" + key + "' does not exist (cannot delete)",
                            null, new ArrayList<>());
                }
                if (!entry.oldValue.trim().equals(currentValue == null ? "" : currentValue.trim())) {
                    return new PatchModels.VerificationError(opIndex, "update_palette", key,
                            "Palette key '" + key + "' old_value mismatch: expected '"
                                    + entry.oldValue + "' but actual is '" + currentValue + "'",
                            null, new ArrayList<>());
                }
                working.palette.remove(key);
            } else {
                // Modify entry: old_value must match
                if (!exists) {
                    return new PatchModels.VerificationError(opIndex, "update_palette", key,
                            "Palette key '" + key + "' does not exist (cannot modify)",
                            null, new ArrayList<>());
                }
                if (!entry.oldValue.trim().equals(currentValue == null ? "" : currentValue.trim())) {
                    return new PatchModels.VerificationError(opIndex, "update_palette", key,
                            "Palette key '" + key + "' old_value mismatch: expected '"
                                    + entry.oldValue + "' but actual is '" + currentValue + "'",
                            null, new ArrayList<>());
                }
                working.palette.put(key, entry.newValue.trim());
            }
        }
        return null;
    }

    // ── Helper: find first unmatched old action for error reporting ──────

    private static StructureBuilder.VbsAction findFirstUnmatched(
            List<StructureBuilder.VbsAction> oldActions,
            List<StructureBuilder.VbsAction> partActions) {
        if (oldActions == null || oldActions.isEmpty()) return null;
        if (partActions == null || partActions.isEmpty()) return oldActions.get(0);

        boolean[] used = new boolean[partActions.size()];
        for (StructureBuilder.VbsAction needle : oldActions) {
            boolean found = false;
            for (int j = 0; j < partActions.size(); j++) {
                if (!used[j] && actionsExactEqual(needle, partActions.get(j))) {
                    used[j] = true;
                    found = true;
                    break;
                }
            }
            if (!found) {
                return needle;
            }
        }
        return null;
    }

    // ── Diff / BlockOps (unchanged) ─────────────────────────────────────

    public static DiffResult diff(StructureBuilder.VbsScriptV2 before, StructureBuilder.VbsScriptV2 after) {
        Map<Int3, BlockState> beforeMap = materialize(before);
        Map<Int3, BlockState> afterMap = materialize(after);

        Set<Int3> all = new HashSet<>();
        all.addAll(beforeMap.keySet());
        all.addAll(afterMap.keySet());

        List<PatchModels.BlockOp> forward = new ArrayList<>();
        List<PatchModels.BlockOp> inverse = new ArrayList<>();
        for (Int3 key : all) {
            BlockState oldState = beforeMap.get(key);
            BlockState newState = afterMap.get(key);
            if (Objects.equals(oldState, newState)) {
                continue;
            }
            forward.add(new PatchModels.BlockOp(key.x, key.y, key.z, newState == null ? Blocks.AIR.defaultBlockState() : newState));
            inverse.add(new PatchModels.BlockOp(key.x, key.y, key.z, oldState == null ? Blocks.AIR.defaultBlockState() : oldState));
        }

        forward.sort(BLOCK_OP_COMPARATOR);
        inverse.sort(BLOCK_OP_COMPARATOR);

        DiffResult result = new DiffResult();
        result.changedBlocks = forward.size();
        result.beforeBlocks = beforeMap.size();
        result.afterBlocks = afterMap.size();
        result.forwardOps = forward;
        result.inverseOps = inverse;
        return result;
    }

    public static void applyBlockOps(ServerLevel world, BlockPos origin, List<PatchModels.BlockOp> ops) {
        if (world == null || origin == null || ops == null || ops.isEmpty()) {
            return;
        }
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        List<BlockPos> placed = new ArrayList<>(ops.size());
        for (PatchModels.BlockOp op : ops) {
            if (op == null) {
                continue;
            }
            mutable.set(origin.getX() + op.x(), origin.getY() + op.y(), origin.getZ() + op.z());
            world.setBlockAndUpdate(mutable, op.state() == null ? Blocks.AIR.defaultBlockState() : op.state());
            placed.add(new BlockPos(mutable.getX(), mutable.getY(), mutable.getZ()));
        }
        settleNeighbourShapes(world, placed);
    }

    /** Passes over placed blocks: a stair corner can change once its neighbour's shape settles. */
    static final int SETTLE_PASSES = 2;

    /**
     * Recomputes neighbour-dependent properties (fence/pane/wall connections, stair shapes, redstone wire, ...)
     * of every placed block from the blocks actually around it once the whole batch is in the world.
     * Ops are written in arbitrary order with the properties declared in the TOML, so a block placed before
     * its neighbours keeps stale connections; vanilla only fixes the earlier neighbour, never the block itself.
     * A recomputation that would turn the block into a different block (e.g. an unsupported plant into air)
     * is ignored: that is a placement problem for the audit to report, not something to delete silently.
     */
    public static void settleNeighbourShapes(ServerLevel world, List<BlockPos> placed) {
        if (world == null || placed == null || placed.isEmpty()) {
            return;
        }
        for (int pass = 0; pass < SETTLE_PASSES; pass++) {
            boolean changed = false;
            for (BlockPos pos : placed) {
                BlockState current = world.getBlockState(pos);
                if (current == null || current.isAir()) {
                    continue;
                }
                BlockState settled;
                try {
                    settled = com.p2s.compat.P2SGameCompat.updateFromNeighbourShapes(world, pos, current);
                } catch (RuntimeException e) {
                    continue;
                }
                if (settled != null && settled != current && settled.getBlock() == current.getBlock()) {
                    world.setBlockAndUpdate(pos, settled);
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
    }

    /**
     * Captures the real world block states at every coordinate touched by {@code ops}
     * before applying them, so undo/rollback restores the pre-existing terrain instead of air.
     */
    public static List<ProjectPersistence.WorldBlockSnapshot> captureWorldSnapshots(
            ServerLevel world, BlockPos origin, List<PatchModels.BlockOp> ops) {
        List<ProjectPersistence.WorldBlockSnapshot> snapshots = new ArrayList<>();
        if (world == null || origin == null || ops == null || ops.isEmpty()) {
            return snapshots;
        }
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (PatchModels.BlockOp op : ops) {
            if (op == null) {
                continue;
            }
            int wx = origin.getX() + op.x();
            int wy = origin.getY() + op.y();
            int wz = origin.getZ() + op.z();
            mutable.set(wx, wy, wz);
            BlockState current = world.getBlockState(mutable);
            String canonical = current == null ? "minecraft:air" : BlockStateSupport.formatCanonical(current);
            snapshots.add(new ProjectPersistence.WorldBlockSnapshot(wx, wy, wz, canonical));
        }
        return snapshots;
    }

    /** Captures the target states written by {@code ops} in world coordinates for redo. */
    public static List<ProjectPersistence.WorldBlockSnapshot> toWorldSnapshots(
            BlockPos origin, List<PatchModels.BlockOp> ops) {
        List<ProjectPersistence.WorldBlockSnapshot> snapshots = new ArrayList<>();
        if (origin == null || ops == null || ops.isEmpty()) {
            return snapshots;
        }
        for (PatchModels.BlockOp op : ops) {
            if (op == null) {
                continue;
            }
            int wx = origin.getX() + op.x();
            int wy = origin.getY() + op.y();
            int wz = origin.getZ() + op.z();
            BlockState target = op.state() == null ? Blocks.AIR.defaultBlockState() : op.state();
            snapshots.add(new ProjectPersistence.WorldBlockSnapshot(wx, wy, wz, BlockStateSupport.formatCanonical(target)));
        }
        return snapshots;
    }

    /** Restores a list of world-coordinate block snapshots directly into {@code world}. */
    public static void applyWorldSnapshots(ServerLevel world, List<ProjectPersistence.WorldBlockSnapshot> snapshots) {
        if (world == null || snapshots == null || snapshots.isEmpty()) {
            return;
        }
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        List<BlockPos> placed = new ArrayList<>(snapshots.size());
        for (ProjectPersistence.WorldBlockSnapshot snap : snapshots) {
            if (snap == null) {
                continue;
            }
            mutable.set(snap.x, snap.y, snap.z);
            BlockState state = null;
            if (snap.state != null && !P2SBackport.isBlank(snap.state)) {
                state = com.p2s.compat.P2SGameCompat.parseBlockState(snap.state);
            }
            world.setBlockAndUpdate(mutable, state == null ? Blocks.AIR.defaultBlockState() : state);
            placed.add(new BlockPos(mutable.getX(), mutable.getY(), mutable.getZ()));
        }
        settleNeighbourShapes(world, placed);
    }

    /**
     * Materializes the entire project's effective world-coordinate block map using the same
     * deterministic (part.priority, fileOrder, partIndex) precedence as {@link WorldCaptureEngine},
     * substituting {@code overrideScript} for {@code targetPath}.
     */
    public static Map<Int3, BlockState> materializeProjectComposite(
            ProjectPersistence.ProjectRecord project,
            String targetPath,
            StructureBuilder.VbsScriptV2 overrideScript
    ) {
        return materializeProjectComposite(project, targetPath, null, overrideScript);
    }

    public static Map<Int3, BlockState> materializeProjectComposite(
            ProjectPersistence.ProjectRecord project,
            String targetPath,
            BlockPos targetOriginOverride,
            StructureBuilder.VbsScriptV2 overrideScript
    ) {
        Map<Int3, BlockState> composite = new HashMap<>();
        if (project == null) {
            return composite;
        }
        String normalizedTarget = ProjectPersistence.normalizeWorkspacePath(targetPath);
        List<CompositePartEntry> entries = new ArrayList<>();
        int fileOrder = 0;
        boolean targetSeen = false;
        if (project.workspaceFiles != null) {
            for (Map.Entry<String, ProjectPersistence.WorkspaceFileRecord> fileEntry : project.workspaceFiles.entrySet()) {
                ProjectPersistence.WorkspaceFileRecord ws = fileEntry.getValue();
                if (ws == null) {
                    fileOrder++;
                    continue;
                }
                String wsPath = ProjectPersistence.normalizeWorkspacePath(ws.path != null ? ws.path : fileEntry.getKey());
                boolean isTarget = normalizedTarget.equals(wsPath);
                if (isTarget) {
                    targetSeen = true;
                }
                StructureBuilder.VbsScriptV2 script = isTarget ? overrideScript : ws.current;
                if (script == null || script.structures == null || script.structures.isEmpty()) {
                    fileOrder++;
                    continue;
                }
                int ox = isTarget && targetOriginOverride != null ? targetOriginOverride.getX()
                        : (ws.origin != null ? ws.origin.x : (project.boundsOrigin != null ? project.boundsOrigin.x : 0));
                int oy = isTarget && targetOriginOverride != null ? targetOriginOverride.getY()
                        : (ws.origin != null ? ws.origin.y : (project.boundsOrigin != null ? project.boundsOrigin.y : 0));
                int oz = isTarget && targetOriginOverride != null ? targetOriginOverride.getZ()
                        : (ws.origin != null ? ws.origin.z : (project.boundsOrigin != null ? project.boundsOrigin.z : 0));
                for (int pIdx = 0; pIdx < script.structures.size(); pIdx++) {
                    StructureBuilder.StructurePart part = script.structures.get(pIdx);
                    if (part == null) {
                        continue;
                    }
                    entries.add(new CompositePartEntry(script.palette, part, part.priority, fileOrder, pIdx, ox, oy, oz, wsPath));
                }
                fileOrder++;
            }
        }
        if (!targetSeen && overrideScript != null && overrideScript.structures != null && !overrideScript.structures.isEmpty()) {
            int ox = targetOriginOverride != null ? targetOriginOverride.getX() : (project.boundsOrigin != null ? project.boundsOrigin.x : 0);
            int oy = targetOriginOverride != null ? targetOriginOverride.getY() : (project.boundsOrigin != null ? project.boundsOrigin.y : 0);
            int oz = targetOriginOverride != null ? targetOriginOverride.getZ() : (project.boundsOrigin != null ? project.boundsOrigin.z : 0);
            for (int pIdx = 0; pIdx < overrideScript.structures.size(); pIdx++) {
                StructureBuilder.StructurePart part = overrideScript.structures.get(pIdx);
                if (part == null) {
                    continue;
                }
                entries.add(new CompositePartEntry(overrideScript.palette, part, part.priority, fileOrder, pIdx, ox, oy, oz, normalizedTarget));
            }
        }
        entries.sort(Comparator
                .comparingInt((CompositePartEntry e) -> e.priority)
                .thenComparingInt(e -> e.fileOrder)
                .thenComparingInt(e -> e.partIndex));

        int cellLimit = P2SDefaults.MAX_MATERIALIZED_BLOCKS;
        for (CompositePartEntry entry : entries) {
            StructureBuilder.VbsScriptV2 single = new StructureBuilder.VbsScriptV2();
            single.palette = entry.palette == null ? java.util.Collections.emptyMap() : entry.palette;
            single.structures = java.util.Collections.singletonList(entry.part);
            Map<Int3, BlockState> partMap = materialize(single, cellLimit);
            for (Map.Entry<Int3, BlockState> cell : partMap.entrySet()) {
                Int3 local = cell.getKey();
                BlockState state = cell.getValue();
                Int3 worldPos = new Int3(local.x + entry.originX, local.y + entry.originY, local.z + entry.originZ);
                // Keep explicit AIR entries so carving natural terrain emits AIR BlockOps in composite diffs.
                composite.put(worldPos, state == null ? Blocks.AIR.defaultBlockState() : state);
                if (composite.size() > cellLimit) {
                    throw new IllegalArgumentException("Composite project block count exceeds server safety limit (" + cellLimit + " blocks)");
                }
            }
        }
        return composite;
    }

    /**
     * For every world cell written by any workspace file, the paths that write it in composite precedence order
     * (the last one wins in the world). Explicit air carving counts as a write. Used by {@code scan_region} to tell
     * the audit which file placed a block and which cells several files fight over.
     */
    public static Map<Int3, List<String>> projectCellWriters(ProjectPersistence.ProjectRecord project) {
        Map<Int3, List<String>> writers = new HashMap<>();
        if (project == null || project.workspaceFiles == null) {
            return writers;
        }
        List<CompositePartEntry> entries = new ArrayList<>();
        int fileOrder = 0;
        for (Map.Entry<String, ProjectPersistence.WorkspaceFileRecord> fileEntry : project.workspaceFiles.entrySet()) {
            ProjectPersistence.WorkspaceFileRecord ws = fileEntry.getValue();
            StructureBuilder.VbsScriptV2 script = ws == null ? null : ws.current;
            if (script == null || script.structures == null || script.structures.isEmpty()) {
                fileOrder++;
                continue;
            }
            String wsPath = ProjectPersistence.normalizeWorkspacePath(ws.path != null ? ws.path : fileEntry.getKey());
            int ox = ws.origin != null ? ws.origin.x : (project.boundsOrigin != null ? project.boundsOrigin.x : 0);
            int oy = ws.origin != null ? ws.origin.y : (project.boundsOrigin != null ? project.boundsOrigin.y : 0);
            int oz = ws.origin != null ? ws.origin.z : (project.boundsOrigin != null ? project.boundsOrigin.z : 0);
            for (int pIdx = 0; pIdx < script.structures.size(); pIdx++) {
                StructureBuilder.StructurePart part = script.structures.get(pIdx);
                if (part != null) {
                    entries.add(new CompositePartEntry(script.palette, part, part.priority, fileOrder, pIdx, ox, oy, oz, wsPath));
                }
            }
            fileOrder++;
        }
        entries.sort(Comparator
                .comparingInt((CompositePartEntry e) -> e.priority)
                .thenComparingInt(e -> e.fileOrder)
                .thenComparingInt(e -> e.partIndex));
        int cellLimit = P2SDefaults.MAX_MATERIALIZED_BLOCKS;
        for (CompositePartEntry entry : entries) {
            StructureBuilder.VbsScriptV2 single = new StructureBuilder.VbsScriptV2();
            single.palette = entry.palette == null ? java.util.Collections.emptyMap() : entry.palette;
            single.structures = java.util.Collections.singletonList(entry.part);
            for (Int3 local : materialize(single, cellLimit).keySet()) {
                Int3 worldPos = new Int3(local.x + entry.originX, local.y + entry.originY, local.z + entry.originZ);
                List<String> paths = writers.get(worldPos);
                if (paths == null) {
                    paths = new ArrayList<>(1);
                    writers.put(worldPos, paths);
                    if (writers.size() > cellLimit) {
                        throw new IllegalArgumentException("Composite project block count exceeds server safety limit (" + cellLimit + " blocks)");
                    }
                }
                // Several parts of one file count once; a later file moves to the end (it wins).
                paths.remove(entry.path);
                paths.add(entry.path);
            }
        }
        return writers;
    }

    public static Int3 cell(int x, int y, int z) {
        return new Int3(x, y, z);
    }

    /**
     * Computes world-coordinate block ops for changing {@code targetPath} from {@code beforeTarget}
     * to {@code afterTarget} while preserving blocks owned by overlapping workspace files and
     * honoring explicit {@code minecraft:air} carving actions.
     */
    public static DiffResult diffProjectComposite(
            ProjectPersistence.ProjectRecord project,
            String targetPath,
            StructureBuilder.VbsScriptV2 beforeTarget,
            StructureBuilder.VbsScriptV2 afterTarget
    ) {
        return diffProjectComposite(project, targetPath, null, beforeTarget, afterTarget);
    }

    public static DiffResult diffProjectComposite(
            ProjectPersistence.ProjectRecord project,
            String targetPath,
            BlockPos targetOriginOverride,
            StructureBuilder.VbsScriptV2 beforeTarget,
            StructureBuilder.VbsScriptV2 afterTarget
    ) {
        Map<Int3, BlockState> beforeMap = materializeProjectComposite(project, targetPath, targetOriginOverride, beforeTarget);
        Map<Int3, BlockState> afterMap = materializeProjectComposite(project, targetPath, targetOriginOverride, afterTarget);

        Set<Int3> all = new HashSet<>();
        all.addAll(beforeMap.keySet());
        all.addAll(afterMap.keySet());

        List<PatchModels.BlockOp> forward = new ArrayList<>();
        List<PatchModels.BlockOp> inverse = new ArrayList<>();
        for (Int3 key : all) {
            BlockState oldState = beforeMap.get(key);
            BlockState newState = afterMap.get(key);
            if (Objects.equals(oldState, newState)) {
                continue;
            }
            // Removing an explicit air carve when no other file occupies the cell needs no redundant AIR write.
            if (oldState != null && oldState.isAir() && newState == null) {
                continue;
            }
            forward.add(new PatchModels.BlockOp(key.x, key.y, key.z, newState == null ? Blocks.AIR.defaultBlockState() : newState));
            inverse.add(new PatchModels.BlockOp(key.x, key.y, key.z, oldState == null ? Blocks.AIR.defaultBlockState() : oldState));
        }

        forward.sort(BLOCK_OP_COMPARATOR);
        inverse.sort(BLOCK_OP_COMPARATOR);

        DiffResult result = new DiffResult();
        result.changedBlocks = forward.size();
        result.beforeBlocks = countNonAir(beforeMap);
        result.afterBlocks = countNonAir(afterMap);
        result.forwardOps = forward;
        result.inverseOps = inverse;
        return result;
    }

    /**
     * Computes world-coordinate block ops for Undo/Redo of {@code targetPath} while respecting
     * both real-world pre-change snapshots (to restore natural terrain) and any overlapping blocks
     * currently owned by other workspace files (so undoing file A never clobbers file B).
     */
    public static List<PatchModels.BlockOp> computeCompositeRestoreOps(
            ProjectPersistence.ProjectRecord project,
            String targetPath,
            StructureBuilder.VbsScriptV2 currentScript,
            StructureBuilder.VbsScriptV2 restoredScript,
            List<ProjectPersistence.WorldBlockSnapshot> worldSnapshots
    ) {
        Map<Int3, BlockState> currentComposite = materializeProjectComposite(project, targetPath, currentScript);
        Map<Int3, BlockState> restoredComposite = materializeProjectComposite(project, targetPath, restoredScript);
        Map<Int3, String> snapByPos = new HashMap<>();
        if (worldSnapshots != null) {
            for (ProjectPersistence.WorldBlockSnapshot snap : worldSnapshots) {
                if (snap != null) {
                    snapByPos.put(new Int3(snap.x, snap.y, snap.z), snap.state);
                }
            }
        }

        Set<Int3> affected = new HashSet<>();
        affected.addAll(currentComposite.keySet());
        affected.addAll(restoredComposite.keySet());
        affected.addAll(snapByPos.keySet());

        List<PatchModels.BlockOp> ops = new ArrayList<>();
        for (Int3 pos : affected) {
            BlockState curState = currentComposite.get(pos);
            BlockState targetState = restoredComposite.get(pos);
            if (targetState != null) {
                if (!Objects.equals(curState, targetState)) {
                    ops.add(new PatchModels.BlockOp(pos.x, pos.y, pos.z, targetState));
                }
                continue;
            }
            // No workspace file in the restored project owns this cell.
            if (snapByPos.containsKey(pos)) {
                String raw = snapByPos.get(pos);
                BlockState parsed = (raw != null && !P2SBackport.isBlank(raw))
                        ? com.p2s.compat.P2SGameCompat.parseBlockState(raw)
                        : null;
                ops.add(new PatchModels.BlockOp(pos.x, pos.y, pos.z,
                        parsed == null ? Blocks.AIR.defaultBlockState() : parsed));
            } else if (curState != null && !curState.isAir()) {
                ops.add(new PatchModels.BlockOp(pos.x, pos.y, pos.z, Blocks.AIR.defaultBlockState()));
            }
        }
        ops.sort(BLOCK_OP_COMPARATOR);
        return ops;
    }

    private static int countNonAir(Map<Int3, BlockState> map) {
        int count = 0;
        for (BlockState state : map.values()) {
            if (state != null && !state.isAir()) {
                count++;
            }
        }
        return count;
    }

    private static final class CompositePartEntry {
        final Map<String, String> palette;
        final StructureBuilder.StructurePart part;
        final int priority;
        final int fileOrder;
        final int partIndex;
        final int originX;
        final int originY;
        final int originZ;
        final String path;

        CompositePartEntry(Map<String, String> palette, StructureBuilder.StructurePart part,
                           int priority, int fileOrder, int partIndex,
                           int originX, int originY, int originZ, String path) {
            this.path = path;
            this.palette = palette;
            this.part = part;
            this.priority = priority;
            this.fileOrder = fileOrder;
            this.partIndex = partIndex;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
        }
    }

    // ── Normalize / Copy helpers (preserved) ────────────────────────────

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase();
    }

    private static String normalizePartName(String partName) {
        if (partName == null || P2SBackport.isBlank(partName)) {
            return null;
        }
        return partName.trim();
    }

    static StructureBuilder.StructurePart copyPart(StructureBuilder.StructurePart part) {
        if (part == null) {
            return null;
        }
        StructureBuilder.StructurePart copy = new StructureBuilder.StructurePart();
        copy.name = part.name;
        copy.priority = part.priority;
        copy.actions = copyActions(part.actions);
        return copy;
    }

    static List<StructureBuilder.VbsAction> copyActions(List<StructureBuilder.VbsAction> actions) {
        List<StructureBuilder.VbsAction> out = new ArrayList<>();
        if (actions == null) {
            return out;
        }
        for (StructureBuilder.VbsAction action : actions) {
            if (action == null) {
                continue;
            }
            out.add(copyAction(action));
        }
        return out;
    }

    static StructureBuilder.VbsAction copyAction(StructureBuilder.VbsAction action) {
        StructureBuilder.VbsAction copy = new StructureBuilder.VbsAction();
        copy.type = action.type;
        copy.block = action.block;
        copy.from = action.from == null ? null : new ArrayList<>(action.from);
        copy.to = action.to == null ? null : new ArrayList<>(action.to);
        if (action.at != null) {
            copy.at = new ArrayList<>();
            for (List<Integer> point : action.at) {
                copy.at.add(point == null ? null : new ArrayList<>(point));
            }
        } else {
            copy.at = null;
        }
        copy.mode = action.mode;
        copy.axis = action.axis;
        copy.facing = action.facing;
        return copy;
    }

    static StructureBuilder.VbsScriptV2 copyScript(StructureBuilder.VbsScriptV2 source) {
        if (source == null) {
            return null;
        }
        StructureBuilder.VbsScriptV2 copy = new StructureBuilder.VbsScriptV2();
        if (source.palette != null) {
            copy.palette = new LinkedHashMap<>(source.palette);
        } else {
            copy.palette = new LinkedHashMap<>();
        }
        copy.structures = new ArrayList<>();
        if (source.structures != null) {
            for (StructureBuilder.StructurePart part : source.structures) {
                StructureBuilder.StructurePart cloned = copyPart(part);
                if (cloned != null) {
                    copy.structures.add(cloned);
                }
            }
        }
        return copy;
    }

    // ── Materialize & Volume Safety Guards ──────────────────────────────

    private static final long MAX_ESTIMATE_CAP = Long.MAX_VALUE / 4L;

    public static long estimateScriptVolume(StructureBuilder.VbsScriptV2 script) {
        if (script == null || script.structures == null || script.structures.isEmpty()) {
            return 0L;
        }
        long total = 0L;
        for (StructureBuilder.StructurePart part : script.structures) {
            if (part == null || part.actions == null) {
                continue;
            }
            for (StructureBuilder.VbsAction action : part.actions) {
                long vol = estimateActionVolume(action);
                if (vol >= MAX_ESTIMATE_CAP - total) {
                    return MAX_ESTIMATE_CAP;
                }
                total += vol;
            }
        }
        return total;
    }

    public static long estimateActionVolume(StructureBuilder.VbsAction action) {
        if (action == null || action.type == null) {
            return 0L;
        }
        String type = action.type.trim().toLowerCase();
        switch (type) {
            case "box": {
                int[] from = coords(action.from);
                int[] to = coords(action.to);
                if (from == null || to == null) {
                    return 0L;
                }
                long dx = Math.abs((long) to[0] - (long) from[0]) + 1L;
                long dy = Math.abs((long) to[1] - (long) from[1]) + 1L;
                long dz = Math.abs((long) to[2] - (long) from[2]) + 1L;
                String mode = normalize(action.mode);
                if (P2SBackport.isBlank(mode) || "solid".equals(mode)) {
                    return safeMul(safeMul(dx, dy), dz);
                }
                if ("shell".equals(mode)) {
                    if (dx <= 2L || dy <= 2L || dz <= 2L) {
                        return safeMul(safeMul(dx, dy), dz);
                    }
                    long full = safeMul(safeMul(dx, dy), dz);
                    long inner = safeMul(safeMul(dx - 2L, dy - 2L), dz - 2L);
                    return full >= MAX_ESTIMATE_CAP ? MAX_ESTIMATE_CAP : Math.max(0L, full - inner);
                }
                if ("walls".equals(mode)) {
                    if (dx <= 2L || dz <= 2L) {
                        return safeMul(safeMul(dx, dy), dz);
                    }
                    long perimeter = safeAdd(safeMul(2L, dx), safeMul(2L, dz - 2L));
                    return safeMul(dy, perimeter);
                }
                return 0L;
            }
            case "plane": {
                int[] from = coords(action.from);
                int[] to = coords(action.to);
                if (from == null || to == null) {
                    return 0L;
                }
                int axisIdx = axisIndex(action.axis);
                if (axisIdx < 0 || from[axisIdx] != to[axisIdx]) {
                    return 0L;
                }
                long dx = Math.abs((long) to[0] - (long) from[0]) + 1L;
                long dy = Math.abs((long) to[1] - (long) from[1]) + 1L;
                long dz = Math.abs((long) to[2] - (long) from[2]) + 1L;
                long u = axisIdx == 0 ? dy : dx;
                long v = axisIdx == 2 ? dy : dz;
                String mode = normalize(action.mode);
                if (P2SBackport.isBlank(mode) || "solid".equals(mode)) {
                    return safeMul(u, v);
                }
                if ("outline".equals(mode)) {
                    if (u <= 2L || v <= 2L) {
                        return safeMul(u, v);
                    }
                    return safeAdd(safeMul(2L, u), safeMul(2L, v - 2L));
                }
                return 0L;
            }
            case "line": {
                int[] from = coords(action.from);
                int[] to = coords(action.to);
                if (from == null || to == null) {
                    return 0L;
                }
                long dx = Math.abs((long) to[0] - (long) from[0]);
                long dy = Math.abs((long) to[1] - (long) from[1]);
                long dz = Math.abs((long) to[2] - (long) from[2]);
                return Math.max(dx, Math.max(dy, dz)) + 1L;
            }
            case "points":
                return action.at == null ? 0L : (long) action.at.size();
            default:
                return 0L;
        }
    }

    private static long safeMul(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        if (a >= MAX_ESTIMATE_CAP || b >= MAX_ESTIMATE_CAP || a > MAX_ESTIMATE_CAP / b) {
            return MAX_ESTIMATE_CAP;
        }
        return a * b;
    }

    private static long safeAdd(long a, long b) {
        if (a >= MAX_ESTIMATE_CAP - b) {
            return MAX_ESTIMATE_CAP;
        }
        return a + b;
    }

    public static Map<Int3, BlockState> materialize(StructureBuilder.VbsScriptV2 script) {
        return materialize(script, P2SDefaults.MAX_MATERIALIZED_BLOCKS);
    }

    public static Map<Int3, BlockState> materialize(StructureBuilder.VbsScriptV2 script, int maxBlocks) {
        Map<Int3, BlockState> map = new HashMap<>();
        if (script == null || script.structures == null || script.structures.isEmpty()) {
            return map;
        }
        int cellLimit = maxBlocks > 0 ? maxBlocks : P2SDefaults.MAX_MATERIALIZED_BLOCKS;
        long writeLimit = Math.max((long) cellLimit * 4L, (long) cellLimit);
        long[] visited = new long[]{0L};

        Map<String, BlockStateSupport.ParsedSpec> palette = StructureBuilder.resolvePaletteSpecs(script.palette);
        List<StructureBuilder.StructurePart> sorted = new ArrayList<>(script.structures);
        sorted.sort(Comparator.comparingInt(part -> part == null ? 0 : part.priority));

        for (StructureBuilder.StructurePart part : sorted) {
            if (part == null || part.actions == null) {
                continue;
            }
            for (StructureBuilder.VbsAction action : part.actions) {
                if (action == null || action.type == null) {
                    continue;
                }
                long est = estimateActionVolume(action);
                if (est > writeLimit || visited[0] + est > writeLimit) {
                    throw new IllegalArgumentException("Structure volume exceeds server safety limit (" + cellLimit + " blocks, estimated writes " + safeAdd(visited[0], est) + ")");
                }
                BlockState state = StructureBuilder.resolveActionStateStrict(script.palette, palette, action.block, action.facing);
                String type = action.type.trim().toLowerCase();
                switch (type) {
                    case "box":
                        writeBox(map, action, state, cellLimit, writeLimit, visited);
                        break;
                    case "plane":
                        writePlane(map, action, state, cellLimit, writeLimit, visited);
                        break;
                    case "line":
                        writeLine(map, action, state, cellLimit, writeLimit, visited);
                        break;
                    case "points":
                        writePoints(map, action, state, cellLimit, writeLimit, visited);
                        break;
                    case "fill":
                    case "frame":
                    case "set":
                        throw new IllegalArgumentException(
                            "Legacy action type '" + type + "' is no longer supported. Use box/plane/line/points."
                    );
                    default:
                        throw new IllegalArgumentException("Unsupported action type: " + action.type);
                }
            }
        }

        return map;
    }

    private static void putWithLimit(Map<Int3, BlockState> map, int x, int y, int z, BlockState state,
                                     int cellLimit, long writeLimit, long[] visited) {
        visited[0]++;
        if (visited[0] > writeLimit) {
            throw new IllegalArgumentException("Structure write budget exceeded server safety limit (" + cellLimit + " blocks)");
        }
        map.put(new Int3(x, y, z), state);
        if (map.size() > cellLimit) {
            throw new IllegalArgumentException("Structure block count exceeds server safety limit (" + cellLimit + " blocks)");
        }
    }

    public static List<PatchModels.BlockOp> materializeOps(StructureBuilder.VbsScriptV2 script) {
        Map<Int3, BlockState> map = materialize(script);
        List<PatchModels.BlockOp> ops = new ArrayList<>(map.size());
        for (Map.Entry<Int3, BlockState> entry : map.entrySet()) {
            if (entry.getValue() == null || entry.getValue().isAir()) {
                continue;
            }
            ops.add(new PatchModels.BlockOp(entry.getKey().x(), entry.getKey().y(), entry.getKey().z(), entry.getValue()));
        }
        ops.sort(BLOCK_OP_COMPARATOR);
        return ops;
    }

    // ── Override analysis ───────────────────────────────────────────────

    public static OverrideStats analyzeOverrides(StructureBuilder.VbsScriptV2 script) {
        OverrideStats stats = new OverrideStats();
        if (script == null || script.structures == null || script.structures.isEmpty()) {
            return stats;
        }
        long estimated = estimateScriptVolume(script);
        long writeLimit = (long) P2SDefaults.MAX_MATERIALIZED_BLOCKS * 4L;
        if (estimated > writeLimit) {
            throw new IllegalArgumentException("Structure volume exceeds server safety limit (" + P2SDefaults.MAX_MATERIALIZED_BLOCKS + " blocks)");
        }

        List<StructureBuilder.StructurePart> sorted = new ArrayList<>(script.structures);
        sorted.sort(Comparator.comparingInt(part -> part == null ? 0 : part.priority));
        Map<Int3, BlockSource> written = new HashMap<>();

        for (StructureBuilder.StructurePart part : sorted) {
            if (part == null || part.actions == null) {
                continue;
            }
            for (StructureBuilder.VbsAction action : part.actions) {
                if (action == null || action.type == null) {
                    continue;
                }
                String type = action.type.trim().toLowerCase();
                switch (type) {
                    case "box":
                        analyzeBox(written, stats, part, action);
                        break;
                    case "plane":
                        analyzePlane(written, stats, part, action);
                        break;
                    case "line":
                        analyzeLine(written, stats, part, action);
                        break;
                    case "points":
                        analyzePoints(written, stats, part, action);
                        break;
                    case "fill":
                    case "frame":
                    case "set":
                        throw new IllegalArgumentException(
                            "Legacy action type '" + type + "' is no longer supported. Use box/plane/line/points."
                    );
                    default:
                        throw new IllegalArgumentException("Unsupported action type: " + action.type);
                }
            }
        }
        return stats;
    }

    @FunctionalInterface
    private interface Int3Consumer {
        void accept(int x, int y, int z);
    }

    /** Emits only the cells belonging to a box mode (solid/shell/walls) without scanning empty interiors. */
    private static void emitBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, String mode, Int3Consumer out) {
        switch (mode) {
            case "solid":
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            out.accept(x, y, z);
                        }
                    }
                }
                break;
            case "walls":
                if (minX == maxX || minZ == maxZ) {
                    for (int x = minX; x <= maxX; x++) {
                        for (int y = minY; y <= maxY; y++) {
                            for (int z = minZ; z <= maxZ; z++) {
                                out.accept(x, y, z);
                            }
                        }
                    }
                    break;
                }
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        out.accept(minX, y, z);
                        out.accept(maxX, y, z);
                    }
                    for (int x = minX + 1; x < maxX; x++) {
                        out.accept(x, y, minZ);
                        out.accept(x, y, maxZ);
                    }
                }
                break;
            case "shell":
                if ((long) maxX - minX <= 1L || (long) maxY - minY <= 1L || (long) maxZ - minZ <= 1L) {
                    for (int x = minX; x <= maxX; x++) {
                        for (int y = minY; y <= maxY; y++) {
                            for (int z = minZ; z <= maxZ; z++) {
                                out.accept(x, y, z);
                            }
                        }
                    }
                    break;
                }
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        out.accept(x, minY, z);
                        out.accept(x, maxY, z);
                    }
                }
                for (int y = minY + 1; y < maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        out.accept(minX, y, z);
                        out.accept(maxX, y, z);
                    }
                    for (int x = minX + 1; x < maxX; x++) {
                        out.accept(x, y, minZ);
                        out.accept(x, y, maxZ);
                    }
                }
                break;
            default:
                break;
        }
    }

    /** Emits only the cells belonging to a plane mode (solid/outline) in O(emitted cells). */
    private static void emitPlane(int axisIdx, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, String mode, Int3Consumer out) {
        if ("solid".equals(mode)) {
            if (axisIdx == 0) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        out.accept(minX, y, z);
                    }
                }
            } else if (axisIdx == 1) {
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        out.accept(x, minY, z);
                    }
                }
            } else {
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        out.accept(x, y, minZ);
                    }
                }
            }
            return;
        }
        if (!"outline".equals(mode)) {
            return;
        }
        if (axisIdx == 0) {
            if (minY == maxY || minZ == maxZ) {
                emitPlane(axisIdx, minX, minY, minZ, maxX, maxY, maxZ, "solid", out);
                return;
            }
            for (int z = minZ; z <= maxZ; z++) {
                out.accept(minX, minY, z);
                out.accept(minX, maxY, z);
            }
            for (int y = minY + 1; y < maxY; y++) {
                out.accept(minX, y, minZ);
                out.accept(minX, y, maxZ);
            }
        } else if (axisIdx == 1) {
            if (minX == maxX || minZ == maxZ) {
                emitPlane(axisIdx, minX, minY, minZ, maxX, maxY, maxZ, "solid", out);
                return;
            }
            for (int x = minX; x <= maxX; x++) {
                out.accept(x, minY, minZ);
                out.accept(x, minY, maxZ);
            }
            for (int z = minZ + 1; z < maxZ; z++) {
                out.accept(minX, minY, z);
                out.accept(maxX, minY, z);
            }
        } else {
            if (minX == maxX || minY == maxY) {
                emitPlane(axisIdx, minX, minY, minZ, maxX, maxY, maxZ, "solid", out);
                return;
            }
            for (int x = minX; x <= maxX; x++) {
                out.accept(x, minY, minZ);
                out.accept(x, maxY, minZ);
            }
            for (int y = minY + 1; y < maxY; y++) {
                out.accept(minX, y, minZ);
                out.accept(maxX, y, minZ);
            }
        }
    }

    private static void writeBox(Map<Int3, BlockState> map, StructureBuilder.VbsAction action, BlockState state,
                                 int cellLimit, long writeLimit, long[] visited) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            return;
        }
        int[] bounds = bounds(from, to);
        String mode = normalize(action.mode);
        if (P2SBackport.isBlank(mode)) {
            mode = "solid";
        }
        emitBox(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5], mode,
                (x, y, z) -> putWithLimit(map, x, y, z, state, cellLimit, writeLimit, visited));
    }

    private static void writePlane(Map<Int3, BlockState> map, StructureBuilder.VbsAction action, BlockState state,
                                   int cellLimit, long writeLimit, long[] visited) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            return;
        }
        int axisIdx = axisIndex(action.axis);
        if (axisIdx < 0 || from[axisIdx] != to[axisIdx]) {
            return;
        }
        int[] bounds = bounds(from, to);
        String mode = normalize(action.mode);
        if (P2SBackport.isBlank(mode)) {
            mode = "solid";
        }
        emitPlane(axisIdx, bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5], mode,
                (x, y, z) -> putWithLimit(map, x, y, z, state, cellLimit, writeLimit, visited));
    }

    private static void writeLine(Map<Int3, BlockState> map, StructureBuilder.VbsAction action, BlockState state,
                                  int cellLimit, long writeLimit, long[] visited) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            return;
        }
        drawLine(from[0], from[1], from[2], to[0], to[1], to[2], (x, y, z) -> putWithLimit(map, x, y, z, state, cellLimit, writeLimit, visited));
    }

    private static void writePoints(Map<Int3, BlockState> map, StructureBuilder.VbsAction action, BlockState state,
                                    int cellLimit, long writeLimit, long[] visited) {
        if (action.at == null) {
            return;
        }
        for (List<Integer> point : action.at) {
            int[] c = coords(point);
            if (c == null) {
                continue;
            }
            putWithLimit(map, c[0], c[1], c[2], state, cellLimit, writeLimit, visited);
        }
    }

    private static void analyzeBox(Map<Int3, BlockSource> written, OverrideStats stats, StructureBuilder.StructurePart part,
                                   StructureBuilder.VbsAction action) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            return;
        }
        int[] bounds = bounds(from, to);
        String mode = normalize(action.mode);
        if (P2SBackport.isBlank(mode)) {
            mode = "solid";
        }
        emitBox(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5], mode,
                (x, y, z) -> recordWrite(written, stats, part, action.block, x, y, z));
    }

    private static void analyzePlane(Map<Int3, BlockSource> written, OverrideStats stats, StructureBuilder.StructurePart part,
                                     StructureBuilder.VbsAction action) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            return;
        }
        int axisIdx = axisIndex(action.axis);
        if (axisIdx < 0 || from[axisIdx] != to[axisIdx]) {
            return;
        }
        int[] bounds = bounds(from, to);
        String mode = normalize(action.mode);
        if (P2SBackport.isBlank(mode)) {
            mode = "solid";
        }
        emitPlane(axisIdx, bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5], mode,
                (x, y, z) -> recordWrite(written, stats, part, action.block, x, y, z));
    }

    private static void analyzeLine(Map<Int3, BlockSource> written, OverrideStats stats, StructureBuilder.StructurePart part,
                                    StructureBuilder.VbsAction action) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            return;
        }
        drawLine(from[0], from[1], from[2], to[0], to[1], to[2], (x, y, z) -> recordWrite(written, stats, part, action.block, x, y, z));
    }

    private static void analyzePoints(Map<Int3, BlockSource> written, OverrideStats stats, StructureBuilder.StructurePart part,
                                      StructureBuilder.VbsAction action) {
        if (action.at == null) {
            return;
        }
        for (List<Integer> point : action.at) {
            int[] c = coords(point);
            if (c == null) {
                continue;
            }
            recordWrite(written, stats, part, action.block, c[0], c[1], c[2]);
        }
    }

    private static void recordWrite(Map<Int3, BlockSource> written, OverrideStats stats, StructureBuilder.StructurePart part,
                                    String block, int x, int y, int z) {
        if (stats == null) {
            return;
        }
        stats.totalWrites++;
        Int3 key = new Int3(x, y, z);
        BlockSource next = new BlockSource(part == null ? "" : part.name, part == null ? 0 : part.priority, block);
        BlockSource prev = written.put(key, next);
        if (prev == null) {
            return;
        }
        if (prev.partName.equals(next.partName)) {
            return;
        }
        if (!prev.block.isEmpty() && prev.block.equals(next.block)) {
            // Two parts writing the very same block (a shared fence post, a joint pillar) are a joint, not a conflict.
            return;
        }
        stats.overriddenBlocks++;
        if (next.priority > prev.priority) {
            stats.overriddenByHigherPriority++;
        } else {
            stats.overriddenBySamePriority++;
        }
        if (!P2SBackport.isBlank(next.partName)) {
            stats.overriderCounts.merge(next.partName, 1, Integer::sum);
        }
        if (!P2SBackport.isBlank(prev.partName)) {
            stats.overriddenCounts.merge(prev.partName, 1, Integer::sum);
        }
    }

    private static int[] bounds(int[] from, int[] to) {
        return new int[]{
                Math.min(from[0], to[0]),
                Math.min(from[1], to[1]),
                Math.min(from[2], to[2]),
                Math.max(from[0], to[0]),
                Math.max(from[1], to[1]),
                Math.max(from[2], to[2])
        };
    }

    private static int axisIndex(String axis) {
        switch (normalize(axis)) {
            case "x":
                return 0;
            case "y":
                return 1;
            case "z":
                return 2;
            default:
                return -1;
        }
    }

    private static boolean isOnAxisPlane(int axisIdx, int[] from, int x, int y, int z) {
        switch (axisIdx) {
            case 0:
                return x == from[0];
            case 1:
                return y == from[1];
            case 2:
                return z == from[2];
            default:
                return false;
        }
    }

    private interface PointVisitor {
        void visit(int x, int y, int z);
    }

    private static void drawLine(int x1, int y1, int z1, int x2, int y2, int z2, PointVisitor visitor) {
        int dx = Math.abs(x2 - x1);
        int dy = Math.abs(y2 - y1);
        int dz = Math.abs(z2 - z1);
        int xs = x2 >= x1 ? 1 : -1;
        int ys = y2 >= y1 ? 1 : -1;
        int zs = z2 >= z1 ? 1 : -1;

        visitor.visit(x1, y1, z1);
        if (dx >= dy && dx >= dz) {
            int p1 = 2 * dy - dx;
            int p2 = 2 * dz - dx;
            while (x1 != x2) {
                x1 += xs;
                if (p1 >= 0) {
                    y1 += ys;
                    p1 -= 2 * dx;
                }
                if (p2 >= 0) {
                    z1 += zs;
                    p2 -= 2 * dx;
                }
                p1 += 2 * dy;
                p2 += 2 * dz;
                visitor.visit(x1, y1, z1);
            }
            return;
        }
        if (dy >= dx && dy >= dz) {
            int p1 = 2 * dx - dy;
            int p2 = 2 * dz - dy;
            while (y1 != y2) {
                y1 += ys;
                if (p1 >= 0) {
                    x1 += xs;
                    p1 -= 2 * dy;
                }
                if (p2 >= 0) {
                    z1 += zs;
                    p2 -= 2 * dy;
                }
                p1 += 2 * dx;
                p2 += 2 * dz;
                visitor.visit(x1, y1, z1);
            }
            return;
        }
        int p1 = 2 * dy - dz;
        int p2 = 2 * dx - dz;
        while (z1 != z2) {
            z1 += zs;
            if (p1 >= 0) {
                y1 += ys;
                p1 -= 2 * dz;
            }
            if (p2 >= 0) {
                x1 += xs;
                p2 -= 2 * dz;
            }
            p1 += 2 * dy;
            p2 += 2 * dx;
            visitor.visit(x1, y1, z1);
        }
    }

    private static int[] coords(List<Integer> list) {
        if (list == null || list.size() < 3) {
            return null;
        }
        return new int[]{list.get(0), list.get(1), list.get(2)};
    }

    public static final class Int3 {
        private final int x;
        private final int y;
        private final int z;

        private Int3(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int x() {
            return x;
        }

        public int y() {
            return y;
        }

        public int z() {
            return z;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Int3)) return false;
            Int3 other = (Int3) o;
            return this.x == other.x && this.y == other.y && this.z == other.z;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(x, y, z);
        }

        @Override
        public String toString() {
            return "Int3[x=" + this.x + ", y=" + this.y + ", z=" + this.z + "]";
        }
    }

    private static final class BlockSource {
        private final String partName;
        private final int priority;
        private final String block;

        private BlockSource(String partName, int priority, String block) {
            partName = partName == null ? "" : partName;
            this.partName = partName;
            this.priority = priority;
            this.block = block == null ? "" : block.trim();
        }

        public String partName() {
            return partName;
        }

        public int priority() {
            return priority;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BlockSource)) return false;
            BlockSource other = (BlockSource) o;
            return java.util.Objects.equals(this.partName, other.partName) && this.priority == other.priority;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(partName, priority);
        }

        @Override
        public String toString() {
            return "BlockSource[partName=" + this.partName + ", priority=" + this.priority + "]";
        }
    }

    public static final class OverrideStats {
        public int totalWrites = 0;
        public int overriddenBlocks = 0;
        public int overriddenByHigherPriority = 0;
        public int overriddenBySamePriority = 0;
        public final Map<String, Integer> overriderCounts = new HashMap<>();
        public final Map<String, Integer> overriddenCounts = new HashMap<>();
    }

    public static final class DiffResult {
        public int changedBlocks;
        public int beforeBlocks;
        public int afterBlocks;
        public List<PatchModels.BlockOp> forwardOps = new ArrayList<>();
        public List<PatchModels.BlockOp> inverseOps = new ArrayList<>();
    }

    private static final Comparator<PatchModels.BlockOp> BLOCK_OP_COMPARATOR = Comparator
            .comparingInt(PatchModels.BlockOp::x)
            .thenComparingInt(PatchModels.BlockOp::y)
            .thenComparingInt(PatchModels.BlockOp::z);
}
