import { createServer } from 'node:http';
import { HttpError } from './errors.js';
import { RateLimiter, hashPassword, checkPassword, makeToken, readToken, safeInvite } from './auth.js';

const DUB_LANGS = ['id', 'en', 'ja', 'ko', 'zh', 'ar', 'es', 'fr', 'de', 'hi', 'ms', 'pt'];
const SHARED_CATEGORIES = ['premade', 'professional'];

async function readBody(req, limit) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > limit) throw new HttpError(413, 'File atau data terlalu besar.');
    chunks.push(chunk);
  }
  return Buffer.concat(chunks);
}

async function readJson(req) {
  try {
    const value = JSON.parse((await readBody(req, 256 * 1024)).toString() || '{}');
    if (value && typeof value === 'object') return value;
  } catch (e) {
    if (e instanceof HttpError) throw e;
  }
  throw new HttpError(400, 'Data JSON tidak valid.');
}

function str(value, label, min, max) {
  const s = typeof value === 'string' ? value.trim() : '';
  if (s.length < min || s.length > max) throw new HttpError(400, `${label} harus ${min}-${max} karakter.`);
  return s;
}

function range(value, min, max) {
  if (value === undefined || value === null) return undefined;
  const n = Math.round(Number(value) * 1000) / 1000;
  if (!Number.isFinite(n) || n < min || n > max) throw new HttpError(400, `Nilai harus antara ${min} dan ${max}.`);
  return n;
}

