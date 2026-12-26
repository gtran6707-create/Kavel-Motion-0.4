import os, zlib, struct, random, math, operator
W,H=1280,720
os.makedirs("app/src/main/assets/land",exist_ok=True)
def chunk(t,d): return struct.pack(">I",len(d))+t+d+struct.pack(">I",zlib.crc32(t+d))
table=bytes(i&15 for i in range(256))
for n in range(10):
    r=random.Random(n)
    sky=[r.randint(60,200),r.randint(90,180),r.randint(130,220)]
    ridges=[[int(H*(.45+.17*k)+60*math.sin(x/(90+30*k)+n+k)+20*math.sin(x/23+n)) for x in range(W)] for k in range(3)]
    cols=[bytes((70,100,120)),bytes((40,80,70)),bytes((20,50,35))]
    raw=bytearray()
    for y in range(H):
        s=bytes(min(235,c+y//6) for c in sky)
        row=b"".join(cols[2] if y>ridges[2][x] else cols[1] if y>ridges[1][x] else cols[0] if y>ridges[0][x] else s for x in range(W))
        raw+=b"\0"+bytes(map(operator.add,row,r.randbytes(W*3).translate(table)))
    png=b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",W,H,8,2,0,0,0))+chunk(b"IDAT",zlib.compress(bytes(raw),6))+chunk(b"IEND",b"")
    open(f"app/src/main/assets/land/{n}.png","wb").write(png)
