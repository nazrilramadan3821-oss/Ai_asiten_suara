// Dokumentasi: https://elevenlabs.io/docs/api-reference
import { request } from './request.js';
import { splitText, pcmToWav, STYLES } from '../text.js';
import { HttpError } from '../errors.js';

const BASE = 'https://api.elevenlabs.io';
const PCM_RATE = 22050;

export function elevenlabs(config, fetchFn = fetch, retry = { retries: 2 }) {
  const call = (path, { method = 'GET', json, form } = {}, r) =>
    request(
      fetchFn,
      BASE + path,
      {
        method,
        headers: { 'xi-api-key': config.elevenKey, ...(json && { 'content-type': 'application/json' }) },
        body: json ? JSON.stringify(json) : form,
      },
      r,
    );
  const bytes = async (res) => Buffer.from(await res.arrayBuffer());
  const mapVoice = (v) => ({
    id: v.voice_id,
    name: v.name,
    category: v.category || '',
    gender: v.labels?.gender || '',
    age: v.labels?.age || '',
    description: v.description || v.labels?.description || '',
    previewUrl: v.preview_url || '',
  });

  return {
    name: 'elevenlabs',
    features: { design: true, clone: true, dub: true, models: ['eleven_multilingual_v2', 'eleven_v3'] },

    async voices() {
      const all = [];
      let token = '';
      for (let page = 0; page < 5; page++) {
        const q = new URLSearchParams({ page_size: '100', ...(token && { next_page_token: token }) });
        const j = await (await call(`/v2/voices?${q}`, {}, retry)).json();
        all.push(...j.voices.map(mapVoice));
        if (!j.has_more) break;
        token = j.next_page_token;
      }
      return all;
    },

    async tts({ text, voiceId, model, style, speed, stability, expression, format }) {
      const preset = STYLES[style] || STYLES.santai;
      const modelId = model === 'eleven_v3' ? 'eleven_v3' : 'eleven_multilingual_v2';
      const output = format === 'wav' ? `pcm_${PCM_RATE}` : 'mp3_44100_128';
      const chunks = splitText(text, 4000);
      const parts = [];
      for (let i = 0; i < chunks.length; i++) {
        const res = await call(
          `/v1/text-to-speech/${encodeURIComponent(voiceId)}?output_format=${output}`,
          {
            method: 'POST',
            json: {
              text: chunks[i],
              model_id: modelId,
              voice_settings: {
                // eleven_v3 hanya menerima 0, 0.5, atau 1.
                stability: modelId === 'eleven_v3' ? Math.round((stability ?? preset.stability) * 2) / 2 : (stability ?? preset.stability),
                similarity_boost: 0.75,
                style: expression ?? preset.style,
                speed: speed ?? preset.speed,
                use_speaker_boost: true,
              },
              // Menjaga intonasi antarpotongan (tidak didukung eleven_v3).
              ...(modelId === 'eleven_multilingual_v2' && {
                ...(i > 0 && { previous_text: chunks[i - 1].slice(-500) }),
                ...(i < chunks.length - 1 && { next_text: chunks[i + 1].slice(0, 500) }),
              }),
            },
          },
          retry,
        );
        parts.push(await bytes(res));
      }
      const audio = Buffer.concat(parts);
      return format === 'wav' ? { audio: pcmToWav(audio, PCM_RATE), mime: 'audio/wav' } : { audio, mime: 'audio/mpeg' };
    },

    async design({ description, text }) {
      const j = await (
        await call('/v1/text-to-voice/design?output_format=mp3_44100_128', {
          method: 'POST',
          json: {
            voice_description: description,
            model_id: 'eleven_multilingual_ttv_v2',
            ...(text ? { text } : { auto_generate_text: true }),
          },
        })
      ).json();
      return j.previews.map((p) => ({ previewId: p.generated_voice_id, audioBase64: p.audio_base_64 }));
    },

    async saveDesign({ name, description, previewId }) {
      const j = await (
        await call('/v1/text-to-voice', {
          method: 'POST',
          json: { voice_name: name, voice_description: description, generated_voice_id: previewId },
        })
      ).json();
      return { id: j.voice_id };
    },

    async clone({ name, file, fileName, mime }) {
      const form = new FormData();
      form.append('name', name);
      form.append('files', new Blob([file], { type: mime }), fileName);
      const j = await (await call('/v1/voices/add', { method: 'POST', form })).json();
      return { id: j.voice_id, requiresVerification: Boolean(j.requires_verification) };
    },

    async deleteVoice(id) {
      await call(`/v1/voices/${encodeURIComponent(id)}`, { method: 'DELETE' });
    },

    async dubCreate({ file, fileName, mime, targetLang }) {
      const form = new FormData();
      form.append('file', new Blob([file], { type: mime }), fileName);
      form.append('target_lang', targetLang);
      form.append('source_lang', 'auto');
      if (mime.startsWith('video/') && config.dubWatermark) form.append('watermark', 'true');
      const j = await (await call('/v1/dubbing', { method: 'POST', form })).json();
      return { id: j.dubbing_id, expectedSeconds: j.expected_duration_sec };
    },

    async dubStatus(id) {
      const j = await (await call(`/v1/dubbing/${encodeURIComponent(id)}`, {}, retry)).json();
      return { status: j.status, error: j.error || j.error_message || '' };
    },

    async dubAudio(id, lang) {
      const res = await call(`/v1/dubbing/${encodeURIComponent(id)}/audio/${encodeURIComponent(lang)}`, {}, retry);
      const mime = (res.headers.get('content-type') || 'audio/mpeg').split(';')[0];
      if (!/^(audio|video)\//.test(mime)) throw new HttpError(502, 'Hasil dubbing tidak berupa audio/video.');
      return { audio: await bytes(res), mime };
    },

    async dubDelete(id) {
      await call(`/v1/dubbing/${encodeURIComponent(id)}`, { method: 'DELETE' });
    },
  };
}
