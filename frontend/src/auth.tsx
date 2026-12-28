import { createContext, use, useCallback, useMemo, useState, type ReactNode } from "react";
import { configureApi, type AuthResponse, type User } from "./api";

interface Session {
  token: string;
  expiresAt: number;
  user: User;
}

interface Auth {
  user: User | null;
  start: (response: AuthResponse) => void;
  logOut: () => void;
}

const KEY = "classsync.session";
const AuthContext = createContext<Auth | null>(null);

function readSession(): Session | null {
  try {
    const session = JSON.parse(sessionStorage.getItem(KEY) ?? "null") as Session | null;
    return session && session.expiresAt > Date.now() ? session : null;
  } catch {
    return null;
  }
}

/** sessionStorage survives a page reload but is cleared when the tab closes. */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState(readSession);

  const logOut = useCallback(() => {
    sessionStorage.removeItem(KEY);
    setSession(null);
  }, []);

  const start = useCallback((response: AuthResponse) => {
    const next = {
      token: response.token,
      expiresAt: Date.now() + response.expiresInSeconds * 1000,
      user: response.user,
    };
    sessionStorage.setItem(KEY, JSON.stringify(next));
    setSession(next);
  }, []);

  // Set during render, not in an effect: child effects run first and would send requests without the token.
  configureApi(session?.token ?? null, logOut);

  const value = useMemo(() => ({ user: session?.user ?? null, start, logOut }), [session, start, logOut]);
  return <AuthContext value={value}>{children}</AuthContext>;
}

export function useAuth(): Auth {
  const auth = use(AuthContext);
  if (!auth) throw new Error("useAuth must be used inside AuthProvider");
  return auth;
}
