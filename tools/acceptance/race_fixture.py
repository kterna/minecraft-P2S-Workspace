"""Local scripted provider gate for P2S owned-path cancellation. No game internals are altered."""
import json
from pathlib import Path
import re
import threading
import time

from advanced_fixture import call, results, text
from fixture_provider import file_args

MARKER = re.compile(r'^P2S-RACE-(CANCEL|CONTROL|CHILD_CANCEL|CHILD_CONTROL|PROBE)-([a-z0-9]{6,24})$')
_LOCK = threading.Lock()
_RUNS = {}


class Gates:
    def __init__(self):
        self.child_ready = threading.Event()
        self.cancel_received = threading.Event()
        self.write_offered = threading.Event()


def owned(tag, cancel):
    return f"workspace/race-{'cancel' if cancel else 'control'}-{tag}.toml"


def write_args(tag, cancel):
    args = file_args('BUILD', tag, 0)
    args['path'] = owned(tag, cancel)
    return args


def trace(directory, tag, event, **fields):
    with _LOCK:
        row = {'event': event, 'monotonic_ns': time.monotonic_ns(), 'time_ns': time.time_ns(), **fields}
        with (Path(directory) / f'race-{tag}.jsonl').open('a') as out:
            out.write(json.dumps(row, ensure_ascii=False) + '\n')


def dispatch(body, history, case, tag, directory):
    with _LOCK:
        gates = _RUNS.setdefault(tag, Gates())
    cancel = case in ('CHILD_CANCEL', 'CANCEL', 'PROBE')
    target = owned(tag, cancel)
    answers = results(history)
    ids = {s: 'race_' + tag + '_' + s for s in ('spawn','ls','write','cancel','status','state')}

    if case.startswith('CHILD_'):
        tools = {t.get('function', {}).get('name') for t in body.get('tools', [])}
        if not {'ls','write'}.issubset(tools):
            return text('FAIL CHILD writable profile tools missing')
        if ids['ls'] not in answers:
            return call(ids['ls'], 'ls', {'path': 'workspace'})
        if not answers[ids['ls']].get('ok'):
            return text('FAIL CHILD ls')
        if ids['write'] in answers:
            receipt = answers[ids['write']]
            trace(directory, tag, 'child_write_tool_result', ok=receipt.get('ok'), path=target)
            return text(('CONTROL STAGED ' if receipt.get('ok') else 'FAIL CHILD write ') + tag)
        trace(directory, tag, 'child_real_ls_receipt_and_write_ready', path=target, writable=True,
              ls_ok=True, entry_count=len(answers[ids['ls']].get('entries', [])))
        gates.child_ready.set()
        if cancel and not gates.cancel_received.wait(20):
            return text('FAIL CHILD parent did not cancel before write')
        trace(directory, tag, 'fixture_offers_write_response', path=target,
              after_cancel=gates.cancel_received.is_set())
        gates.write_offered.set()
        return call(ids['write'], 'write', write_args(tag, cancel))

    if case == 'PROBE':
        if ids['state'] not in answers:
            return call(ids['state'], 'project_info', {})
        info = answers[ids['state']]
        paths = [f.get('path') for f in info.get('workspace_files', [])]
        pending = info.get('staged_files', [])
        trace(directory, tag, 'server_project_info', ok=info.get('ok'), paths=paths, pending=pending)
        if not info.get('ok') or not isinstance(info.get('workspace_files'), list) or not isinstance(info.get('staged_files'), list) or target in paths or target in pending:
            return text('FAIL PROBE server reports cancelled path ' + tag)
        return text('ACK PROBE ' + tag)

    if ids['spawn'] not in answers:
        mode = 'CANCEL' if cancel else 'CONTROL'
        return call(ids['spawn'], 'task', {'task':f'P2S-RACE-CHILD_{mode}-{tag}',
                    'profile_id':'patch-planner', 'owned_paths':[target], 'skill_ids':[]})
    created = answers[ids['spawn']]
    task_id = created.get('subagent_id')
    if (not task_id or not created.get('ok') or created.get('owned_paths') != [target]
            or created.get('profile_id') != 'patch-planner' or 'write' not in created.get('effective_tools', [])):
        trace(directory, tag, 'invalid_creation_receipt', id=task_id, owned=created.get('owned_paths'))
        return text('FAIL PARENT task ownership or permissions ' + tag)
    if cancel and ids['cancel'] not in answers:
        if not gates.child_ready.wait(20):
            return text('FAIL PARENT no live child read receipt')
        trace(directory, tag, 'parent_requests_cancellation', id=task_id, owned=created['owned_paths'])
        return call(ids['cancel'], 'task_cancel', {'id':task_id})
    if cancel:
        receipt=answers[ids['cancel']]
        if not receipt.get('ok') or receipt.get('id') != task_id or receipt.get('status') != 'deleted' or receipt.get('already_deleted') is not False:
            return text('FAIL PARENT cancel receipt ' + tag)
        if not gates.cancel_received.is_set():
            trace(directory, tag, 'parent_cancel_receipt', id=task_id,status=receipt['status'],
                  already_deleted=receipt['already_deleted'])
            gates.cancel_received.set()
        if not gates.write_offered.wait(10):
            return text('FAIL PARENT fixture did not release write response')
    if ids['status'] not in answers:
        return call(ids['status'], 'task_status', {'id':task_id, 'wait':not cancel, 'timeout_ms':12000})
    final=answers[ids['status']]
    trace(directory,tag,'parent_status_receipt',id=final.get('id'),status=final.get('status'),
          owned=final.get('owned_paths'),ok=final.get('ok'))
    if final.get('id')!=task_id or not final.get('ok') or final.get('status')!=('deleted' if cancel else 'completed'):
        return text('FAIL PARENT terminal state ' + tag)
    return text(('ACK CANCEL ' if cancel else 'ACK CONTROL ') + tag)


def race_reply(body, directory):
    messages = body.get('messages', [])
    for i in range(len(messages)-1, -1, -1):
        m = messages[i]
        if m.get('role') != 'user':
            continue
        content = str(m.get('content', '')).strip()
        if content.startswith(('P2S-ADV-', 'P2S-ACCEPT-', 'P2S-PREVIEW-', 'P2S-PERF-')):
            return None
        marker = MARKER.fullmatch(content)
        if marker:
            case,tag = marker.groups()
            msg, finish = dispatch(body, messages[i+1:], case,tag,directory)
            return 'RACE_' + case, tag, msg, finish
    return None
