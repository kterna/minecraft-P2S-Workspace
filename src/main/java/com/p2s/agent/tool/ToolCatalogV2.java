package com.p2s.agent.tool;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.p2s.agent.tool.ToolDefinition.Effect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The v2 tool set: few general tools over one virtual file system, plus {@code script} and
 * {@code sh}. Extension tools registered through {@link ToolExtensions} follow the built-ins.
 */
public final class ToolCatalogV2 {
    /** Tools a script may not call: nested scripts, shells, player-blocking prompts, and persistent knowledge mutations. */
    public static final Set<String> NOT_CALLABLE_FROM_SCRIPTS = com.p2s.P2SBackport.setOf(
            "script", "sh", "ask_user", "confirm_variants", "report_comparison", "generate_reference_image", "capture_build_view",
            "memory_upsert", "memory_remove", "skill_upsert_subdoc"
    );

    private static final List<ToolDefinition> BUILTIN = build();

    private ToolCatalogV2() {
    }

    public static List<ToolDefinition> all() {
        List<ToolDefinition> tools = new ArrayList<>(BUILTIN);
        tools.addAll(ToolExtensions.definitions());
        return Collections.unmodifiableList(tools);
    }

    public static List<ToolDefinition> builtin() {
        return BUILTIN;
    }

    public static ToolDefinition find(String name) {
        for (ToolDefinition tool : BUILTIN) {
            if (tool.name().equals(name)) {
                return tool;
            }
        }
        return ToolExtensions.definition(name);
    }

    /** v2 tools that replace a legacy tool, for profiles written against the legacy names. */
    public static List<String> fromLegacy(String legacyName) {
        switch (legacyName) {
            case "list_skills":
            case "read_skill":
            case "read_subdoc":
            case "list_profiles":
            case "get_profile":
                return com.p2s.P2SBackport.listOf("ls", "read", "find");
            case "search_skill":
                return com.p2s.P2SBackport.listOf("grep");
            case "get_project_state":
                return com.p2s.P2SBackport.listOf("project_info", "ls");
            case "read_workspace_file":
                return com.p2s.P2SBackport.listOf("read", "ls", "grep", "find");
            case "create_workspace_file":
                return com.p2s.P2SBackport.listOf("write");
            case "rename_workspace_file":
                return com.p2s.P2SBackport.listOf("move");
            case "delete_workspace_file":
                return com.p2s.P2SBackport.listOf("delete");
            case "propose_patch":
                return com.p2s.P2SBackport.listOf("edit", "write", "set_part");
            case "search_block_ids":
                return com.p2s.P2SBackport.listOf("search_block_ids", "describe_block_state");
            case "update_plan":
                return com.p2s.P2SBackport.listOf("update_plan");
            case "request_user_choice":
            case "clear_user_choice":
                return com.p2s.P2SBackport.listOf("ask_user");
            case "create_subagent":
            case "continue_subagent":
                return com.p2s.P2SBackport.listOf("task");
            case "get_subagent":
            case "list_subagents":
                return com.p2s.P2SBackport.listOf("task_status");
            case "delete_subagent":
                return com.p2s.P2SBackport.listOf("task_cancel");
            default:
                return com.p2s.P2SBackport.listOf(legacyName);
        }
    }

