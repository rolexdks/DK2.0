import numpy as np
from lib import *
R=48000
def env(n,tau_ms,att_ms=0.15):
    t=np.arange(n)/R; a=np.minimum(1,t/(att_ms/1000+1e-9)); return a*np.exp(-t/(tau_ms/1000))
def lp(x,fc):
    a=np.exp(-2*np.pi*fc/R); y=np.zeros_like(x); s=0.0
    for i,v in enumerate(x): s=(1-a)*v+a*s; y[i]=s
    return y
def hp(x,fc): return x-lp(x,fc)
def band(x,lo,hi): return lp(hp(x,lo),hi)
def click(n,rng,lo=1400,hi=4200,tau=2.5,modes=(1180,1870,2650,3420),mtau=(14,10,8,6),mg=(1,.7,.5,.3),thud=220,thud_tau=12,thud_g=.9,detune=1.0):
    """एक धातु की 'खट': noise की चोट + typebar के धातु सुर + platen की 'थक'"""
    t=np.arange(n)/R
    nz=band(rng.standard_normal(n),lo,min(hi,3400))*env(n,tau,0.08)
    ms=sum(g*np.sin(2*np.pi*f*detune*t+rng.uniform(0,6.28))*env(n,tt,0.1) for f,tt,g in zip(modes,mtau,mg))
    th=0.18*thud_g*np.sin(2*np.pi*thud*t)*env(n,thud_tau,0.2)
    y=1.0*nz/ (np.abs(nz).max()+1e-9)+0.55*ms/(np.abs(ms).max()+1e-9)+th
    return y
def place(buf,x,at_ms,g=1.0):
    i=int(at_ms*R/1000); m=min(len(x),len(buf)-i)
    if m>0: buf[i:i+m]+=g*x[:m]
KINDS={
 # नाम: (typebar की खट?, escapement टिक का समय, थक का सुर, धातु सुर गुणक, खास)
 'key':dict(strike=True,esc=32,thud=230,mul=1.0),
 'space':dict(strike=False,esc=0,thud=170,mul=0.85,esc2=34),
 'backspace':dict(strike=False,esc=0,thud=190,mul=0.9,esc2=46),
 'backspace_repeat':dict(strike=False,esc=0,thud=200,mul=0.95),
 'shift':dict(strike=False,esc=0,thud=140,mul=0.75,shift=True),
 'enter':dict(strike=False,esc=0,thud=150,mul=0.8,ratchet=True),
 'release':dict(strike=False,esc=0,thud=260,mul=1.1,tiny=True),
}
def make(kind,n,seed):
    rng=np.random.default_rng(seed); k=KINDS[kind]; b=np.zeros(n); d=k['mul']*rng.uniform(0.97,1.03)
    md=tuple(f*d for f in (1180,1870,2650,3420))
    if k.get('tiny'):
        place(b,click(n,rng,1200,3600,1.2,md,(6,5,4,3),(1,.6,.4,.2),k['thud'],5,.5),0,0.6)
    elif k.get('shift'):
        place(b,click(n,rng,900,3000,3,md,(16,12,9,7),(1,.6,.4,.2),k['thud'],22,1.3),0)
        place(b,click(n,rng,1000,3200,2,md,(8,6,5,4),(1,.5,.3,.2),180,10,.6),58,0.55)
    elif k.get('ratchet'):
        place(b,click(n,rng,1000,3400,2.5,md,(14,10,8,6),(1,.7,.5,.3),k['thud'],18,1.1),0)
        for j,tms in enumerate(np.cumsum(rng.uniform(13,17,7))+8):   # carriage लौटते समय की किर्र-किर्र
            place(b,click(n,rng,1600,4200,1.0,md,(4,3,3,2),(1,.6,.4,.2),300,3,.25),tms,0.75*(1-j/10))
        place(b,click(n,rng,900,3000,3,md,(12,9,7,5),(1,.6,.4,.2),130,20,1.2),135,0.8)  # आख़िरी 'धप'
    else:
        if k['strike']:
            place(b,click(n,rng,1400,4200,2.5,md,(14,10,8,6),(1,.7,.5,.3),k['thud'],12,.9),0)
        else:
            place(b,click(n,rng,1000,3400,2.8,md,(12,9,7,5),(1,.6,.4,.25),k['thud'],16,1.1),0)
        e=k.get('esc') or k.get('esc2')
        if e:  # escapement: carriage एक खाना आगे - छोटी 'टिक'
            place(b,click(n,rng,1700,4400,1.0,md,(5,4,3,3),(1,.6,.4,.2),320,4,.3),e*rng.uniform(.92,1.08),0.85)
    # सिर पर ही चोट (0 ms) और अंत में हल्का fade
    f=int(0.012*R); b[-f:]*=np.linspace(1,0,f)
    return b/ (np.abs(b).max()+1e-9)
