"""Deterministic OpenAI Chat fixture for live UI & user edge-case acceptance on Minecraft 1.21."""
import json
import re

EDGE_CASE = re.compile(r'P2S-EDGE-(TERRAIN|LARGE|CAPTURE-SEED|CAPTURE-REFACTOR|PING2)-([a-z0-9]+)')


def _large_toml(tag):
    """Build a valid >42KB workspace TOML with a recognizable marker near the tail."""
    lines = [
        'format_version = 1',
        '[workspace]',
        f'name = "large-facade-{tag}"',
        'type = "manual"',
        '',
    ]
    # ~240 small parts/actions -> >42,000 bytes canonical TOML, well over Minecraft's 32KB packet string threshold.
    for i in range(235):
        x = i % 8
        y = 2 + (i // 64)
        z = (i // 8) % 8
        block = 'minecraft:quartz_block' if i % 2 == 0 else 'minecraft:smooth_stone'
        lines.extend([
            '[[part]]',
            f'name = "panel_segment_{i:03d}_detail_block_entry"',
            'priority = 10',
            '[[part.action]]',
            'type = "box"',
            f'block = "{block}"',
            f'from = [{x}, {y}, {z}]',
            f'to = [{x}, {y}, {z}]',
            'mode = "solid"',
            '',
        ])
    lines.extend([
        '[[part]]',
        f'name = "tail_marker_{tag}"',
        'priority = 10',
        '[[part.action]]',
        'type = "box"',
        'block = "minecraft:iron_block"',
        'from = [7, 5, 6]',
        'to = [7, 5, 6]',
        'mode = "solid"',
        '',
    ])
    text = '\n'.join(lines) + '\n'
    assert len(text.encode('utf-8')) > 42000, f'Expected >42KB TOML, got {len(text.encode("utf-8"))}'
    return text


def _layer_a_toml(tag):
    """Priority 10 layer on real ground (y=1 in local coords = superflat grass_block):
    - (1, 1, 1): stone_bricks over real grass (non-overlapped)
    - (2, 1, 1): stone_bricks over real grass (overlapped by layer_b prio 50)
    - (3, 1, 1): explicit minecraft:air carving real grass
    """
    return f"""format_version = 1
[workspace]
name = "edge-layer-a-{tag}"
type = "manual"

[[part]]
name = "foundation_low_prio"
priority = 10

[[part.action]]
type = "box"
block = "minecraft:stone_bricks"
from = [1, 1, 1]
to = [2, 1, 1]
mode = "solid"

[[part.action]]
type = "box"
block = "minecraft:air"
from = [3, 1, 1]
to = [3, 1, 1]
mode = "solid"
"""


def _layer_b_toml(tag):
    """Priority 50 layer overlapping (2, 1, 1) with oak_planks plus an air cell (4, 2, 1)."""
    return f"""format_version = 1
[workspace]
name = "edge-layer-b-{tag}"
type = "manual"

[[part]]
name = "overlay_high_prio"
priority = 50

[[part.action]]
type = "box"
block = "minecraft:oak_planks"
from = [2, 1, 1]
to = [2, 1, 1]
mode = "solid"

[[part.action]]
type = "box"
block = "minecraft:gold_block"
from = [4, 2, 1]
to = [4, 2, 1]
mode = "solid"
"""


def _capture_seed_toml(tag):
    """Seed real directional/stateful blocks in air above ground for capture+refactor testing."""
    return f"""format_version = 1
[workspace]
name = "capture-seed-{tag}"
type = "manual"

[[part]]
name = "stateful_sample"
priority = 10

[[part.action]]
type = "box"
block = "minecraft:oak_planks"
from = [0, 0, 0]
to = [2, 0, 0]
mode = "solid"

[[part.action]]
type = "box"
block = "minecraft:oak_stairs[facing=east,half=top]"
from = [0, 1, 0]
to = [0, 1, 0]
mode = "solid"

[[part.action]]
type = "box"
block = "minecraft:stone_brick_stairs[facing=north,half=bottom]"
from = [2, 1, 0]
to = [2, 1, 0]
mode = "solid"
"""


def _cap_base_toml(tag):
    return f"""format_version = 1
[workspace]
name = "cap-base-{tag}"
type = "component"

[[part]]
name = "base_planks"
priority = 10

[[part.action]]
type = "box"
block = "minecraft:oak_planks"
from = [0, 0, 0]
to = [2, 0, 0]
mode = "solid"
"""


def _cap_stairs_toml(tag):
    # Intentionally omit stair properties on one stair to force override_states=true -> _state_overrides!
    return f"""format_version = 1
[workspace]
name = "cap-stairs-{tag}"
type = "component"

[[part]]
name = "stair_trim"
priority = 20

[[part.action]]
type = "box"
block = "minecraft:oak_stairs"
from = [0, 1, 0]
to = [0, 1, 0]
mode = "solid"

[[part.action]]
type = "box"
block = "minecraft:stone_brick_stairs"
from = [2, 1, 0]
to = [2, 1, 0]
mode = "solid"
"""


def edge_ux_reply(body, run_dir):
    messages = body.get('messages') or []
    case = tag = None
    start = 0
    for i, item in enumerate(messages):
        if item.get('role') == 'user':
            matches = list(EDGE_CASE.finditer(str(item.get('content', ''))))
            if matches:
                m = matches[-1]
                case, tag, start = m[1], m[2], i
    if case is None:
        return None

    history = messages[start + 1:]
    answered = {call['id'] for m in history for call in (m.get('tool_calls') or [])}
    tool_results = {}
    for m in history:
        if m.get('role') == 'tool':
            try:
                tool_results[m.get('tool_call_id')] = json.loads(m.get('content', '{}'))
            except (TypeError, ValueError):
                tool_results[m.get('tool_call_id')] = {'raw': m.get('content', '')}

    def next_call(step_id, name, args):
        cid = f'edge_{case}_{tag}_{step_id}'
        if cid in answered:
            return None
        return ({
            'role': 'assistant',
            'content': None,
            'tool_calls': [{
                'id': cid,
                'type': 'function',
                'function': {'name': name, 'arguments': json.dumps(args)},
            }],
        }, 'tool_calls')

    if case == 'PING2':
        return case, tag, {'role': 'assistant', 'content': f'ACK EDGE PING2 {tag}'}, 'stop'

    if case == 'TERRAIN':
        # Stage layer_b (prio 50) and layer_a (prio 10) simultaneously so the test can apply B then A
        # and verify composite-aware Undo/Redo + explicit air carving on real grass terrain.
        calls = []
        for idx, (path, content) in enumerate((
            ('workspace/layer_b.toml', _layer_b_toml(tag)),
            ('workspace/layer_a.toml', _layer_a_toml(tag)),
        )):
            cid = f'edge_TERRAIN_{tag}_{idx}'
            if cid not in answered:
                calls.append({
                    'id': cid,
                    'type': 'function',
                    'function': {'name': 'write', 'arguments': json.dumps({'path': path, 'content': content})},
                })
        if calls:
            return case, tag, {'role': 'assistant', 'content': None, 'tool_calls': calls}, 'tool_calls'
        return case, tag, {'role': 'assistant', 'content': f'ACK EDGE TERRAIN {tag}'}, 'stop'

    if case == 'LARGE':
        step = next_call('write_large', 'write', {
            'path': 'workspace/large_facade.toml',
            'content': _large_toml(tag),
        })
        if step:
            return case, tag, step[0], step[1]
        return case, tag, {'role': 'assistant', 'content': f'ACK EDGE LARGE {tag}'}, 'stop'

    if case == 'CAPTURE-SEED':
        step = next_call('seed', 'write', {
            'path': 'workspace/raw_seed.toml',
            'content': _capture_seed_toml(tag),
        })
        if step:
            return case, tag, step[0], step[1]
        return case, tag, {'role': 'assistant', 'content': f'ACK EDGE CAPTURE-SEED {tag}'}, 'stop'

    if case == 'CAPTURE-REFACTOR':
        # 1) capture_world
        step = next_call('cap', 'capture_world', {'raw_path': 'captured.toml'})
        if step:
            return case, tag, step[0], step[1]
        # 2) write 2 semantic component files (without stair facing/half so override_states must kick in)
        step = next_call('write_base', 'write', {'path': 'workspace/cap_base.toml', 'content': _cap_base_toml(tag)})
        if step:
            return case, tag, step[0], step[1]
        step = next_call('write_stairs', 'write', {'path': 'workspace/cap_stairs.toml', 'content': _cap_stairs_toml(tag)})
        if step:
            return case, tag, step[0], step[1]
        # 3) verify_capture_equivalence
        candidates = ['workspace/cap_base.toml', 'workspace/cap_stairs.toml']
        step = next_call('verify1', 'verify_capture_equivalence', {'candidate_paths': candidates})
        if step:
            return case, tag, step[0], step[1]
        # 4) commit_capture_refactor #1 (with override_states=True)
        step = next_call('commit1', 'commit_capture_refactor', {
            'candidate_paths': candidates,
            'override_states': True,
            'remove_raw': True,
            'checkpoint_label': 'edge-refactor-1',
        })
        if step:
            return case, tag, step[0], step[1]
        # 5) commit_capture_refactor #2 (repeated refactor must stay idempotent & preserve _state_overrides)
        step = next_call('commit2', 'commit_capture_refactor', {
            'candidate_paths': candidates,
            'override_states': True,
            'remove_raw': True,
            'checkpoint_label': 'edge-refactor-2',
        })
        if step:
            return case, tag, step[0], step[1]
        # 6) Read cap_stairs.toml committed to verify _state_overrides survived repeated refactor
        step = next_call('read_stairs', 'read', {'path': 'workspace/cap_stairs.toml', 'committed': True})
        if step:
            return case, tag, step[0], step[1]

        summary = {
            k: tool_results.get(f'edge_CAPTURE-REFACTOR_{tag}_{k}', {})
            for k in ('cap', 'verify1', 'commit1', 'commit2', 'read_stairs')
        }
        (run_dir / f'edge-capture-{tag}.json').write_text(json.dumps(summary, ensure_ascii=False, indent=2) + '\n')
        ok_all = (
            summary['cap'].get('ok') is True
            and summary['verify1'].get('ok') is True
            and summary['verify1'].get('equivalent') is True
            and summary['commit1'].get('ok') is True
            and summary['commit2'].get('ok') is True
            and summary['read_stairs'].get('ok') is True
            and '_state_overrides' in str(summary['read_stairs'].get('content', ''))
        )
        verdict = 'ACK EDGE CAPTURE-REFACTOR' if ok_all else 'FAIL EDGE CAPTURE-REFACTOR'
        return case, tag, {'role': 'assistant', 'content': f'{verdict} {tag}'}, 'stop'

    return None
