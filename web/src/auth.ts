export interface AccountProfile {
  accountId: string;
  accountName: string;
  personId?: string | null;
  personName?: string | null;
  orgId: string;
  orgPath?: string;
  roles: string[];
}

const tokenKey = 'lincao.token';
export const getToken = () => localStorage.getItem(tokenKey);
export function saveSession(token: string) {
  localStorage.setItem(tokenKey, token);
}
export function clearSession() {
  localStorage.removeItem(tokenKey);
  localStorage.removeItem('lincao.account');
  window.dispatchEvent(new Event('session-ended'));
}
