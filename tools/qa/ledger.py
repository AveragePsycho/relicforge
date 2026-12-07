#!/usr/bin/env python3
"""The visual verdict ledger (qa/verdicts.jsonl): one JSON object per line, append-only.

    python3 tools/qa/ledger.py check                  # every line well formed; exit 1 if not
    python3 tools/qa/ledger.py show ASSET             # every verdict on one asset, oldest first
    python3 tools/qa/ledger.py stats                  # counts by source and verdict
    python3 tools/qa/ledger.py add ASSET VERDICT "reason" --by NAME [--ref minecraft:block/x] [--source S] [--kind K]

Fields: asset (relicforge:block/x, relicforge:item/x, screen:<class>, style:<name>), kind, verdict (keep, fix, look,
reject, agree, disagree), reason, decided_by, date, and optionally family, reference, source, commit, outcome, judge
(the model's own call when a person agrees or disagrees with it). Later lines win over earlier ones for the same asset.
"""
import collections, datetime, json, subprocess, sys
from pathlib import Path

LEDGER = Path(__file__).resolve().parents[2] / 'qa' / 'verdicts.jsonl'
VERDICTS = {'keep', 'fix', 'look', 'reject', 'agree', 'disagree'}
NEEDED = ('asset', 'kind', 'verdict', 'reason', 'decided_by', 'date')


def rows():
    for n, line in enumerate(LEDGER.read_text().splitlines(), 1):
        if line.strip():
            yield n, json.loads(line)


def check():
    bad = []
    for n, r in rows():
        missing = [k for k in NEEDED if not r.get(k)]
        if missing:
            bad.append(f'line {n}: missing {", ".join(missing)}')
        if r.get('verdict') not in VERDICTS:
            bad.append(f'line {n}: verdict {r.get("verdict")!r} not one of {sorted(VERDICTS)}')
    print('\n'.join(bad) or f'{sum(1 for _ in rows())} verdicts, all well formed')
    return 1 if bad else 0


def main(a):
    if not a or a[0] == 'check':
        return check()
    if a[0] == 'show':
        for _, r in rows():
            if r['asset'] == a[1]:
                print(json.dumps(r))
        return 0
    if a[0] == 'stats':
        c = collections.Counter((r.get('source', '-'), r['verdict']) for _, r in rows())
        for k in sorted(c):
            print(f'{k[0]:24} {k[1]:9} {c[k]}')
        return 0
    if a[0] == 'add':
        asset, verdict, reason = a[1:4]
        opts = dict(zip(a[4::2], a[5::2]))
        if verdict not in VERDICTS or '--by' not in opts:
            print(__doc__)
            return 2
        try:
            commit = subprocess.check_output(['git', 'rev-parse', '--short=9', 'HEAD'], text=True).strip()
        except Exception:
            commit = None
        r = {'asset': asset, 'kind': opts.get('--kind', asset.split(':')[1].split('/')[0] if ':' in asset else 'asset'),
             'verdict': verdict, 'reason': reason, 'reference': opts.get('--ref'), 'source': opts.get('--source', 'manual'),
             'decided_by': opts['--by'], 'date': datetime.date.today().isoformat(), 'commit': commit}
        with LEDGER.open('a') as f:
            f.write(json.dumps({k: v for k, v in r.items() if v}) + '\n')
        return 0
    print(__doc__)
    return 2


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