export function createApp({ config, store, provider }) {
  const authLimit = new RateLimiter(10, 60_000);
  const apiLimit = new RateLimiter(60, 60_000);
  const own = (map, id, user) => Object.hasOwn(map, id) && map[id] === user;

  const usageInfo = (user) => {
    const u = store.usage(user);
    return { used: u.chars, limit: config.charLimit, dubsUsed: u.dubs, dubLimit: config.dubLimit };
  };

  // Kuota dipesan sebelum memanggil penyedia, dikembalikan jika gagal.
  async function charge(user, field, amount, limit, work) {
    const u = store.usage(user);
    if (u[field] + amount > limit) {
      throw new HttpError(429, `Batas kuota bulanan tercapai (${u[field]}/${limit}). Butuh ${amount}.`);
    }
    u[field] += amount;
    store.save();
    try {
      return await work();
    } catch (e) {
      u[field] -= amount;
      store.save();
      throw e;
    }
  }

  const voiceCount = (user) => Object.values(store.data.voices).filter((o) => o === user).length;
  const checkVoiceSlot = (user) => {
    if (voiceCount(user) >= config.maxVoices) throw new HttpError(429, `Batas ${config.maxVoices} suara buatan tercapai. Hapus salah satu.`);
  };

  async function route(req, res, url) {
    const method = req.method;
    const path = url.pathname;
    const send = (status, body) => {
      res.writeHead(status, { 'content-type': 'application/json' });
      res.end(JSON.stringify(body));
    };
    const sendAudio = ({ audio, mime }) => {
      res.writeHead(200, { 'content-type': mime, 'content-length': audio.length, 'cache-control': 'no-store' });
      res.end(audio);
    };

    if (method === 'GET' && path === '/health') return send(200, { ok: true });

    if (method === 'POST' && (path === '/auth/register' || path === '/auth/login')) {
      const body = await readJson(req);
      const username = str(body.username, 'Nama pengguna', 3, 30).toLowerCase();
      const password = str(body.password, 'Kata sandi', 8, 100);
      if (!/^[a-z0-9_]+$/.test(username)) throw new HttpError(400, 'Nama pengguna hanya huruf, angka, dan _.');
      authLimit.check(`${req.socket.remoteAddress}:${path}`);
      const users = store.data.users;
      const key = `u_${username}`;
      if (path === '/auth/register') {
        if (!safeInvite(body.inviteCode, config.inviteCode)) throw new HttpError(403, 'Kode undangan salah.');
        if (Object.hasOwn(users, key)) throw new HttpError(409, 'Nama pengguna sudah dipakai.');
        users[key] = hashPassword(password);
        store.save();
      } else if (!Object.hasOwn(users, key) || !checkPassword(password, users[key])) {
        throw new HttpError(401, 'Nama pengguna atau kata sandi salah.');
      }
      return send(200, { token: makeToken(key, config.authSecret) });
    }

    const user = readToken((req.headers.authorization || '').replace(/^Bearer /, ''), config.authSecret);
    if (!Object.hasOwn(store.data.users, user)) throw new HttpError(401, 'Akun tidak ditemukan. Silakan daftar lagi.');
    apiLimit.check(user);

    if (method === 'GET' && path === '/me') {
      return send(200, { ...usageInfo(user), provider: provider.name, features: provider.features });
    }

    if (method === 'GET' && path === '/voices') {
      const all = await provider.voices();
      const voices = all
        .map((v) => ({ ...v, mine: own(store.data.voices, v.id, user) }))
        .filter((v) => v.mine || SHARED_CATEGORIES.includes(v.category));
      return send(200, { voices });
    }

    if (method === 'POST' && path === '/tts') {
      const b = await readJson(req);
      const text = str(b.text, 'Teks', 1, 20000);
      const voiceId = str(b.voiceId, 'Suara', 1, 100);
      const owner = Object.hasOwn(store.data.voices, voiceId) ? store.data.voices[voiceId] : null;
      if (owner && owner !== user) throw new HttpError(403, 'Suara ini milik pengguna lain.');
      const audio = await charge(user, 'chars', text.length, config.charLimit, () =>
        provider.tts({
          text,
          voiceId,
          model: b.model,
          style: b.style,
          speed: range(b.speed, 0.7, 1.2),
          stability: range(b.stability, 0, 1),
          expression: range(b.expression, 0, 1),
          format: b.format === 'wav' ? 'wav' : 'mp3',
        }),
      );
      return sendAudio(audio);
    }

    if (method === 'POST' && path === '/voice-design') {
      const b = await readJson(req);
      const description = str(b.description, 'Deskripsi suara', 20, 1000);
      const text = b.text ? str(b.text, 'Teks contoh', 100, 1000) : undefined;
      // Biaya kuota: panjang teks contoh, atau 500 jika dibuat otomatis.
      const previews = await charge(user, 'chars', text?.length ?? 500, config.charLimit, () =>
        provider.design({ description, text }),
      );
      return send(200, { previews });
    }

    if (method === 'POST' && path === '/voice-design/save') {
      const b = await readJson(req);
      checkVoiceSlot(user);
      const voice = await provider.saveDesign({
        name: str(b.name, 'Nama suara', 1, 60),
        description: str(b.description, 'Deskripsi suara', 20, 1000),
        previewId: str(b.previewId, 'Pratinjau', 1, 200),
      });
      store.data.voices[voice.id] = user;
      store.save();
      return send(200, voice);
    }

    if (method === 'POST' && path === '/voice-clone') {
      if (url.searchParams.get('consent') !== 'true') {
        throw new HttpError(400, 'Anda harus menyatakan bahwa suara ini milik Anda atau Anda punya izin.');
      }
      const name = str(url.searchParams.get('name'), 'Nama suara', 1, 60);
      const speaker = str(url.searchParams.get('speaker'), 'Nama pemilik suara', 2, 80);
      const mime = req.headers['content-type'] || '';
      if (!/^audio\//.test(mime)) throw new HttpError(415, 'Unggah file audio.');
      checkVoiceSlot(user);
      const file = await readBody(req, config.maxUpload);
      if (file.length < 1000) throw new HttpError(400, 'Rekaman terlalu pendek.');
      const voice = await provider.clone({ name, file, mime, fileName: url.searchParams.get('fileName') || 'sample' });
      store.data.voices[voice.id] = user;
      store.data.consents.push({ user, speaker, voiceId: voice.id, at: new Date().toISOString() });
      store.save();
      return send(200, voice);
    }

    const voiceMatch = path.match(/^\/voices\/([\w-]+)$/);
    if (method === 'DELETE' && voiceMatch) {
      const id = voiceMatch[1];
      if (!own(store.data.voices, id, user)) throw new HttpError(403, 'Anda hanya bisa menghapus suara buatan sendiri.');
      await provider.deleteVoice(id);
      delete store.data.voices[id];
      store.save();
      return send(200, { ok: true });
    }

    if (method === 'POST' && path === '/dub') {
      const targetLang = url.searchParams.get('targetLang');
      if (!DUB_LANGS.includes(targetLang)) throw new HttpError(400, 'Bahasa tujuan tidak didukung.');
      if (url.searchParams.get('consent') !== 'true') throw new HttpError(400, 'Nyatakan bahwa Anda berhak memakai file ini.');
      const mime = req.headers['content-type'] || '';
      if (!/^(audio|video)\//.test(mime)) throw new HttpError(415, 'Unggah file audio atau video.');
      const file = await readBody(req, config.maxUpload);
      const job = await charge(user, 'dubs', 1, config.dubLimit, () =>
        provider.dubCreate({ file, mime, targetLang, fileName: url.searchParams.get('fileName') || 'media' }),
      );
      store.data.dubs[job.id] = user;
      store.save();
      return send(200, job);
    }

    const dubMatch = path.match(/^\/dub\/([\w-]+)(\/audio)?$/);
    if (dubMatch) {
      const [, id, wantsAudio] = dubMatch;
      if (!own(store.data.dubs, id, user)) throw new HttpError(404, 'Proyek dubbing tidak ditemukan.');
      if (method === 'GET' && !wantsAudio) return send(200, await provider.dubStatus(id));
      if (method === 'GET') {
        const lang = url.searchParams.get('lang');
        if (!DUB_LANGS.includes(lang)) throw new HttpError(400, 'Bahasa tidak didukung.');
        return sendAudio(await provider.dubAudio(id, lang));
      }
      if (method === 'DELETE' && !wantsAudio) {
        await provider.dubDelete(id);
        delete store.data.dubs[id];
        store.save();
        return send(200, { ok: true });
      }
    }

    throw new HttpError(404, 'Alamat tidak ditemukan.');
  }

  const server = createServer(async (req, res) => {
    try {
      await route(req, res, new URL(req.url, 'http://localhost'));
    } catch (e) {
      const status = e instanceof HttpError ? e.status : 500;
      if (status === 500) console.error(e);
      if (res.headersSent) return res.end();
      res.writeHead(status, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ error: status === 500 ? 'Terjadi kesalahan di server.' : e.message }));
    }
  });
  server.requestTimeout = 600_000;
  return server;
}
