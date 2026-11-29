"""Run D1 in a disposable Minecraft instance using real P2S server receipts and a gated local provider."""
import argparse
import json
from pathlib import Path
import threading
import time

from fixture_provider import serve_existing_fixture
from race_fixture import owned
from world_suite import Acceptance


def jsonl(path):
    if not path.exists():
        return []
    return [json.loads(line) for line in path.read_text().splitlines() if line.strip()]


class RaceAcceptance(Acceptance):
    def marker(self, case, tag, timeout=40):
        self.game.action('message', text=f'P2S-RACE-{case}-{tag}')
        wanted = f'ACK {case} {tag}'
        state = self.game.wait(wanted, lambda s:not s.get('busy') and
                               (wanted in s.get('lastAssistant', '') or
                                ('FAIL ' in s.get('lastAssistant', '') and tag in s.get('lastAssistant', ''))),
                               timeout=timeout, fail_on_agent_error=True)
        self.check(f'{case.lower()} provider round trip {tag}', wanted in state.get('lastAssistant',''),
                   response=state.get('lastAssistant'))
        return state

    def persistence(self):
        record = json.loads((self.args.game_dir/'config/p2s_projects_v2/projects'/f'{self.project_id}.json').read_text())
        if record.get('id') != self.project_id or not isinstance(record.get('workspaceFiles'),dict):
            raise ValueError('Mismatched server-side project snapshot')
        return list(record['workspaceFiles'])

    def visibility(self, hidden):
        result = self.game.call('/preview/visibility', {'hidden':hidden})
        return result

    def race_trial(self, n):
        game=self.game
        tag=f'{self.tag}{n}'
        path=owned(tag,True)
        before=self.persistence()
        self.check(f'trial {n}: unique server target', path not in before, path=path)
        self.marker('CANCEL',tag)
        # Also ask the actual get_project_state tool, crossing the client/server bridge.
        self.marker('PROBE',tag)
        # Observe for an additional period after the late reply, then repeat the server query.
        t=time.monotonic()
        samples=0
        seen_at=None
        while time.monotonic()-t < 1.5:
            st=game.state()
            if path in st['workspacePaths'] or path in st['pendingPaths']:
                seen_at=round(time.monotonic()-t,3)
                break
            samples+=1
            time.sleep(.10)
        # Fresh user turn avoids reusing the previous project_info receipt.
        self.marker('PROBE',tag)
        trace=jsonl(self.args.run_dir/'fixture'/f'race-{tag}.jsonl')
        (self.out/f'trial-{n}.json').write_text(json.dumps(trace,ensure_ascii=False,indent=2)+'\n')
        names=[v['event'] for v in trace]
        stages=['child_real_ls_receipt_and_write_ready','parent_requests_cancellation','parent_cancel_receipt',
                'fixture_offers_write_response','parent_status_receipt','server_project_info']
        sequence = sorted(stages,key=lambda name:names.index(name)) if all(s in names for s in stages) else []
        self.check(f'trial {n}: child read, ownership and cancellation precede the held mutation',
                   sequence==stages and 'child_write_tool_result' not in names,
                   events=names, task=next((v.get('id') for v in trace if v['event']=='parent_cancel_receipt'),None))
        receipts=[v for v in trace if v['event']=='server_project_info']
        current=self.persistence()
        self.check(f'trial {n}: no server-staged or created owned file after the offered late write',
                   len(receipts)>=2 and all(v.get('ok') and path not in v['paths'] and path not in v['pending'] for v in receipts)
                   and seen_at is None and path not in current, path=path, postReleasePolls=samples,
                   postReleaseObservedSeconds=round(time.monotonic()-t,2), serverManifestReceipts=len(receipts),
                   persistedWorkspacePaths=current, clientObservedAtSeconds=seen_at)

    def control_trial(self):
        game=self.game
        tag='ok'+self.tag
        path=owned(tag,False)
        game.action('message',text='P2S-RACE-CONTROL-'+tag)
        state=game.wait('uncancelled child staged its owned file',
                        lambda s:not s['busy'] and path in s.get('pendingPaths',[]), timeout=40)
        trace_path=self.args.run_dir/'fixture'/f'race-{tag}.jsonl'
        end=time.monotonic()+8
        trace=jsonl(trace_path)
        while not any(v['event']=='child_write_tool_result' for v in trace) and time.monotonic()<end:
            time.sleep(.1)
            trace=jsonl(trace_path)
        rows=[v for v in trace if v['event']=='child_write_tool_result']
        self.check('positive control: same owned-path writer really creates and stages its mutation without cancellation',
                   any(v.get('ok') and v['path']==path for v in rows) and path in self.persistence(),
                   path=path, pendingPaths=state['pendingPaths'], trace=trace)
        self.picture('positive-control-staged-preview-hidden')
        game.action('workspace.select', path=path)
        game.wait('positive-control selected',lambda s:s.get('selectedPath')==path and s.get('pendingPath')==path)
        game.action('patch.discard',path=path,reason='race positive control completed')
        game.wait('positive-control new file removed after discard',
                  lambda s:not s['busy'] and path not in s.get('pendingPaths',[]) and path not in s.get('workspacePaths',[]))
        self.check('positive control cleaned up after its own discard',path not in self.persistence())

    def run(self):
        g=self.game
        state=g.wait('private world ready',lambda s:s.get('worldReady') and s.get('bridgeReady'))
        self.artifact={k:state.get(k) for k in ('mcVersion','modVersion','development','namespace','codeSourceName')}
        self.check('idle with no outstanding approval',not state['busy'] and not state['pendingPaths'] and not state.get('choice'))
        player=state['player']
        a=[int(player['x'])+3,int(player['y'])+8,int(player['z'])+3]
        b=[a[0]+5,a[1]+3,a[2]+3]
        g.action('selection',pos1=a,pos2=b)
        g.wait('test selection acknowledged',lambda s:s.get('pos1')==a and s.get('pos2')==b)
        name='Race-'+self.tag
        project=g.action('project.create',name=name)['receipt']
        self.project_id=project['id']
        g.wait('test project acknowledged',lambda s:s.get('projectId')==self.project_id)
        original=g.call('/preview').get('hidden')
        self.visibility(True)
        hidden=g.call('/preview').get('hidden')
        self.check('presentation mode hides ghost rendering while keeping real staging enabled',hidden is True)
        clean=False
        try:
            for i in range(1,self.args.trials+1):
                self.race_trial(i)
            self.control_trial()
            clean=True
        finally:
            # Only re-enable drawing if no stage was left behind; this mode isolates a known renderer issue.
            if clean and original is False and not g.state().get('pendingPaths'):
                self.visibility(False)


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--run-dir',type=Path,required=True)
    p.add_argument('--game-dir',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True)
    p.add_argument('--capture-script',type=Path)
    p.add_argument('--trials',type=int,choices=range(1,11),default=3)
    p.add_argument('--serve-fixture',action='store_true')
    args=p.parse_args()
    provider=None
    if args.serve_fixture:
        provider=serve_existing_fixture(args.game_dir,args.run_dir/'fixture')
        threading.Thread(target=provider.serve_forever,daemon=True).start()
    try:
        RaceAcceptance(args).finish()
    finally:
        if provider:
            provider.shutdown(); provider.server_close()


if __name__=='__main__':
    main()
