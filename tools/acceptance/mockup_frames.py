"""Capture the unmodified GPT mockups; the collapsed comparison uses the prototype's closed/HUD state."""
import argparse
import json
from pathlib import Path
from playwright.sync_api import sync_playwright

SCENES={'01-running':'running','02-pending':'pending','03-review-expanded':'review','04-files':'files','05-collapsed':'hud','06-narrow':'narrow'}

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=Path);p.add_argument('output',type=Path);a=p.parse_args()
 a.output.mkdir(parents=True,exist_ok=True); results=[]
 with sync_playwright() as pw:
  browser=pw.chromium.launch()
  ctx=browser.new_context(viewport={'width':1392,'height':900},device_scale_factor=1,offline=True)
  ctx.route('http://**/*',lambda r:r.abort());ctx.route('https://**/*',lambda r:r.abort())
  for label,scene in SCENES.items():
   pg=ctx.new_page();err=[];pg.on('pageerror',lambda e:err.append(str(e)))
   pg.goto((a.source.resolve()/(scene+'.html')).as_uri(),wait_until='load')
   ember=pg.locator('#palettes button').filter(has_text='余烬')
   if ember.count()==1: ember.click()
   if scene=='review':
    item=pg.locator('details[data-fold="diff"]');assert item.count()==1
    if not item.evaluate('(n)=>n.open'):item.locator('summary').click()
    assert item.evaluate('(n)=>n.open')
   g=pg.locator('#game');assert g.count()==1
   assert pg.locator('#themeName').inner_text()=='余烬'
   dims=g.evaluate('(g)=>[g.offsetWidth,g.offsetHeight]')
   if dims != ([480,270] if scene=='narrow' else [640,360]):raise AssertionError((label,dims))
   pg.wait_for_timeout(150);g.screenshot(path=str(a.output/(label+'.png')),animations='disabled')
   assert not err,err
   results.append({'scene':label,'page':scene+'.html','logicalSize':dims,'theme':'ember','expandedDiff':scene=='review'})
   pg.close()
  ctx.close();browser.close()
 (a.output/'scenes.json').write_text(json.dumps(results,ensure_ascii=False,indent=2)+'\n')
 print('prototype references:',len(results))

if __name__=='__main__':main()
