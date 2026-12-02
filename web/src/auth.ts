/** 登录态存储：token 与账号画像。仅存 localStorage，刷新后仍有效。 */
export interface AccountProfile {
  accountId: string;
  accountName: string;
  personId?: string | null;
  personName?: string | null;
  orgId: string;
  orgName?: string | null;
  orgPath: string;
  roles: string[];
}

const TOKEN_KEY = 'lincao.token';
const ACCOUNT_KEY = 'lincao.account';

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function getAccount(): AccountProfile | null {
  const raw = localStorage.getItem(ACCOUNT_KEY);
  return raw ? (JSON.parse(raw) as AccountProfile) : null;
}

export function saveSession(token: string, account: AccountProfile): void {
  localStorage.setItem(TOKEN_KEY, token);
  localStorage.setItem(ACCOUNT_KEY, JSON.stringify(account));
}

export function clearSession(): void {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(ACCOUNT_KEY);
}
