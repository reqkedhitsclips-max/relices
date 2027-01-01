import json, os, random, zipfile, io
from PIL import Image, ImageDraw
def C(x0,y0,x1,y1,c,d=2): return (x0,y0,8-d/2,x1,y1,8+d/2,c)
def S(pairs,c,d=1): return [C(8-w/2,y0,8+w/2,y1,c,d) for y0,y1,w in pairs]
# palette per weapon: 0 grip, 1 metal, 2 edge, 3 glow
W={
'emberbrand':(['3b1d12','5a2a1a','ff7a18','ffd23f'],
  [C(7,-2,9,5,0),C(6,-4,10,-2,3),C(3,5,13,7,1,3),C(2,6,4,10,2),C(12,6,14,10,2)]+S([(7,19,4),(19,22,3),(22,24,1)],1)
  +[C(5,y,6,y+3,2,1) for y in (8,13)]+[C(10,y,11,y+3,2,1) for y in (10,15)]+[C(7.5,8,8.5,20,3,1.4)]),
'rimereaper':(['24344f','6fb7e6','d8f6ff','38e1ff'],
  [C(7,-6,9,22,0),C(6.5,0,9.5,2,1,3),C(6,19,10,23,1,3),C(0,20,6,23,1,1),C(-5,18,0,22,1,1),C(-8,14,-5,19,2,1),
   C(-9,11,-7,14,2,1),C(-4,17,5,19,2,.8),C(10,20,13,22,2,1),C(7,23,9,26,3),C(7.25,26,8.75,28,3,1.5)]),
'stormpiercer':(['2b2b33','b8860b','ffe55c','8fdcff'],
  [C(7.25,-8,8.75,17,0,1.5),C(6.5,-10,9.5,-8,1,3),C(6,14,10,17,1,3),C(2,16,14,18,1,1.5),C(2,18,4,25,2,1),
   C(12,18,14,25,2,1),C(7,17,9,26,2,1.5),C(7.5,26,8.5,30,3,1),C(6.5,15,9.5,16,3,3.4),C(2.5,25,3.5,28,3,1),C(12.5,25,13.5,28,3,1)]),
'bloodthirst':(['1a0a0c','4a0e16','c1121f','ff4d5e'],
  [C(7,0,9,6,0),C(6.5,-2,9.5,0,3,3),C(4,6,12,7.5,1,3),C(3,4,4.5,7.5,1,1.5),C(11.5,7.5,13,10,1,1.5),
   C(6,7.5,10,12,2,1),C(7,12,11,16,2,1),C(8,16,11,18,2,1),C(9.5,18,10.5,20,3,1),C(5,9,6,11,3,1),C(7.5,8,8.5,14,3,1.4)]),
'voidcleaver':(['150c22','3a1d5c','9d4edd','f0abfc'],
  [C(7,-4,9,20,0),C(6,-6,10,-4,1,4),C(5,12,11,20,1,3),C(0,10,5,22,1,1.5),C(-2,9,0,23,2,1),C(11,14,14,18,1,1.5),
   C(14,15,17,17,2,1),C(6.5,14.5,9.5,17.5,3,3.6),C(1,15,4,17,3,2),C(7,20,9,23,2),C(7,3,9,4,2,2.6)]),
'earthsplitter':(['4a3222','6b6f6a','2e8b57','7dffa0'],
  [C(6.75,-4,9.25,15,0,2.5),C(6,-6,10,-4,2,4),C(6,1,10,2,1,4),C(1,14,15,23,1,8),C(-1,15,1,22,2,9),C(15,15,17,22,2,9),
   C(6,13,10,24,2,8.6),C(7,16.5,9,20.5,3,9.4),C(3,23,5,25,3,2),C(11,23,12.5,24.5,3,2)]),
}
def rgb(h): return tuple(int(h[i:i+2],16) for i in (0,2,4))
files={'pack.mcmeta':json.dumps({"pack":{"description":"Relics 3D weapons","pack_format":46,
  "supported_formats":[46,999],"min_format":46,"max_format":999}}).encode()}
preview=Image.new('RGB',(6*220,360),(30,30,36)); draw=ImageDraw.Draw(preview)
for n,(name,(pal,cubes)) in enumerate(W.items()):
    random.seed(name); tex=Image.new('RGBA',(16,16))
    for i,h in enumerate(pal):
        ox,oy=(i%2)*8,(i//2)*8
        for x in range(8):
            for y in range(8):
                k=random.uniform(.85,1.12)
                if x in(0,7) or y in(0,7): k*=.78
                if i==0 and (x+y)%4==0: k*=1.5   # wrapped grip
                if i==3 and abs(x-y)<2: k*=1.25  # shine
                tex.putpixel((ox+x,oy+y),tuple(min(255,int(v*k)) for v in rgb(h))+(255,))
    b=io.BytesIO(); tex.save(b,'PNG'); files[f'assets/relics/textures/item/{name}.png']=b.getvalue()
    els=[]
    for x0,y0,z0,x1,y1,z1,c in cubes:
        u,v=(c%2)*8,(c//2)*8
        els.append({"from":[x0,y0,z0],"to":[x1,y1,z1],"faces":{f:{"uv":[u,v,u+8,v+8],"texture":"#0"}
                    for f in ("north","south","east","west","up","down")}})
    lo=min(c[1] for c in cubes); hi=max(c[4] for c in cubes); mid=(lo+hi)/2
    gui=round(min(.85,20/(hi-lo)),3); off=round((8-mid)*gui*.707,2)
    def D(r,t,s): return {"rotation":r,"translation":t,"scale":[s,s,s]}
    disp={"thirdperson_righthand":D([0,-90,10],[0,5.5,.5],.85),"thirdperson_lefthand":D([0,90,-10],[0,5.5,.5],.85),
          "firstperson_righthand":D([0,-90,-20],[1.1,4.5,1.1],.6),"firstperson_lefthand":D([0,90,20],[1.1,4.5,1.1],.6),
          "gui":D([0,0,-45],[off,off,0],gui),"ground":D([0,0,0],[0,3,0],.5),"fixed":D([0,180,-45],[0,0,0],gui)}
    files[f'assets/relics/models/item/{name}.json']=json.dumps({"textures":{"0":f"relics:item/{name}",
        "particle":f"relics:item/{name}"},"elements":els,"display":disp}).encode()
    files[f'assets/relics/items/{name}.json']=json.dumps({"model":{"type":"minecraft:model","model":f"relics:item/{name}"}}).encode()
    for x0,y0,z0,x1,y1,z1,c in sorted(cubes,key=lambda e:e[5]):
        cx=n*220+110
        draw.rectangle([cx+(x0-8)*8,300-y0*8-(y1-y0)*8,cx+(x1-8)*8,300-y0*8],fill=rgb(pal[c]),outline=(0,0,0))
    draw.text((n*220+70,8),name,fill=(255,255,255))
    assert all(-16<=v<=32 for c in cubes for v in c[:6]), name
with zipfile.ZipFile('Relics-ResourcePack.zip','w',8) as z:
    for k,v in files.items(): z.writestr(k,v)
preview.save('Relics-preview.png')
