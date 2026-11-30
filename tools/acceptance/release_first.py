"""Verify the first chat POST of a fresh production Fabric process, from actual server socket to in-game response."""
import argparse
import json
from pathlib import Path
import time
from artifact_runtime import verify_origin
from world_suite import Acceptance
from race_suite import jsonl


class ReleaseFirst(Acceptance):
    def run(self):
        g=self.game
        st=g.wait('world and P2S ready',lambda s:s.get('worldReady') and s.get('bridgeReady'))
        origin=verify_origin(self.args.run_dir)
        self.artifact={'version':st['mcVersion'],'namespace':st.get('namespace'),'development':st.get('development'),
                       'gameSource':st.get('codeSourceName'),'sha256':origin['sha256'],'origins':origin['loaded']}
        self.check('exact production JAR opened',st.get('development') is False and st.get('namespace')=='intermediary'
                   and st.get('codeSourceName')=='subject.jar' and bool(origin['loaded']))
        log=self.args.run_dir/'client.log'
        reqfile=self.args.run_dir/'fixture/requests.jsonl'
        requests=jsonl(reqfile)
        pre=log.read_text(errors='replace').count('LLM request ->')
        self.check('no earlier LLM request in this process or fixture',pre==0 and not requests,
                   earlierClientCalls=pre,earlierProviderRequests=len(requests))
        if not st.get('projectId'):
            p=st['player']
            a=[int(p['x'])+2,int(p['y'])+4,int(p['z'])+2]; b=[a[0]+3,a[1]+2,a[2]+2]
            g.action('selection',pos1=a,pos2=b)
            g.wait('selection',lambda s:s.get('pos1')==a and s.get('pos2')==b)
            res=g.action('project.create',name='ReleaseFirst-'+self.tag)
            g.wait('project receipt',lambda s:s.get('projectId')==res['receipt']['id'])
        offset=log.stat().st_size
        ack='ACK PING '+self.tag
        g.action('message',text='P2S-ACCEPT-PING-'+self.tag)
        state=g.wait('first deployed P2S chat reply',lambda s:not s.get('busy') and ack in s.get('lastAssistant',''),
                     timeout=35,fail_on_agent_error=True)
        rows=jsonl(reqfile)
        with log.open('rb') as f:f.seek(offset);tail=f.read().decode(errors='replace')
        findings={'requestsBefore':0,'requestsAfter':rows,'inGameReply':state['lastAssistant'],'status':state['status'],
                  'kotlinLinkageErrorAfterSend':('NoClassDefFoundError: kotlin' in tail)}
        self.check('first message traverses release client and fake provider',len(rows)==1 and rows[0].get('tag')==self.tag
                   and rows[0].get('case')=='PING' and not findings['kotlinLinkageErrorAfterSend'],**findings)
        self.picture('release-first-reply')


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for arg in ['run-dir','game-dir','output']:p.add_argument('--'+arg,type=Path,required=True)
    p.add_argument('--capture-script',type=Path)
    ReleaseFirst(p.parse_args()).finish()
