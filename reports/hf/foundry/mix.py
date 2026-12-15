from cut import *
T=json.loads((P/'cut.json').read_text())
D=np.load(P/'dialog.npy')
gain=np.load(P/'gain.npy')
fx=np.zeros_like(D);band=np.zeros_like(D)
A=read(Path('../ink/work')/'factory.flac');B=read(Path('../ink/work')/'orbit.flac')
def bed(source,at,end,start,db,up=.086,down=.14):
 j=pos(at);k=min(len(D),pos(end))
 a=source[pos(start):pos(start)+k-j].copy()
 a=.55*a+.45*signal.sosfilt(signal.butter(1,[450,3900],fs=R,btype='bandstop',output='sos'),a,axis=0)
 band[j:j+len(a)]+=env(level(a,db),up,down)
# Give each reel one musical phrase, with overlapping tails at scene changes.
bed(B,0,T['apart']+.64,.35,-20,.08,.56)
bed(A,T['apart']+.2,T['gap']+.57,3.8,-19.2,.36,.48)
bed(B,T['gap']+.13,T['chart']+.27,26.4,-19.6,.47,.44)
bed(A,T['chart']-.30,T['walk']+.38,22.26,-19.2,.35,.58)
bed(B,T['walk']-.15,T['out'],92.9-(T['out']-T['walk'])-.16,-19.1,.36,.36)
def play(t,a,db=-26,p=0,fade=.002):
 j=pos(t);s=np.column_stack([a*(1-p),a*(1+p)])
 s=env(level(s,db),fade,.014)
 if j<0:s=s[-j:];j=0
 n=min(len(s),len(fx)-j)
 if n>0:fx[j:j+n]+=s[:n]
def ts(d):return np.arange(int(d*R))/R
def tone(t,f,d=.14,db=-29,p=0,harm=.1):
 u=ts(d);w=2*np.pi*f*u;play(t,(np.sin(w)+harm*np.sin(w*2.013))*np.exp(-5*u/d),db,p)
def noise(d,lo,hi):
 return signal.sosfilt(signal.butter(2,[lo,hi],fs=R,btype='bandpass',output='sos'),rng.normal(size=len(ts(d))))
def snap(t,p=0,k=1,db=-27):
 u=ts(.115)
 play(t,(np.sin(2*pi*u*478*k)*.21+noise(.115,650,6680))*np.exp(-78*u),db,p,.0004)
 tone(t+.009,1430*k,.071,db-7,p)
def tick(t,p=0):
 snap(t,p,1.43,-33);tone(t+.011,306,.074,-38,p)
def wash(t,d=.36,db=-28,p=0):
 u=ts(d);play(t-d*.69,noise(d,210,5800)*np.sin(pi*u/d)**2.7,db,p)
def thud(t,db=-24,p=0):
 u=ts(.368);play(t,np.sin(2*pi*(53*u-3.1*np.exp(-47*u)))*np.exp(-13*u),db,p,.0006)
 u=ts(.14);play(t+.002,noise(.14,85,1600)*np.exp(-37*u),db-.75,p,.0002)
def ratchet(t,d=.36,db=-32,p=0):
 u=ts(d);play(t,(np.sin(2*pi*(164*u+151*u*u/d))+.22*np.sin(2*pi*704*u))*np.sin(pi*u/d)*(.85+.15*np.cos(182*u)),db,p)
 for j in range(5):snap(t+d*(j/5)**.77,p,.64+.113*j,db-5)
def stamp(t,p):
 wash(t,.225,-32,p);ratchet(t-.217,.186,-36,p)
 snap(t-.017,p,.67,-25.5);thud(t,-23.9,p)
 u=ts(.178);play(t+.012,noise(.178,440,3640)*np.exp(-34*u),-29,p)
 for j in range(3):tone(t+.017,j*339+809,.094+.06*j,-36.5-1.6*j,p)
 u=ts(.245);play(t+.093,np.sin(6.283*(289*u+130*u**2))*np.exp(-14*u)*(1+.35*np.sin(125*u)),-34,p)
 snap(t+.298,p,.96,-34)
