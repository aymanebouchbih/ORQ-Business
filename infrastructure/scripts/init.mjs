import {randomBytes} from 'node:crypto';
import {readFileSync,writeFileSync,existsSync} from 'node:fs';
const current=existsSync('.env');
const config=readFileSync(current?'.env':'.env.example','utf8');
if (/^POSTGRES_PASSWORD=\r?$/m.test(config)) {
  writeFileSync('.env',config.replace(/^POSTGRES_PASSWORD=\r?$/m,'POSTGRES_PASSWORD='+randomBytes(32).toString('hex')),{mode:0o600});
}
