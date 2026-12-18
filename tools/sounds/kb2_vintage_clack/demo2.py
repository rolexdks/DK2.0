import demo  # noqa (runs old demo too - cheap)
from demo import *
def compare2():
    parts=[]
    for n in ['typewriter_key','typewriter_key_2','typewriter_space','typewriter_backspace','typewriter_enter']:
        for d in ['orig','SIL','mix_A','SIL','mix_B','SIL','mix_C']:
            parts.append(np.zeros(int(R*.6)) if d=='SIL' else np.concatenate([load(d,n)*0.8,np.zeros(int(R*.3))]))
        parts.append(np.zeros(int(R*1.4)))
    return np.concatenate(parts)
D='/home/user/workspace/keyboard_awaaz_demo2'; os.makedirs(D,exist_ok=True)
outs={'A_lohe_ki_halki_tan_typing':typing('mix_A'),'B_narm_thak_thak_typing':typing('mix_B'),'C_vintage_office_mix_typing':typing('mix_C'),
 'A_sirf_tan_layer':typing('mix_A',clackonly=True),'har_button_purani_A_B_C':compare2(),'purani_typing':typing('orig')}
for k,x in outs.items():
    x=x*min(1,0.9/np.abs(x).max()); wr(f'{D}/{k}.wav',x)
    subprocess.run(['ffmpeg','-y','-loglevel','error','-i',f'{D}/{k}.wav','-b:a','192k',f'{D}/{k}.mp3'],check=True); os.remove(f'{D}/{k}.wav')
print(os.listdir(D))
