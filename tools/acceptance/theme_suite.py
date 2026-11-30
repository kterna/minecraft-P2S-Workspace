"""Verify live theme commands, real settings controls, player palettes and draft retention."""
import argparse
import ctypes as C
from hashlib import sha256
import json
import os
from pathlib import Path
import threading
import time

import zipfile
from PIL import Image
from ui import Window, bind, Ptr, Int, ULong
from world_suite import Game
from fixture_provider import serve_existing_fixture

CHOICES = [('ember','余烬'),('glacier','冰川'),('clay','陶笺')]


def clipboard_matches(window, expected):
    # The fresh display contains only our test client. Request the synthetic draft explicitly copied from its chat input.
    x, d = window.x, window.display
    atom = bind(x,'XInternAtom',ULong,Ptr,C.c_char_p,Int)
    req = bind(x,'XCreateSimpleWindow',ULong,Ptr,ULong,Int,Int,C.c_uint,C.c_uint,C.c_uint,ULong,ULong)(
        d,window.root,0,0,1,1,0,0,0)
    prop = atom(d,b'P2S_THEME_QA_DRAFT',0)
    try:
        bind(x,'XConvertSelection',Int,Ptr,ULong,ULong,ULong,ULong,ULong)(
            d,atom(d,b'CLIPBOARD',0),atom(d,b'UTF8_STRING',0),prop,req,0)
        window.flush()
        deadline = time.monotonic() + 4
        while time.monotonic() < deadline:
            kind,n,after,fmt,data = ULong(),ULong(),ULong(),Int(),Ptr()
            bind(x,'XGetWindowProperty',Int,Ptr,ULong,ULong,C.c_long,C.c_long,Int,ULong,
                 C.POINTER(ULong),C.POINTER(Int),C.POINTER(ULong),C.POINTER(ULong),C.POINTER(Ptr))(
                     d,req,prop,0,128,0,0,C.byref(kind),C.byref(fmt),C.byref(n),C.byref(after),C.byref(data))
            try:
                if kind.value and fmt.value == 8:
                    return C.string_at(data, n.value) == expected.encode() if data else False
            finally:
                if data: window.free(data)
            time.sleep(.045)
        raise AssertionError('Private clipboard did not return the test text')
    finally:
        bind(x,'XDestroyWindow',Int,Ptr,ULong)(d,req)
        window.flush()


