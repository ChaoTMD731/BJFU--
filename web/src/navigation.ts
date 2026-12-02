export type View = 'regions' | 'monitor' | 'reports' | 'accounts';
export type Params = Record<string, string>;
export function href(view: View, params: Params = {}) {
  const query = new URLSearchParams(Object.entries(params).filter(([, value]) => value));
  return '#' + view + (query.size ? '?' + query : '');
}
export function route(home: View = 'regions') {
  const [key, search] = location.hash.slice(1).split('?');
  const view: View =
    key === 'monitor' || key === 'reports' || key === 'regions' || key === 'accounts' ? key : home;
  const params: Params = {};
  new URLSearchParams(search).forEach((value, name) => {
    params[name] = value;
  });
  return { view, params };
}
export function go(view: View, params: Params = {}) {
  location.hash = href(view, params);
}
