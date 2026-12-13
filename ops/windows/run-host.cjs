const { spawn } = require('node:child_process');
const { existsSync, readFileSync, writeFileSync, mkdirSync } = require('node:fs');
const { connect } = require('node:net');
const { join, resolve } = require('node:path');
const { setTimeout: delay } = require('node:timers/promises');

const repo = resolve(__dirname, '../..');
const state = join(process.env.LOCALAPPDATA, 'LinCaoHost');
const accessCodePath = join(state, 'remote-access-security-code.txt');
const settingsPath = join(state, 'host.json');
let interrupted = false;

function start(executable, args, name, env = process.env) {
  const child = spawn(executable, args, { cwd: repo, stdio: 'inherit', env });
  child.on('error', (error) => console.error(`${name} 启动失败：${error.message}`));
  return child;
}

function hasDatabase() {
  return new Promise((resolve) => {
    const socket = connect(3307, '127.0.0.1');
    const finish = (ready) => { socket.destroy(); resolve(ready); };
    socket.once('connect', () => finish(true));
    socket.once('error', () => finish(false));
    socket.setTimeout(1500, () => finish(false));
  });
}

async function hasApi(apiUrl) {
  try {
    const response = await fetch(`${apiUrl}/actuator/health`, { signal: AbortSignal.timeout(1800) });
    return response.ok && (await response.json()).status === 'UP';
  } catch {
    return false;
  }
}

async function waitUntilReady(check, child, service) {
  const end = Date.now() + 45000;
  do {
    if (await check()) return;
    if (child.exitCode !== null || child.signalCode !== null || !child.pid) break;
    await delay(750);
  } while (!interrupted && Date.now() < end);
  throw new Error(`${service} 未就绪，请查看本窗口中的日志。`);
}

function createTrafficPolicy() {
  const code = readFileSync(accessCodePath, 'utf8').trim();
  if (!/^[A-Za-z0-9_-]{24}$/.test(code)) throw new Error(`远程安全码文件格式不正确：${accessCodePath}`);
  const header = 'x-lincao-access';
  const policy = {
    on_http_request: [
      {
        expressions: [`!('${header}' in req.headers) || req.headers['${header}'] != ['${code}']`],
        actions: [{ type: 'custom-response', config: {
          status_code: 403, headers: { 'content-type': 'application/json; charset=utf-8' },
          body: JSON.stringify({ code: 'SHARE_0403', message: '非局域网访问身份验证安全码有误，请重新打开客户端输入。' }),
        } }],
      },
      {
        expressions: ["!(req.url.path.startsWith('/api/v1/') || req.url.path == '/actuator/health')"],
        actions: [{ type: 'custom-response', config: { status_code: 404, body: 'Not Found' } }],
      },
      { actions: [{ type: 'remove-headers', config: { headers: [header] } }] },
    ],
  };
  const path = join(state, 'traffic-policy.json');
  writeFileSync(path, JSON.stringify(policy, null, 2));
  return path;
}

async function run() {
  const config = JSON.parse(readFileSync(settingsPath, 'utf8').replace(/^\uFEFF/, ''));
  const apiPort = config.apiPort ?? 8080;
  if (!Number.isInteger(apiPort) || apiPort < 1024 || apiPort > 65535) throw new Error('后端端口配置无效。');
  const apiUrl = `http://127.0.0.1:${apiPort}`;
  const isApiReady = () => hasApi(apiUrl);
  if (!await hasDatabase()) {
    if (interrupted) return;
    if (!existsSync(join(config.mysqlDataDir, 'ibdata1')) || !existsSync(join(config.mysqlDataDir, 'lincao'))) {
      throw new Error(`找不到已初始化的项目数据库：${config.mysqlDataDir}`);
    }
    const db = start(join(config.mysqlHome, 'bin', 'mysqld.exe'), [
      `--basedir=${config.mysqlHome}`, `--datadir=${config.mysqlDataDir}`, '--port=3307',
      `--bind-address=${process.env.LINCAO_DB_BIND || '127.0.0.1'}`, '--mysqlx=0', '--console',
    ], 'MySQL');
    await waitUntilReady(hasDatabase, db, 'MySQL');
  }

  if (!await isApiReady()) {
    if (interrupted) return;
    const jar = config.apiJar ?? join(repo, 'apps', 'api', 'target', 'lincao-api-0.1.0.jar');
    if (!existsSync(jar)) throw new Error(`找不到后端 JAR：${jar}`);
    const api = start(config.java, ['-Duser.timezone=UTC', '-jar', jar,
      '--server.address=127.0.0.1', `--server.port=${apiPort}`], '后端', {
      ...process.env,
      LINCAO_REMOTE_ACCESS_CODE_FILE: accessCodePath,
      LINCAO_REGISTRATION_CONTACT: config.registrationContact ?? '',
    });
    await waitUntilReady(isApiReady, api, '后端');
  }
  console.log(`本机后端已启动：${apiUrl}`);
  if (interrupted || process.argv.includes('--local-only')) return;

  const remote = new URL(config.publicUrl);
  if (remote.protocol !== 'https:' || remote.username || remote.password || remote.href !== remote.origin + '/') {
    throw new Error('ngrok 地址必须是 HTTPS 服务地址。');
  }
  mkdirSync(state, { recursive: true });
  const policy = createTrafficPolicy();
  console.log(`组员入口：${remote.origin}`);
  console.log(`非局域网访问身份验证安全码文件：${accessCodePath}`);
  console.log('请保持本窗口打开。');
  const gateway = start(config.ngrok, ['http', apiUrl, '--url', remote.origin, '--inspect=false',
    '--traffic-policy-file', policy, '--log', 'stdout', '--log-level', 'warn'], 'ngrok');
  await new Promise((resolve, reject) => {
    gateway.once('error', reject);
    gateway.once('exit', (code) => {
      if (interrupted || code === 0) resolve();
      else reject(new Error(`ngrok 已退出（代码 ${code}）。本机后端仍可单独使用。`));
    });
  });
}

process.once('SIGINT', () => { interrupted = true; });
process.once('SIGTERM', () => { interrupted = true; });
run().catch((error) => {
  if (interrupted) return;
  console.error(error.message);
  process.exitCode = 1;
  if (process.stdin.isTTY) {
    console.error('按 Enter 关闭。');
    process.stdin.once('data', () => process.stdin.pause());
    process.stdin.resume();
  }
});