    private static List<ToolDefinition> build() {
        Map<String, ToolDefinition> tools = new LinkedHashMap<>();
        add(tools, "ls", true, com.p2s.P2SBackport.setOf(),
                "List a directory of the virtual file system. Roots: workspace/ (project workspace files; writes are "
                        + "validated and applied directly to the world), skills/<id>/SKILL.md and skills/<id>/subdocs/* (read only), "
                        + "agents/<profile>.json (read only). Use path \"\" for the roots.",
                "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\",\"description\":\"Directory, e.g. workspace or skills/default-builder.\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "read", true, com.p2s.P2SBackport.setOf(),
                "Read a text file with line numbers. Long files are cut at limit lines; continue with offset.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"File path, e.g. workspace/house.toml or skills/style-knowledge/SKILL.md.\"},\n"
                        + "  \"offset\":{\"type\":\"integer\",\"description\":\"First line to return, 1-based. Default 1.\"},\n"
                        + "  \"limit\":{\"type\":\"integer\",\"description\":\"Maximum lines to return. Default 400.\"},\n"
                        + "  \"committed\":{\"type\":\"boolean\",\"description\":\"Deprecated compatibility flag; all saved files are committed directly.\"}},\n"
                        + " \"required\":[\"path\"],\"additionalProperties\":false}");
        add(tools, "grep", true, com.p2s.P2SBackport.setOf(),
                "Search files under a path for a regular expression (Java syntax) and return path:line:text matches.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"pattern\":{\"type\":\"string\",\"description\":\"Regular expression, or plain text with literal=true.\"},\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"File or directory to search. Default workspace.\"},\n"
                        + "  \"ignore_case\":{\"type\":\"boolean\"},\n"
                        + "  \"literal\":{\"type\":\"boolean\",\"description\":\"Treat pattern as plain text.\"},\n"
                        + "  \"limit\":{\"type\":\"integer\",\"description\":\"Maximum matches. Default 100.\"}},\n"
                        + " \"required\":[\"pattern\"],\"additionalProperties\":false}");
        add(tools, "find", true, com.p2s.P2SBackport.setOf(),
                "Find files whose full path matches a glob (* within a directory, ** across directories, ?).",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"pattern\":{\"type\":\"string\",\"description\":\"Glob, e.g. workspace/**/*.toml or skills/*/subdocs/*roof*.\"},\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"Directory to search. Default: all roots.\"}},\n"
                        + " \"required\":[\"pattern\"],\"additionalProperties\":false}");
        add(tools, "edit", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Replace exact text in a workspace file. Each old_text must occur exactly once in the current text; "
                        + "copy it from read without the line-number prefix and include enough lines to be unique. All edits "
                        + "apply or none do. Validated changes are committed and built directly in the world (with Undo/Checkpoints).",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"Workspace file, e.g. workspace/house.toml.\"},\n"
                        + "  \"edits\":{\"type\":\"array\",\"description\":\"Applied in order.\",\"items\":{\"type\":\"object\",\"properties\":{\n"
                        + "    \"old_text\":{\"type\":\"string\"},\"new_text\":{\"type\":\"string\"}},\"required\":[\"old_text\",\"new_text\"],\n"
                        + "    \"additionalProperties\":false}}},\n"
                        + " \"required\":[\"path\",\"edits\"],\"additionalProperties\":false}");
        add(tools, "write", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Create a workspace file, or replace its whole content, with workspace TOML ([workspace], [palette], "
                        + "[[part]] and [[part.action]] tables). Types: layout, floor, facade, component, semantic, generated, manual, shared. New files can set world origin and positive size together inside the project. Existing files require a read in this run or the current base_revision. Validated changes are committed and built directly in the world.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"Workspace file, e.g. workspace/tower.toml.\"},\n"
                        + "  \"content\":{\"type\":\"string\",\"description\":\"Complete workspace TOML.\"},\n"
                        + "  \"base_revision\":{\"type\":\"string\",\"description\":\"Current file revision; optional after reading this file.\"}},\n"
                        + " \"required\":[\"path\",\"content\"],\"additionalProperties\":false}");
        add(tools, "set_part", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Replace or append the actions of one part of a workspace file, creating the part if missing. Actions use the "
                        + "workspace action format: {type: box|plane|line|points, block, from, to, at, mode, axis, facing}. "
                        + "Validated changes are committed and built directly in the world.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"path\":{\"type\":\"string\"},\n"
                        + "  \"part\":{\"type\":\"string\",\"description\":\"Part name.\"},\n"
                        + "  \"actions\":{\"type\":\"array\",\"items\":{\"type\":\"object\"}},\n"
                        + "  \"mode\":{\"type\":\"string\",\"enum\":[\"replace\",\"append\"],\"description\":\"Default replace.\"},\n"
                        + "  \"priority\":{\"type\":\"integer\"}},\n"
                        + " \"required\":[\"path\",\"part\",\"actions\"],\"additionalProperties\":false}");
        add(tools, "move", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Rename a workspace file immediately.",
                "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\"},\"new_path\":{\"type\":\"string\"}},\n"
                        + " \"required\":[\"path\",\"new_path\"],\"additionalProperties\":false}");
        add(tools, "delete", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Delete a workspace file immediately.",
                "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\"}},\"required\":[\"path\"],\"additionalProperties\":false}");
        add(tools, "project_info", true, com.p2s.P2SBackport.setOf(),
                "Project overview: bounds, workspace files with summaries, and the selection.",
                "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}");
        add(tools, "inspect_world", false, com.p2s.P2SBackport.setOf(),
                "Read the real blocks now in the world inside the project. Give a workspace path (its box) or from/to world "
                        + "coordinates. Up to 32768 blocks returns per-layer grids with a legend; larger boxes (up to 1000000) "
                        + "return block counts only.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"Workspace file whose origin/size box is inspected.\"},\n"
                        + "  \"from\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"World [x, y, z].\"},\n"
                        + "  \"to\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"World [x, y, z].\"},\n"
                        + "  \"stats_only\":{\"type\":\"boolean\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "audit_build", false, com.p2s.P2SBackport.setOf(),
                "Deterministic check of the built world blocks at zero vision cost. Runs the editable build-audit skill "
                        + "scripts (skills/build-audit/; read its SKILL.md to add a check) over one world scan. Default checks: "
                        + "unsupported_blocks (native canSurvive), broken_multiblocks (doors/beds/tall plants), floating_islands "
                        + "(no face contact with the build or ground) and visual_floating (held only by torches, plants, signs, "
                        + "water or other blocks without collision). Optional: dark_interiors (roofed walkable spots with block "
                        + "light 0) and file_overlaps (cells written by several workspace files; overlap is allowed, so only ask "
                        + "when files should not fight). Defaults to the box covering all workspace files when path and from/to "
                        + "are omitted; the region is limited to 262144 blocks (e.g. 64x64x64), so audit large projects one "
                        + "workspace path at a time. other_checks in the result lists checks that did not run.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"Optional workspace file whose box is audited.\"},\n"
                        + "  \"from\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Optional world [x, y, z] start.\"},\n"
                        + "  \"to\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Optional world [x, y, z] end.\"},\n"
                        + "  \"checks\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"Checks to run; \\\"default\\\" = the default set, \\\"all\\\" = every check. E.g. [\\\"default\\\", \\\"file_overlaps\\\"]. Omit for the default set.\"},\n"
                        + "  \"check_lighting\":{\"type\":\"boolean\",\"description\":\"Shortcut that adds dark_interiors.\"},\n"
                        + "  \"max_issues_per_category\":{\"type\":\"integer\",\"description\":\"Max sample entries per check (1..50, default 12).\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "list_prefabs", false, com.p2s.P2SBackport.setOf(),
                "List reusable architectural prefabs in the player's Prefab Library (windows, doors, roofs, lamps, fences, furniture, gates, and user-extracted modules) with size, semantic palette keys, and tags.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"category\":{\"type\":\"string\",\"description\":\"Optional category filter (e.g. windows, doors, roofs, lamps, fences, furniture, gates, custom).\"},\n"
                        + "  \"query\":{\"type\":\"string\",\"description\":\"Optional keyword search matching id, name, tags, or description.\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "read_prefab", false, com.p2s.P2SBackport.setOf(),
                "Read the full TOML definition (metadata, semantic [palette], and [[part]] actions) of a reusable prefab by id.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"id\":{\"type\":\"string\",\"description\":\"Prefab id, e.g. windows/medieval-bay-window.\"}},\n"
                        + " \"required\":[\"id\"],\"additionalProperties\":false}");
        add(tools, "extract_prefab", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE),
                "Extract an existing in-world structure (from/to world coords, or current selection/project bounds) into a reusable semantic-palette prefab TOML saved in the player's Prefab Library. The region must lie inside the active project bounds or the player's current selection (max 32768 blocks). Air blocks are omitted, coordinates are normalized to (0,0,0), and full block states are preserved. The id is <category>/<name>; its first segment is the category. Existing ids are not replaced unless overwrite=true, and built-in prefab ids can never be overwritten. front_facing is not inferred from the world: pass it when the module has a front side. anchor defaults to the bottom center of the box; pass it to keep the placement point of a prefab you are replacing.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"id\":{\"type\":\"string\",\"description\":\"Prefab id <category>/<name> (e.g. custom/gothic-window or windows/my-bay). At most two segments; a bare name is prefixed with category.\"},\n"
                        + "  \"name\":{\"type\":\"string\",\"description\":\"Human-readable prefab display name.\"},\n"
                        + "  \"category\":{\"type\":\"string\",\"description\":\"Category folder (windows, doors, roofs, lamps, fences, furniture, gates, custom). Only used when id has no category prefix; otherwise the id prefix wins.\"},\n"
                        + "  \"description\":{\"type\":\"string\",\"description\":\"Short description of the component.\"},\n"
                        + "  \"tags\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},\n"
                        + "  \"from\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Optional world [x, y, z] start.\"},\n"
                        + "  \"to\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Optional world [x, y, z] end.\"},\n"
                        + "  \"front_facing\":{\"type\":\"string\",\"enum\":[\"north\",\"south\",\"east\",\"west\"],\"description\":\"World direction the module's front (door opening side, sign face, window exterior) points to in the extracted region.\"},\n"
                        + "  \"anchor\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Placement point [x, y, z] relative to the box minimum corner; place_prefab puts this cell at its at coordinate. Default: bottom center.\"},\n"
                        + "  \"overwrite\":{\"type\":\"boolean\",\"description\":\"Replace an existing non-built-in prefab with the same id. Default false.\"}},\n"
                        + " \"required\":[\"id\"],\"additionalProperties\":false}");
        add(tools, "place_prefab", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Stamp a reusable prefab into a workspace TOML file at workspace-relative coordinates with optional Y rotation (0/90/180/270), mirroring (x/z), and semantic palette_override. Automatically transforms all directional BlockStates via Minecraft's native rotation/mirror engine and applies directly with full Undo & Checkpoint support.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"id\":{\"type\":\"string\",\"description\":\"Prefab id from list_prefabs, e.g. windows/medieval-bay-window.\"},\n"
                        + "  \"target_path\":{\"type\":\"string\",\"description\":\"Workspace TOML path (e.g. workspace/facade.toml or facade.toml). Created if missing.\"},\n"
                        + "  \"at\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Workspace-relative [x, y, z] where the prefab anchor is placed.\"},\n"
                        + "  \"rotate\":{\"type\":\"integer\",\"enum\":[0,90,180,270],\"description\":\"Clockwise Y rotation in degrees. Default 0.\"},\n"
                        + "  \"mirror\":{\"type\":\"string\",\"enum\":[\"none\",\"x\",\"z\"],\"description\":\"Optional horizontal mirror before rotation. Default none.\"},\n"
                        + "  \"palette_override\":{\"type\":\"object\",\"description\":\"Optional map overriding this prefab's own semantic palette keys (unknown keys are rejected), e.g. {\\\"frame\\\":\\\"minecraft:dark_oak_log\\\",\\\"sill\\\":\\\"minecraft:oak_stairs\\\"}. A bare block id keeps the original properties the new block supports; unsupported ones are dropped with a warning.\"},\n"
                        + "  \"part_name\":{\"type\":\"string\",\"description\":\"Optional [[part]] name in target_path. Defaults to a unique prefab_<slug>, prefab_<slug>_2, ... so repeated stamps never replace each other. An explicit name that already exists is an error unless replace_existing=true.\"},\n"
                        + "  \"replace_existing\":{\"type\":\"boolean\",\"description\":\"Allow an explicit part_name to replace the existing part of that name. Default false.\"},\n"
                        + "  \"priority\":{\"type\":\"integer\",\"description\":\"Optional part priority (default 20).\"}},\n"
                        + " \"required\":[\"id\",\"target_path\",\"at\"],\"additionalProperties\":false}");
        add(tools, "list_structures", true, com.p2s.P2SBackport.setOf(),
                "List structure files that import_structure can read: schematics the player put in config/p2s_schematics/ (.litematic, .schem, .nbt; ids like files:houses/cottage.litematic) and the vanilla structure templates shipped in the running game (ids like vanilla:village/plains/houses/plains_small_house_1, also ancient_city, trail_ruins, bastion, igloo, shipwreck ...). Use these as reference material for harvesting detailed components.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"source\":{\"type\":\"string\",\"enum\":[\"all\",\"files\",\"vanilla\"],\"description\":\"Which source to list. Default all.\"},\n"
                        + "  \"query\":{\"type\":\"string\",\"description\":\"Case-insensitive substring filter on the id, e.g. village/taiga or house.\"},\n"
                        + "  \"limit\":{\"type\":\"integer\",\"description\":\"Max entries (default 200, max 2000).\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "import_structure", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Read a structure file (an id from list_structures) and either describe it (info_only) or write it as a workspace TOML file, which applies it to the world like any workspace file, so you can capture_build_view it and extract_prefab the well-made details. Palette keys are named after the blocks; one [[part]] per Y layer. Blocks this Minecraft version does not know are skipped and reported; entities (item frames, armor stands, paintings) and block-entity contents (chest items, sign text) are not imported. Pick an empty area first (inspect_world); a large source can be cropped with from/to.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"id\":{\"type\":\"string\",\"description\":\"Structure id from list_structures (files:... or vanilla:...).\"},\n"
                        + "  \"info_only\":{\"type\":\"boolean\",\"description\":\"Only report size, block counts, entities and unknown blocks; write nothing. Default false.\"},\n"
                        + "  \"target_path\":{\"type\":\"string\",\"description\":\"Workspace TOML path to create, e.g. workspace/ref-taiga-house.toml. Required unless info_only.\"},\n"
                        + "  \"at\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Workspace-relative [x, y, z] of the imported box's minimum corner. Default [0, 0, 0].\"},\n"
                        + "  \"from\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Optional structure-local [x, y, z] crop start (inclusive).\"},\n"
                        + "  \"to\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"description\":\"Optional structure-local [x, y, z] crop end (inclusive).\"},\n"
                        + "  \"replace\":{\"type\":\"boolean\",\"description\":\"Overwrite target_path if it exists. Default false.\"}},\n"
                        + " \"required\":[\"id\"],\"additionalProperties\":false}");
        tools.put("search_block_ids", ToolCatalog.find("search_block_ids"));
        add(tools, "describe_block_state", true, com.p2s.P2SBackport.setOf(),
                "Inspect exact BlockState properties, allowed values, defaults, and parse validity for one or more blocks in the running Minecraft version. Always query before guessing unfamiliar blockstate properties (e.g. wall connections, stair half/shape, door hinge, log axis, waterlogged). Supports single 'block' or array 'blocks'.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"block\":{\"type\":\"string\",\"description\":\"Block ID or full state string, e.g. minecraft:oak_stairs or minecraft:cobblestone_wall[north=low].\"},\n"
                        + "  \"blocks\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"Batch up to 20 block IDs/states.\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "capture_world", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Capture non-air world blocks in the current project bounds into a baseline and workspace file (default captured.toml) without modifying world blocks. Air blocks are omitted. Use when refactoring an existing area across multiple steps; never auto-run unless the user wants import/capture.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"raw_path\":{\"type\":\"string\",\"description\":\"Target workspace file for captured TOML. Default captured.toml.\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "verify_capture_equivalence", true, com.p2s.P2SBackport.setOf(),
                "Verify refactored modular workspace files (staged or committed) against the captured world baseline. Checks necessary non-air block coordinates and block IDs (ignoring air and noisy derived states) and reports any missing, extra, or mismatched blocks plus overridable common BlockState diffs.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"candidate_paths\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"Optional list of workspace files to verify. Defaults to all files other than captured.toml.\"},\n"
                        + "  \"exclude_paths\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"Optional list of workspace files to exclude.\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "commit_capture_refactor", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Verify equivalence and finalize a multi-step capture refactor: forcibly overrides differing common BlockState properties from the baseline if override_states=true, commits staged modular files with zero world block writes, and optionally removes raw captured.toml.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"candidate_paths\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},\n"
                        + "  \"exclude_paths\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},\n"
                        + "  \"override_states\":{\"type\":\"boolean\",\"description\":\"Programmatically preserve differing baseline common BlockStates via _state_overrides. Default true.\"},\n"
                        + "  \"remove_raw\":{\"type\":\"boolean\",\"description\":\"Remove captured.toml after committing modular files. Default true.\"},\n"
                        + "  \"checkpoint_label\":{\"type\":\"string\",\"description\":\"Optional checkpoint label.\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "ask_user", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE, Effect.INTERACTION),
                "Ask the player to choose between 2 or 3 options. Your turn pauses until they answer; later calls in the same "
                        + "batch are not executed.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"prompt\":{\"type\":\"string\"},\n"
                        + "  \"options\":{\"type\":\"array\",\"minItems\":2,\"maxItems\":3,\"items\":{\"type\":\"object\",\"properties\":{\n"
                        + "    \"id\":{\"type\":\"string\"},\"label\":{\"type\":\"string\"},\"description\":{\"type\":\"string\"}},\"required\":[\"label\"]}}},\n"
                        + " \"required\":[\"prompt\",\"options\"],\"additionalProperties\":false}");
        add(tools, "confirm_variants", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE, Effect.INTERACTION),
                "Before batch-building several buildings or variants, show the player a table with one row per building "
                        + "(e.g. name, footprint, floors, style, main materials) to edit and confirm. The player can change "
                        + "cells, remove rows and add a note. Your turn pauses; the confirmed table (or a cancellation) "
                        + "arrives as the next user message, and you then build exactly the confirmed rows. Later calls in "
                        + "the same batch are not executed.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"title\":{\"type\":\"string\",\"description\":\"What is being built, e.g. 'Harbour district, 6 houses'.\"},\n"
                        + "  \"columns\":{\"type\":\"array\",\"minItems\":1,\"maxItems\":8,\"items\":{\"type\":\"string\"},"
                        + "\"description\":\"Column names, in the player's language.\"},\n"
                        + "  \"rows\":{\"type\":\"array\",\"minItems\":1,\"maxItems\":30,\"items\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},"
                        + "\"description\":\"One row per building; cells in column order, short (max 120 chars).\"},\n"
                        + "  \"note\":{\"type\":\"string\",\"description\":\"Optional assumptions shown above the table.\"}},\n"
                        + " \"required\":[\"title\",\"columns\",\"rows\"],\"additionalProperties\":false}");
        add(tools, "report_comparison", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE),
                "After capture_build_view, when the build follows a reference image (attached by the player or from "
                        + "generate_reference_image), show the player the reference and your capture side by side with "
                        + "the 1-3 differences that matter most (silhouette, proportions, roof, materials, details), most "
                        + "important first. Then fix them. Image ids come from tool results and [Attached image ids: ...].",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"reference_image_id\":{\"type\":\"string\"},\n"
                        + "  \"capture_image_id\":{\"type\":\"string\",\"description\":\"image_id returned by capture_build_view.\"},\n"
                        + "  \"differences\":{\"type\":\"array\",\"minItems\":1,\"maxItems\":3,\"items\":{\"type\":\"object\",\"properties\":{\n"
                        + "    \"title\":{\"type\":\"string\",\"description\":\"Short, in the player's language.\"},"
                        + "\"detail\":{\"type\":\"string\",\"description\":\"What differs and how you will fix it.\"}},\"required\":[\"title\"]}},\n"
                        + "  \"verdict\":{\"type\":\"string\",\"description\":\"Optional one-line overall match.\"}},\n"
                        + " \"required\":[\"reference_image_id\",\"capture_image_id\",\"differences\"],\"additionalProperties\":false}");
        tools.put("update_plan", ToolCatalog.find("update_plan"));
        add(tools, "task", true, com.p2s.P2SBackport.setOf(Effect.SUBAGENT_STATE),
                "Start a subagent on a delegated task, or continue a finished one by giving id and instruction. You are "
                        + "notified when it finishes. Assign files with owned_paths, then wait for the result instead of duplicating its work. Read profiles for effective tools.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"task\":{\"type\":\"string\",\"description\":\"What the new subagent should do.\"},\n"
                        + "  \"profile_id\":{\"type\":\"string\",\"description\":\"Profile from agents/. Default general-planner.\"},\n"
                        + "  \"skill_ids\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}},\n"
                        + "  \"owned_paths\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"Exclusive workspace/ files for this task, including new files. Retained on continue.\"},\n"
                        + "  \"metadata\":{\"type\":\"object\"},\n"
                        + "  \"id\":{\"type\":\"string\",\"description\":\"Existing subagent to continue.\"},\n"
                        + "  \"instruction\":{\"type\":\"string\",\"description\":\"Instruction when continuing.\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "task_status", true, com.p2s.P2SBackport.setOf(),
                "Get a task result by id or list this session's tasks. The parent can wait up to 30s with wait=true; timed_out means still active.",
                "{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"},\"include_deleted\":{\"type\":\"boolean\"},\n"
                        + "  \"wait\":{\"type\":\"boolean\"},\"timeout_ms\":{\"type\":\"integer\",\"minimum\":1,\"maximum\":30000}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "task_cancel", true, com.p2s.P2SBackport.setOf(Effect.SUBAGENT_STATE),
                "Stop and remove a subagent.",
                "{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"required\":[\"id\"],\"additionalProperties\":false}");
        add(tools, "script", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE, Effect.PROJECT_STATE, Effect.SUBAGENT_STATE),
                "Run JavaScript as one tool call; only its output comes back to you. Use it to batch many reads or searches and return just what you need, or to edit workspace files programmatically (loops, generated geometry). Engine: Rhino ES2017-style; no async/await (calls are synchronous), no class syntax, no f(...spread) calls, no ...rest parameters on arrow functions (use function (...args) {}). Globals: tools.<name>(args) calls another tool and returns its result object (throws Error on failure); batch([{tool, args}, ...]) runs read-only calls concurrently and returns one item per request, in order: {ok:true, result:<that tool's result object>} or {ok:false, error, result:{ok:false, error}} (it does not throw; check item.ok); e.g. batch([{tool:'ls',args:{path:'skills'}}])[0].result.entries; text(value), console.log(...), return value; store(key, value) / load(key) keep small JSON across scripts; fs.read(path), fs.readCommitted(path), fs.write(path, text), fs.list(dir), fs.exists(path), fs.delete(path), fs.move(from, to); ws.load(path) returns {workspace, palette, parts:[{name, priority, actions:[...]}]} and ws.save(path, doc) writes it back; geo shapes return action arrays: geo.circle/disk({center, radius, axis?, block, thickness?}), geo.sphere/dome({center, radius, block, hollow?, thickness?}), geo.cylinder({base, radius, height, axis?, block, hollow?}), geo.cone({base, radius, height, block, hollow?}), geo.torus({center, major, minor, block}), geo.spiral({center, radius, height, turns, block, width?}), geo.bezier({points:[2-4 points], block}), geo.arch({from, to, height, block, thickness?}), geo.fromVoxels([[x,y,z,block?],...], defaultBlock); transforms geo.translate(actions, [dx,dy,dz]), geo.rotateY(actions, quarterTurns, pivot?, palette?), geo.mirror(actions, 'x'|'y'|'z', at, palette?), geo.scale(actions, factor). Building components also return action arrays: parts.gableRoof/hipRoof/window/door/wallWithOpenings/stairs/chimney/floor/pillars({...}) from the editable skills/component-library/subdocs/parts*.js (see that skill's SKILL.md; do not name a local variable parts). Passing palette lets rotateY/mirror derive rotated/mirrored BlockState variants. Coordinates are workspace-relative. fs/ws writes are staged together only if the script succeeds; a failing or stopped script changes nothing. tools.edit/write/set_part are staged immediately. world.scan({path} | {from, to} | {}, pad?, light?, owners?) reads every block of a box in one call (palette entries {state, id, air, collision, full, fluid, props}; forEach, components, at, cell, pos, offset, survives, light, owner); see skills/build-audit/SKILL.md. Not callable from scripts: script, sh, ask_user, confirm_variants, report_comparison. Optional first line: // @options: {\"timeout_ms\": 60000, \"max_output_chars\": 20000}. Limits: 30 s default (120 s max), 256 tool calls, 20000 actions per saved file.",
                "{\"type\":\"object\",\"properties\":{\"source\":{\"type\":\"string\",\"description\":\"JavaScript source (a function body; top-level return is allowed).\"}},\n"
                        + " \"required\":[\"source\"],\"additionalProperties\":false}");
        add(tools, "sh", true, com.p2s.P2SBackport.setOf(Effect.PROJECT_STATE),
                "Run a bash-like command line on the virtual file system (not an OS shell). Supports pipes, && || ;, "
                        + "> >> <, 2>/dev/null, 2>&1, quotes and globs. Commands: ls cat head tail wc grep find sed sort uniq "
                        + "cut tr cp mv rm tee echo printf diff tomlfmt true false. sed supports s///[gi N p], p, d, q, =, "
                        + "line/$//regex/ addresses and ranges, -n -i -E; regexes use Java syntax (BRE is converted). "
                        + "No variables, loops or $(...): use script for logic. diff FILE shows staged vs committed. Writes "
                        + "to workspace/ are staged together only when no command failed. 10 s timeout.",
                "{\"type\":\"object\",\"properties\":{\"command\":{\"type\":\"string\"}},\"required\":[\"command\"],\"additionalProperties\":false}");
        add(tools, "generate_reference_image", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE),
                "Generate an architectural reference image (text-to-image or image-to-image) using the configured image generation model. "
                        + "Use when visual composition, silhouette, facade proportions, or style transformation would help plan a complex Minecraft build. "
                        + "The generated image is archived in the player's Image Studio gallery and returned directly to you as a visual observation. Maximum 2 calls per run.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"mode\":{\"type\":\"string\",\"enum\":[\"t2i\",\"i2i\"],\"description\":\"t2i (text-to-image, default) or i2i (image-to-image edit/restyle using reference_image_ids).\"},\n"
                        + "  \"prompt\":{\"type\":\"string\",\"description\":\"Detailed visual description of the building, materials, lighting, and viewpoint.\"},\n"
                        + "  \"aspect_ratio\":{\"type\":\"string\",\"enum\":[\"1:1\",\"16:9\",\"4:3\",\"3:4\"],\"description\":\"Output aspect ratio. Default 1:1.\"},\n"
                        + "  \"style_preset\":{\"type\":\"string\",\"enum\":[\"voxel\",\"orthographic\",\"concept\",\"none\"],\"description\":\"Optional architectural style helper. Default voxel.\"},\n"
                        + "  \"reference_image_ids\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"Required for mode=i2i: 1-4 image IDs from user attachments or earlier generated images.\"},\n"
                        + "  \"strength\":{\"type\":\"number\",\"minimum\":0.05,\"maximum\":1.0,\"description\":\"Optional i2i redraw strength (0.05-1.0, default 0.55).\"}},\n"
                        + " \"required\":[\"prompt\"],\"additionalProperties\":false}");
        add(tools, "capture_build_view", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE),
                "Capture live 3D in-game screenshots of the currently built structure from one or more camera angles (default: a 2x2 annotated quad grid of ISO SE, ISO NW, FRONT, and TOP PLAN) and return the rendered image visually. "
                        + "Use after building or modifying structures to visually inspect your work, compare against any reference image, and catch defects like inverted roof stairs, asymmetric facades, floating blocks, or poor proportions before finishing. Maximum 3 calls per run.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"views\":{\"type\":\"array\",\"items\":{\"type\":\"string\",\"enum\":[\"quad\",\"iso\",\"iso_se\",\"iso_sw\",\"iso_nw\",\"iso_ne\",\"front\",\"back\",\"left\",\"right\",\"top\"]},\"description\":\"1-4 camera presets to capture. Omit or pass [\\\"quad\\\"] for the default 2x2 contact sheet (ISO SE, ISO NW, FRONT, TOP).\"},\n"
                        + "  \"from\":{\"type\":\"array\",\"minItems\":3,\"maxItems\":3,\"items\":{\"type\":\"integer\"},\"description\":\"First world block coordinate [x,y,z] of the inclusive region to frame. Use with to for a single building or facade.\"},\n"
                        + "  \"to\":{\"type\":\"array\",\"minItems\":3,\"maxItems\":3,\"items\":{\"type\":\"integer\"},\"description\":\"Opposite world block coordinate, inclusive.\"},\n"
                        + "  \"yaw\":{\"type\":\"number\",\"description\":\"Optional yaw in degrees for a single orbit view. 0 looks south, 90 west.\"},\n"
                        + "  \"pitch\":{\"type\":\"number\",\"minimum\":-90,\"maximum\":90,\"description\":\"Pitch for a single orbit view. Positive looks down.\"},\n"
                        + "  \"zoom\":{\"type\":\"number\",\"minimum\":0.1,\"maximum\":10,\"description\":\"Framing zoom multiplier; greater than 1 zooms in.\"},\n"
                        + "  \"max_edge\":{\"type\":\"integer\",\"minimum\":384,\"maximum\":1536,\"description\":\"Longest image edge in pixels; defaults to 1024.\"},\n"
                        + "  \"shots\":{\"type\":\"array\",\"minItems\":1,\"maxItems\":4,\"description\":\"Custom cameras instead of presets. Use exact positions for street-level and interior photos.\",\"items\":{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                        + "\"position\":{\"type\":\"array\",\"minItems\":3,\"maxItems\":3,\"items\":{\"type\":\"number\"},\"description\":\"Exact world camera [x,y,z]. Omit to orbit the target region.\"},"
                        + "\"look_at\":{\"type\":\"array\",\"minItems\":3,\"maxItems\":3,\"items\":{\"type\":\"number\"},\"description\":\"World point to aim at; requires position and replaces yaw/pitch.\"},"
                        + "\"yaw\":{\"type\":\"number\"},\"pitch\":{\"type\":\"number\",\"minimum\":-90,\"maximum\":90},"
                        + "\"zoom\":{\"type\":\"number\",\"minimum\":0.1,\"maximum\":10},\"fov\":{\"type\":\"number\",\"minimum\":5,\"maximum\":130},\"label\":{\"type\":\"string\"}}}},\n"
                        + "  \"show_bounds\":{\"type\":\"boolean\",\"description\":\"Whether to keep selection/project bounding box lines visible in the photo. Default false.\"},\n"
                        + "  \"label\":{\"type\":\"string\",\"description\":\"Optional short note describing what you are inspecting (e.g. 'After roof & facade pass').\"}},\n"
                        + " \"additionalProperties\":false}");
        add(tools, "memory_upsert", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE),
                "Create or update one concise persistent memory entry injected into the system prompt across sessions and compaction. "
                        + "Use for stable player preferences or durable project facts and decisions. "
                        + "File reusable Minecraft building rules in Skills with skill_upsert_subdoc (its index_line keeps skills/INDEX.md current). "
                        + "An existing entry with the same key is updated in place; when the bucket exceeds its cap the least recently updated entries are evicted. Do NOT store Minecraft mechanics, raw tool output, transient progress, or attempt to edit player-only global rules.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"scope\":{\"type\":\"string\",\"enum\":[\"global\",\"project\"],\"description\":\"global (stable cross-project player preference) or project (durable fact for this project only). Default project when a project is open.\"},\n"
                        + "  \"key\":{\"type\":\"string\",\"description\":\"Short stable slug key (lowercase a-z, 0-9, '-', '_', '.', ':', '/'; max 64 chars), e.g. pref-roof-style or canal-width. Reuse the same key to update an entry.\"},\n"
                        + "  \"value\":{\"type\":\"string\",\"description\":\"Single concise sentence (<= 240 chars).\"}},\n"
                        + " \"required\":[\"key\",\"value\"],\"additionalProperties\":false}");
        add(tools, "memory_remove", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE),
                "Remove an obsolete or incorrect persistent memory entry by key. The exact entry text is only matched when the argument is not the key of any entry.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"scope\":{\"type\":\"string\",\"enum\":[\"global\",\"project\"],\"description\":\"Memory bucket scope. Default global.\"},\n"
                        + "  \"key\":{\"type\":\"string\",\"description\":\"The memory key to remove (exact entry text is accepted as a fallback when no key matches).\"}},\n"
                        + " \"required\":[\"key\"],\"additionalProperties\":false}");
        add(tools, "skill_upsert_subdoc", true, com.p2s.P2SBackport.setOf(Effect.SESSION_STATE),
                "Create or update a categorized skill knowledge subdoc under skills/<skill_id>/subdocs/<topic>.md following Skills YAML frontmatter + Markdown format. "
                        + "Use after verifying a building correction (e.g. roof stair facing -> component-library/subdocs/roof-gable.md) or when recording reusable Minecraft mechanics (e.g. sugar cane placement -> mc-mechanics/subdocs/agriculture.md). "
                        + "Prefer mode='append' to preserve existing notes (a duplicate block is reported as unchanged; frontmatter in appended content is stripped), or read the existing subdoc first before mode='replace'. Built-in default subdocs reject mode='replace'; append to them or write a new subdoc instead. The path must stay under subdocs/. Creates skills/<skill_id>/SKILL.md if skill_id is a new custom skill. Never modifies SKILL.md of existing skills or player-only global rules. "
                        + "skills/INDEX.md (shown in your system prompt) lists when to read each doc: pass index_line to add or refresh this doc's line; it is required when the doc is not indexed yet.",
                "{\"type\":\"object\",\"properties\":{\n"
                        + "  \"skill_id\":{\"type\":\"string\",\"description\":\"Target skill directory slug (lowercase a-z, 0-9, '-', '_'), e.g. component-library or mc-mechanics.\"},\n"
                        + "  \"path\":{\"type\":\"string\",\"description\":\"Subdoc path under subdocs/, e.g. subdocs/roof-notes.md or subdocs/agriculture.md ('..' segments may not leave subdocs/).\"},\n"
                        + "  \"name\":{\"type\":\"string\",\"description\":\"Short human-readable subdoc title.\"},\n"
                        + "  \"description\":{\"type\":\"string\",\"description\":\"One-line summary of when to consult this subdoc.\"},\n"
                        + "  \"content\":{\"type\":\"string\",\"description\":\"Concise, reusable Markdown rules/examples to store.\"},\n"
                        + "  \"mode\":{\"type\":\"string\",\"enum\":[\"append\",\"replace\"],\"description\":\"append (default, safe additive update) or replace (after reading existing file; keeps the existing name/description when omitted; not allowed on built-in default subdocs).\"},\n"
                        + "  \"skill_name\":{\"type\":\"string\",\"description\":\"Optional display name when creating a brand-new custom skill.\"},\n"
                        + "  \"skill_description\":{\"type\":\"string\",\"description\":\"Optional description when creating a brand-new custom skill.\"},\n"
                        + "  \"index_line\":{\"type\":\"string\",\"description\":\"When to read this doc, as situations a future build would hit (<= 160 chars), e.g. 'window sills with flower pots, glass pane connections'. Written to skills/INDEX.md as '- <index_line> → <path>'.\"}},\n"
                        + " \"required\":[\"skill_id\",\"path\",\"content\"],\"additionalProperties\":false}");
        return com.p2s.P2SBackport.listCopyOf(tools.values());
    }

    private static void add(Map<String, ToolDefinition> tools, String name, boolean clientTool, Set<Effect> effects,
                            String description, String parametersJson) {
        JsonObject function = new JsonObject();
        function.addProperty("name", name);
        function.addProperty("description", com.p2s.P2SBackport.strip(description));
        function.add("parameters", com.p2s.P2SJson.parse(parametersJson).getAsJsonObject());
        JsonObject declaration = new JsonObject();
        declaration.addProperty("type", "function");
        declaration.add("function", function);
        tools.put(name, new ToolDefinition(name, clientTool, effects, declaration));
    }
}
