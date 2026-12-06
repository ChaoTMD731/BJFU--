const views = ['regions', 'monitor', 'warnings', 'resources', 'operations', 'reports', 'accounts', 'feedback'] as const;
export type View = typeof views[number];
export type Params = Record<string, string>;
export function href(view: View, params: Params = {}) {
  const query = new URLSearchParams(Object.entries(params).filter(([, value]) => value));
  return '#' + view + (query.size ? '?' + query : '');
}
export function route(home: View = 'regions') {
  const [key, search] = location.hash.slice(1).split('?');
  const view = views.find((candidate) => candidate === key) ?? home;
  const params: Params = {};
  new URLSearchParams(search).forEach((value, name) => {
    params[name] = value;
  });
  return { view, params };
}
export function go(view: View, params: Params = {}) {
  location.hash = href(view, params);
}
