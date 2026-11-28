"""Bounded geometry generated through the product's normal workspace tools in a private test world."""
import json
import re

PROMPT = re.compile(r'^P2S-PERF-(ANCHOR|FILL|ERASE|REFILL)-([a-f0-9]{8})$')


def perf_reply(body):
    messages = body['messages']
    for pos in range(len(messages)-1, -1, -1):
        if messages[pos].get('role') == 'user':
            matched = PROMPT.fullmatch(str(messages[pos].get('content','')))
            if matched:
                break
            # Apply receipts are later synthetic user messages; a distinct test must not be hijacked.
            if str(messages[pos].get('content','')).startswith(('P2S-', 'P2S_')):
                return None
    else:
        return None
    case, tag = matched.groups()
    path = f"workspace/perf-{'anchor' if case=='ANCHOR' else 'mass'}-{tag}.toml"
    point_a = [24,0,17] if case=='ANCHOR' else [0,0,0]
    point_b = [20,15,15] if case in ('FILL','REFILL') else point_a
    doc = (f'format_version = 1\n[workspace]\nname = "Frame test"\ntype = "manual"\n'
           f'[[part]]\nname = "frame-fixture"\npriority = 0\n[[part.action]]\ntype = "box"\n'
           f'block = "minecraft:polished_andesite"\nfrom = {point_a}\nto = {point_b}\nmode = "solid"\n')
    history = messages[pos+1:]
    results = {m.get('tool_call_id'):m.get('content','') for m in history if m.get('role')=='tool'}
    prefix = f'pf_{case}_{tag}'
    if case in ('ERASE','REFILL') and prefix+'_read' not in results:
        tool, args = 'read', {'path':path}
    elif prefix+'_write' not in results:
        tool, args = 'write', {'path':path, 'content':doc}
    else:
        return case, tag, {'role':'assistant','content':'ACK PERF '+case+' '+tag}, 'stop'
    return case,tag,{'role':'assistant','content':None,'tool_calls':[{'id':prefix+'_'+tool,'type':'function',
               'function':{'name':tool,'arguments':json.dumps(args)}}]},'tool_calls'
