import fs from 'fs';
import { initializeTestEnvironment, assertFails as no, assertSucceeds as yes } from '@firebase/rules-unit-testing';
import { doc, setDoc, getDoc, getDocs, deleteDoc, collection, collectionGroup } from 'firebase/firestore';
const env = await initializeTestEnvironment({ projectId: 'demo-mashhood', firestore: { host: '127.0.0.1', port: 8181, rules: fs.readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8') } });
const A = env.authenticatedContext('imamA').firestore(), B = env.authenticatedContext('imamB').firestore(), X = env.unauthenticatedContext().firestore();
const ok = { prayer: 'fajr', status: 'done', date: '2026-12-23', surah: 75, from: 1, to: 40, stop: 25, r2From: 22, short: 0, note: 'ملاحظة', review: false, createdAt: Date.now(), updatedAt: Date.now() };
const at = (db, u = 'imamA', id = 'e1') => doc(db, `users/${u}/entries/${id}`);
let n = 0; const t = async (name, p) => { await p; n++; console.log('ok', name); };
await t('صاحبه يكتب', yes(setDoc(at(A), ok)));
await t('صاحبه يقرأ', yes(getDoc(at(A)))); await t('صاحبه يقرأ القايمة', yes(getDocs(collection(A, 'users/imamA/entries'))));
await t('حساب تاني ما يقراش', no(getDoc(at(B)))); await t('ولا القايمة', no(getDocs(collection(B, 'users/imamA/entries'))));
await t('ولا يكتب', no(setDoc(at(B), ok))); await t('ولا يمسح', no(deleteDoc(at(B))));
await t('ولا يجمع سجلات الناس', no(getDocs(collectionGroup(B, 'entries'))));
await t('من غير دخول ما يقراش', no(getDoc(at(X)))); await t('ولا يكتب', no(setDoc(at(X), ok)));
for (const [k, v] of [['surah', 115], ['to', 300], ['prayer', 'x'.repeat(21)], ['date', 'بكرة'], ['note', 'x'.repeat(501)]])
  await t(`يرفض ${k} غلط`, no(setDoc(at(A), { ...ok, [k]: v })));
await t('إعداد الهجري', yes(setDoc(doc(A, 'users/imamA'), { hijriShift: -1 }, { merge: true })));
await t('إعداد غلط', no(setDoc(doc(A, 'users/imamA'), { hijriShift: 9 }))); await t('إعداد حد تاني', no(setDoc(doc(B, 'users/imamA'), { hijriShift: 1 })));
await t('إعدادات المناسبات', yes(setDoc(doc(A, 'users/imamA'), { season: 'auto', friday: 18, isra: true }, { merge: true })));
await t('مقطع بمسجد', yes(setDoc(at(A), { ...ok, mosque: 'm2' })));
const big = Object.fromEntries([...Array(45)].map((_, i) => ['k' + i, 1])); await t('حقول كتير مرفوضة', no(setDoc(at(A), { ...ok, ...big })));
for (const k of ['mosques', 'marks', 'plans', 'learn']) {
  await t(k + ' لصاحبه', yes(setDoc(doc(A, `users/imamA/${k}/m1`), { name: 'مسجد النور' }))); await t(k + ' يقراها', yes(getDocs(collection(A, `users/imamA/${k}`))));
  await t(k + ' مقفولة على غيره', no(getDocs(collection(B, `users/imamA/${k}`)))); await t(k + ' ما يكتبش فيها', no(setDoc(doc(B, `users/imamA/${k}/m1`), { name: 'x' })));
}
await t('مجموعة مش معروفة مقفولة', no(setDoc(doc(A, 'users/imamA/other/x'), { a: 1 })));
await t('ولا يجمع مساجد الناس', no(getDocs(collectionGroup(B, 'mosques'))));
await t('أي مكان تاني مقفول', no(setDoc(doc(A, 'passages/x'), { a: 1 })));
await t('صاحبه يمسح', yes(deleteDoc(at(A))));
console.log(n, 'passed'); await env.cleanup(); process.exit(0);
