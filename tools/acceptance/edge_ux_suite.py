"""Live Minecraft 1.21 UI & user edge-case acceptance suite (Studio v3 + real world + >40KB bridge + terrain Undo)."""
import argparse
import json
import math
from pathlib import Path
import threading
import time
import zipfile

from fixture_provider import serve_existing_fixture
from ui import Window, bind, Ptr, Int, UInt, ULong
from world_suite import Acceptance


class EdgeUxAcceptance(Acceptance):
    def _xy(self, state, gx, gy):
        return (
            round(gx * state['windowWidth'] / state['guiWidth']),
            round(gy * state['windowHeight'] / state['guiHeight']),
        )

    def click_gui(self, state, gx, gy, button=1, settle=0.22):
        px, py = self._xy(state, gx, gy)
        self.win.click(px, py, button)
        time.sleep(settle)
        self.moves.append({'clickGui': [round(gx, 1), round(gy, 1)], 'button': button})

    def scroll_gui(self, state, gx, gy, clicks, direction='down'):
        # X11 button 5 = wheel down, button 4 = wheel up
        btn = 5 if direction == 'down' else 4
        px, py = self._xy(state, gx, gy)
        for _ in range(clicks):
            self.win.click(px, py, btn)
            time.sleep(0.05)
        time.sleep(0.18)
        self.moves.append({'scrollGui': [round(gx, 1), round(gy, 1)], 'direction': direction, 'clicks': clicks})

    def drag_gui(self, state, gx1, gy1, gx2, gy2):
        px1, py1 = self._xy(state, gx1, gy1)
        px2, py2 = self._xy(state, gx2, gy2)
        motion = bind(self.win.xt, 'XTestFakeMotionEvent', Int, Ptr, Int, Int, Int, ULong)
        btn = bind(self.win.xt, 'XTestFakeButtonEvent', Int, Ptr, UInt, Int, ULong)
        motion(self.win.display, -1, self.win.left + px1, self.win.top + py1, 0)
        self.win.flush()
        time.sleep(0.1)
        btn(self.win.display, 1, 1, 0)
        self.win.flush()
        for step in range(1, 7):
            t = step / 6.0
            motion(self.win.display, -1,
                   self.win.left + round(px1 + (px2 - px1) * t),
                   self.win.top + round(py1 + (py2 - py1) * t), 0)
            self.win.flush()
            time.sleep(0.03)
        btn(self.win.display, 1, 0, 0)
        self.win.flush()
        time.sleep(0.25)
        self.moves.append({'dragGui': [[gx1, gy1], [gx2, gy2]]})

    def key(self, *keys, settle=0.18):
        self.win.chord(list(keys))
        time.sleep(settle)
        self.moves.append({'keys': list(keys)})

    def resize(self, width, height):
        self.win.resize(width, height)
        self.game.wait('window resize applied',
                       lambda s: s['windowWidth'] == width and s['windowHeight'] == height, timeout=10)
        self.win.close()
        self.win = Window(self.args.run_dir)
        time.sleep(0.25)

    def shot(self, name):
        time.sleep(0.2)
        path = self.out / f'{name}.png'
        self.win.screenshot(path)
        if not path.read_bytes().startswith(b'\x89PNG\r\n\x1a\n'):
            raise RuntimeError(f'screenshot {name} did not produce a PNG')
        self.pictures.append(path.name)
        self.save()

    def visible_boxes(self, state):
        return sorted(
            [w for w in state.get('widgets', []) if w.get('visible') and w.get('active')],
            key=lambda w: (w['y'], w['x']),
        )

    def read_config(self):
        return json.loads((self.args.game_dir / 'config/p2s_client.json').read_text())

    def _export_zip(self):
        exports_dir = self.args.game_dir / 'config/p2s_exports'
        before = set(exports_dir.glob('*.zip')) if exports_dir.is_dir() else set()
        self.game.action('export')
        end = time.monotonic() + 35
        while time.monotonic() < end:
            after = set(exports_dir.glob('*.zip')) if exports_dir.is_dir() else set()
            new = after - before
            if new:
                return new.pop()
            time.sleep(0.2)
        raise RuntimeError('Expected a completed diagnostic export ZIP')

    def _studio_geometry(self, state, shows_preview=True, preview_frac=0.34):
        w, h = state['guiWidth'], state['guiHeight']
        rail_w = 102 if w < 680 else 130
        body_y, body_h = 30, max(120, h - 50)
        if shows_preview and w >= 480:
            avail = max(200, w - rail_w)
            min_w = 180
            max_w = max(min_w, avail - 210)
            prev_w = max(min_w, min(max_w, round(avail * preview_frac)))
        else:
            prev_w = 0
        center_x = rail_w
        center_w = max(200, w - rail_w - prev_w)
        return {
            'w': w, 'h': h, 'rail_w': rail_w, 'body_y': body_y, 'body_h': body_h,
            'prev_w': prev_w, 'center_x': center_x, 'center_w': center_w,
        }

    def run(self):
        self.win = Window(self.args.run_dir)
        self.moves = []
        g = self.game
        try:
            s = g.wait('world and acceptance bridge ready',
                       lambda st: st.get('worldReady') and st.get('bridgeReady'))
            self.artifact = {k: s.get(k) for k in (
                'mcVersion', 'modVersion', 'namespace', 'development', 'windowWidth', 'windowHeight', 'guiWidth', 'guiHeight'
            )}
            self.check('idle world ready', not s['busy'] and not s['pendingPaths'] and not s.get('choice'))

            # Ensure Studio Workbench is open
            if not s.get('screen'):
                self.key('o')
            s = g.wait('Studio Workbench opened',
                       lambda st: st.get('screen', '').endswith('P2SWorkbenchScreen'))
            self.shot('01-studio-initial')

            # =====================================================================
            # 1) Narrow window resize & Settings layout stress
            # =====================================================================
            orig_size = (s['windowWidth'], s['windowHeight'])
            scale = s['windowWidth'] / s['guiWidth']
            narrow_px = (round(480 * scale), round(270 * scale))
            self.resize(*narrow_px)
            s = g.state()
            self.check('narrow logical window renders without closing Studio',
                       s['guiWidth'] == 480 and s['guiHeight'] == 270 and s['screen'].endswith('P2SWorkbenchScreen'),
                       gui=[s['guiWidth'], s['guiHeight']], screen=s['screen'])
            self.shot('02-narrow-chat')
            self.key('Alt_L', '6')
            time.sleep(0.25)
            self.shot('03-narrow-settings')
            self.resize(*orig_size)
            s = g.state()
            self.check('window restored to original dimensions',
                       (s['windowWidth'], s['windowHeight']) == orig_size,
                       pixel=[s['windowWidth'], s['windowHeight']], gui=[s['guiWidth'], s['guiHeight']])

            # =====================================================================
            # 2) Settings -> LLM Repeated Edit & Save + Scroll + Validation + Live URL Proof
            # =====================================================================
            self.key('Alt_L', '6')
            time.sleep(0.25)
            s = g.state()
            geom_settings = self._studio_geometry(s, shows_preview=False)
            seg_x = geom_settings['center_x'] + 10
            seg_w = min(460, geom_settings['center_w'] - 20)
            tab_y = geom_settings['body_y'] + 15
            tab_w = seg_w / 3.0

            # Click LLM sub-tab (tab index 1)
            self.click_gui(s, seg_x + tab_w * 1.5, tab_y)
            s = g.wait('LLM settings edit boxes visible',
                       lambda st: len(self.visible_boxes(st)) >= 4, timeout=8)
            orig_cfg = self.read_config()
            orig_url = orig_cfg['apiUrl']

            boxes = self.visible_boxes(s)
            api_url_box = boxes[0]
            api_key_box = boxes[1]
            # Sticky Save button coordinates (exact WbSettingsView.renderLlmTab math):
            # bodyY = 30 + 30 + 6 = 66, footH(status)=18, bodyH = 400 - 36 - 18 - 4 = 342
            # llmFootH = 28, llmH = bodyH - 28 - 4 = 310, save fy = 66 + 310 + 6 = 382
            body_y = geom_settings['body_y'] + 36
            body_h = max(60, geom_settings['body_y'] + geom_settings['body_h'] - body_y - 18 - 4)
            llm_h = max(60, body_h - 28 - 4)
            save_x = geom_settings['center_x'] + 10 + 55
            save_y = body_y + llm_h + 6 + 10

            # Save #1: modify apiUrl -> ?pass=1
            self.click_gui(s, api_url_box['x'] + 20, api_url_box['y'] + 9)
            s = g.wait('apiUrlBox focused for edit #1',
                       lambda st: any(w['focused'] and w['x'] == api_url_box['x'] and w['y'] == api_url_box['y']
                                      for w in st.get('widgets', [])), timeout=6)
            self.key('Control_L', 'a')
            self.key('BackSpace')
            url_pass1 = orig_url + '?pass=1'
            self.win.type_text(url_pass1)
            time.sleep(0.15)
            self.click_gui(s, save_x, save_y)
            time.sleep(0.3)
            cfg1 = self.read_config()
            self.check('LLM Settings 1st Save persists modified URL',
                       cfg1.get('apiUrl') == url_pass1, expected=url_pass1, actual=cfg1.get('apiUrl'))
            self.shot('04-llm-save-1')

            # Scroll down LLM panel and click Save while scrolled (must not be intercepted by scrolled boxes!)
            scroll_mid_x = geom_settings['center_x'] + geom_settings['center_w'] / 2
            scroll_mid_y = body_y + llm_h / 2
            self.scroll_gui(s, scroll_mid_x, scroll_mid_y, 10, direction='down')
            s_scrolled = g.state()
            self.shot('05-llm-scrolled-down')
            # Verify scrolling actually moved widgets up
            scrolled_boxes = self.visible_boxes(s_scrolled)
            self.check('LLM panel scrolled down and kept visible lower widgets',
                       len(scrolled_boxes) >= 2 and all(w['y'] != api_url_box['y'] or w['x'] != api_url_box['x']
                                                        for w in scrolled_boxes[:1]),
                       visibleCount=len(scrolled_boxes), firstY=scrolled_boxes[0]['y'] if scrolled_boxes else None)

            # Scroll back to top and do Save #2 WITHOUT closing Settings!
            self.scroll_gui(s_scrolled, scroll_mid_x, scroll_mid_y, 14, direction='up')
            s = g.wait('apiUrlBox back at top after scrolling up',
                       lambda st: any(w['visible'] and w['x'] == api_url_box['x'] and w['y'] == api_url_box['y']
                                      for w in st.get('widgets', [])), timeout=6)
            self.click_gui(s, api_url_box['x'] + 20, api_url_box['y'] + 9)
            s = g.wait('apiUrlBox focused for edit #2',
                       lambda st: any(w['focused'] and w['x'] == api_url_box['x'] and w['y'] == api_url_box['y']
                                      for w in st.get('widgets', [])), timeout=6)
            self.key('Control_L', 'a')
            self.key('BackSpace')
            url_pass2 = orig_url + '?pass=2'
            self.win.type_text(url_pass2)
            time.sleep(0.15)
            self.click_gui(s, save_x, save_y)
            time.sleep(0.3)
            cfg2 = self.read_config()
            self.check('LLM Settings 2nd Save persists updated URL without reopening',
                       cfg2.get('apiUrl') == url_pass2, expected=url_pass2, actual=cfg2.get('apiUrl'))
            self.shot('06-llm-save-2')

            # Invalid temperature rejection must NOT corrupt saved config
            boxes = self.visible_boxes(g.state())
            row2_boxes = [w for w in boxes if w['y'] > api_url_box['y'] + 20 and w['y'] < api_url_box['y'] + 60]
            self.check('model and temperature boxes found on row 2', len(row2_boxes) >= 2, row2=row2_boxes)
            temp_box = row2_boxes[1]
            self.click_gui(s, temp_box['x'] + 10, temp_box['y'] + 9)
            self.key('Control_L', 'a')
            self.key('BackSpace')
            self.win.type_text('9.9')
            time.sleep(0.1)
            self.click_gui(s, save_x, save_y)
            time.sleep(0.25)
            cfg_invalid = self.read_config()
            self.check('invalid temperature 9.9 rejected without corrupting saved config',
                       cfg_invalid.get('apiUrl') == url_pass2 and cfg_invalid.get('temperature') != 9.9,
                       savedTemp=cfg_invalid.get('temperature'))
            self.shot('07-llm-invalid-temp')

            # Clear invalid temp and keep url_pass2, also test Show/Hide API key toggle
            self.click_gui(s, temp_box['x'] + 10, temp_box['y'] + 9)
            self.key('Control_L', 'a')
            self.key('BackSpace')
            # Toggle Show API Key button immediately right of api_key_box
            self.click_gui(s, api_key_box['x'] + api_key_box['width'] + 24, api_key_box['y'] + 9)
            self.shot('08-llm-key-shown')
            # Toggle Hide API Key back
            self.click_gui(s, api_key_box['x'] + api_key_box['width'] + 24, api_key_box['y'] + 9)
            self.click_gui(s, save_x, save_y)
            time.sleep(0.25)

            # General tab -> open visual Item Picker & type search query
            self.click_gui(s, seg_x + tab_w * 0.5, tab_y)
            s = g.wait('General settings selectionItemBox visible',
                       lambda st: len(self.visible_boxes(st)) == 1, timeout=6)
            sel_box = self.visible_boxes(s)[0]
            # Click Pick Item button right of selectionItemBox
            self.click_gui(s, sel_box['x'] + sel_box['width'] + 40, sel_box['y'] + 9)
            s = g.wait('Item picker opened with filter box',
                       lambda st: len(self.visible_boxes(st)) == 2, timeout=6)
            self.win.type_text('blaze')
            time.sleep(0.2)
            self.shot('09-settings-item-picker')
            # Close picker
            self.click_gui(s, sel_box['x'] + sel_box['width'] + 40, sel_box['y'] + 9)

            # Skills tab screenshot
            self.click_gui(s, seg_x + tab_w * 2.5, tab_y)
            time.sleep(0.25)
            self.shot('10-settings-skills')

            # Back to Chat (`Alt+1`)
            self.key('Alt_L', '1')
            time.sleep(0.25)

            # =====================================================================
            # 3) Real Terrain + Overlapping Composite + Explicit Air Carving + Undo/Redo
            # =====================================================================
            s = g.state()
            player = s['player']
            px0 = math.floor(player['x']) + 4
            pz0 = math.floor(player['z']) + 4
            y_ground = math.floor(player['y']) - 1  # Superflat grass_block layer!
            origin = [px0, y_ground - 1, pz0]       # local y=0 is dirt, local y=1 is grass_block, local y=2 is air
            upper = [px0 + 9, y_ground + 6, pz0 + 9]

            # Real world coordinates matching local (1,1,1), (2,1,1), (3,1,1), (4,2,1)
            c_non_overlap = [origin[0] + 1, origin[1] + 1, origin[2] + 1]
            c_overlap = [origin[0] + 2, origin[1] + 1, origin[2] + 1]
            c_carve = [origin[0] + 3, origin[1] + 1, origin[2] + 1]
            c_air_gold = [origin[0] + 4, origin[1] + 2, origin[2] + 1]

            before_blocks = [g.block(c) for c in (c_non_overlap, c_overlap, c_carve, c_air_gold)]
            self.check('terrain test site starts on real non-air ground blocks',
                       all(b != 'minecraft:air' for b in before_blocks[:3]) and before_blocks[3] == 'minecraft:air',
                       origin=origin, before=before_blocks)
            real_ground = before_blocks[0]

            g.action('selection', pos1=origin, pos2=upper)
            g.wait('selection synced', lambda st: st.get('pos1') == origin and st.get('pos2') == upper)
            receipt = g.action('project.create', name=f'EdgeUX-{self.tag}')['receipt']
            g.wait('terrain project created', lambda st: st.get('projectId') == receipt['id'])

            # Prove live HTTP client ACTUALLY uses the 2nd saved URL (?pass=2)!
            g.action('message', text=f'P2S-EDGE-PING2-{self.tag}')
            g.wait('PING2 roundtrip via 2nd saved URL',
                   lambda st: not st['busy'] and f'ACK EDGE PING2 {self.tag}' in str(st.get('lastAssistant')),
                   timeout=30, fail_on_agent_error=True)
            req_lines = [json.loads(line) for line in (self.args.run_dir / 'fixture/requests.jsonl').read_text().splitlines() if line.strip()]
            self.check('live HTTP request hit the 2nd saved URL query (?pass=2)',
                       any(r.get('case') == 'PING2' and str(r.get('request_path', '')).endswith('?pass=2') for r in req_lines),
                       lastReq=req_lines[-1] if req_lines else None)

            # Propose layer_b (prio 50) & layer_a (prio 10)
            g.action('message', text=f'P2S-EDGE-TERRAIN-{self.tag}')
            s = g.wait('both overlapping layers staged',
                       lambda st: not st['busy'] and len(st['pendingPaths']) == 2, timeout=35, fail_on_agent_error=True)
            path_b = next(p for p in s['pendingPaths'] if p.endswith('layer_b.toml'))
            path_a = next(p for p in s['pendingPaths'] if p.endswith('layer_a.toml'))

            # Apply higher-priority layer_b FIRST
            g.action('workspace.select', path=path_b)
            g.wait('layer_b selected', lambda st: st.get('selectedPath') == path_b)
            g.action('patch.apply', path=path_b)
            g.wait('layer_b applied', lambda st: not st['busy'] and st['pendingPaths'] == [path_a], timeout=25)
            after_b = [g.block(c) for c in (c_non_overlap, c_overlap, c_carve, c_air_gold)]
            self.check('layer_b placed oak_planks and gold_block',
                       after_b == [real_ground, 'minecraft:oak_planks', real_ground, 'minecraft:gold_block'],
                       after_b=after_b)

            # Apply lower-priority layer_a SECOND (overlaps (2,1,1) AND carves real grass at (3,1,1)!)
            g.action('workspace.select', path=path_a)
            g.wait('layer_a selected', lambda st: st.get('selectedPath') == path_a)
            g.action('patch.apply', path=path_a)
            g.wait('layer_a applied',
                   lambda st: not st['busy'] and not st['pendingPaths'] and f'ACK EDGE TERRAIN {self.tag}' in str(st.get('lastAssistant')),
                   timeout=30)
            after_a = [g.block(c) for c in (c_non_overlap, c_overlap, c_carve, c_air_gold)]
            self.check('layer_a respects higher-prio overlap AND carves real grass to air',
                       after_a == ['minecraft:stone_bricks', 'minecraft:oak_planks', 'minecraft:air', 'minecraft:gold_block'],
                       after_a=after_a)

            # Undo layer_a: must restore REAL ground on non-overlapped + carved cells, and KEEP layer_b oak_planks!
            g.action('undo')
            time.sleep(0.8)
            after_undo = [g.block(c) for c in (c_non_overlap, c_overlap, c_carve, c_air_gold)]
            self.check('composite-aware Undo restores real terrain & carved grass while preserving higher-prio overlap',
                       after_undo == [real_ground, 'minecraft:oak_planks', real_ground, 'minecraft:gold_block'],
                       expected=[real_ground, 'minecraft:oak_planks', real_ground, 'minecraft:gold_block'],
                       actual=after_undo)

            # Redo layer_a: restores layer_a without disturbing layer_b
            g.action('redo')
            time.sleep(0.8)
            after_redo = [g.block(c) for c in (c_non_overlap, c_overlap, c_carve, c_air_gold)]
            self.check('composite-aware Redo re-applies layer_a and carving while preserving overlap',
                       after_redo == ['minecraft:stone_bricks', 'minecraft:oak_planks', 'minecraft:air', 'minecraft:gold_block'],
                       actual=after_redo)

            # =====================================================================
            # 4) >42KB Payload Bridge + Review + Files Inline Edit + Discard Cache + Create/Rename/Delete + Esc Focus
            # =====================================================================
            g.action('message', text=f'P2S-EDGE-LARGE-{self.tag}')
            s = g.wait('>42KB large_facade.toml staged without EncoderException',
                       lambda st: not st['busy'] and any(p.endswith('large_facade.toml') for p in st['pendingPaths']),
                       timeout=45, fail_on_agent_error=True)
            large_path = next(p for p in s['pendingPaths'] if p.endswith('large_facade.toml'))
            self.check('large >42KB TOML crossed client<->server bridge cleanly', bool(large_path), path=large_path)

            # Open Review (Alt+2), inspect >42KB diff, screenshot
            self.key('Alt_L', '2')
            time.sleep(0.8)
            self.shot('11-review-large-toml')

            # Apply large_facade.toml via physical Review Apply button!
            s = g.state()
            geom_prev = self._studio_geometry(s, shows_preview=True)
            rev_apply_x = geom_prev['center_x'] + 8 + 55
            rev_btn_y = geom_prev['body_y'] + geom_prev['body_h'] - 34 + 30 - 24 + 10
            self.click_gui(s, rev_apply_x, rev_btn_y)
            g.wait('large_facade.toml applied via physical Review Apply button',
                   lambda st: not st['busy'] and not st['pendingPaths'] and f'ACK EDGE LARGE {self.tag}' in str(st.get('lastAssistant')),
                   timeout=45)

            # Verify committed >42KB file on server disk has tail_marker part intact
            ws_dir = self.args.game_dir / 'config/p2s_projects_v2/workspaces' / receipt['id']
            committed_large = (ws_dir / large_path).read_text()
            tail_marker = f'tail_marker_{self.tag}'
            self.check('committed >42KB file preserved full content including tail marker',
                       len(committed_large.encode('utf-8')) > 42000 and tail_marker in committed_large,
                       bytes=len(committed_large.encode('utf-8')), hasTail=tail_marker in committed_large)

            # Switch to Files (Alt+3), wait for full untruncated workspace_text load, click Edit, append a valid part, click Stage!
            self.key('Alt_L', '3')
            g.action('workspace.select', path=large_path)
            time.sleep(1.0)
            self.shot('12-files-large-view')

            s = g.state()
            split_w = max(122, int(geom_prev['center_w'] * 0.37)) if geom_prev['center_w'] < 380 else min(205, int(geom_prev['center_w'] * 0.36))
            code_x = geom_prev['center_x'] + split_w + 6
            code_w = max(100, geom_prev['center_w'] - split_w - 12)
            code_y = geom_prev['body_y'] + 6
            edit_btn_x = code_x + code_w - 6 - 34
            edit_btn_y = code_y + 13
            stage_btn_x = code_x + code_w - 6 - 46 - 4 - 52

            self.click_gui(s, edit_btn_x, edit_btn_y)
            time.sleep(0.35)
            # Move from line 0 col 0 down 8 lines (right before the first [[part]]) and insert a real 1-block [[part]]
            for _ in range(8):
                self.key('Down', settle=0.04)
            for line in (
                '[[part]]',
                'name = "live_inline_edit_ok"',
                'priority = 10',
                '[[part.action]]',
                'type = "box"',
                'block = "minecraft:emerald_block"',
                'from = [7, 5, 7]',
                'to = [7, 5, 7]',
                'mode = "solid"',
                '',
            ):
                if line:
                    self.win.type_text(line)
                self.key('Return', settle=0.05)
            time.sleep(0.25)
            self.shot('13-files-inline-editing')
            # Click Stage & Save button -> transitions to Review
            self.click_gui(s, stage_btn_x, edit_btn_y)
            g.wait('inline edit of >42KB file staged cleanly',
                   lambda st: large_path in st['pendingPaths'], timeout=25)

            # Export diagnostic ZIP while staged to prove staged >42KB file was NOT truncated at 12KB!
            zpath = self._export_zip()
            with zipfile.ZipFile(zpath) as zf:
                staged_entry = next((n for n in zf.namelist() if n.startswith('workspace/staged/') and n.endswith('large_facade.toml')), None)
                staged_text = zf.read(staged_entry).decode('utf-8') if staged_entry else ''
            self.check('Files inline edit of >42KB file kept tail marker (zero 12KB truncation)',
                       'live_inline_edit_ok' in staged_text and tail_marker in staged_text and len(staged_text.encode('utf-8')) > 42000,
                       stagedBytes=len(staged_text.encode('utf-8')), hasEdit='live_inline_edit_ok' in staged_text,
                       hasTail=tail_marker in staged_text)

            # Now we are in Review: test Discard drawer -> Escape -> Discard drawer -> type reason -> Confirm Discard!
            s = g.state()
            rev_disc_x = geom_prev['center_x'] + 8 + 110 + 12 + 32
            self.click_gui(s, rev_disc_x, rev_btn_y)
            s = g.wait('Discard reason box opened',
                       lambda st: any(w['visible'] and w['focused'] for w in st.get('widgets', [])), timeout=6)
            self.shot('14-review-discard-drawer')

            # Press Escape inside discardReasonBox -> must dismiss drawer AND NOT leave hidden widget focused!
            self.key('Escape')
            time.sleep(0.25)
            s_after_esc = g.state()
            self.check('Escape in Discard box closes drawer cleanly without leaving hidden box focused',
                       s_after_esc['screen'].endswith('P2SWorkbenchScreen')
                       and large_path in s_after_esc['pendingPaths']
                       and not any(w['focused'] for w in s_after_esc.get('widgets', [])),
                       focused=[w for w in s_after_esc.get('widgets', []) if w['focused']])

            # Reopen Discard drawer, type reason, click Confirm Discard
            self.click_gui(s_after_esc, rev_disc_x, rev_btn_y)
            s = g.wait('Discard reason box reopened',
                       lambda st: any(w['visible'] and w['focused'] for w in st.get('widgets', [])), timeout=6)
            self.win.type_text('discard-cache-check')
            time.sleep(0.15)
            # Confirm Discard button is at x = center_x + 8 + 8 .. + 130, y = body_y + body_h - 56 + 52 - 24 + 9
            conf_x = geom_prev['center_x'] + 8 + 8 + 60
            conf_y = geom_prev['body_y'] + geom_prev['body_h'] - 56 + 52 - 24 + 9
            self.click_gui(s, conf_x, conf_y)
            g.wait('discard cleared pending patch', lambda st: not st['pendingPaths'], timeout=20)

            # Switch to Files (Alt+3) and test Create -> Escape focus -> Create -> Rename -> Delete!
            self.key('Alt_L', '3')
            time.sleep(0.45)
            self.shot('15-files-after-discard')

            # Tree toolbar coordinates: treeX = center_x + 6, treeW = split_w - 6, treeY = body_y + 6
            tree_x = geom_prev['center_x'] + 6
            tree_w = split_w - 6
            tree_y = geom_prev['body_y'] + 6
            btn_del_x = tree_x + tree_w - 5 - 9
            btn_ren_x = btn_del_x - 21
            btn_add_x = btn_ren_x - 21
            tree_btn_y = tree_y + 11

            # Test Create prompt -> Escape must NOT leave promptBox focused!
            s = g.state()
            self.click_gui(s, btn_add_x, tree_btn_y)
            g.wait('Files create promptBox visible & focused',
                   lambda st: any(w['visible'] and w['focused'] for w in st.get('widgets', [])), timeout=6)
            self.key('Escape')
            time.sleep(0.2)
            s_esc_prompt = g.state()
            self.check('Escape in Files create prompt unfocuses hidden promptBox',
                       not any(w['focused'] for w in s_esc_prompt.get('widgets', [])),
                       focused=[w for w in s_esc_prompt.get('widgets', []) if w['focused']])

            # Create parts/ux_created.toml
            self.click_gui(s_esc_prompt, btn_add_x, tree_btn_y)
            g.wait('Files create promptBox open for creation',
                   lambda st: any(w['visible'] and w['focused'] for w in st.get('widgets', [])), timeout=6)
            self.key('Control_L', 'a')
            self.key('BackSpace')
            self.win.type_text('parts/ux_created.toml')
            self.shot('16-files-create-prompt')
            self.key('Return')
            g.wait('parts/ux_created.toml created and selected',
                   lambda st: st.get('selectedPath') == 'parts/ux_created.toml', timeout=15)
            self.check('Files Create button created file on server disk',
                       (ws_dir / 'parts/ux_created.toml').is_file())

            # Rename parts/ux_created.toml -> parts/ux_renamed.toml
            self.click_gui(g.state(), btn_ren_x, tree_btn_y)
            g.wait('Files rename promptBox open',
                   lambda st: any(w['visible'] and w['focused'] for w in st.get('widgets', [])), timeout=6)
            self.key('Control_L', 'a')
            self.key('BackSpace')
            self.win.type_text('parts/ux_renamed.toml')
            self.key('Return')
            g.wait('parts/ux_renamed.toml selected after rename',
                   lambda st: st.get('selectedPath') == 'parts/ux_renamed.toml', timeout=15)
            self.check('Files Rename button renamed file on server disk',
                       (ws_dir / 'parts/ux_renamed.toml').is_file() and not (ws_dir / 'parts/ux_created.toml').exists())

            # Delete parts/ux_renamed.toml
            self.click_gui(g.state(), btn_del_x, tree_btn_y)
            end = time.monotonic() + 15
            while time.monotonic() < end and (ws_dir / 'parts/ux_renamed.toml').exists():
                time.sleep(0.2)
            self.check('Files Delete button removed file from server disk',
                       not (ws_dir / 'parts/ux_renamed.toml').exists())

            # =====================================================================
            # 5) World Capture + Semantic Split + Repeated commit_capture_refactor
            # =====================================================================
            # Create a fresh clean air-space project for capture+refactor with directional stairs
            cap_origin = [px0 + 14, y_ground + 2, pz0]
            cap_upper = [cap_origin[0] + 5, cap_origin[1] + 4, cap_origin[2] + 5]
            g.action('selection', pos1=cap_origin, pos2=cap_upper)
            g.wait('capture selection synced', lambda st: st.get('pos1') == cap_origin and st.get('pos2') == cap_upper)
            cap_receipt = g.action('project.create', name=f'EdgeCap-{self.tag}')['receipt']
            g.wait('capture project created', lambda st: st.get('projectId') == cap_receipt['id'])

            g.action('message', text=f'P2S-EDGE-CAPTURE-SEED-{self.tag}')
            g.wait('capture seed staged', lambda st: not st['busy'] and len(st['pendingPaths']) == 1, timeout=30, fail_on_agent_error=True)
            g.action('patch.apply_all')
            g.wait('capture seed applied',
                   lambda st: not st['busy'] and not st['pendingPaths'] and f'ACK EDGE CAPTURE-SEED {self.tag}' in str(st.get('lastAssistant')),
                   timeout=30)

            g.action('message', text=f'P2S-EDGE-CAPTURE-REFACTOR-{self.tag}')
            s = g.wait('capture + split + repeated refactor finished',
                       lambda st: not st['busy'] and f'EDGE CAPTURE-REFACTOR {self.tag}' in str(st.get('lastAssistant')),
                       timeout=45, fail_on_agent_error=True)
            cap_report_path = self.args.run_dir / 'fixture' / f'edge-capture-{self.tag}.json'
            cap_summary = json.loads(cap_report_path.read_text()) if cap_report_path.is_file() else {}
            self.check('capture_world + verify_capture_equivalence + repeated commit_capture_refactor preserved _state_overrides',
                       f'ACK EDGE CAPTURE-REFACTOR {self.tag}' in str(s.get('lastAssistant')),
                       assistant=s.get('lastAssistant'), summary=cap_summary)

            # =====================================================================
            # 6) Preview Splitter Drag + Fullscreen Toggle + Esc Layering
            # =====================================================================
            self.key('Alt_L', '1')
            time.sleep(0.3)
            s = g.state()
            geom_chat = self._studio_geometry(s, shows_preview=True)
            splitter_x = geom_chat['w'] - geom_chat['prev_w']
            self.drag_gui(s, splitter_x, geom_chat['body_y'] + 180, splitter_x - 120, geom_chat['body_y'] + 180)
            self.shot('17-preview-splitter-wide')

            # Toggle preview fullscreen via the preview card's [全屏] button -> Escape exits fullscreen WITHOUT closing Studio!
            # Preview card header: cardX = w - new_prev_w + 8, rightBtnW=32, fsBtnW=34, bxRight = cardX + cardW - 5 - 32
            # Since cardRight = w - 8, fsBtn center is (w - 8 - 5 - 32 - 3 - 17, body_y + 8 + 1 + 12) = (w - 65, body_y + 21)
            self.click_gui(s, geom_chat['w'] - 65, geom_chat['body_y'] + 21)
            time.sleep(0.35)
            self.shot('18-preview-fullscreen')
            self.key('Escape')
            time.sleep(0.25)
            s = g.state()
            self.check('Escape exits fullscreen preview while keeping Studio open',
                       s.get('screen', '').endswith('P2SWorkbenchScreen'), screen=s.get('screen'))

            # Layered Escape: if chat input focused -> blurs focus first -> next Escape closes Studio -> O reopens
            if any(w['visible'] and w['focused'] for w in s.get('widgets', [])):
                self.key('Escape')
                s = g.state()
                self.check('Escape unfocuses chat input without closing Studio',
                           s.get('screen', '').endswith('P2SWorkbenchScreen')
                           and not any(w['visible'] and w['focused'] for w in s.get('widgets', [])))
            self.key('Escape')
            g.wait('final Escape closes Studio', lambda st: not st.get('screen'), timeout=8)
            self.key('o')
            g.wait('O reopens Studio cleanly', lambda st: st.get('screen', '').endswith('P2SWorkbenchScreen'), timeout=8)
            self.shot('19-reopened-clean')
        finally:
            self.win.close()
            (self.out / 'interaction.json').write_text(json.dumps({'moves': self.moves}, ensure_ascii=False, indent=2) + '\n')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ('run-dir', 'game-dir', 'output'):
        parser.add_argument('--' + key, type=Path, required=True)
    parser.add_argument('--capture-script', type=Path)
    parser.add_argument('--serve-fixture', action='store_true')
    args = parser.parse_args()
    srv = None
    if args.serve_fixture:
        srv = serve_existing_fixture(args.game_dir, args.run_dir / 'fixture')
        threading.Thread(target=srv.serve_forever, daemon=True).start()
    try:
        EdgeUxAcceptance(args).finish()
    finally:
        if srv:
            srv.shutdown()
            srv.server_close()
