"""Exercise P2S preview using physical input, authoritative blocks and paired world framebuffer captures."""
import argparse
import ctypes as ct
import itertools
import json
import math
from pathlib import Path
import shutil
import subprocess
import threading
import time

from preview_fixture import path
from preview_transmission import texture_test
from ui import Window, bind, Int, Ptr, UInt, ULong
from world_suite import Acceptance


def distance(a,b):
    return math.dist(a,b)


def preview_state(game):
    for attempt in range(3):
        try:
            return game.call('/preview')
        except RuntimeError as exc:
            if 'HTTP 504' not in str(exc) or attempt == 2:
                raise
            time.sleep(.2)


class OrbitInput:
    """Hold a real X mouse button across independent cursor and wheel events."""
    def __init__(self, run, game):
        self.window=Window(run)
        self.game=game
        self.center=(self.window.width*3//4,self.window.height//2)

    def move(self, x,y):
        w=self.window
        bind(w.xt,'XTestFakeMotionEvent',Int,Ptr,Int,Int,Int,ULong)(w.display,-1,w.left+round(x),w.top+round(y),0)
        w.flush();time.sleep(.12)

    def button(self,button,down):
        w=self.window
        bind(w.xt,'XTestFakeButtonEvent',Int,Ptr,UInt,Int,ULong)(w.display,button,int(down),0)
        w.flush();time.sleep(.14)

    def drag(self, dx,dy, wheel=0):
        x,y=self.center
        self.move(x,y); self.button(3,True)
        state={}
        try:
            state['pressed']=preview_state(self.game)
            self.move(x+dx,y+dy);state['dragged']=preview_state(self.game)
            if wheel:
                for _ in range(abs(wheel)):
                    button=4 if wheel>0 else 5
                    self.button(button,True);self.button(button,False)
                state['zoomed']=preview_state(self.game)
        finally:self.button(3,False)
        state['released']=preview_state(self.game)
        return state

    def free_wheel(self):
        self.move(*self.center)
        self.button(4,True);self.button(4,False)
        return preview_state(self.game)

    def collapse(self):
        s=self.game.state()
        if not s['screen'].endswith('P2SWorkbenchScreen'):
            return False
        inp=[w for w in s['widgets'] if w.get('visible') and w.get('type')=='EditBox']
        if not inp:
            # The caller may already have collapsed the panel; leave the view as found.
            return False
        width=s['guiWidth']
        panel=width if width<420 else max(244,min(300,math.floor(width*.47+.5)))
        self.window.click(round((panel-13)*self.window.width/width),
                          round(9*self.window.height/s['guiHeight']),1)
        time.sleep(.3)
        return not any(w.get('visible') and w.get('type')=='EditBox' for w in self.game.state()['widgets'])

    def expand(self):
        s=self.game.state()
        self.window.click(round(7*self.window.width/s['guiWidth']),round(10*self.window.height/s['guiHeight']),1)
        time.sleep(.18)

    def reset(self):
        self.button(2,True);self.button(2,False)

    def close(self):
        self.window.close()


def raw_pixels(png,w,h):
    data=subprocess.check_output(['ffmpeg','-loglevel','error','-threads','1','-i',str(png),
                                  '-f','rawvideo','-pix_fmt','rgb24','-threads','1','pipe:1'],timeout=12)
    if len(data)!=w*h*3:raise RuntimeError('Unexpected framebuffer dimensions')
    return data


def paired_metrics(frame, baseline, box):
    """Compare actual pixels in a landmark ROI to the same view with only preview drawing suppressed."""
    w=frame['width'];h=frame['height'];x1,y1,x2,y2=box
    deltas=[];colors=[];fits={'red':0,'gold':0}
    for y in range(max(0,y1),min(h,y2+1)):
        for x in range(max(0,x1),min(w,x2+1)):
            i=(y*w+x)*3
            a=tuple(frame['pixels'][i:i+3]); b=tuple(baseline['pixels'][i:i+3])
            change=[p-q for p,q in zip(a,b)];mag=math.sqrt(sum(p*p for p in change))
            deltas.append(mag)
            if mag<10:continue
            colors.append(a)
            for kind,rgb in [('red',(219,171,161)),('gold',(212,173,132))]:
                axis=[p-q for p,q in zip(rgb,b)];length=sum(p*p for p in axis)
                if not length:continue
                scale=sum(p*q for p,q in zip(change,axis))/length
                residual=math.sqrt(sum((p-scale*q)**2 for p,q in zip(change,axis)))
                if .10<=scale<=1.25 and residual<=max(9,mag*.14):fits[kind]+=1
    strongest=sorted(deltas,reverse=True)[:min(40,len(deltas))]
    return {'roi':box,'pixels':len(deltas),'changed':len(colors),'top40':round(sum(strongest)/max(1,len(strongest)),2),
            'redBlend':fits['red'],'goldBlend':fits['gold'],
            'mostCommonChangedRGB':__import__('collections').Counter(colors).most_common(2)}


def mixture(ghost, background, solid, box):
    """Least-squares coefficient of the visible ghost along background -> real block colour."""
    numerator = denominator = ghost_energy = 0
    n = 0
    x1,y1,x2,y2 = box
    for y in range(max(0,y1),min(ghost['height'],y2+1)):
        for x in range(max(0,x1),min(ghost['width'],x2+1)):
            at=(y*ghost['width']+x)*3
            g, b, s=(frame['pixels'][at:at+3] for frame in (ghost,background,solid))
            direction=[v-u for v,u in zip(s,b)]; shift=[v-u for v,u in zip(g,b)]
            length=sum(v*v for v in direction)
            if length<20**2:continue
            numerator+=sum(v*u for v,u in zip(direction,shift));denominator+=length
            ghost_energy+=sum(v*v for v in shift);n+=1
    return {'pixels':n, 'blendProjection':round(numerator/max(1,denominator),3),
            'cosine':round(numerator/max(1,math.sqrt(denominator*ghost_energy)),3)}


class PreviewAcceptance(Acceptance):
    def expect(self,name,result,**data):
        # Independent visual assertions continue when a draw feature fails so other stage/receipt results survive.
        self.steps.append({'name':name,'passed':bool(result),**data});self.save()

    def phase(self,stage):
        self.game.action('message',text=f'P2S-PREVIEW-{stage}-{self.tag}')

    def wait_files(self,parts):
        expected={path(self.tag,p) for p in parts}
        return self.game.wait('expected staged workspace files',lambda s:not s.get('busy') and set(s.get('pendingPaths',[]))==expected,
                              timeout=35,fail_on_agent_error=True)

    def await_store(self,parts):
        expected={path(self.tag,p) for p in parts};deadline=time.monotonic()+20
        while True:
            value=preview_state(self.game)
            if {f['path'] for f in value['files']}==expected:return value
            if time.monotonic()>deadline:raise TimeoutError(f'Unmatched preview files: {value}')
            time.sleep(.12)

    def select(self,part):
        p=path(self.tag,part);self.game.action('workspace.select',path=p)
        self.game.wait('workspace selection reaches server',lambda s:s.get('selectedPath')==p and s.get('pendingPath')==p)

    def visibility(self,shown):
        self.game.call('/preview/visibility',{'hidden':not shown})
        time.sleep(.32)

    def frame(self,name,points):
        short=self.tag+'-'+name
        result=self.game.call('/preview/frame',{'name':short,'points':points})
        dst=self.out/(name+'.png')
        shutil.copyfile(self.args.run_dir/'preview-captures'/result['file'],dst)
        (self.out/(name+'.json')).write_text(json.dumps(result,indent=2)+'\n')
        self.pictures.append(dst.name);self.save()
        result['pixels']=raw_pixels(dst,result['width'],result['height'])
        return result

    def coords(self,origin,landmarks):
        all_points=[];groups={}
        for name,bounds in landmarks.items():
            start=len(all_points)
            for xyz in itertools.product(*zip(bounds[0],bounds[1])):
                all_points.append([a+b for a,b in zip(origin,xyz)])
            groups[name]=list(range(start,len(all_points)))
        return all_points,groups

    def box(self,frame,indices,kind):
        pts=[frame['screen'][i] for i in indices]
        if any(len(p)<3 for p in pts):raise RuntimeError('Unprojectable landmark')
        x1,y1=map(min,zip(*[p[:2] for p in pts]));x2,y2=map(max,zip(*[p[:2] for p in pts]))
        if kind=='vertical':
            # Skip top/bottom file-bounding lines. The isolated barrier has no world pixels of its own.
            span=y2-y1;y1+=span*.27;y2-=span*.27
        if kind=='interior':
            dx=x2-x1;dy=y2-y1;x1+=dx*.33;x2-=dx*.33;y1+=dy*.33;y2-=dy*.33
        return [math.floor(x1)-2,math.floor(y1)-2,math.ceil(x2)+2,math.ceil(y2)+2]

    def run(self):
        g=self.game
        initial=g.wait('private world',lambda s:s.get('worldReady') and s.get('bridgeReady') and not s.get('busy'))
        self.artifact={k:initial.get(k) for k in ('mcVersion','modVersion','artifactNames','development','namespace','screen')}
        if initial.get('pendingPaths'):raise ValueError('Need an idle project with no pending edits')
        supported=preview_state(g);self.check('client exposes preview telemetry',supported.get('supported'),state=supported)
        p=initial['player'];origin=[p['x']+2,p['y']+8,p['z']+3]
        for dy in [0,4,8,12]:
            maybe=[origin[0],origin[1]+dy,origin[2]]
            if all(g.block([maybe[0]+x,maybe[1],maybe[2]])=='minecraft:air' for x in (0,2,4,6,8,10,12,14,16,18,20)):
                origin=maybe;break
        else:raise RuntimeError('Need an empty span of fixture world')
        def cell(i):return [origin[0]+i,origin[1],origin[2]]
        p1=origin;p2=[origin[0]+21,origin[1]+2,origin[2]+2]
        g.action('selection',pos1=p1,pos2=p2);g.wait('selection synced',lambda s:s.get('pos1')==p1 and s.get('pos2')==p2)
        name='Preview-'+self.tag;g.action('project.create',name=name);g.wait('project synced',lambda s:s.get('projectName')==name)
        win=OrbitInput(self.args.run_dir,g)
        collapsed=False
        try:
            if not g.state().get('screen'):win.window.chord(['o'])
            g.wait('P2S workbench or classic panel',lambda s:s['screen'].endswith(('P2SWorkbenchScreen','P2SChatScreen')))
            collapsed=win.collapse()
            entry=preview_state(g);trail=win.drag(110,-25,1)
            delta=distance(trail['dragged']['camera']['position'],trail['zoomed']['camera']['position'])
            self.expect('physical right drag rotates rendered camera',trail['pressed']['orbit']['dragging'] and
                        abs(trail['dragged']['camera']['yaw']-trail['pressed']['camera']['yaw'])>4 and
                        distance(trail['dragged']['orbit']['position'],trail['dragged']['camera']['position'])<.001,
                        before=trail['pressed']['camera'],after=trail['dragged']['camera'])
            self.expect('wheel with right button held changes rendered zoom',delta>.1,delta=delta)
            self.expect('release ends drag and retains orbit',trail['released']['orbit']['active'] and not trail['released']['orbit']['dragging'])
            released=trail['released']
            after_wheel=win.free_wheel()
            extra_zoom=distance(released['camera']['position'],after_wheel['camera']['position'])
            self.expect('control: wheel released from right button leaves orbit zoom unchanged',extra_zoom < .04,
                        distance=extra_zoom, dragging=after_wheel['orbit']['dragging'], before=released['camera'],after=after_wheel['camera'])
            win.reset();back=preview_state(g)
            self.expect('middle click restores original rendered camera',not back['orbit']['active'] and distance(entry['camera']['position'],back['camera']['position'])<.03,
                        before=entry['camera'],after=back['camera'])
            self.expect('exact player coordinates stay fixed throughout orbit gestures',
                        all(distance(entry['player'],s['player'])<1e-8 for s in [*trail.values(),after_wheel,back]),
                        positions=[entry['player']]+[s['player'] for s in trail.values()]+[after_wheel['player'],back['player']])
            # Avoid drawing newly staged model blocks during setup; the stock selected-addition path is tested separately.
            self.visibility(False);self.phase('SEED');self.wait_files('ab');self.await_store('ab')
            g.action('patch.apply_all');self.wait_files('');self.await_store('')
            self.check('real opaque and invisible baseline blocks committed',g.block(cell(4))=='minecraft:stone' and g.block(cell(2))=='minecraft:barrier')
            self.phase('DELTA');self.wait_files('abc');store=self.await_store('abc')
            counts={f['path']:[f.get('placed'),f.get('removed'),f['ghosts']] for f in store['files']}
            self.check('server/client preview counts match known additions and removals',
                       counts=={path(self.tag,'a'):[0,4,4],path(self.tag,'b'):[0,4,4],path(self.tag,'c'):[1,0,1]},
                       counts=counts)
            self.select('a')
            win.move(*win.center)
            win.button(3,True);win.button(3,False)
            # Default orbit starts on the player's side at 30 degrees. The synthetic flat-world
            # player faces +Z. Projection metadata records the actual view instead of assuming it.
            snap=preview_state(g)
            self.check('orbit camera looks at known rendered fixture',snap['orbit']['active'] and
                       distance(snap['camera']['position'],snap['orbit']['position'])<.02, camera=snap['camera'])
            # Explicit landmarks distinguish the hollow file-boundary gap, a solid stone and an invisible barrier.
            bounds={}
            for key,x in [('opaque',4),('a',2),('b',10),('gold',16)]:
                bounds[key]=([x,0,0],[x+1,1,1])
            for key,x in [('gapA',1.5),('gapB',9.5)]:
                bounds[key]=([x-.08,-.035,-.035],[x+.08,1.035,1.035])
            points,groups=self.coords(origin,bounds)
            baseline=self.frame('hidden',points)
            self.visibility(True);focus_a=self.frame('focus-a',points);self.picture('window-focus-a')
            self.select('b');focus_b=self.frame('focus-b',points);self.picture('window-focus-b')
            self.visibility(False);base_b=self.frame('hidden-b',points)
            views=[focus_a,focus_b];bases=[baseline,base_b]
            metrics={}
            for k in bounds:
                kind='vertical' if k in ('a','b','opaque') else 'interior' if k=='gold' else 'full'
                metrics[k]=[paired_metrics(im,under,self.box(im,groups[k],kind)) for im,under in zip(views,bases)]
            (self.out/'visual-metrics.json').write_text(json.dumps(metrics,indent=2)+'\n')
            self.expect('invisible baseline exposes warm removal box edges',metrics['a'][0]['redBlend']>=6 and metrics['b'][1]['redBlend']>=6,
                        a=metrics['a'][0],b=metrics['b'][1])
            self.expect('opaque stone removal box is visible on the actual world surface',metrics['opaque'][0]['redBlend']>=6,stone=metrics['opaque'][0])
            self.expect('switching file focus dims other removal outlines',metrics['a'][0]['top40']>metrics['a'][1]['top40']*1.25 and
                       metrics['b'][1]['top40']>metrics['b'][0]['top40']*1.25,metrics={k:metrics[k] for k in ['a','b']})
            self.expect('bounding outline follows only selected file across otherwise empty gaps',
                       metrics['gapA'][0]['goldBlend']>max(3,metrics['gapA'][1]['goldBlend']*2) and
                       metrics['gapB'][1]['goldBlend']>max(3,metrics['gapB'][0]['goldBlend']*2),
                       gaps={k:metrics[k] for k in ['gapA','gapB']})
            self.check('server cells unchanged by rendered previews',g.block(cell(4))=='minecraft:stone' and g.block(cell(16))=='minecraft:air')
            self.select('a');g.action('patch.apply',path=path(self.tag,'a'));self.wait_files('bc');self.await_store('bc')
            self.select('b');self.visibility(True);after=self.frame('after-apply-a',points);self.picture('window-after-apply-a')
            self.visibility(False);clear_after=self.frame('hidden-after-apply-a',points)
            vanished=paired_metrics(after,clear_after,self.box(after,groups['a'],'vertical'))
            self.expect('applying file A removes its ghosts and leaves file B staged',
                        g.block(cell(4))=='minecraft:air' and vanished['redBlend']<max(4,metrics['a'][0]['redBlend']/3),after=vanished)
            g.action('patch.apply_all');self.wait_files('');self.await_store('');self.visibility(True)
            solid=self.frame('all-applied',points);self.picture('window-all-applied')
            self.check('all applied: authoritative world changed and client ghost store is empty',g.block(cell(16))=='minecraft:gold_block' and g.block(cell(12))=='minecraft:air')
            goldbox=self.box(solid,groups['gold'],'interior')
            ghost=paired_metrics(focus_a,baseline,goldbox);opaque=paired_metrics(solid,baseline,goldbox)
            differs=paired_metrics(focus_a,solid,goldbox)
            mix=mixture(focus_a,baseline,solid,goldbox)
            transmission=texture_test(focus_a,baseline,solid,focus_b,base_b,goldbox)
            self.expect('unselected added block visibly transmits the background before committing',
                        ghost['changed']>5 and differs['changed']>5 and transmission['passed'],
                        ghost=ghost,solid=opaque,difference=differs,brightnessDiagnostic=mix,transmission=transmission)
            win.reset();self.visibility(False)
            self.phase('FRESH');self.wait_files('d');self.select('d')
            g.action('patch.discard',path=path(self.tag,'d'),reason='Preview suite UI discard')
            s=self.wait_files('');self.check('normal Agent discard removes never-applied file',path(self.tag,'d') not in s['workspacePaths'] and g.block(cell(18))=='minecraft:air')
            self.phase('REJECT');self.wait_files('e');self.select('e')
            receipt=g.call('/preview/discard_receipt',{'path':path(self.tag,'e')})
            s=self.wait_files('')
            self.check('independent server discard receipt confirms removal of newly created file',
                       receipt.get('removed_new_file') is True and receipt.get('discarded') is True and path(self.tag,'e') not in s['workspacePaths'],
                       receipt=receipt)
        finally:
            try:
                cleanup=preview_state(g)
                # Do not trigger a new product crash while cleaning up a failed measurement.
                # Visible focused-model behavior is explicitly exercised in --focused-addition-only.
                unsafe=any(f['path']==cleanup.get('selectedPath') and f.get('placed',0)>0 for f in cleanup.get('files',[]))
                if not unsafe:self.visibility(not supported['hidden'])
            except Exception:pass
            try:
                if collapsed:win.expand()
            finally:
                win.close()
        failed=[s['name'] for s in self.steps if not s['passed']]
        if failed: raise AssertionError(f'Visual assertions failed: {failed}')


class FocusedAdditionAcceptance(PreviewAcceptance):
    """Stock placement path, run in its own instance when comparing with builds known to crash."""
    def run(self):
        g=self.game
        s=g.wait('private singleplayer game',lambda state:state.get('bridgeReady') and state.get('worldReady') and not state.get('busy'))
        if s.get('pendingPaths'):raise ValueError('Use a clean pending set')
        self.artifact={k:s.get(k) for k in ('mcVersion','modVersion','artifactNames','development','namespace','screen')}
        seen=preview_state(g)
        self.check('world preview is available',seen.get('supported'))
        pos=s['player'];origin=[pos['x']+2,pos['y']+13,pos['z']+4]
        right=[origin[0]+12,origin[1]+2,origin[2]+2]
        cells=[[origin[0]+i,origin[1],origin[2]] for i in (3,9)]
        self.check('both model samples start in air',all(g.block(p)=='minecraft:air' for p in cells))
        g.action('selection',pos1=origin,pos2=right)
        g.wait('selection acknowledged',lambda s:s.get('pos1')==origin and s.get('pos2')==right)
        name='Focused-'+self.tag;g.action('project.create',name=name)
        g.wait('project created',lambda s:s.get('projectName')==name)
        win=OrbitInput(self.args.run_dir,g)
        try:
            if not g.state().get('screen'):win.window.chord(['o'])
            g.wait('workbench visible',lambda s:s.get('screen','').endswith(('P2SWorkbenchScreen','P2SChatScreen')))
            win.collapse()
            self.visibility(True)
            self.phase('MODELS')
            self.wait_files('mn');self.await_store('mn')
            self.select('m')
            win.move(*win.center);win.button(3,True);win.button(3,False)
            bounds={k:([x,0,0],[x+1,1,1]) for k,x in [('m',3),('n',9)]}
            points,groups=self.coords(origin,bounds)
            a=self.frame('models-focus-m',points);self.picture('window-models-focus-m')
            self.visibility(False);hidden=self.frame('models-hidden',points)
            self.select('n');self.visibility(True);b=self.frame('models-focus-n',points);self.picture('window-models-focus-n')
            g.action('patch.apply_all');self.wait_files('');self.await_store('')
            solid=self.frame('models-committed',points)
            for key,focused,dim in [('m',a,b),('n',b,a)]:
                box=self.box(focused,groups[key],'interior')
                metrics=[paired_metrics(f,hidden,box) for f in (focused,dim,solid)]
                self.expect(f'{key} model center changes from dim to focused to solid',
                            metrics[1]['changed']>5 and metrics[0]['top40']>metrics[1]['top40']*1.15
                            and metrics[2]['top40']>metrics[0]['top40']*1.1,
                            focused=metrics[0],dim=metrics[1],committed=metrics[2])
            self.check('applied models exist on server and client cleared the preview',
                       all(g.block(p)=='minecraft:gold_block' for p in cells) and not preview_state(g)['files'])
            win.reset()
        finally:
            win.close()
        if any(not step['passed'] for step in self.steps):raise AssertionError('Focused addition evidence did not pass')


if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--game-dir',required=True,type=Path);ap.add_argument('--run-dir',required=True,type=Path)
    ap.add_argument('--output',required=True,type=Path);ap.add_argument('--capture-script',type=Path)
    ap.add_argument('--serve-fixture',action='store_true')
    ap.add_argument('--focused-addition-only',action='store_true',help='Stage two normal solid models with previews visible from the beginning')
    args=ap.parse_args()
    from fixture_provider import serve_existing_fixture
    server=None
    try:
        if args.serve_fixture:
            server=serve_existing_fixture(args.game_dir,args.run_dir/'fixture')
            threading.Thread(target=server.serve_forever,daemon=True).start()
        (FocusedAdditionAcceptance if args.focused_addition_only else PreviewAcceptance)(args).finish()
    finally:
        if server:
            server.shutdown();server.server_close()
