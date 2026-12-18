"""18 दिसंबर 2026: नई परतें - A लोहे की हल्की टन, B नरम ठक-ठक, C विंटेज ऑफ़िस (दोनों का मेल). कोई तेज़ / चुभने वाली चोट नहीं."""
import numpy as np
from clack import lp, hp, band
R=48000
def env(n,tau_ms,att_ms=0.6):
    t=np.arange(n)/R; a=np.minimum(1,t/(att_ms/1000)); a=a*a*(3-2*a)   # नरम शुरुआत (smoothstep)
    return a*np.exp(-t/(tau_ms/1000))
def thock(n,rng,fc=2000,tau=6,body=(420,780),btau=14,att=0.5):
    """नरम 'ठक': धीमा-किनारा noise + लकड़ी/रबर जैसा भारी हिस्सा"""
    t=np.arange(n)/R
    nz=lp(lp(rng.standard_normal(n),fc),fc*1.3)*env(n,tau,att)
    b=sum(g*np.sin(2*np.pi*f*t+rng.uniform(0,6.28))*env(n,btau*(1-.25*i),att) for i,(f,g) in enumerate(zip(body,(1,.55))))
    return nz/(np.abs(nz).max()+1e-9)+0.8*b/(np.abs(b).max()+1e-9)
def ting(n,rng,f0=1650,tau=55,att=0.9):
    """लोहे की पट्टी की हल्की 'टन' (मुड़ी पट्टी के सुर 1 : 2.76 : 5.4 जैसे, 4.6 kHz से ऊपर कुछ नहीं)"""
    t=np.arange(n)/R; y=np.zeros(n)
    for r,g,tt in ((1,1,tau),(2.756,.32,tau*.55),(1.5,.18,tau*.7)):
        f=f0*r
        if f<4600: y+=g*np.sin(2*np.pi*f*t+rng.uniform(0,6.28))*env(n,tt,att)
    # हल्का "beat" (दो पास-पास सुर) = ज़िंदा धातु, सपाट नहीं
    y+=0.25*np.sin(2*np.pi*(f0*1.004)*t)*env(n,tau*.9,att)
    return y/(np.abs(y).max()+1e-9)
def tick(n,rng,fc=2600):
    return lp(hp(rng.standard_normal(n),900),fc)*env(n,1.6,0.3)
def place(buf,x,at_ms,g=1.0):
    i=int(at_ms*R/1000); m=min(len(x),len(buf)-i)
    if m>0: buf[i:i+m]+=g*x[:m]
# हर बटन का सुर (Space / Enter भारी = नीचा)
PITCH={'key':1.0,'space':0.78,'backspace':0.86,'backspace_repeat':0.9,'shift':0.72,'enter':0.7,'release':1.2}
def make(style,kind,n,seed):
    rng=np.random.default_rng(seed); p=PITCH[kind]*rng.uniform(0.97,1.03); b=np.zeros(n)
    tiny=kind=='release'
    if style=='A':      # लोहे की हल्की टन: ठक + साफ़ पर धीमी टन
        place(b,thock(n,rng,1900*p,5,(430*p,800*p),12),0,0.55 if not tiny else 0.3)
        place(b,ting(n,rng,1650*p,45 if not tiny else 22),0.4,0.42 if not tiny else 0.2)
    elif style=='B':    # नरम ठक-ठक: भारी, गर्म, बिना टन
        place(b,thock(n,rng,1500*p,7,(330*p,610*p),18,0.7),0,1.0 if not tiny else 0.45)
        if kind in ('key','space'): place(b,thock(n,rng,1300*p,4,(300*p,520*p),8,0.8),34*rng.uniform(.92,1.08),0.28)
    else:               # C विंटेज ऑफ़िस: ठक + escapement टिक + बहुत हल्की टन
        place(b,thock(n,rng,2100*p,5,(470*p,860*p),12),0,0.9 if not tiny else 0.4)
        if kind in ('key','space','backspace','backspace_repeat'): place(b,tick(n,rng),30*rng.uniform(.9,1.1),0.35)
        place(b,ting(n,rng,1900*p,35),0.5,0.32 if not tiny else 0.15)
        if kind=='enter':   # carriage लौटना: धीमी किर्र + धप
            for j,tm in enumerate(np.cumsum(rng.uniform(14,18,6))+10): place(b,tick(n,rng,2200),tm,0.3*(1-j/8))
            place(b,thock(n,rng,1200,8,(260,480),20),125,0.7)
    f=int(0.015*R); b[-f:]*=np.linspace(1,0,f)
    return b/(np.abs(b).max()+1e-9)
