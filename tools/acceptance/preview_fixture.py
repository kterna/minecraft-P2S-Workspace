"""Small deterministic workspaces for real rendering tests. Coordinates are relative to the chosen project."""
import json
import re

MARKER = re.compile(r'^P2S-PREVIEW-(SEED|DELTA|FRESH|REJECT|MODELS)-([a-z0-9]+)$')
# Keep the central barrier away from the bounding box silhouette; a solid stone tests depth occlusion separately.
CUBES = {'a': [(0,'barrier'), (2,'barrier'), (4,'stone'), (6,'barrier')],
         'b': [(8,'barrier'), (10,'barrier'), (12,'stone'), (14,'barrier')],
         'c': [(16,'gold_block')], 'd': [(18,'gold_block')], 'e': [(20,'diamond_block')],
         'm': [(3,'gold_block')], 'n': [(9,'gold_block')]}


def path(tag, part):
    return f'workspace/preview-{tag}-{part}.toml'


def document(part, empty=False):
    out = ['format_version = 1','[workspace]',f'name = "visual-probe-{part}"','type = "manual"']
    if not empty:
        out += ['[[part]]',f'name = "blocks-{part}"','priority = 0']
        for x, material in CUBES[part]:
            out += ['[[part.action]]','type = "box"',f'block = "minecraft:{material}"',
                    f'from = [{x}, 0, 0]', f'to = [{x}, 0, 0]', 'mode = "solid"']
    return '\n'.join(out)+'\n'


def preview_reply(body):
    messages = body['messages']
    selected = None
    for i, msg in enumerate(messages):
        if msg.get('role') != 'user':
            continue
        content = str(msg.get('content',''))
        if m := MARKER.fullmatch(content.strip()):
            selected = (m[1],m[2],i)
        elif content.startswith(('P2S-','P2S ')):
            selected = None
    if selected is None:
        return None
    case, tag, since = selected
    existing = {m.get('tool_call_id') for m in messages[since + 1:] if m.get('role')=='tool'}
    def stage(name, parts):
        result = []
        for part in parts:
            identifier = f'pv_{case}_{tag}_{name}_{part}'
            if identifier in existing:
                continue
            args={'path':path(tag,part)}
            if name=='write':
                args['content']=document(part, case=='DELTA' and part in ('a','b'))
            result.append({'id':identifier,'type':'function','function':{'name':name,'arguments':json.dumps(args)}})
        return result
    if case=='DELTA':
        calls=stage('read','ab') or stage('write','abc')
    else:
        calls=stage('write',{'SEED':'ab','FRESH':'d','REJECT':'e','MODELS':'mn'}[case])
    if calls:
        return 'PREVIEW-'+case,tag,{'role':'assistant','content':None,'tool_calls':calls},'tool_calls'
    return 'PREVIEW-'+case,tag,{'role':'assistant','content':f'PREVIEW {case} {tag} done'},'stop'
