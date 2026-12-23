// يولّد app/src/main/assets/quran_meta.txt : أسماء السور وأطوال الآيات (بجزء من ألف من الصفحة) وحدود الأرباع والركوعات.
// المصادر: npm quran-qcf4 (توزيع الأسطر، MIT) و quran-meta (الأرباع والركوعات والأسماء، MIT).
// التشغيل: node tools/gen_quran_meta.mjs <مجلد quran-qcf4/package> <مجلد quran-meta/package>
import fs from 'fs'; import path from 'path'; import {pathToFileURL} from 'url';
const [,, Q, M] = process.argv;
const H = await import(pathToFileURL(path.resolve(M,'dist/hafs.js')));
const h = await H.createHafs();
const names = JSON.parse(fs.readFileSync(path.join(path.dirname(new URL(import.meta.url).pathname),'surah_names.json')));
const T={},W={};
for(let p=1;p<=604;p++){const d=JSON.parse(fs.readFileSync(`${Q}/pages/${String(p).padStart(3,'0')}.json`));
 for(const l of d.lines)for(const w of l.words){if(!w.verse_key)continue;
  const n=(w.text||'').replace(/[\u064B-\u065F\u0670\u06D6-\u06ED]/g,'').length+1,k=p+':'+l.line;
  T[k]=(T[k]||0)+n;(W[w.verse_key]??=[]).push([k,n]);}}
const out=[];
for(let s=1;s<=114;s++){const L=[],P=[];
 for(let a=1;W[`${s}:${a}`];a++){let t=0;for(const[k,n]of W[`${s}:${a}`])t+=n/T[k];L.push(Math.max(1,Math.round(t/15*1000)));P.push(+W[`${s}:${a}`][0][0].split(':')[0]);}
 out.push(['S',s,names[s-1],L.length,L.join(','),P.join(',')].join(';'));}
out.push('RUB;'+[...Array(240)].map((_,i)=>h.getRubAlHizbMeta(i+1).first.join(':')).join(','));
out.push('RUKU;'+[...Array(556)].map((_,i)=>h.getRukuMeta(i+1).first.join(':')).join(','));
out.push('JUZ;'+[...Array(30)].map((_,i)=>h.getJuzMeta(i+1).first.join(':')).join(','));
fs.writeFileSync('app/src/main/assets/quran_meta.txt',out.join('\n')+'\n');
