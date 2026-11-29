"""Fresh private client: physically open the workbench and its classic menu, verify shortcut text handling."""
import argparse
import ctypes as C
import json
from pathlib import Path
import time
from world_suite import Game
from ui import Window,bind,Ptr,Int,UInt,ULong
from theme_suite import clipboard_matches


def run(args):
 g=Game(args.run_dir/'game');w=Window(args.run_dir)
 out=args.output;out.mkdir(parents=True,exist_ok=False)
 rows=[]
 evidence={}
 def check(name,passed,**data):
  rows.append(dict(name=name,passed=bool(passed),**data))
  (out/'report.json').write_text(json.dumps({'steps':rows,'evidence':evidence},ensure_ascii=False,indent=2)+'\n')
 def wait(label,fn):
  return g.wait(label,fn,timeout=10)
 def state(screen):
  return wait(screen or 'HUD',lambda s:s['screen'].split('.')[-1]==screen)
 def snap(name):
  time.sleep(.18);w.screenshot(out/(name+'.png'))
 def center(s,rect):
  a,b,c,d=rect
  return round((a+c)/2*s['windowWidth']/s['guiWidth']),round((b+d)/2*s['windowHeight']/s['guiHeight'])
 try:
  s=g.state()
  if s['screen']:
   # Remove focus/menu layers one press at a time to demonstrate O from an actual game view.
   for _ in range(5):
    if not g.state().get('screen'):break
    w.chord(['Escape'])
  state('');w.chord(['o']);s=state('P2SWorkbenchScreen')
  if s['workbench']['collapsed']:
   w.click(*center(s,[2,4,13,16]),1)
  w.chord(['Alt_L','1']);s=wait('chat tab',lambda u:(u.get('workbench') or {}).get('tab')=='CHAT')
  snap('01-opened-by-o')
  check('physical O enters new workbench',s['screen'].endswith('P2SWorkbenchScreen'))
  field=next(v for v in s['widgets'] if v['active'] and v['visible'] and v['height']==12)
  w.click(*center(s,[field['x'],field['y'],field['x']+field['width'],field['y']+field['height']]),1)
  w.chord(['Control_L','a']);w.type_text('draft-stays')
  w.chord(['Control_L','a']);w.chord(['Control_L','c']);assert clipboard_matches(w,'draft-stays')
  w.chord(['End']);w.chord(['Alt_L','2'])
  wait('files',lambda u:(u.get('workbench') or {}).get('tab')=='FILES')
  w.chord(['Alt_L','1']);s=wait('chat again',lambda u:(u.get('workbench') or {}).get('tab')=='CHAT')
  time.sleep(.22)
  snap('02-after-alt-shortcut')
  w.chord(['Control_L','a']);w.chord(['Control_L','c'])
  initial=clipboard_matches(w,'draft-stays');digit=clipboard_matches(w,'draft-stays1')
  check('Alt+2 then Alt+1 preserves a typed draft byte for byte',initial,
        expected='draft-stays', matchedDraftWithAppendedDigit=digit)
  w.chord(['BackSpace']);w.chord(['Escape'])
  s=g.state();pw=s['workbench']['panelWidth']
  w.click(*center(s,[pw-38,3,pw-22,16]),1)
  s=wait('menu open',lambda u:(u.get('workbench') or {}).get('menuOpen'))
  snap('03-menu')
  # renderMenu appends the Classic entry last, after all other button hits; inspect actual geometry.
  last=s['workbench']['hits'][-1]
  if last[3]-last[1]!=13:raise AssertionError(('unexpected classic menu layout',last))
  w.click(*center(s,last),1);s=state('P2SChatScreen');snap('04-classic')
  check('click last visible entry in the more menu opens classic P2SChatScreen',True,clickedBounds=last,actualScreen=s['screen'])
  evidence.update({'version':s['mcVersion'],'namespace':s['namespace'],'screenshots':[f.name for f in sorted(out.glob('*.png'))]})
 finally:
  (out/'report.json').write_text(json.dumps({'steps':rows,'evidence':evidence},ensure_ascii=False,indent=2)+'\n')
  w.close()


if __name__=='__main__':
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--run-dir',type=Path,required=True);p.add_argument('--output',type=Path,required=True)
 run(p.parse_args())
