import { lazy, Suspense, useCallback, useEffect, useState } from 'react';
import { Button } from 'antd';
import Login from './pages/Login';
import Monitor from './pages/Monitor';
import Regions from './pages/Regions';
import Accounts, { roleName } from './pages/Accounts';
import Reports from './pages/Reports';
import { api } from './api/client';
import { clearSession, getToken, type AccountProfile } from './auth';
import { href, route, type View } from './navigation';
import { Result, useQuery } from './query';

const Warnings = lazy(() => import('./pages/Warnings'));
const Resources = lazy(() => import('./pages/Resources'));
const Operations = lazy(() => import('./pages/Operations'));
const Feedback = lazy(() => import('./pages/Feedback'));

const titles: Record<View, string> = {
  accounts: '账号管理',
  regions: '管护片区',
  monitor: '环境监测',
  warnings: '灾害预警',
  resources: '资源管理',
  operations: '设备运维',
  reports: '统计报表',
  feedback: '公众反馈',
};
function Workspace({ account }: { account: AccountProfile }) {
  const admin = account.roles.includes('SYS_ADMIN');
  const ranger = !admin && account.roles.includes('RANGER');
  const publicUser = account.roles.includes('PUBLIC');
  const publicOnly = publicUser && !account.roles.some((role) => role !== 'PUBLIC');
  const home: View = publicOnly ? 'feedback' : admin
    ? 'accounts'
    : account.roles.includes('DATA_ADMIN')
      ? 'reports'
      : 'regions';
  const [locationState, setLocationState] = useState(() => route(home));
  useEffect(() => {
    const change = () => {
      setLocationState(route(home));
      window.scrollTo(0, 0);
    };
    window.addEventListener('hashchange', change);
    return () => window.removeEventListener('hashchange', change);
  }, [home]);
  const view = publicOnly ? 'feedback' : locationState.view;
  const params = view === locationState.view ? locationState.params : {};
  useEffect(() => {
    document.title = titles[view] + ' · 智慧林草系统';
  }, [view]);
  return (
    <>
      <header className="mast">
        <div className="bar">
          <b className="brand">智慧林草系统</b>
          <nav className="primary" aria-label="主导航">
            {(Object.keys(titles) as View[])
              .filter((key) => key === 'feedback' ? publicUser : !publicOnly && (key !== 'accounts' || admin))
              .map((key) => (
                <a key={key} aria-current={view === key ? 'page' : undefined} href={href(key)}>
                  {key === 'regions' && ranger ? '我的管护片区' : titles[key]}
                </a>
              ))}
          </nav>
          <div className="identity">
            <span>
              {account.roles.map(roleName).join(' / ')} · {account.accountName}
            </span>
            <button onClick={clearSession}>退出</button>
          </div>
        </div>
      </header>
      <main className="workspace" key={href(view, params)}>
        <Suspense fallback={<p role="status">正在加载页面…</p>}>
          {view === 'feedback' ? (
            publicUser ? <Feedback params={params} account={account} /> : <h1>公众反馈仅向公众账号开放</h1>
          ) : view === 'accounts' ? (
            admin ? (
              <Accounts params={params} />
            ) : (
              <h1>此页面仅向系统管理员开放</h1>
            )
          ) : view === 'regions' ? (
            <Regions params={params} ranger={ranger} />
          ) : view === 'monitor' ? (
            <Monitor params={params} />
          ) : view === 'warnings' ? (
            <Warnings params={params} account={account} />
          ) : view === 'resources' ? (
            <Resources params={params} account={account} />
          ) : view === 'operations' ? (
            <Operations params={params} account={account} />
          ) : (
            <Reports params={params} />
          )}
        </Suspense>
      </main>
    </>
  );
}
function Restore() {
  const state = useQuery(useCallback((s) => api.me(s), []));
  return state.data ? (
    <Workspace account={state.data} />
  ) : (
    <main className="workspace">
      <h1>正在确认登录状态</h1>
      <Result state={state}>{() => null}</Result>
      <Button onClick={clearSession}>返回登录</Button>
    </main>
  );
}
export default function App() {
  const [token, setToken] = useState(getToken);
  useEffect(() => {
    const sync = () => setToken(getToken());
    const ended = () => {
      history.replaceState(null, '', location.pathname + location.search);
      sync();
    };
    window.addEventListener('session-ended', ended);
    window.addEventListener('storage', sync);
    return () => {
      window.removeEventListener('session-ended', ended);
      window.removeEventListener('storage', sync);
    };
  }, []);
  return token ? <Restore key={token} /> : <Login onSuccess={() => setToken(getToken())} />;
}