class ThemeAcceptance:
    def __init__(self, args):
        self.run = args.run_dir.resolve(strict=True)
        self.game_dir = self.run/'game'
        if not (self.game_dir/'.p2s-acceptance-world-fixture').is_file():
            raise RuntimeError('Expected isolated acceptance game marker')
        self.game = Game(self.game_dir)
        self.out = args.output.resolve()
        self.seed_history = getattr(args, 'theme_seed', False)
        self.out.mkdir(parents=True,exist_ok=True)
        self.results = {'themes':{},'checks':{}}
        resource = 'assets/prompt2structure/themes/themes.json'
        if (self.run/'artifact.json').is_file():
            installed = json.loads((self.run/'artifact.json').read_text())['installed']
            with zipfile.ZipFile(installed) as archive:
                if resource not in archive.namelist():
                    raise RuntimeError('This release does not contain the P2S theme resource')
                pack = json.loads(archive.read(resource))
        else:
            checkout = Path(json.loads((self.run/'launch.json').read_text())['project'])
            pack = json.loads((checkout/'src/main/resources'/resource).read_text())
        self.palette = {t['id']:t for t in pack['themes']}
        self.draft = 'Unsent design draft 314'
        self.w = None

    def save(self):
        (self.out/'theme-game-checks.json').write_text(json.dumps(self.results,ensure_ascii=False,indent=2)+'\n')

    def state(self):
        return self.game.state()

    def screen(self, suffix):
        if suffix=='HUD':
            cond=lambda s:s.get('worldReady') and s.get('bridgeReady') and not s.get('screen')
        elif suffix == 'P2SChatScreen':
            cond=lambda s:s.get('screen','').split('.')[-1] in ('P2SChatScreen','P2SWorkbenchScreen')
        elif suffix == 'ChatScreen':
            cond=lambda s:s.get('screen','').split('.')[-1] in ('ChatScreen','class_408')
        else:
            cond=lambda s:s.get('screen','').split('.')[-1] == suffix
        return self.game.wait('screen '+suffix,cond,timeout=20)

    def visible(self,state,predicate):
        return [w for w in state.get('widgets',[]) if w.get('active') and w.get('visible') and predicate(w)]

    def point(self,state,gx,gy):
        return (round(gx * state['windowWidth'] / state['guiWidth']),round(gy * state['windowHeight'] / state['guiHeight']))

    def click(self,wi,state=None):
        s=state or self.state()
        self.w.click(*self.point(s,wi['x']+wi['width']/2,wi['y']+wi['height']/2),1)
        time.sleep(.18)

    def config_file(self):
        return json.loads((self.game_dir/'config/p2s_client.json').read_text()).get('theme','')

    def wait_config(self,id):
        deadline = time.monotonic() + 4
        while time.monotonic()<deadline:
            if self.config_file()==id: return
            time.sleep(.08)
        raise AssertionError('Theme selection was not persisted: '+id)

    def command(self,text):
        self.screen('HUD')
        self.w.chord(['t'])
        self.screen('ChatScreen')
        self.w.chord(['Control_L','a'])
        self.w.type_text('/p2s theme '+text)
        self.w.chord(['Return'])
        self.screen('HUD')

    def open_config(self):
        state=self.screen('P2SChatScreen')
        controls=self.visible(state,lambda w:w['label'] in ('Config','配置','设置'))
        if len(controls)!=1: raise AssertionError('Settings button not unique: '+str([(w['type'],w['label']) for w in state['widgets'] if w['visible']]))
        self.click(controls[0],state)
        self.screen('P2SConfigScreen')

    def selector(self,state):
        names={t['name'] for t in self.palette.values()}
        picks=self.visible(state,lambda w:w['label'] in names or w['label'].startswith(('Appearance:', '外观：','外观:')))
        if len(picks)!=1: raise AssertionError('Appearance button not unique: '+str([(w['type'],w['label']) for w in state['widgets'] if w['visible']]))
        return picks[0]

    def choose(self,id):
        label=self.palette[id]['name']
        count=0
        while count <= len(self.palette):
            s=self.screen('P2SConfigScreen')
            w=self.selector(s)
            if label in w['label'] and self.config_file()==id: return count
            self.click(w,s)
            count+=1
        raise AssertionError('Cycle did not reach '+id)

    def chat_input(self):
        state=self.screen('P2SChatScreen')
        boxes=self.visible(state,lambda w:'editbox' in w['type'].lower() or w['type'].endswith('class_342') or w['type'].endswith('class_342'))
        if not boxes: raise AssertionError('No visible chat input')
        return state,max(boxes,key=lambda w:(w['y'],w['width']))

    def verify_draft(self):
        state, box=self.chat_input()
        self.click(box,state)
        self.w.chord(['Control_L','a'])
        self.w.chord(['Control_L','c'])
        if not clipboard_matches(self.w,self.draft):
            raise AssertionError('Unsent chat draft changed')
        self.w.chord(['End'])

    def aim_empty(self):
        bind(self.w.xt,"XTestFakeMotionEvent",Int,Ptr,Int,Int,Int,ULong)(
            self.w.display,-1,self.w.left+self.w.width-2,self.w.top+self.w.height-2,0)
        self.w.flush()
        time.sleep(.22)

    def capture(self,id,page):
        self.aim_empty()
        s=self.state()
        dst=self.out/(id+'-'+page+'.png')
        self.w.screenshot(dst)
        colors=self.palette[id]['colors']
        img=Image.open(dst).convert('RGB')
        counts=img.getcolors(img.width*img.height)
        counts={rgb:n for n,rgb in counts}
        counted={}
        for k in ('backdrop','panel','raised','text','accent','input-bg','inset'):
            rgb=tuple(bytes.fromhex(colors[k][1:7]))
            counted[k]=counts.get(rgb,0)
        if sum(counted[k] for k in ('panel','backdrop','inset','input-bg')) < (img.width*img.height*.02):
            raise AssertionError(f'{id}/{page}: no expected theme surface colors in actual framebuffer: {counted}')
        self.results['themes'].setdefault(id,{})[page]={'game':s['screen'],'window':img.size,
            'gui':[s['guiWidth'],s['guiHeight']],'exactThemePixels':counted,'sha256':sha256(dst.read_bytes()).hexdigest()}
        self.save()
        return img

    def message_crop(self):
        s,box=self.chat_input()
        # Exclude transient input caret, window chrome/status and all of the game world.
        x1=max(0,box['x']+1);x2=s['guiWidth']-12
        y1=int(s['guiHeight']*.46);y2=box['y']-20
        if x2<=x1 or y2<=y1:raise AssertionError('Need a taller or wider chat viewport to verify scroll')
        return (*self.point(s,x1,y1),*self.point(s,x2,y2))

    def anchor(self,box):
        self.aim_empty()
        dst=self.out/'scroll-region-source.png'
        self.w.screenshot(dst)
        return sha256(Image.open(dst).convert('RGB').crop(box).tobytes()).hexdigest()

    def seed(self):
        g=self.game
        s=self.screen('HUD')
        if s['busy'] or s['pendingPaths']:raise AssertionError('Expected clean, idle test client')
        tag=str(int(time.time()))
        p=s['player'];a=[p['x']+2,p['y']+4,p['z']+2];b=[a[0]+7,a[1]+2,a[2]+2]
        g.action('selection',pos1=a,pos2=b)
        g.wait('synthetic selection',lambda st:st.get('pos1')==a and st.get('pos2')==b)
        name='Lookout '+tag[-4:]
        g.action('project.create',name=name)
        g.wait('synthetic project',lambda st:st.get('projectName')==name)
        for i in range(14):
            token=tag+str(i)
            g.action('message',text='P2S-ACCEPT-PING-'+token+' | Review the lookout design')
            g.wait('fixture reply',lambda st:not st['busy'] and ('ACK PING '+token) in str(st.get('lastAssistant','')))
        g.action('message',text='P2S-ACCEPT-BUILD-'+tag+' | Stage two materials in the lookout')
        g.wait('two previews without applying either',lambda st:not st['busy'] and len(st.get('pendingPaths',[]))==2)
        self.results['checks']['seed']={'chatTurns':15,'pendingFiles':2}

    def bad_reload(self):
        self.screen('HUD')
        folder=self.game_dir/'config/p2s_themes'
        folder.mkdir(exist_ok=True)
        name='theme-qa-invalid-'+str(os.getpid())+'.json'
        file=folder/name
        log=self.game_dir/'logs/latest.log'
        off=log.stat().st_size
        try:
            with file.open('x') as f:json.dump({'version':2,'default':'ember','themes':[{'id':'ember','name':'bad override','colors':{'accent':'#oops'}}]},f)
            self.command('reload')
            last=''
            for _ in range(45):
                with log.open('rb') as f:f.seek(off);last=f.read().decode(errors='replace')
                if any(name in line and 'accent' in line and '[CHAT]' in line for line in last.splitlines()):break
                time.sleep(.12)
            lines=[line for line in last.splitlines() if name in line and 'accent' in line]
            if not lines or not any('[CHAT]' in line for line in lines):raise AssertionError('missing chat error with file and field')
            if not any('[CHAT]' not in line for line in lines):raise AssertionError('missing log error with file and field')
            self.wait_config('clay')
            self.results['checks']['invalidReload']={'file':name,'field':'accent','chat':True,'log':True,'active':'clay'}
        finally:
            file.unlink(missing_ok=True)
            self.command('reload')

    def run_checks(self,seed):
        g=self.game
        g.wait('isolated world ready',lambda s:s.get('worldReady') and s.get('bridgeReady'),timeout=200)
        self.w=Window(self.run)
        try:
            for _ in range(4):
                if not self.state()['screen']: break
                self.w.chord(['Escape']);time.sleep(.25)
            self.screen('HUD')
            self.command('ember');self.wait_config('ember')
            if seed:self.seed()
            self.w.chord(['o'])
            s,box=self.chat_input()
            self.click(box,s);self.w.chord(['Control_L','a']);self.w.type_text(self.draft)
            self.verify_draft()
            crop=self.message_crop()
            original=self.anchor(crop)
            if seed:
                x=(crop[0]+crop[2])//2;y=(crop[1]+crop[3])//2
                for _ in range(3):self.w.click(x,y,4)
                scrolled=self.anchor(crop)
                if scrolled==original:raise AssertionError('Real mouse wheel did not change the chat message viewport')
            for id,label in CHOICES:
                self.open_config()
                cycles=self.choose(id)
                self.capture(id,'settings')
                self.w.chord(['Escape'])
                self.screen('P2SChatScreen')
                self.verify_draft()
                self.capture(id,'chat')
                self.results['themes'][id].update({'appearanceClicks':cycles,'savedId':self.config_file(),'draftPreserved':True})
                self.save()
            if seed:
                self.open_config();self.choose('ember');self.w.chord(['Escape']);self.screen('P2SChatScreen')
                restored=self.anchor(crop)
                self.results['checks']['scroll']={'beforeWheel':original,'scrolled':scrolled,'backOnEmber':restored,'identical':restored==scrolled}
                self.save()
                if restored!=scrolled:raise AssertionError('Chat scroll anchor changed on theme round trip')
            self.w.chord(['Escape']);self.screen('HUD')
            self.command('clay');self.wait_config('clay')
            self.bad_reload()
            self.w.chord(['o']);self.screen('P2SChatScreen')
            self.capture('clay','after-reload')
            self.results['checks']['commandSelect']=True
        finally:
            self.w.close()
            self.save()


    def finish(self):
        steps = []
        try:
            self.run_checks(self.seed_history)
            for theme, _ in CHOICES:
                record = self.results['themes'][theme]
                steps.append({'name':f'{theme}: actual chat and settings colors, saved selection and retained draft',
                              'passed':record.get('draftPreserved') and record.get('savedId') == theme})
            for case in ('commandSelect','invalidReload'):
                steps.append({'name':case,'passed':bool(self.results['checks'].get(case))})
            if self.seed_history:
                steps.append({'name':'round-trip scroll position','passed':self.results['checks']['scroll']['identical']})
            if not all(step['passed'] for step in steps):
                raise AssertionError('Theme checks did not all pass')
        except Exception as exc:
            steps.append({'name':'theme scenario','passed':False,'error':str(exc)})
            raise
        finally:
            screenshots = [p.name for p in sorted(self.out.glob('*.png')) if p.name != 'scroll-region-source.png']
            (self.out/'report.json').write_text(json.dumps({'steps':steps,'screenshots':screenshots},ensure_ascii=False,indent=2)+'\n')


if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--run-dir',type=Path,required=True)
    ap.add_argument('--output',type=Path,required=True)
    ap.add_argument('--theme-seed',action='store_true',help='Also exercise scrolling with deterministic chat history')
    ap.add_argument('--serve-fixture',action='store_true')
    args=ap.parse_args()
    d=ThemeAcceptance(args)
    server=None
    try:
        if args.serve_fixture:
            server=serve_existing_fixture(d.game_dir,d.run/'fixture')
            threading.Thread(target=server.serve_forever,daemon=True).start()
        d.finish()
    finally:
        if server:
            server.shutdown()
            server.server_close()
