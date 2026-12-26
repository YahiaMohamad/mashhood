#!/usr/bin/env python3
"""يولّد assets/mushaf.txt (توزيع مصحف المدينة، طبعة QCF V1) و assets/quran_meta.txt من ردود Quran.com API.
النص والرموز من المصدر كما هي، ولا يُكتب منها شيء باليد.
التشغيل: python3 tools/get_mushaf_pages.py داخل مجلد مؤقت، ثم python3 tools/gen_mushaf.py <المجلد>
صيغة mushaf.txt: سطر لكل صفحة، وعناصره مفصولة بـ TAB: ‎@سورة:آية‎ بداية آية، ‎#n‎ سطر جديد، وإلا رمز|نص، والآخرة | تعني علامة نهاية الآية."""
import json,sys,re,collections
D=sys.argv[1]; names=json.load(open('tools/surah_names.json'))
info={}; out=[]; lens=collections.defaultdict(float); page_of={}; seen=collections.Counter(); total={}
def words(p):
    r=[]
    for v in json.load(open(f'{D}/p{p}.json'))['verses']:
        s,a=map(int,v['verse_key'].split(':')); info[(s,a)]=v; ws=[w for w in v['words'] if w['char_type_name'] in('word','end')]; total[(s,a)]=len(ws)
        for w in ws: r.append((s,a,w['position'],w['code_v1'],w['text_qpc_hafs'],w['page_number'],w['line_number'],w['char_type_name']=='end'))
    u={}
    for w in r: u.setdefault(w[:3],w)
    return sorted(u.values())
def cut(p,al):
    # الآية الممتدة بين صفحتين تأتي كاملة: نقطع عند رجوع رقم السطر ونبقي جزء هذه الصفحة (نفس منطق تطبيق تثبيت)
    segs=[]
    for w in al:
        if not segs or w[6]<segs[-1][-1][6]: segs.append([w])
        else: segs[-1].append(w)
    if len(segs)==1: return al
    if len(segs)>=3: return segs[1]
    h,t=segs; same=lambda x,y:x[:2]==y[:2]; j=same(t[0],h[-1])
    prev=all(same(x,al[0]) for x in h) and j; nxt=all(same(x,al[-1]) for x in t) and j
    if prev and not nxt: return t
    if nxt and not prev: return h
    ch=sum(x[5]==p for x in h); ct=sum(x[5]==p for x in t)
    return h if ch>=ct and ch else t
for p in range(1,605):
    ws=cut(p,words(p)); line=ayah=None; row=[]; ltot=collections.Counter(); n=lambda w:len(re.sub('[\u0610-\u061a\u064b-\u065f\u0670\u06d6-\u06ed]','',w[4]))+1
    for w in ws: ltot[w[6]]+=n(w)
    for w in ws:
        assert 1<=w[6]<=15 and w[3] and w[4] and not re.search('[\t\n|]',w[3]+w[4]),w
        if w[6]!=line: assert line is None or w[6]>line; line=w[6]; row.append(f'#{line}')
        if w[:2]!=ayah: ayah=w[:2]; row.append(f'@{ayah[0]}:{ayah[1]}'); page_of.setdefault(ayah,p)
        row.append(f"{w[3]}|{w[4]}"+('|' if w[7] else '')); seen[w[:3]]+=1; lens[w[:2]]+=n(w)/ltot[w[6]]/15
    out.append('\t'.join(row))
assert len(info)==6236 and all(c==1 for c in seen.values()) and len(seen)==sum(total.values()),(len(info),len(seen),sum(total.values()),[k for k,c in seen.items() if c!=1][:9])
open('app/src/main/assets/mushaf.txt','w',encoding='utf-8').write('\n'.join(out)+'\n')
m=[]; keys=sorted(info)
for s in range(1,115):
    k=[x for x in keys if x[0]==s]; assert [x[1] for x in k]==list(range(1,len(k)+1))
    m.append(f"S;{s};{names[s-1]};{len(k)};"+','.join(str(max(1,round(lens[x]*1000))) for x in k)+';'+','.join(str(page_of[x]) for x in k))
def starts(f):
    r=[];last=None
    for x in keys:
        if info[x][f]!=last: last=info[x][f]; r.append(f'{x[0]}:{x[1]}')
    return r
for tag,f,c in(('RUB','rub_el_hizb_number',240),('RUKU','ruku_number',None),('JUZ','juz_number',30)):
    l=starts(f); assert c in(None,len(l)),(tag,len(l)); print(tag,len(l)); m.append(tag+';'+','.join(l))
sj=[f'{a}:{b}' for a,b in keys if any('\u06e9' in w['text_qpc_hafs'] for w in info[(a,b)]['words'])]  # علامة السجدة المرسومة في المصحف نفسه
print('SAJDA',len(sj),sj); m.append('SAJDA;'+','.join(sj))
open('app/src/main/assets/quran_meta.txt','w',encoding='utf-8').write('\n'.join(m)+'\n')
