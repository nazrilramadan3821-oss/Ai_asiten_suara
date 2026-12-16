import { existsSync, readFileSync } from 'node:fs';

export function loadEnvFile(path = '.env') {
  if (!existsSync(path)) return;
  for (const line of readFileSync(path, 'utf8').split('\n')) {
    const m = line.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*?)\s*$/);
    if (m && process.env[m[1]] === undefined) process.env[m[1]] = m[2].replace(/^["']|["']$/g, '');
  }
}

export function readConfig(env = process.env) {
  const num = (v, d) => (v === undefined || v === '' || Number.isNaN(Number(v)) ? d : Number(v));
  const config = {
    provider: env.TTS_PROVIDER || 'elevenlabs',
    elevenKey: env.ELEVENLABS_API_KEY || '',
    openaiKey: env.OPENAI_API_KEY || '',
    authSecret: env.AUTH_SECRET || '',
    inviteCode: env.INVITE_CODE || '',
    port: num(env.PORT, 8787),
    dataDir: env.DATA_DIR || './data',
    charLimit: num(env.MONTHLY_CHAR_LIMIT, 5000),
    dubLimit: num(env.MONTHLY_DUB_LIMIT, 2),
    maxVoices: num(env.MAX_VOICES_PER_USER, 3),
    maxUpload: num(env.MAX_UPLOAD_MB, 50) * 1024 * 1024,
    dubWatermark: env.DUB_WATERMARK !== 'false',
  };
  if (config.authSecret.length < 32) throw new Error('AUTH_SECRET wajib minimal 32 karakter.');
  if (!config.inviteCode) throw new Error('INVITE_CODE wajib diisi.');
  if (config.provider === 'elevenlabs' && !config.elevenKey) throw new Error('ELEVENLABS_API_KEY belum diisi.');
  if (config.provider === 'openai' && !config.openaiKey) throw new Error('OPENAI_API_KEY belum diisi.');
  if (!['elevenlabs', 'openai'].includes(config.provider)) throw new Error('TTS_PROVIDER harus elevenlabs atau openai.');
  return config;
}
