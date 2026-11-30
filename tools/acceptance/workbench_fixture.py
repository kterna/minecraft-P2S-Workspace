"""Deterministic Chinese building dialogue used to exercise the player's real workbench."""
from pathlib import Path
import json, re, time

BASE='在松脊营地搭一座瞭望台，再装上北侧灯带。'
REVIEW='请收窄瞭望台屋顶，北侧灯带也缩短两格，分成两份让我审阅。'
REASON='Keep the full north light strip.'
PATHS=['workspace/01-lookout-roof.toml','workspace/02-north-lamps.toml']
NAMES=['瞭望台屋顶','北侧灯带']
MAT=['minecraft:spruce_planks','minecraft:sea_lantern']


def workspace(i, smaller):
    # First file builds an elevated 6x5 canopy on four log supports.
    # The subsequent proposal removes a two-block eave; all differences are removals.
    actions=[]
    if i==0:
        actions.append((MAT[i],[0,4,0],[3 if smaller else 5,4,4]))
        for x in (0,3):
            for z in (0,4):
                actions.append(('minecraft:spruce_log',[x,0,z],[x,3,z]))
    else:
        actions.append((MAT[i],[0,3,6],[3 if smaller else 5,3,6]))
    text='format_version = 1\n\n[workspace]\nname = "'+NAMES[i]+'"\ntype = "manual"\n\n[[part]]\nname = "'+('canopy' if i==0 else 'lights')+'"\npriority = 0\n'
    for block,src,dst in actions:
        text+='\n[[part.action]]\ntype = "box"\nblock = "'+block+'"\nfrom = '+str(src)+'\nto = '+str(dst)+'\nmode = "solid"\n'
    return text


def calls(items):
    return {'role':'assistant','content':None,'tool_calls':[
        {'id':i,'type':'function','function':{'name':n,'arguments':json.dumps(args,ensure_ascii=False)}} for i,n,args in items]},'tool_calls'


def text(content):
    return {'role':'assistant','content':content},'stop'


def workbench_reply(body, directory):
    history=body.get('messages',[])
    for i in range(len(history)-1,-1,-1):
        msg=history[i]
        if msg.get('role')!='user':continue
        content=msg.get('content','')
        if not isinstance(content,str):continue
        match=re.fullmatch(r'(.+) 〔([a-z0-9]{6,18})〕',content)
        if not match or match[1] not in (BASE,REVIEW):
            if content.startswith(('P2S-ADV-', 'P2S-ACCEPT-', 'P2S-RACE-', 'P2S-PERF-', 'P2S-PREVIEW-')):return None
            continue
        phase='base' if match[1]==BASE else 'review'
        tag=match[2];timeline=history[i+1:]
        answers={m.get('tool_call_id'):m.get('content','') for m in timeline if m.get('role')=='tool'}
        def response(msgpair):
            return 'WORKBENCH_'+phase,tag,*msgpair
        def ident(s):return f'wb_{tag}_{phase}_{s}'
        if phase=='review':
            reads=[(ident('read'+str(n)),'read',{'path':path}) for n,path in enumerate(PATHS)]
            if not all(t[0] in answers for t in reads):return response(calls(reads))
            read_ok=all(json.loads(answers[t[0]]).get('ok') for t in reads)
            if not read_ok:return response(text('读取测试工作区失败。'))
            if ident('write0') not in answers:
                gate=Path(directory)/('wb-'+tag+'.ready'); gate.touch()
                deadline=time.monotonic()+12
                release=Path(directory)/('wb-'+tag+'.continue')
                while not release.exists() and time.monotonic()<deadline:time.sleep(.06)
        writes=[(ident('write'+str(n)),'write',{'path':path,'content':workspace(n,phase=='review')}) for n,path in enumerate(PATHS)]
        if not all(t[0] in answers for t in writes):return response(calls(writes))
        if not all(json.loads(answers[t[0]]).get('ok') for t in writes):return response(text('暂存操作失败，请查看工具回执。'))
        reviews=[m.get('content','') for m in timeline if m.get('role')=='user' and str(m.get('content','')).startswith('Player review')]
        if reviews:
            if phase=='review':
                last=reviews[-1]
                # Write only this fixture's two decision rows (no credentials or unrelated conversation).
                rows=[line for line in last.splitlines() if line.startswith('- ')]
                (Path(directory)/('wb-'+tag+'-review.json')).write_text(json.dumps(rows,ensure_ascii=False)+'\n')
                return response(text('审阅已完成，屋顶和灯带的处理结果已收到。'))
            return response(text('瞭望台和北侧灯带都已建好，可以继续修改。'))
        return response(text('瞭望台和北侧灯带的修改已暂存，请逐项审阅。'))
    return None
