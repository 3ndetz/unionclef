import torch
from pathlib import Path
from transformers import AutoModel
torch.set_num_threads(2)

model=AutoModel.from_pretrained('C:/Repos/pet/ace-lab/sheets/SheetSage2',trust_remote_code=True,local_files_only=True,base_model_path='C:/Repos/pet/ace-lab/sheets/MERT-v2-FullSong',device_map='cpu',torch_dtype=torch.float32).eval().to('cpu')
for n in ['spot','branch']:
 with torch.inference_mode():
  model.transcribe(Path('work/'+n+'.wav'),output_dir=Path('work',n),dtype='fp32',preset='default')
 print(n,round(torch.cuda.max_memory_allocated()/1e9,2),flush=True)
 torch.cuda.empty_cache()
