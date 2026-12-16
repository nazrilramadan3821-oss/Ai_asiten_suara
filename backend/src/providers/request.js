import { HttpError } from '../errors.js';

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function explain(status, body) {
  let detail = '';
  try {
    const j = JSON.parse(body);
    const d = j.detail ?? j.error;
    detail = typeof d === 'string' ? d : d?.message || d?.status || '';
  } catch {
    detail = '';
  }
  if (status === 401) return `API key ditolak penyedia suara, atau kuota/izinnya tidak cukup. ${detail}`;
  if (status === 402 || status === 403) return `Fitur ini tidak tersedia pada paket penyedia suara Anda. ${detail}`;
  if (status === 429) return `Penyedia suara sedang sibuk atau batas tercapai. ${detail}`;
  return `Penyedia suara gagal (${status}). ${detail}`;
}

/** fetch dengan batas waktu dan percobaan ulang untuk 429/5xx/gangguan jaringan. */
export async function request(fetchFn, url, options, { retries = 0, delayMs = 800 } = {}) {
  for (let attempt = 0; ; attempt++) {
    let res;
    try {
      res = await fetchFn(url, { ...options, signal: AbortSignal.timeout(180000) });
    } catch {
      if (attempt >= retries) throw new HttpError(502, 'Tidak bisa menghubungi penyedia suara.');
      await sleep(delayMs * 2 ** attempt);
      continue;
    }
    if (res.ok) return res;
    if (attempt < retries && (res.status === 429 || res.status >= 500)) {
      await sleep(delayMs * 2 ** attempt);
      continue;
    }
    const message = explain(res.status, await res.text().catch(() => ''));
    // 401 dari penyedia bukan berarti sesi pengguna habis.
    throw new HttpError(res.status === 401 || res.status >= 500 ? 502 : res.status, message.trim());
  }
}
