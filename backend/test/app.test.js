// Tes memakai penyedia tiruan (fetch palsu): tidak memanggil layanan asli dan tidak perlu API key.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createApp } from '../src/app.js';
import { Store } from '../src/store.js';
import { elevenlabs } from '../src/providers/elevenlabs.js';
import { splitText, pcmToWav } from '../src/text.js';
import { readConfig } from '../src/config.js';

const config = {
  elevenKey: 'kunci-rahasia', authSecret: 'x'.repeat(40), inviteCode: 'undang', charLimit: 100,
  dubLimit: 1, maxVoices: 1, maxUpload: 10_000, dubWatermark: true,
};
const calls = [];
let failures = 0;
const fakeFetch = async (url, opts) => {
  calls.push({ url, opts });
  if (failures > 0) {
    failures--;
    return new Response('{"detail":{"message":"sibuk"}}', { status: 503 });
  }
  if (url.includes('/v2/voices')) {
    return Response.json({ voices: [
      { voice_id: 'p1', name: 'Umum', category: 'premade', labels: { gender: 'female' } },
      { voice_id: 'x9', name: 'Milik orang', category: 'cloned' },
    ], has_more: false });
  }
  if (url.includes('/text-to-voice/design')) return Response.json({ previews: [{ generated_voice_id: 'g1', audio_base_64: 'QUJD' }] });
  if (url.endsWith('/v1/text-to-voice')) return Response.json({ voice_id: 'baru1' });
  if (url.includes('/voices/add')) return Response.json({ voice_id: 'klon1', requires_verification: false });
  if (url.endsWith('/v1/dubbing')) return Response.json({ dubbing_id: 'dub1', expected_duration_sec: 5 });
  return new Response(Buffer.from('AUDIO'), { headers: { 'content-type': 'audio/mpeg' } });
};

