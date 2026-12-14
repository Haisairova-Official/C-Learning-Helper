// Keep the same explicit opt-in for development and the separately installed demo bundle.
import { fileURLToPath } from 'node:url';

const args = process.argv.slice(2);
process.env.CASSIST_OFFLINE_DEMO = args.includes('--test') ? '1' : '0';
const cli = new URL('./bin/vite.js', import.meta.resolve('vite/package.json'));
process.argv = [process.execPath, fileURLToPath(cli), ...args.filter(arg => arg !== '--test')];
await import(cli);
