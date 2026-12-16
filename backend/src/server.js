import { loadEnvFile, readConfig } from './config.js';
import { Store } from './store.js';
import { createApp } from './app.js';
import { elevenlabs } from './providers/elevenlabs.js';
import { openai } from './providers/openai.js';

loadEnvFile();
let config;
try {
  config = readConfig();
} catch (e) {
  console.error(`Konfigurasi salah: ${e.message}`);
  process.exit(1);
}
const provider = { elevenlabs, openai }[config.provider](config);
createApp({ config, store: new Store(config.dataDir), provider }).listen(config.port, '0.0.0.0', () => {
  console.log(`NOVAVOICE backend berjalan di port ${config.port} (penyedia: ${provider.name})`);
});
