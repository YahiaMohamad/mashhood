import json,os,time,urllib.request
from concurrent.futures import ThreadPoolExecutor
def g(p):
    f=f'p{p}.json'
    if os.path.exists(f): return
    u=f"https://api.quran.com/api/v4/verses/by_page/{p}?words=true&per_page=50&mushaf=2&word_fields=code_v1,text_qpc_hafs,page_number&fields=text_qpc_hafs"
    for k in range(6):
        try:
            d=urllib.request.urlopen(urllib.request.Request(u,headers={'User-Agent':'Mashhood-build'}),timeout=40).read(); j=json.loads(d)
            assert j['verses'] and j['pagination']['total_pages']==1,(p,j['pagination']); open(f,'wb').write(d); return
        except Exception as e: err=e; time.sleep(2+k*2)
    print('FAIL',p,err)
with ThreadPoolExecutor(6) as x: list(x.map(g,range(1,605)))
