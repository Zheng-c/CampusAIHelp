// 对比两次检索基线结果（修复前后），打印关键指标侧写。
// 用法：node tools/compare-retrieval.js <旧 retrieval-*.json> <新 retrieval-*.json>
const fs = require('fs');
const [oldPath, newPath] = process.argv.slice(2);
if (!oldPath || !newPath) { console.log('用法: node compare-retrieval.js <旧json> <新json>'); process.exit(1); }

const A = JSON.parse(fs.readFileSync(oldPath, 'utf8')).summary;
const B = JSON.parse(fs.readFileSync(newPath, 'utf8')).summary;

function pct(v) { return v == null || v < 0 ? '-' : (v * 100).toFixed(1) + '%'; }
function fmt(v) { return v == null ? '-' : (typeof v === 'number' ? (v < 0 ? '-' : String(v)) : v); }

const rows = [
    ['recall@1', 'recall@1'],
    ['recall@3', 'recall@3'],
    ['recall@10', 'recall@10'],
    ['MRR', 'MRR'],
    ['完全漏检率', '完全漏检率'],
    ['不可答题误召回率', '不可答题误召回率'],
    ['不可答题平均分', '不可答题平均分'],
    ['可答题平均分', '可答题平均分'],
];

console.log('\n指标                         旧基线      新基线      变化');
console.log('------------------------------------------------------------');
for (const [k, key] of rows) {
    const a = A.ALL[key], b = B.ALL[key];
    let delta = '-';
    if (typeof a === 'number' && typeof b === 'number' && a >= 0 && b >= 0) {
        delta = (b - a >= 0 ? '+' : '') + (b - a).toFixed(4);
    }
    const show = v => (key.includes('recall') || key === 'MRR' || key.includes('率') || key === '完全漏检率') ? pct(v) : fmt(v);
    console.log(`${k.padEnd(14, '　')} ${show(a).padEnd(10)} ${show(b).padEnd(10)} ${delta}`);
}
console.log('------------------------------------------------------------');
for (const t of ['hit', 'unhit', 'multi', 'combo']) {
    if (!A.byType[t] || !B.byType[t]) continue;
    console.log(`[${t}] recall@1 ${pct(A.byType[t]['recall@1'])} -> ${pct(B.byType[t]['recall@1'])}   `
        + `MRR ${pct(A.byType[t].MRR)} -> ${pct(B.byType[t].MRR)}   `
        + `误召回 ${pct(A.byType[t]['不可答题误召回率'])} -> ${pct(B.byType[t]['不可答题误召回率'])}`);
}
console.log();
