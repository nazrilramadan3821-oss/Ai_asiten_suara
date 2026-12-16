// Dokumentasi: https://platform.openai.com/docs/guides/text-to-speech
import { request } from './request.js';
import { splitText, pcmToWav } from '../text.js';
import { HttpError } from '../errors.js';

const VOICES = ['alloy', 'ash', 'ballad', 'coral', 'echo', 'fable', 'nova', 'onyx', 'sage', 'shimmer'];
const STYLE_TEXT = {
  santai: 'santai dan ramah',
  formal: 'formal dan jelas',
  narasi: 'seperti narator video',
  berita: 'seperti pembaca berita',
  cerita: 'seperti pendongeng yang ekspresif',
  iklan: 'bersemangat seperti iklan',
};

export function openai(config, fetchFn = fetch, retry = { retries: 2 }) {
  const unsupported = async () => {
    throw new HttpError(501, 'Fitur ini tidak didukung penyedia OpenAI. Gunakan TTS_PROVIDER=elevenlabs.');
  };
  return {
    name: 'openai',
    features: { design: false, clone: false, dub: false, models: ['gpt-4o-mini-tts'] },

    async voices() {
      return VOICES.map((v) => ({ id: v, name: v, category: 'premade', gender: '', age: '', description: '', previewUrl: '' }));
    },

    async tts({ text, voiceId, style, speed, format }) {
      const parts = [];
      for (const input of splitText(text, 1500)) {
        const res = await request(
          fetchFn,
          'https://api.openai.com/v1/audio/speech',
          {
            method: 'POST',
            headers: { authorization: `Bearer ${config.openaiKey}`, 'content-type': 'application/json' },
            body: JSON.stringify({
              model: 'gpt-4o-mini-tts',
              voice: voiceId,
              input,
              instructions: `Bicara ${STYLE_TEXT[style] || STYLE_TEXT.santai}, dengan jeda alami. Kecepatan ${speed ?? 1}x.`,
              response_format: format === 'wav' ? 'pcm' : 'mp3',
            }),
          },
          retry,
        );
        parts.push(Buffer.from(await res.arrayBuffer()));
      }
      const audio = Buffer.concat(parts);
      return format === 'wav' ? { audio: pcmToWav(audio, 24000), mime: 'audio/wav' } : { audio, mime: 'audio/mpeg' };
    },

    design: unsupported,
    saveDesign: unsupported,
    clone: unsupported,
    deleteVoice: unsupported,
    dubCreate: unsupported,
    dubStatus: unsupported,
    dubAudio: unsupported,
    dubDelete: unsupported,
  };
}
