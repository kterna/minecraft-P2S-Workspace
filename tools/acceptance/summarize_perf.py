"""Render/verify isolated P2S performance evidence; accepts only existing run directories, never contacts a game."""
import argparse, csv, json
from pathlib import Path
from bisect import bisect_right
from collections import defaultdict

def quantiles(values):
    vals=sorted(values)
    def q(p):
        n=p*(len(vals)-1);i=int(n);return vals[i]+(n-i)*(vals[min(i+1,len(vals)-1)]-vals[i])
    return [len(vals)]+[q(p) for p in (.50,.95,.99,1.)]


def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('runs',nargs='+',type=Path)
    ap.add_argument('--sha256',help='Reject runs whose artifact SHA does not identify the requested candidate.')
    a=ap.parse_args()
    print('|场景|计数|p50 ms|p95 ms|p99 ms|max ms|')
    print('|---|---:|---:|---:|---:|---:|')
    for run in a.runs:
        data=json.loads((run/'performance.json').read_text())
        if a.sha256 and a.sha256 != data.get('candidateSha256'):
            raise ValueError('Different or missing measured subject SHA: '+str(run))
        rows=defaultdict(list)
        for label,s in data['samples'].items():
            raw=json.loads((run/(label+'.json')).read_text())
            frames=raw['worldFrameStarts']
            times=[(v-u)/1e6 for u,v in zip(frames,frames[1:])]
            if not times or not all(t>0 for t in times) or s['frameMs']['n'] != len(times) or raw['dropped']:
                raise ValueError('Bad or incomplete frame stream '+label)
            rows[s['group']+' / 全采样帧'].extend(times)
            if 'save' in s:
                mk={m['name']:m for m in raw['marks']}
                if not all(k in mk for k in ['snapshot.begin','snapshot.end','write.begin','write.end']):
                    raise ValueError('Missing real save event '+label)
                start=mk['snapshot.begin']['nano']
                frame=bisect_right(frames,start)-1
                if not frames[frame]<=start<=mk['snapshot.end']['nano']<=frames[frame+1]:
                    raise ValueError('Save was not bracketed by instrumented frame')
                rows[s['group']+' / 快照所在帧'].append(times[frame])
                for kind in ['snapshot','write']:
                    rows[s['group']+' / '+kind].append((mk[kind+'.end']['nano']-mk[kind+'.begin']['nano'])/1e6)
        with (run/'frames.csv').open(newline='') as f:
            count=sum(1 for _ in csv.DictReader(f))
        if count!=sum(s['frameMs']['n'] for s in data['samples'].values()):
            raise ValueError('CSV and raw JSON frame counts differ')
        for name,values in sorted(rows.items()):
            n,median,p95,p99,mx=quantiles(values)
            print(f'|{name}|{n}|{median:.3f}|{p95:.3f}|{p99:.3f}|{mx:.3f}|')

if __name__=='__main__': main()
