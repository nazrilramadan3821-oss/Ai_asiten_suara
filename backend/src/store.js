import { mkdirSync, readFileSync, writeFileSync, renameSync } from 'node:fs';
import { join } from 'node:path';

/** Penyimpanan JSON sederhana, cukup untuk pemakaian pribadi/kelompok kecil. */
export class Store {
  constructor(dir) {
    mkdirSync(dir, { recursive: true });
    this.file = join(dir, 'db.json');
    try {
      this.data = JSON.parse(readFileSync(this.file, 'utf8'));
    } catch (e) {
      if (e.code !== 'ENOENT') throw e;
      this.data = { users: {}, usage: {}, voices: {}, dubs: {}, consents: [] };
    }
  }

  save() {
    writeFileSync(this.file + '.tmp', JSON.stringify(this.data), { mode: 0o600 });
    renameSync(this.file + '.tmp', this.file);
  }

  usage(user) {
    const month = new Date().toISOString().slice(0, 7);
    let u = this.data.usage[user];
    if (!u || u.month !== month) u = this.data.usage[user] = { month, chars: 0, dubs: 0 };
    return u;
  }
}
