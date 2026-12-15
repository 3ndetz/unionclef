import torch,soundfile as sf
from demucs.pretrained import get_model
from demucs.apply import apply_model
torch.set_num_threads(2)
torch.manual_seed(1215)
m=get_model('htdemucs')
x,r=sf.read('work/advert.wav',dtype='float32')
assert r==44100
with torch.no_grad():y=apply_model(m,torch.from_numpy(x.T.copy())[None],shifts=1,overlap=.24,device='cuda' if torch.cuda.is_available() else 'cpu')[0]
v=y[m.sources.index('vocals')].T.numpy()
sf.write('work/speech.wav',v,r,subtype='FLOAT')
sf.write('work/bed.wav',x-v,r,subtype='FLOAT')
for k in range(0,len(x)//r,5):
 a=slice(k*r,(k+5)*r)
 import numpy as np
 print(k, *[round(20*np.log10(1e-8+np.std(i[a]))) for i in [x-v,v]])
