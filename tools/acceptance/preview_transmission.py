"""Measure background transmission through a preview model without equating world light with FULL_BRIGHT."""
import argparse
from collections import defaultdict
import hashlib
import json
import math
from pathlib import Path
import random
import subprocess


def correlation(bg, show):
    mb = [sum(p[k] for p in bg)/len(bg) for k in range(3)]
    ms = [sum(p[k] for p in show)/len(show) for k in range(3)]
    dx = [v-mb[k] for row in bg for k,v in enumerate(row)]
    dy = [v-ms[k] for row in show for k,v in enumerate(row)]
    xx=sum(v*v for v in dx); yy=sum(v*v for v in dy); xy=sum(v*w for v,w in zip(dx,dy))
    if xx<=0 or yy<=0: return 0.0,0.0,0.0
    slope=xy/xx
    residual=math.sqrt(sum((w-slope*v)**2 for v,w in zip(dx,dy))/len(dx))
    return slope,xy/math.sqrt(xx*yy),residual


def texture_test(visible, hidden, committed, control_visible, control_hidden, box):
    """Use the most populated committed texture colours, fixed before fitting any transparency."""
    w,h=visible['width'],visible['height']
    x1,y1,x2,y2=box
    stable=0; eligible=0; groups=defaultdict(list)
    for y in range(max(0,y1),min(h,y2+1)):
        for x in range(max(0,x1),min(w,x2+1)):
            eligible+=1;i=(y*w+x)*3
            b,s,r,b2,s2=[tuple(f['pixels'][i:i+3]) for f in (hidden,visible,committed,control_hidden,control_visible)]
            if max(abs(a-d) for a,d in zip(b,b2))>1 or max(abs(a-d) for a,d in zip(s,s2))>1: continue
            stable+=1;groups[r].append((b,s))
    ranking=sorted(groups.items(),key=lambda item:(-len(item[1]),item[0]))
    rows=[]
    for rgb,pairs in ranking[:3]:
        if len(pairs)<10: continue
        bg,show=map(list,zip(*pairs))
        slope,r,rms=correlation(bg,show)
        randomized=show.copy();rand=random.Random(728)
        exceed=0
        for _ in range(199):
            rand.shuffle(randomized)
            if correlation(bg,randomized)[1]>=r:exceed+=1
        chance=(1+exceed)/200
        passed=.1<slope<.95 and r>.8 and chance<=.025
        rows.append({'committedRGB':list(rgb),'samples':len(pairs),'backgroundTransmissionSlope':round(slope,3),
                     'correlation':round(r,3),'residualRGB_RMS':round(rms,3),'permutationP':chance,'passed':passed})
    return {'roi':box,'pixels':eligible,'stableAcrossBothControlFrames':stable,'groups':rows,
            'criterion':'At least two of three largest flat committed-colour groups, each >=10 stable pixels, transmission slope (0.10,0.95), r>0.80 and shuffled p<=0.025.',
            'passed':len(rows)>=2 and stable>=.9*eligible and sum(r['passed'] for r in rows)>=2}


def reanalyze(run):
    # Read and decode the captured frames; the stored coordinates describe the actual GPU projection.
    metrics=json.loads((run/'visual-metrics.json').read_text())
    box=metrics['gold'][0]['roi']
    metadata=json.loads((run/'focus-a.json').read_text())
    def frame(name):
        path=run/(name+'.png')
        data=subprocess.check_output(['ffmpeg','-loglevel','error','-threads','1','-i',str(path),
                                      '-f','rawvideo','-pix_fmt','rgb24','-threads','1','pipe:1'],timeout=12)
        expected=metadata['width']*metadata['height']*3
        if len(data)!=expected:raise ValueError(f'Unexpected {name} decoded size')
        return {'width':metadata['width'],'height':metadata['height'],'pixels':data}
    f={n:frame(n) for n in ['focus-a','hidden','all-applied','focus-b','hidden-b']}
    result=texture_test(f['focus-a'],f['hidden'],f['all-applied'],f['focus-b'],f['hidden-b'],box)
    result['frameHashes']={n+'.png':hashlib.sha256((run/(n+'.png')).read_bytes()).hexdigest() for n in f}
    result['sourceReportSha256']=hashlib.sha256((run/'report.json').read_bytes()).hexdigest()
    result['interpretation']='The solid block is lit by the world; the preview renderer uses FULL_BRIGHT. Absolute committed brightness is not the endpoint of a calibrated linear interpolation.'
    return result


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('run',type=Path)
    p.add_argument('--out',type=Path,required=True)
    args=p.parse_args();result=reanalyze(args.run)
    args.out.write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result,indent=2))
    raise SystemExit(0 if result['passed'] else 1)
