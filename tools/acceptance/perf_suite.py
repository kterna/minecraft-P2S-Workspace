"""Time real world frames, production session snapshots/writes and 5k+ pending ghosts in a private game."""
import argparse
from bisect import bisect_right
import csv
import json
from math import floor
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import time
from world_suite import Game
from fixture_provider import serve_existing_fixture
import threading
import ui as game_ui


def dist(values):
    ordered = sorted(values)
    if not ordered:
        raise ValueError('no measured frame intervals')
    def quantile(q):
        i = (len(ordered) - 1) * q
        lo = floor(i)
        return round(ordered[lo] + (ordered[min(lo + 1, len(ordered)-1)] - ordered[lo])*(i-lo),3)
    return dict(n=len(values),p50=quantile(.50),p95=quantile(.95),p99=quantile(.99),max=round(ordered[-1],3))


class Performance:
    def __init__(self,args):
        self.args=args
        self.run=args.run_dir
        self.out=args.output
        self.out.mkdir(parents=True,exist_ok=False)
        self.g=Game(args.game_dir)
        self.g.require_fixture()
        self.tag=secrets.token_hex(4)
        self.report={'scenario':self.tag, 'phase':args.phase, 'samples':{},'summary':{},'status':'started',
                     'clock':'System.nanoTime, WorldRenderEvents.START to START; statistics in milliseconds, linear percentiles'}
        self.by_group={}
        self.write()

    def write(self):
        p=self.out/'performance.json'
        tmp=p.with_suffix('.partial')
        tmp.write_text(json.dumps(self.report,indent=2,ensure_ascii=False)+'\n')
        tmp.replace(p)

    def action(self,operation,**data):
        return self.g.action(operation,**data)

    def window(self,label,group,seconds,trigger=None):
        self.action('perf.start')
        try:
            if trigger:
                time.sleep(.36)
                trigger()
            time.sleep(seconds)
        finally:
            raw=self.action('perf.stop')
            (self.out/(label+'.json')).write_text(json.dumps(raw)+'\n')
        a=raw['worldFrameStarts']
        ms=[(v-u)/1e6 for u,v in zip(a,a[1:])]
        if raw['dropped'] or len(ms)<3: raise AssertionError(f'not enough uninterrupted frames in {label}: {len(ms)}')
        self.report['renderer']=raw['renderer']
        self.report['samples'][label]=dict(group=group,frameMs=dist(ms))
        self.by_group.setdefault(group,[]).extend(ms)
        with (self.out/'frames.csv').open('a',newline='') as out:
            w=csv.writer(out)
            if out.tell()==0: w.writerow(['sample','group','frame_start_ns','next_frame_start_ns','frame_interval_ms'])
            w.writerows((label,group,u,v,round(dt,6)) for u,v,dt in zip(a,a[1:],ms))
        self.report['summary'][group]={'frameMs':dist(self.by_group[group])}
        self.write()
        return raw

    def project(self):
        s=self.g.wait('world ready', lambda s:s.get('worldReady') and s.get('bridgeReady'))
        if s['busy'] or s['pendingPaths'] or s.get('choice'):
            raise ValueError('this test needs an idle fixture with no pending work')
        p=s['player']
        self.origin=[int(p['x'])+3,int(p['y'])+5,int(p['z'])+3]
        end=[self.origin[0]+25,self.origin[1]+16,self.origin[2]+18]
        self.action('selection',pos1=self.origin,pos2=end)
        self.g.wait('selection', lambda s:s.get('pos1')==self.origin and s.get('pos2')==end)
        name='Frame acceptance '+self.tag
        self.action('project.create',name=name)
        self.g.wait('project',lambda s:s['projectName']==name)
        self.report['context']={k:s.get(k) for k in ('mcVersion','modVersion','development','namespace','artifactNames','screen','guiWidth','guiHeight','windowWidth','windowHeight','player')}
        self.report['selection']=[self.origin,end]
        manifest=self.run/'artifact.json'
        if manifest.exists():
            artifact=json.loads(manifest.read_text()); self.report['candidateSha256']=artifact.get('sha256')
        self.report['context']['fixtureSource']='identical-length synthetic user/assistant records, normal restore and session.new; only measurement markers run synchronously'
        opts=(self.args.game_dir/'options.txt').read_text().splitlines()
        self.report['options']={i.split(':',1)[0]:i.split(':',1)[1] for i in opts if i.split(':',1)[0] in ('maxFps','enableVsync','renderDistance','simulationDistance','guiScale','pauseOnLostFocus')}
        self.write()

    def save_sessions(self):
        g=self.g
        if self.args.save_panel:
            state=g.state()
            if not state['screen']:
                self.input('key','o')
                state=g.wait('physical O opened workbench',lambda s:s['screen'].endswith(('P2SWorkbenchScreen','P2SChatScreen')))
            if not state['screen'].endswith(('P2SWorkbenchScreen','P2SChatScreen')):
                raise ValueError('unexpected active screen for workbench save benchmark')
            if self.preview()['orbit']['active']:
                self.input('click',4*state['windowWidth']//5,state['windowHeight']//2,2)
                self.wait_preview('returned to normal camera',lambda p:not p['orbit']['active'])
        self.project()
        ids={n:self.action('perf.seed_session',messages=n)['id'] for n in (20,320)}
        saved={}
        sizes={}
        for n,sid in ids.items():
            p=self.args.game_dir/'config/p2s_sessions_v2/sessions'/(sid+'.json')
            saved[n]=p
            row=json.loads(p.read_text())
            if len(row['llmHistory'])!=n or len(row['chatLog'])!=n:raise ValueError('seeded counts differ')
            sizes[n]=p.stat().st_size
        result={n:[] for n in ids}
        # Same JIT/storage warmup for both sizes, excluded from samples.
        def activate(n):
            self.action('session.restore',id=ids[n])
            g.wait('correct session restored',lambda s:s.get('sessionId')==ids[n] and not s.get('busy'))
            time.sleep(.4)
        for n in ids:
            activate(n); self.action('session.new');time.sleep(.3)
        for i,n in enumerate([20,320,320,20,320,20,20,320]*self.args.pairs):
            activate(n)
            label=f'save-{n}-{i:02}'
            raw=self.window(label,'save-'+str(n),.45,lambda:self.action('session.new'))
            stamps=raw['worldFrameStarts']; markers=raw['marks']
            records={m['name']:m for m in markers if m['session']==ids[n] or m['name']=='snapshot.begin'}
            if set(records) != {'snapshot.begin','snapshot.end','write.begin','write.end'}:
                raise ValueError(f'wrong save instrumentation {label}: {markers}')
            first=records['snapshot.begin']; last=records['snapshot.end']
            jf=bisect_right(stamps,first['nano'])-1
            if not (0<=jf<len(stamps)-1 and first['nano']<=last['nano']<=stamps[jf+1]):
                raise ValueError('snapshot not bracketed by a world frame: '+label)
            m=json.loads(saved[n].read_text())
            if len(m['llmHistory'])!=last['history'] or not n<=last['history']<=n+1 or len(m['chatLog'])!=last['chat']:
                raise ValueError('actual saved transcript does not match measured snapshot')
            r={'snapshotFrameMs':(stamps[jf+1]-stamps[jf])/1e6,'snapshotMs':(last['nano']-first['nano'])/1e6,
               'writeMs':(records['write.end']['nano']-records['write.begin']['nano'])/1e6,
               'archiveBytes':saved[n].stat().st_size,'chatRows':last['chat'],'modelMessagesIncludingSystem':last['history'],
               'snapshotThread':first['thread'],'writerThread':records['write.begin']['thread']}
            result[n].append(r);self.report['samples'][label]['save']=r
            self.write()
        for n,rows in result.items():
            self.report['summary']['save-'+str(n)].update({k:dist([r[k] for r in rows]) for k in ('snapshotFrameMs','snapshotMs','writeMs')})
            self.report['summary']['save-'+str(n)]['originalFixtureBytes']=sizes[n]
        self.write()

    def preview(self):
        return self.g.call('/preview')

    def hidden(self,flag):
        return self.g.call('/preview/visibility',{'hidden':flag})

    def wait_preview(self,what,fn,timeout=45):
        end=time.monotonic()+timeout
        while True:
            p=self.preview()
            if fn(p):return p
            if time.monotonic()>=end:raise TimeoutError(f'{what}: {p}')
            time.sleep(.18)

    def stage(self,kind,scheduled):
        g=self.g
        self.action('message',text=f'P2S-PERF-{kind}-{self.tag}')
        g.wait('fixture stage '+kind,lambda s:not s['busy'] and scheduled in s['pendingPaths'],timeout=55)
        self.wait_preview('client preview paged',lambda p:any(x['path']==scheduled and x['ghosts']>0 for x in p['files']))
        if not self.preview()['hidden']:raise ValueError('hidden staging was lost')

    def apply(self):
        self.action('patch.apply_all')
        self.g.wait('all commits acknowledged',lambda s:not s['busy'] and not s['pendingPaths'])
        self.wait_preview('preview cleared',lambda p:not p['files'])

    def capture_ghost(self,label,mid):
        name='perf-'+self.tag+'-'+label
        result=self.g.call('/preview/frame',{'name':name,'points':[mid]})
        src=self.run/'preview-captures'/(name+'.png')
        shutil.copyfile(src,self.out/(label+'.png'))
        return {k:v for k,v in result.items() if k!='file'}

    def ghost_samples(self,kind,anchor,subject):
        g=self.g
        if kind=='addition':
            self.action('workspace.select',path=anchor)
            g.wait('select committed anchor',lambda s:s.get('selectedPath')==anchor)
        if not g.state()['screen'].endswith(('P2SWorkbenchScreen', 'P2SChatScreen')):
            self.input('key','o')
            g.wait('P2S panel',lambda s:s['screen'].endswith(('P2SWorkbenchScreen', 'P2SChatScreen')))
        s=g.state()
        if self.preview()['orbit']['active']:
            self.input('click',4*s['windowWidth']//5,s['windowHeight']//2,2)
        self.input('click',4*s['windowWidth']//5,s['windowHeight']//2,3)
        self.wait_preview('fixed orbit',lambda p:p['orbit']['active'])
        time.sleep(.6)
        pre=self.preview()
        f=next(x for x in pre['files'] if x['path']==subject)
        key='placed' if kind=='addition' else 'removed'
        other='removed' if kind=='addition' else 'placed'
        if kind == 'addition' and pre.get('selectedPath')==subject:
            raise ValueError('unfocused addition case still selects pending file')
        if f[key]<5000 or f[other] or f['ghosts']!=f[key]:
            raise ValueError(f'invalid measurable preview: {f}')
        mid=[(l+h+1)/2 for l,h in zip(f['min'],f['max'])]
        self.report.setdefault('ghostCases',{})[kind]={'file':f,'orbit':pre['orbit'],'camera':pre['camera'],
               'player':pre['player'],'selected':pre.get('selectedPath'),'note':'addition uses a committed non-preview file as selection' if kind=='addition' else 'focused removal frames'}
        self.write()
        for i,hidden in enumerate([True,False,False,True,False,True,True,False]):
            self.hidden(hidden)
            time.sleep(self.args.warmup)
            group=f'{kind}-'+('hidden' if hidden else 'shown')
            label=f'{group}-{i:02}'
            state=self.preview()
            if state['hidden']!=hidden or state['camera']!=pre['camera'] or state['player']!=pre['player']:
                raise ValueError(f'pose or visibility changed before {label}: {state}')
            self.window(label,group,self.args.seconds)
            if i in (0,1):
                shot=self.capture_ghost(label,mid)
                projected=shot['screen'][0]
                if (len(projected)!=3 or not 0<=projected[0]<s['windowWidth']
                        or not 0<=projected[1]<s['windowHeight'] or not -1<=projected[2]<=1):
                    raise ValueError('fixture center off screen: '+str(projected))
                self.report['samples'][label]['capture']=shot
                self.write()
        self.hidden(True)

    def input(self,*args):
        subprocess.run([sys.executable,game_ui.__file__,'--run-dir',str(self.run),*map(str,args)],check=True,timeout=20)

    def ghosts(self):
        g=self.g
        self.project()
        self.hidden(True)
        anchor=f'workspace/perf-anchor-{self.tag}.toml'
        subject=f'workspace/perf-mass-{self.tag}.toml'
        self.stage('ANCHOR',anchor);self.apply()
        self.hidden(True)
        self.stage('FILL',subject)
        if self.args.phase=='addition':
            self.ghost_samples('addition',anchor,subject)
            self.discard_after_measurement(subject)
            return
        self.apply()
        first=self.origin
        last=[first[0]+20,first[1]+15,first[2]+15]
        if g.block(first)!='minecraft:polished_andesite' or g.block(last)!='minecraft:polished_andesite':
            raise ValueError('committed solid does not match real server block probes')
        self.hidden(True)
        self.stage('ERASE',subject)
        self.ghost_samples('removal',anchor,subject)
        self.apply()
        if self.args.phase == 'all':
            self.hidden(True)
            self.stage('REFILL',subject)
            self.ghost_samples('addition',anchor,subject)
            self.discard_after_measurement(subject)
        else:
            self.hidden(False)

    def discard_after_measurement(self,path):
        self.hidden(True)
        self.action('workspace.select',path=path)
        self.g.wait('selected test preview',lambda s:s.get('selectedPath')==path and s.get('pendingPath')==path)
        self.action('patch.discard',path=path,reason='completed performance benchmark')
        self.g.wait('no outstanding test preview',lambda s:not s['busy'] and not s['pendingPaths'])
        self.wait_preview('preview cleared',lambda p:not p['files'])
        self.hidden(False)

    def go(self):
        if self.args.phase in ('save','all'):
            self.save_sessions()
        if self.args.phase in ('removal','addition','all'):
            self.ghosts()
        self.report['status']='passed'


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--game-dir',type=Path,required=True);p.add_argument('--run-dir',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True);p.add_argument('--phase',choices=('save','removal','addition','all'),default='all')
    p.add_argument('--seconds',type=float,default=2.5,help='duration of each steady ghost window')
    p.add_argument('--warmup',type=float,default=.75);p.add_argument('--pairs',type=int,default=1,help='repeat eight save trials; half per condition')
    p.add_argument('--save-panel',action='store_true',help='Open and verify the real chat/workbench screen before save trials')
    p.add_argument('--serve-fixture',action='store_true',help='Serve the existing isolated synthetic model config during this measurement')
    a=p.parse_args()
    if not .5<=a.seconds<=30 or not 0<=a.warmup<=10 or not 1<=a.pairs<=8:p.error('invalid sampling duration or repetition count')
    t=Performance(a)
    provider=None
    try:
        if a.serve_fixture:
            provider=serve_existing_fixture(a.game_dir,a.run_dir/'fixture')
            threading.Thread(target=provider.serve_forever,daemon=True).start()
        t.go()
    except Exception as e:
        t.report.update(status='failed',error=str(e))
        raise
    finally:
        if provider:
            provider.shutdown();provider.server_close()
        t.write()


if __name__=='__main__': main()
