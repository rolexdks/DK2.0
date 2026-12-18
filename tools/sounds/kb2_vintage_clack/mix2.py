import sys
from lib import *
import clack2
R=48000
MAP={'typewriter_key':('key',11),'typewriter_key_2':('key',22),'typewriter_key_3':('key',33),'typewriter_key_4':('key',44),
 'typewriter_space':('space',5),'typewriter_backspace':('backspace',6),'typewriter_backspace_repeat':('backspace_repeat',7),
 'typewriter_shift':('shift',8),'typewriter_enter':('enter',9),'typewriter_release':('release',10)}
def e30(x): n=int(0.03*R); return np.sqrt((x[:n]**2).mean())
def mixone(orig,style,kind,seed,bal_db):
    g=10**(bal_db/20)*(0.6 if kind=='release' else 1)
    best=None
    for s2 in range(6):
        for sg in (1,-1):
            c=sg*clack2.make(style,kind,len(orig),seed*10+s2); c=c*g*e30(orig)/e30(c)
            m=orig+c; pk=np.abs(m).max()
            if pk>0.92: m=m*0.92/pk
            h=hishare(m)
            if best is None or h<best[0]: best=(h,c,m)
    return best[1],best[2]
if __name__=='__main__':
    style=sys.argv[1]; out=sys.argv[2]; bal=float(sys.argv[3]); os.makedirs(out,exist_ok=True)
    for n,(k,s) in MAP.items():
        r,x=rd(f'orig/{n}.wav'); c,m=mixone(x,style,k,s,bal)
        wr(f'{out}/{n}.wav',m); wr(f'{out}/clack_{n}.wav',c)
        st=stats(m); print(style,n,'hi',round(st['hi'],3),'on',st['onset_ms'],'pk',st['peak'],'rms',st['rms'])
