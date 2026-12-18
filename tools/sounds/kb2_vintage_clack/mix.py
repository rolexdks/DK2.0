import sys, shutil
from clack import *
MAP={'typewriter_key':('key',11),'typewriter_key_2':('key',22),'typewriter_key_3':('key',33),'typewriter_key_4':('key',44),
 'typewriter_space':('space',5),'typewriter_backspace':('backspace',6),'typewriter_backspace_repeat':('backspace_repeat',7),
 'typewriter_shift':('shift',8),'typewriter_enter':('enter',9),'typewriter_release':('release',10)}
from clack import band
def early(x): n=int(0.015*R); return np.sqrt((band(x,1000,4500)[:n]**2).mean())
def mixone(orig,kind,seed,bal):
    if kind=='release': bal*=0.6
    best=None
    for s2 in range(6):                       # कुछ रूप आज़माओ - जिसमें चुभन (5 kHz+) सबसे कम
        for sg in (1,-1):
            c=sg*make(kind,len(orig),seed*10+s2); c=c*bal*early(orig)/early(c)
            m=orig+c; pk=np.abs(m).max()
            if pk>0.92: m=m*0.92/pk
            h=hishare(m)
            if best is None or h<best[0]: best=(h,c,m)
    return best[1],best[2]
if __name__=='__main__':
    src=sys.argv[1]; out=sys.argv[2]; bal=float(sys.argv[3]); os.makedirs(out,exist_ok=True)
    for n,(k,s) in MAP.items():
        r,x=rd(f'{src}/{n}.wav'); c,m=mixone(x,k,s,bal)
        wr(f'{out}/{n}.wav',m); wr(f'{out}/clack_{n}.wav',c)
        print(n, 'orig',stats(x)['hi'],'mix',stats(m))
