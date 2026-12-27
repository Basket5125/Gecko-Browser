"""x86 only: read the stack guard from gs:0 (thread self pointer, constant) instead of gs:0x14.
Android 4.1 uses the slot at gs:0x14 for an ordinary pthread key, so its value changes."""
import re,sys,struct
P=re.compile(rb'\x65(?:\xa1|[\x03\x2b\x33\x39\x3b\x8b][\x05\x0d\x15\x1d\x25\x2d\x35\x3d])\x14\x00\x00\x00',re.S)
for f in sys.argv[1:]:
    b=bytearray(open(f,'rb').read()); n=0
    phoff,=struct.unpack_from('<I',b,28); es,cnt=struct.unpack_from('<HH',b,42)
    for i in range(cnt):
        t,off,_,_,fs,_,fl,_=struct.unpack_from('<8I',b,phoff+i*es)
        if t==1 and fl&1:
            for m in P.finditer(bytes(b[off:off+fs])): b[off+m.end()-4]=0; n+=1
    open(f,'wb').write(b); print(f,n)
