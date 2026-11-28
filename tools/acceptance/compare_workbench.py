"""Pair six unaltered real game frames with the matching GPT mockup frames, retaining their native pixels."""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import json

TITLES={'01-running':'对话 · 工具运行中','02-pending':'对话 · 待审卡片','03-review-expanded':'审阅 · 展开差异','04-files':'文件 · 源码与列表','05-collapsed':'工作台收起','06-narrow':'窄屏 · 480 × 270'}
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('root',type=Path);p.add_argument('--revision',default='',help='Pinned candidate commit printed in headings');args=p.parse_args()
 root=args.root
 version=json.loads((root/'game/report.json').read_text())['target']['mcVersion']
 label=f'Minecraft {version} 实机' + (' · '+args.revision if args.revision else '')
 out=root/'comparisons';out.mkdir(parents=True,exist_ok=True)
 font_file='/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc';font=ImageFont.truetype(font_file,22);title=ImageFont.truetype(font_file,30)
 index=[]; thumbs=[]
 for k,t in TITLES.items():
  a=Image.open(root/'game'/(k+'.png')).convert('RGB');b=Image.open(root/'reference'/(k+'.png')).convert('RGB')
  if abs(a.width-b.width)>2 or abs(a.height-b.height)>2:raise ValueError((k,a.size,b.size))
  w,h=max(a.width,b.width),max(a.height,b.height);margin=16;header=75
  canvas=Image.new('RGB',(2*w+3*margin,h+header+margin),'#eeeee9');draw=ImageDraw.Draw(canvas)
  draw.text((margin,4),t,font=title,fill='#202624')
  draw.text((margin,42),label,font=font,fill='#33453c')
  reference='GPT 第二版 · HUD / 关闭状态（对照原型无收起条）' if k=='05-collapsed' else 'GPT 第二版 · '+('审阅页，实际点击展开差异' if k=='03-review-expanded' else '对应场景')
  draw.text((w+2*margin,42),reference,font=font,fill='#33453c')
  canvas.paste(a,(margin,header));canvas.paste(b,(w+2*margin,header))
  canvas.save(out/(k+'.png'),optimize=True)
  block=canvas.resize((1280,round(canvas.height*1280/canvas.width)))
  thumbs.append(block);index.append({'scene':t,'game':'game/'+k+'.png','reference':'reference/'+k+'.png','comparison':'comparisons/'+k+'.png','gamePixelSize':a.size,'referencePixelSize':b.size})
 allimg=Image.new('RGB',(1280,sum(i.height for i in thumbs)), '#eeeee9');offset=0
 for image in thumbs:allimg.paste(image,(0,offset));offset+=image.height
 allimg.save(out/'overview.jpg',quality=90)
 (out/'index.json').write_text(json.dumps(index,ensure_ascii=False,indent=2)+'\n')
 print(out,len(index))

if __name__=='__main__':main()
