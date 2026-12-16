/** Memecah teks panjang di batas kalimat/kata agar tiap potongan <= max karakter. */
export function splitText(text, max = 4000) {
  const chunks = [];
  let rest = text.trim();
  while (rest.length > max) {
    const head = rest.slice(0, max);
    let cut = Math.max(...['. ', '! ', '? ', '\n'].map((s) => head.lastIndexOf(s) + 1));
    if (cut < max / 3) cut = head.lastIndexOf(' ');
    if (cut <= 0) cut = max;
    chunks.push(rest.slice(0, cut).trim());
    rest = rest.slice(cut).trim();
  }
  if (rest) chunks.push(rest);
  return chunks;
}

/** Membungkus PCM 16-bit mono menjadi file WAV. */
export function pcmToWav(pcm, rate) {
  const h = Buffer.alloc(44);
  h.write('RIFF', 0);
  h.writeUInt32LE(36 + pcm.length, 4);
  h.write('WAVEfmt ', 8);
  h.writeUInt32LE(16, 16);
  h.writeUInt16LE(1, 20);
  h.writeUInt16LE(1, 22);
  h.writeUInt32LE(rate, 24);
  h.writeUInt32LE(rate * 2, 28);
  h.writeUInt16LE(2, 32);
  h.writeUInt16LE(16, 34);
  h.write('data', 36);
  h.writeUInt32LE(pcm.length, 40);
  return Buffer.concat([h, pcm]);
}

// Gaya bicara = preset pengaturan suara (bukan model terpisah).
export const STYLES = {
  santai: { stability: 0.4, style: 0.3, speed: 1.0 },
  formal: { stability: 0.75, style: 0.0, speed: 0.97 },
  narasi: { stability: 0.6, style: 0.15, speed: 0.95 },
  berita: { stability: 0.8, style: 0.05, speed: 1.05 },
  cerita: { stability: 0.3, style: 0.5, speed: 0.92 },
  iklan: { stability: 0.3, style: 0.65, speed: 1.08 },
};
