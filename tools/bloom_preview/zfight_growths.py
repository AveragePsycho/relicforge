"""Lists faces of one Bloomed kind's growth parts that lie in one plane and overlap (they flicker). Run from the mod root:
python3 tools/bloom_preview/zfight_growths.py dweller3_ashen ... (rotated growths are checked by their bounds: a few false hits)."""
import json,glob,sys,math,itertools
import numpy as np
sys.path.insert(0,'tools')
import gen_infected as GI
D='src/main/resources/data/relicforge/relicforge/facsimile/growth/'
def M(b):
    m=GI.T(*b['pivot'])
    r=b.get('rot',[0,0,0])
    return m@GI.Rz(r[2])@GI.Ry(r[1])@GI.Rx(r[0])
def faces(pid):
    p=json.load(open(D+pid+'.json'))
    out=[]
    for b in p['bones']:
        m=M(b)
        for c in b['cubes']:
            pts=[m@np.array([c['from'][0] if k&1==0 else c['to'][0],c['from'][1] if k&2==0 else c['to'][1],c['from'][2] if k&4==0 else c['to'][2],1]) for k in range(8)]
            P=np.array(pts)[:,:3]; lo=P.min(0); hi=P.max(0)
            for ax in range(3):
                for s,v in ((-1,lo[ax]),(1,hi[ax])):
                    out.append((ax,s,round(v,3),lo,hi))
    return out
def check(key):
    import re
    ids=sorted(set(f[len(D):-5] for f in glob.glob(D+f'inf_{key}_*.json')))
    F={i:faces(i) for i in ids}
    hits=[]
    for a,b in itertools.combinations(ids,2):
        if a.split('_')[-1][0]!=b.split('_')[-1][0] or 'mould' in a or 'mould' in b: continue
        for f in F[a]:
            for g in F[b]:
                if f[0]==g[0] and f[1]==g[1] and abs(f[2]-g[2])<1e-3:
                    ax=f[0]; o=[k for k in range(3) if k!=ax]
                    if all(min(f[4][k],g[4][k])-max(f[3][k],g[3][k])>0.01 for k in o):
                        hits.append((a,b,ax,f[2])); break
            else: continue
    return hits
for key in sys.argv[1:]:
    h=check(key); print(key,len(h)); [print(' ',x) for x in h[:12]]