def air(t):
 u=ts(.8);play(t-.054,noise(.8,71,2700)*np.exp(-4*u),-27)
 tone(t+.1,52,.65,-28)
from math import pi,sin
for i,f in enumerate((349.23,440,523.25,698.46)):tone(.054+.111*i,f,.54,-32+i*.64,.22*(i-1))
for k in ['poem','engine','test','fly']:
 wash(T[k],.248,-35.4)
for k in ['him','body','gap','test','fly','logo']:thud(T[k],-24)
for i,x in enumerate((1.91,3.18,4.83)):stamp(T['poem']+x,(i-1)*.52)
for i in range(4):tick(T['poem']+6.01+.236*i)
stamp(T['poem']+7.9,.05)
for i in range(5):thud(T['body']+.186+.078*i,-31,(i-2)*.24)
snap(T['union']+.19);ratchet(T['apart']+.082,.292,-31)
air(T['apart']+.45);thud(T['apart']+.503,-25)
for i in range(12):
 j=T['apart']+1.11+i*.068
 snap(j,.64*sin(i*25),.88+.06*i,-34)
 tone(j,1332+98*i,.2,-39,.64*sin(i*25))
for i in range(3):snap(T['brains']+.09+i*.32,-.21+i*.21,1,-32)
ratchet(T['brains']+1.276,.57,-33)
for i in range(12):
 tone(T['engine']+.29+i*.147,329*2**(i/12),.098,-36,-.4+i*.06)
for i in range(3):snap(T['engine']+4.82+i*.148,.17,.48+i*.09,-27)
for i in range(12):tick(T['chart']+4.30+i*.271,.02+i*.04)
for i in [0,2.2,5.23]:thud(T['numbers']+i,-28)
ratchet(T['send']+.39,.51,-32)
wash(T['send']+.97,.62,-31)

thud(T['gap']+.85,-27)
for i in range(5):tone(T['physics']+i*.368,349*2**(i/9),.145,-34,-.53+i*.18)
for off in [.34,1.46]:wash(T['branch']+off,.4,-35)
thud(T['branch']+1.73);u=ts(.78);play(T['branch']+2.79,np.sin(6.283*(723*u-327*u*u))*np.sin(pi*u/.78)**1.4,-30,-.31)
stamp(T['hired']+.31,.37)
for i in range(18):snap(T['test']+.147+.098*i,.47*sin(i),.66+i*.04,-35.4)
stamp(T['test']+4.0,.11);thud(T['test']+7.2,-22)
for i in range(5):thud(T['walk']+.33*i,-35,(-1)**i*.14)
ratchet(T['wings']+.124,.455,-27);air(T['wings']+1.014)
for x in [.16,1.39,2.61]:air(T['fly']+x)
tone(T['land']+.41,892,.24,-26);tone(T['land']+.56,1338,.37,-29)
wash(T['paper']+.26,.33,-32)
wash(T['punch']+.36,.27,-25);thud(T['punch']+.421,-20);snap(T['punch']+.42,0,.41,-19)
for i in range(6):snap(T['punch']+.46+i*.041,.085*i,.32+i*.047,-31)
for i,f in enumerate((349.23,440,523.25,698.46)):tone(T['logo']+2.85+.11*i,f,.64,-29,.2*(i-1))
# Match the recorded narration and keep the music clear in the pauses.
sm=signal.sosfiltfilt(signal.butter(1,7,fs=R,output='sos'),gain)
mix=D+band*sm[:,None]+fx*.92
mix=.866*np.tanh(1.195*mix)
wavfile.write('work/mix.wav',R,(mix*32767).astype('int16'))
print('seconds',len(mix)/R,'RMS',20*np.log10(np.std(mix)),'peak',20*np.log10(abs(mix).max()))
