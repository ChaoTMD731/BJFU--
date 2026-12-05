const { readFileSync } = require('node:fs');
const { request } = require('node:http');
const { createServer } = require('node:https');
const { isIPv4 } = require('node:net');

const [address, prefixText, portText, certificatePath] = process.argv.slice(2);
const prefix = Number(prefixText);
const port = Number(portText);
if (!isIPv4(address) || !Number.isInteger(prefix) || prefix < 1 || prefix > 32) {
  throw new Error('LAN gateway requires an IPv4 address and a prefix length from 1 to 32.');
}
const netmask = (0xffffffff << (32 - prefix)) >>> 0;
const ipv4Number = (ip) => ip.split('.').reduce((value, octet) => value * 256 + Number(octet), 0);
const subnet = ipv4Number(address) & netmask;
const hopByHop = ['connection', 'keep-alive', 'proxy-authenticate', 'proxy-authorization',
  'te', 'trailer', 'transfer-encoding', 'upgrade', 'x-lincao-access'];

function proxyHeaders(headers) {
  const connectionHeaders = (headers.connection ?? '').split(',').map((name) => name.trim().toLowerCase());
  return Object.fromEntries(Object.entries(headers).filter(([name]) =>
    !hopByHop.includes(name) && !connectionHeaders.includes(name)));
}

const tls = { pfx: readFileSync(certificatePath), passphrase: process.env.LINCAO_LAN_CERTIFICATE_PASSWORD };
createServer(tls, (incoming, outgoing) => {
  if (!isIPv4(incoming.socket.remoteAddress) || (ipv4Number(incoming.socket.remoteAddress) & netmask) !== subnet) {
    outgoing.writeHead(403).end();
    return;
  }
  if (!incoming.url.startsWith('/api/v1/') && incoming.url !== '/actuator/health') {
    outgoing.writeHead(404).end();
    return;
  }

  const headers = proxyHeaders(incoming.headers);
  headers.host = '127.0.0.1:8080';
  const upstream = request({ hostname: '127.0.0.1', port: 8080, method: incoming.method,
    path: incoming.url, headers, timeout: 15000 }, (response) => {
    outgoing.writeHead(response.statusCode, proxyHeaders(response.headers));
    response.pipe(outgoing);
  });
  upstream.on('timeout', () => upstream.destroy(new Error('Backend timed out')));
  upstream.on('error', () => {
    if (outgoing.headersSent) {
      outgoing.destroy();
      return;
    }
    outgoing.writeHead(502, { 'content-type': 'application/json; charset=utf-8' });
    outgoing.end('{"code":"CLIENT_0502","message":"后端暂时不可用"}');
  });
  outgoing.on('close', () => upstream.destroy());
  incoming.pipe(upstream);
}).listen(port, address, () => console.log(`LAN HTTPS ready on ${address}:${port}`));
