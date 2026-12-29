// SPDX-License-Identifier: MIT
// Read-only localhost development catalog. Accepts explicit FWS1/FWS2 fixtures only, never request paths.
import { readFileSync, statSync } from 'node:fs';
import { basename } from 'node:path';
import { createServer } from 'node:http';
import { createHash } from 'node:crypto';

const files = process.argv.slice(2);
if (!files.length || files.length > 32) throw Error('Pass 1 to 32 .fwskin files');
const records = new Map(), catalog = [];
for (const file of files) {
  if (!file.endsWith('.fwskin') || !statSync(file).isFile() || statSync(file).size > 180224)
    throw Error('Expected a bounded .fwskin file');
  const body = readFileSync(file);
  if (body.length > 180224 || !['FWS1', 'FWS2'].includes(body.toString('latin1', 0, 4)))
    throw Error('Invalid FWS1/FWS2 file');
  const sha256 = createHash('sha256').update(body).digest('hex');
  records.set('/v1/assets/' + sha256, body);
  catalog.push({ name: basename(file, '.fwskin'), bytes: body.length, sha256 });
}
const index = Buffer.from(JSON.stringify(catalog));
const server = createServer({requestTimeout:5000,headersTimeout:5000,maxHeaderSize:4096}, (req, res) => {
  const listing = req.url === '/v1/catalog';
  const body = listing ? index : records.get(req.url);
  if (req.method !== 'GET' || !body) { res.writeHead(404).end(); return; }
  res.writeHead(200, {'Content-Type':listing?'application/json':'application/octet-stream',
    'Content-Length':body.length,'X-Content-Type-Options':'nosniff','Cache-Control':'no-store'});
  res.end(body);
});
server.maxConnections = 16;
server.listen(Number(process.env.SKIN_PORT ?? 0), '127.0.0.1', () => {
  console.log(JSON.stringify({port:server.address().port, catalog}));
});
process.on('SIGINT', () => server.close());
process.on('SIGTERM', () => server.close());
