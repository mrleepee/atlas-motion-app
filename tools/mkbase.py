# Builds app/src/main/res/raw/basemap.bin from Natural Earth 1:10m GeoJSON (public domain).
# Usage: python3 tools/mkbase.py <folder with ne_10m_*.geojson> app/src/main/res/raw/basemap.bin 0.002
import json,sys,struct,gzip,io
src=sys.argv[1]; out=sys.argv[2]; TOL=float(sys.argv[3]) if len(sys.argv)>3 else 0.002
Q=1e4
def dp(pts,tol):
    if len(pts)<3: return pts
    keep=[False]*len(pts); keep[0]=keep[-1]=True; st=[(0,len(pts)-1)]
    while st:
        a,b=st.pop(); ax,ay=pts[a]; bx,by=pts[b]; dx,dy=bx-ax,by-ay; L=(dx*dx+dy*dy)**.5
        best=-1;bi=-1
        for i in range(a+1,b):
            px,py=pts[i]
            d=abs(dy*(px-ax)-dx*(py-ay))/L if L>0 else ((px-ax)**2+(py-ay)**2)**.5
            if d>best: best,bi=d,i
        if best>tol: keep[bi]=True; st+= [(a,bi),(bi,b)]
    return [p for p,k in zip(pts,keep) if k]
def lines(geom):
    t=geom['type'];c=geom['coordinates']
    if t=='LineString': return [c]
    if t=='MultiLineString': return c
    if t=='Polygon': return c
    if t=='MultiPolygon': return [r for p in c for r in p]
    return []
def uv(b,v):
    while True:
        x=v&0x7f; v>>=7
        if v: b.append(x|0x80)
        else: b.append(x); return
def zz(v): return (v<<1)^(v>>63)
layers=[]  # (cls, file, filter, tol)
def roadcls(p):
    t=(p.get('type') or ''); sr=p.get('scalerank',10)
    return 5 if ('Major' in t or (p.get('expressway')==1)) else 6
spec=[(0,'ne_10m_coastline',None),(1,'ne_10m_admin_0_boundary_lines_land',None),(2,'ne_10m_admin_1_states_provinces_lines',None),
      (3,'ne_10m_lakes',None),(4,'ne_10m_rivers_lake_centerlines',None),('road','ne_10m_roads',None)]
groups={}
stats={}
for cls,f,_ in spec:
    d=json.load(open(f'{src}/{f}.geojson'))
    for ft in d['features']:
        g=ft.get('geometry');
        if not g: continue
        c=roadcls(ft['properties']) if cls=='road' else cls
        if c==6 and (ft['properties'].get('type') or '')=='Ferry Route': continue
        for ln in lines(g):
            pts=[(round(x*Q),round(y*Q)) for x,y,*_ in ln]
            pts=dp(pts,TOL*Q)
            # drop consecutive duplicates
            q=[pts[0]]+[p for i,p in enumerate(pts[1:],1) if p!=pts[i-1]]
            if len(q)>=2: groups.setdefault(c,[]).append(q)
b=bytearray(b'ATBM'); b.append(1)
uv(b,len(groups))
for c in sorted(groups):
    ls=groups[c]; b.append(c); uv(b,len(ls)); n=0
    for q in ls:
        uv(b,len(q)); px=py=0
        for x,y in q: uv(b,zz(y-py)); uv(b,zz(x-px)); px,py=x,y
        n+=len(q)
    stats[c]=(len(ls),n)
d=json.load(open(f'{src}/ne_10m_populated_places_simple.geojson'))
pl=[]
for ft in d['features']:
    p=ft['properties']; x,y=ft['geometry']['coordinates'][:2]
    name=p.get('name') or p.get('nameascii') or ''
    if not name: continue
    pl.append((int(p.get('scalerank',10)),name,round(y*Q),round(x*Q)))
pl.sort()
uv(b,len(pl))
for r,n,y,x in pl:
    nb=n.encode(); b.append(min(r,255)); uv(b,len(nb)); b+=nb; uv(b,zz(y)); uv(b,zz(x))
raw=bytes(b); gz=gzip.compress(raw,9,mtime=0)
open(out,'wb').write(gz)
print(stats,len(pl),'raw',len(raw),'gz',len(gz))
