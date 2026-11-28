"""Check the UI and the actual stored transcript across a close/start acknowledgement race."""
import json
import time
import zipfile

from extended_suite import ExtendedAcceptance


class RestoreAcceptance(ExtendedAcceptance):
    def export_state(self):
        folder = self.args.game_dir / 'config/p2s_exports'
        old = set(folder.glob('*.zip'))
        self.game.action('export')
        end = time.monotonic() + 30
        while time.monotonic() < end:
            new = set(folder.glob('*.zip')) - old
            if len(new) == 1:
                with zipfile.ZipFile(next(iter(new))) as z:
                    return json.loads(z.read('session.json'))
            time.sleep(.15)
        raise RuntimeError('Timed out waiting for session export')

    def run(self):
        g = self.game
        self.project(g.state())
        self.reply('PING','old'+self.tag)
        original = self.reply('PLAN')
        old_id = original['sessionId']
        original_plan = original['planItems']
        old = self.export_state()
        self.check('original view contains transcript and plan', bool(original_plan) and len(old['chatLog']) >= 2,
                   turns=original['turnCount'], rows=len(old['chatLog']))
        self.picture('01-old-session')
        g.action('session.new')
        g.wait('old session closed',lambda s:s.get('sessionId') != old_id and not s.get('busy'))
        fresh = self.reply('PING','fresh'+self.tag)
        self.check('fresh session is separate',fresh['sessionId'] != old_id and bool(fresh['sessionId']))
        g.action('session.restore',id=old_id)
        g.wait('restored after server start',lambda s:s.get('sessionId') == old_id and not s.get('busy'))
        # Observe a few additional ticks: the old end acknowledgement used to clear the just-restored HUD.
        samples = []
        for _ in range(10):
            s = g.state()
            samples.append((s.get('sessionId'),s.get('turnCount'),s.get('planItems')))
            time.sleep(.12)
        self.check('old turn count and plan survive late server synchronization',
                   all(i == old_id and turns == original['turnCount'] and plan == original_plan for i,turns,plan in samples),
                   expectedTurns=original['turnCount'], observedTurns=[x[1] for x in samples], plan=samples[-1][2])
        self.picture('02-restored-view')
        self.reply('PING','continued'+self.tag)
        after = self.export_state()
        old_phrase='P2S-ACCEPT-PING-old'+self.tag
        fresh_phrase='P2S-ACCEPT-PING-fresh'+self.tag
        snapshots = {key:json.dumps(after[key],ensure_ascii=False) for key in ('llmHistory','chatLog')}
        self.check('archive and UI each retain the old turn, exclude the other session, and retain the plan',
                   all(old_phrase in text and fresh_phrase not in text for text in snapshots.values())
                   and after['planItems'] == old['planItems'] and len(after['chatLog']) >= len(old['chatLog']),
                   oldRows=len(old['chatLog']), restoredRows=len(after['chatLog']), planItems=len(after['planItems']))
