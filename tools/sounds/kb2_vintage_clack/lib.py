import numpy as np, wave, glob, os
RAW='app/src/main/res/raw'
def rd(p):
    w=wave.open(p); x=np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(np.float64)/32768; return w.getframerate(),x
def wr(p,x,rate=48000):
    y=np.clip(np.round(x*32767),-32768,32767).astype('<i2')
    w=wave.open(p,'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate); w.writeframes(y.tobytes()); w.close()
def hishare(x,rate=48000):
    n=min(2048,len(x)); X=np.abs(np.fft.rfft(x[:n]))**2; f=np.fft.rfftfreq(n,1/rate); return X[f>5000].sum()/X.sum()
def stats(x,rate=48000):
    pk=np.abs(x).max(); on=np.argmax(np.abs(x)>=pk/10)
    return dict(peak=int(pk*32768),rms=int(np.sqrt((x**2).mean())*32768),hi=round(hishare(x),3),onset_ms=round(on/48,2),pk_ms=round(np.argmax(np.abs(x))/48,1),ms=round(len(x)/48))