async function start() {
  const store = new Store(mkdtempSync(join(tmpdir(), 'nv-')));
  const provider = elevenlabs(config, fakeFetch, { retries: 2, delayMs: 1 });
  const server = createApp({ config, store, provider });
  await new Promise((r) => server.listen(0, r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const api = async (method, path, { token, json, body, type } = {}) => {
    const res = await fetch(base + path, {
      method,
      headers: { ...(token && { authorization: `Bearer ${token}` }), ...(type && { 'content-type': type }) },
      body: json ? JSON.stringify(json) : body,
    });
    const isJson = res.headers.get('content-type').includes('json');
    return { status: res.status, body: isJson ? await res.json() : Buffer.from(await res.arrayBuffer()) };
  };
  const register = async (username) =>
    (await api('POST', '/auth/register', { json: { username, password: 'sandi-panjang', inviteCode: 'undang' } })).body.token;
  return { server, api, register };
}

test('daftar, masuk, dan akses tanpa token', async (t) => {
  const { server, api, register } = await start();
  t.after(() => server.close());
  assert.equal((await api('GET', '/me')).status, 401);
  assert.equal((await api('POST', '/auth/register', { json: { username: 'andi', password: 'sandi-panjang', inviteCode: 'salah' } })).status, 403);
  await register('andi');
  assert.equal((await api('POST', '/auth/login', { json: { username: 'andi', password: 'sandi-panjang' } })).status, 200);
  assert.equal((await api('POST', '/auth/login', { json: { username: 'andi', password: 'sandi-keliru' } })).status, 401);
  assert.equal((await api('GET', '/me', { token: 'palsu.token' })).status, 401);
});

test('TTS: audio, kuota, coba ulang, pengembalian kuota', async (t) => {
  const { server, api, register } = await start();
  t.after(() => server.close());
  const token = await register('budi');
  failures = 1;
  const ok = await api('POST', '/tts', { token, json: { text: 'Halo dunia', voiceId: 'p1', style: 'berita' } });
  assert.equal(ok.status, 200);
  assert.equal(ok.body.toString(), 'AUDIO');
  const sent = JSON.parse(calls.at(-1).opts.body);
  assert.equal(sent.voice_settings.stability, 0.8);
  assert.equal(calls.at(-1).opts.headers['xi-api-key'], 'kunci-rahasia');
  await api('POST', '/tts', { token, json: { text: 'a', voiceId: 'p1', speed: 0.699999988, model: 'eleven_v3', style: 'berita' } });
  assert.deepEqual([JSON.parse(calls.at(-1).opts.body).voice_settings.speed, JSON.parse(calls.at(-1).opts.body).voice_settings.stability], [0.7, 1]);
  failures = 3;
  assert.equal((await api('POST', '/tts', { token, json: { text: 'Gagal', voiceId: 'p1' } })).status, 502);
  assert.equal((await api('GET', '/me', { token })).body.used, 11);
  assert.equal((await api('POST', '/tts', { token, json: { text: 'a'.repeat(90), voiceId: 'p1' } })).status, 429);
  const wav = await api('POST', '/tts', { token, json: { text: 'Hai', voiceId: 'p1', format: 'wav' } });
  assert.equal(wav.body.subarray(0, 4).toString(), 'RIFF');
});

test('suara buatan bersifat pribadi', async (t) => {
  const { server, api, register } = await start();
  t.after(() => server.close());
  const a = await register('citra');
  const b = await register('dodi');
  assert.deepEqual((await api('GET', '/voices', { token: a })).body.voices.map((v) => v.id), ['p1']);
  const description = 'Suara perempuan Indonesia yang lembut dan ramah';
  assert.equal((await api('POST', '/voice-design', { token: a, json: { description } })).status, 429);
  const saved = await api('POST', '/voice-design/save', { token: a, json: { name: 'Lembut', description, previewId: 'g1' } });
  assert.equal(saved.body.id, 'baru1');
  assert.equal((await api('POST', '/tts', { token: b, json: { text: 'Halo', voiceId: 'baru1' } })).status, 403);
  assert.equal((await api('DELETE', '/voices/baru1', { token: b })).status, 403);
  assert.equal((await api('DELETE', '/voices/baru1', { token: a })).status, 200);
});

test('clone wajib persetujuan; dubbing dibatasi dan pribadi', async (t) => {
  const { server, api, register } = await start();
  t.after(() => server.close());
  const a = await register('eka');
  const b = await register('fani');
  const body = Buffer.alloc(2000, 1);
  assert.equal((await api('POST', '/voice-clone?name=Saya&speaker=Eka', { token: a, body, type: 'audio/mpeg' })).status, 400);
  assert.equal((await api('POST', '/voice-clone?name=Saya&speaker=Eka&consent=true', { token: a, body, type: 'audio/mpeg' })).status, 200);
  const job = await api('POST', '/dub?targetLang=en&consent=true', { token: a, body, type: 'video/mp4' });
  assert.equal(job.body.id, 'dub1');
  assert.equal(calls.at(-1).opts.body.get('watermark'), 'true');
  assert.equal((await api('GET', '/dub/dub1', { token: b })).status, 404);
  assert.equal((await api('POST', '/dub?targetLang=en&consent=true', { token: a, body, type: 'audio/mpeg' })).status, 429);
  assert.equal((await api('POST', '/dub?targetLang=en&consent=true', { token: b, body: Buffer.alloc(20_000), type: 'audio/mpeg' })).status, 413);
});

test('pemecahan teks, WAV, dan konfigurasi', () => {
  const chunks = splitText('Kalimat satu. Kalimat dua. '.repeat(50), 100);
  assert.ok(chunks.every((c) => c.length <= 100));
  assert.equal(chunks.join(' ').replace(/\s+/g, ''), 'Kalimatsatu.Kalimatdua.'.repeat(50));
  assert.equal(pcmToWav(Buffer.alloc(10), 22050).length, 54);
  assert.throws(() => readConfig({}), /AUTH_SECRET/);
});
