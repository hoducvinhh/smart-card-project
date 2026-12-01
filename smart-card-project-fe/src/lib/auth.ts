import type { AdminLoginResponse } from "./types";

const TOKEN_KEY = "smartcard_admin_token";
const USER_KEY = "smartcard_admin_user";

export interface StoredAdminUser {
  username: string;
  fullName: string;
  role: string;
}

export function saveAdminSession(login: AdminLoginResponse) {
  if (typeof window === "undefined") return;
  localStorage.setItem(TOKEN_KEY, login.accessToken);
  localStorage.setItem(
    USER_KEY,
    JSON.stringify({
      username: login.username,
      fullName: login.fullName,
      role: login.role,
    })
  );
}

export function getAdminToken(): string | null {
  if (typeof window === "undefined") return null;
  return localStorage.getItem(TOKEN_KEY);
}

export function getAdminUser(): StoredAdminUser | null {
  if (typeof window === "undefined") return null;
  const raw = localStorage.getItem(USER_KEY);
  if (!raw) return null;
  try {
    return JSON.parse(raw) as StoredAdminUser;
  } catch {
    return null;
  }
}

export function clearAdminSession() {
  if (typeof window === "undefined") return;
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
}
