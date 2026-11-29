"""Physically drive the workbench in a disposable test client; ordinary tool calls prepare the world."""
import argparse
import ctypes as C
import json
import math
from pathlib import Path
import threading
import time

from fixture_provider import serve_existing_fixture
from ui import Window, bind, Ptr, Int, UInt, ULong
from workbench_fixture import BASE, REVIEW, PATHS, REASON
from world_suite import Acceptance


class WorkbenchAcceptance(Acceptance):
    def observed(self):
        state=self.game.state()
        wb=state.get('workbench') or {}
        if wb.get('observationError'): raise RuntimeError(wb['observationError'])
        return state,wb

    def expect(self,name, predicate,timeout=12):
        st=self.game.wait(name,predicate,timeout=timeout)
        return st

    def layout(self,name,predicate):
        return self.expect(name,lambda s:predicate(s.get('workbench') or {}))

    def xy(self,s,x,y):
        return round(x*s['windowWidth']/s['guiWidth']),round(y*s['windowHeight']/s['guiHeight'])

    def click_hit(self,name,condition,pick=0):
        s=self.expect(name,lambda s:any(condition(*b,s) for b in (s.get('workbench') or {}).get('hits',[])),timeout=6)
        matches=[b for b in s['workbench']['hits'] if condition(*b,s)]
        box=matches[pick]
        self.win.click(*self.xy(s,(box[0]+box[2])/2,(box[1]+box[3])/2),1)
        time.sleep(.16)
        self.moves.append({'action':name,'physicalButton':1,'bounds':box,'matchingCount':len(matches)})
        return box

    def shot(self,name):
        s,w=self.observed()
        self.win.screenshot(self.out/(name+'.png'))
        self.pictures.append(name+'.png')
        self.frames[name]={'screen':s.get('screen'),'gui':[s['guiWidth'],s['guiHeight']],'pixel':[s['windowWidth'],s['windowHeight']],
                           'busy':s.get('busy'),'pendingPaths':s.get('pendingPaths'),'selectedPath':s.get('selectedPath'),
                           'workbench':{k:v for k,v in w.items() if k!='hits'},'hitCount':len(w.get('hits',[]))}
        self.save()

    def key(self,*keys):
        self.win.chord(list(keys));self.moves.append({'keys':list(keys)})

    def resize(self,width,height):
        b=bind(self.win.x,'XResizeWindow',Int,Ptr,ULong,UInt,UInt)
        b(self.win.display,self.win.window,width,height);self.win.flush()
        self.expect('actual Minecraft framebuffer resize',lambda s:s['windowWidth']==width and s['windowHeight']==height,8)
        self.win.close();self.win=Window(self.args.run_dir)
        time.sleep(.25)

    def project(self,state):
        pos=state['player']; preview=self.game.call('/preview')
        yaw=math.radians(float(preview.get('camera',{}).get('yaw',0)))
        cx=math.floor(pos['x']-11*math.sin(yaw)); cz=math.floor(pos['z']+11*math.cos(yaw)); h=math.floor(pos['y'])
        # Choose an unused patch of air in front of the player's camera.
        for delta in (0,2,5,8):
            a=[cx-2,h+delta,cz-3]
            cells=[[a[0]+x,a[1]+y,a[2]+z] for x,y,z in ((0,0,0),(0,4,0),(5,4,3),(5,3,6))]
            if all(self.game.block(c)=='minecraft:air' for c in cells):break
        else:raise AssertionError('no fresh sample site')
        upper=[a[0]+7,a[1]+5,a[2]+7]; self.origin=a
        g=self.game; g.action('selection',pos1=a,pos2=upper)
        self.expect('selection sync',lambda s:s.get('pos1')==a and s.get('pos2')==upper)
        receipt=g.action('project.create',name='松脊营地 '+self.tag[:4])['receipt']
        self.expect('created private project',lambda s:s.get('projectId')==receipt['id'])
        return cells

    def orbit(self):
        g=self.game;s,w=self.observed(); pw=w['panelWidth']; right=s['guiWidth']
        x,y=self.xy(s,(right+pw)/2,s['guiHeight']/2)
        def move(px,py):
            bind(self.win.xt,'XTestFakeMotionEvent',Int,Ptr,Int,Int,Int,ULong)(self.win.display,-1,self.win.left+px,self.win.top+py,0)
            self.win.flush();time.sleep(.12)
        press=bind(self.win.xt,'XTestFakeButtonEvent',Int,Ptr,UInt,Int,ULong)
        before=g.call('/preview');move(x,y)
        press(self.win.display,3,1,0);self.win.flush();time.sleep(.18)
        try:
            pressed=g.call('/preview')
            move(x+35,y-13);move(x+81,y-25);drag=g.call('/preview')
            for _ in range(2):self.win.click(x+81,y-25,4)
            zoom=g.call('/preview')
        finally:
            press(self.win.display,3,0,0);self.win.flush();time.sleep(.15)
        self.win.click(x+81,y-25,2);time.sleep(.18)
        reset=g.call('/preview')
        def pos(ob):return ob.get('player')
        self.check('actual RMB drag, held-RMB wheel and middle reset retain player position',
                   pressed['orbit']['active'] and pressed['orbit']['dragging'] and
                   drag['orbit']['yaw']!=pressed['orbit']['yaw'] and drag['orbit']['position']!=zoom['orbit']['position']
                   and not reset['orbit']['active'] and all(pos(ob)==pos(before) for ob in (pressed,drag,zoom,reset)),
                   before=before['orbit'],pressed=pressed['orbit'],drag=drag['orbit'],zoom=zoom['orbit'],reset=reset['orbit'],
                   player=[pos(ob) for ob in (before,pressed,drag,zoom,reset)])

    def run(self):
        self.win=Window(self.args.run_dir);self.moves=[];self.frames={}
        g=self.game
        try:
            s=self.expect('private client and P2S bridge',lambda s:s.get('worldReady') and s.get('bridgeReady'))
            self.artifact={k:s.get(k) for k in ('mcVersion','modVersion','namespace','development','artifactNames','codeSourceName')}
            self.check('idle test world',not s['busy'] and not s['pendingPaths'] and not s.get('choice'))
            if not s.get('screen'):self.key('o')
            self.layout('workbench accessible',lambda w:'tab' in w)
            if self.observed()[1]['collapsed']:self.win.click(*self.xy(s,7,10),1)
            self.key('Alt_L','1')
            self.layout('Alt+1 opens chat',lambda w:w.get('tab')=='CHAT')
            cells=self.project(s)
            # Only initial geometry uses addition cells. Keep legacy add rendering out of screenshot preparation.
            g.call('/preview/visibility',{'hidden':True})
            g.action('message',text=f'{BASE} 〔{self.tag}〕')
            self.expect('base proposed',lambda s:not s['busy'] and set(s['pendingPaths'])==set(PATHS),35)
            g.action('patch.apply_all')
            self.expect('base approved',lambda s:not s['busy'] and not s['pendingPaths'] and '都已建好' in str(s.get('lastAssistant')),35)
            self.check('real geometry exists in base world',g.block(cells[2])=='minecraft:spruce_planks' and g.block(cells[3])=='minecraft:sea_lantern')
            g.call('/preview/visibility',{'hidden':False})
            g.action('message',text=f'{REVIEW} 〔{self.tag}〕')
            gate=self.args.run_dir/'fixture'/('wb-'+self.tag+'.ready')
            self.expect('agent busy after two real file reads',lambda s:s['busy'] and gate.is_file(),20)
            self.shot('01-running')
            (gate.parent/('wb-'+self.tag+'.continue')).touch()
            self.expect('two deletion proposals reach UI',lambda s:not s['busy'] and set(s['pendingPaths'])==set(PATHS),35)
            time.sleep(.3);self.shot('02-pending')
            self.click_hit('pending card start review',lambda x,y,r,b,s:r==s['workbench']['panelWidth']-10 and b-y==13)
            s=self.layout('review opened by a real pending-card click',lambda w:w.get('tab')=='REVIEW')
            self.check('pending card selects first review file',s.get('selectedPath')==PATHS[0],actual=s.get('selectedPath'))
            self.click_hit('expand TOML diff',lambda x,y,r,b,s:x==6 and b-y==12 and r<s['workbench']['panelWidth']-30 and y>70)
            self.layout('diff expanded',lambda w:w.get('diffOpen'))
            time.sleep(.35);self.shot('03-review-expanded')
            self.key('Alt_L','2');s=self.layout('Alt+2 files',lambda w:w.get('tab')=='FILES');self.shot('04-files')
            # Check layered Esc on a file tab, focused chat edit, and root panel.
            self.key('Escape');s=self.layout('file tab Esc returns to chat',lambda w:w.get('tab')=='CHAT')
            focus_before=any(v['focused'] and v['visible'] for v in s['widgets'])
            self.key('Escape');s=self.layout('chat input Esc clears focus',lambda w:w.get('tab')=='CHAT')
            self.check('file tab → chat → clear input focus',focus_before and not any(v['focused'] and v['visible'] for v in s['widgets']))
            self.key('Escape');self.expect('last Escape closes panel',lambda s:not s.get('screen'))
            self.key('o');self.layout('O reopens workbench',lambda w:w.get('tab')=='CHAT')
            self.click_hit('collapse panel',lambda x,y,r,b,s:y==3 and r==s['workbench']['panelWidth']-6)
            s=self.layout('collapsed',lambda w:w.get('collapsed'))
            self.check('collapsed strip is 16 logical pixels',s['workbench']['panelWidth']==16);self.shot('05-collapsed')
            self.click_hit('expand collapsed panel',lambda x,y,r,b,s:x==2 and y==4)
            s=self.layout('uncollapsed',lambda w:w.get('collapsed') is False)
            original_size=s['windowWidth'],s['windowHeight']
            gs=s['windowWidth']/s['guiWidth']
            self.resize(round(480*gs),round(270*gs))
            s=self.layout('narrow logical window',lambda w:bool(w.get('panelWidth')))
            self.check('narrow uses 480×270 logical size and 244-wide workbench',s['guiWidth']==480 and s['guiHeight']==270 and s['workbench']['panelWidth']==244, gui=[s['guiWidth'],s['guiHeight']],panel=s['workbench']['panelWidth'])
            self.shot('06-narrow');self.resize(*original_size)
            # Toggle through the real world-corner chip twice (no programmatic setter here).
            p=g.call('/preview');self.click_hit('only applied',lambda x,y,r,b,s:r==s['guiWidth']-6 and b==s['guiHeight']-6)
            hidden=g.call('/preview');self.shot('07-applied-only')
            self.click_hit('show pending',lambda x,y,r,b,s:r==s['guiWidth']-6 and b==s['guiHeight']-6)
            visible=g.call('/preview')
            self.check('world chip toggles only applied and can restore proposals',not p['hidden'] and hidden['hidden'] and not visible['hidden'])
            self.orbit()
            self.key('Alt_L','3');s=self.layout('Alt+3 review',lambda w:w.get('tab')=='REVIEW')
            # Explicitly select first file in case a server sync changed selection while the files tab was active.
            self.click_hit('select first pending row',lambda x,y,r,b,s:x==6 and y==40 and b-y==12)
            self.expect('selected file and preview receipt',lambda s:s.get('selectedPath')==PATHS[0] and s.get('pendingPath')==PATHS[0])
            self.click_hit('apply selected file',lambda x,y,r,b,s:x==6 and y==s['guiHeight']-30)
            s=self.expect('one file remains pending',lambda s:not s['busy'] and s['pendingPaths']==[PATHS[1]])
            self.check('apply remains on approved file',s.get('selectedPath')==PATHS[0] and s['workbench']['appliedPath']==PATHS[0],selected=s.get('selectedPath'),applied=s['workbench']['appliedPath'],pending=s['pendingPaths'])
            self.check('applied file deleted only its eave',g.block(cells[2])=='minecraft:air' and g.block(cells[3])=='minecraft:sea_lantern')
            self.shot('08-applied-stays')
            self.click_hit('explicit next review',lambda x,y,r,b,s:x==6 and y==s['guiHeight']-30)
            self.expect('next file selected by player',lambda s:s.get('selectedPath')==PATHS[1] and s.get('pendingPath')==PATHS[1])
            def discard():
                self.click_hit('open discard reason',lambda x,y,r,b,s:x>6 and r<s['workbench']['panelWidth']//2 and y==s['guiHeight']-30)
                self.layout('discard layer open',lambda w:w.get('discardOpen'))
            discard();self.key('Escape');s=self.layout('Escape dismisses discard layer',lambda w:w.get('discardOpen') is False)
            self.check('Esc kept the real pending file intact',s['pendingPaths']==[PATHS[1]])
            discard()
            st=self.observed()[0];reason=next(w for w in st['widgets'] if w['active'] and w['visible'] and w['height']==12)
            self.win.click(*self.xy(st,reason['x']+4,reason['y']+4),1);self.win.type_text(REASON)
            self.shot('09-discard-reason');self.key('Return')
            self.expect('discard received, resume model',lambda s:not s['busy'] and not s['pendingPaths'] and '处理结果已收到' in s.get('lastAssistant',''),35)
            rows=json.loads((self.args.run_dir/'fixture'/('wb-'+self.tag+'-review.json')).read_text())
            kept=g.block(cells[3])
            self.check('typed reason reached model and discarded geometry remains',any(REASON in row and 'DISCARDED' in row for row in rows) and kept=='minecraft:sea_lantern',rows=rows,block=kept)
            self.key('Alt_L','1')
        finally:
            self.win.close()
            (self.out/'interaction.json').write_text(json.dumps({'frames':self.frames,'inputs':self.moves},ensure_ascii=False,indent=2)+'\n')


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for key in ['run-dir','game-dir','output']:p.add_argument('--'+key,type=Path,required=True)
    p.add_argument('--capture-script',type=Path)
    p.add_argument('--serve-fixture',action='store_true')
    args=p.parse_args();srv=None
    if args.serve_fixture:
        srv=serve_existing_fixture(args.game_dir,args.run_dir/'fixture')
        threading.Thread(target=srv.serve_forever,daemon=True).start()
    try:WorkbenchAcceptance(args).finish()
    finally:
        if srv:srv.shutdown();srv.server_close()
