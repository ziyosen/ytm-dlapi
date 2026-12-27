'use strict';
/* Parsing header Range (RFC 9110) untuk streaming audio.
   Mendukung: bytes=A-B, bytes=A-, bytes=-N (suffix).
   Segmen dibatasi maksSegmen supaya satu request tidak menarik
   seluruh file (hemat egress Railway, browser minta segmen berikut). */
function parseRange(header, total, maksSegmen) {
    const maks = maksSegmen || 12 * 1024 * 1024;
    if (!header) return { mulai: 0, akhir: Math.min(maks, total || maks) - 1 };
    const m = /^bytes=(\d*)-(\d*)$/.exec(String(header).trim());
    if (!m || (m[1] === '' && m[2] === '')) return null; // abaikan -> 200 penuh ditangani pemanggil
    let mulai, akhir;
    if (m[1] === '') {
        // suffix: N byte terakhir
        const n = parseInt(m[2], 10);
        if (!n) return { tidakPuas: true };
        if (!total) return { mulai: 0, akhir: Math.min(n, maks) - 1 };
        mulai = Math.max(0, total - n);
        akhir = total - 1;
    } else {
        mulai = parseInt(m[1], 10);
        akhir = m[2] !== '' ? parseInt(m[2], 10) : mulai + maks - 1;
    }
    if (total && mulai >= total) return { tidakPuas: true };
    if (akhir < mulai) return { tidakPuas: true };
    if (total && akhir >= total) akhir = total - 1;
    if (akhir - mulai + 1 > maks) akhir = mulai + maks - 1;
    return { mulai, akhir };
}
module.exports = { parseRange };
