import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ApiError, api, errorMessage } from "../api";
import { useAuth } from "../auth";
import { Field } from "../components/Field";

export function AuthPage({ mode }: { mode: "login" | "signup" }) {
  const isSignup = mode === "signup";
  const { start } = useAuth();
  const navigate = useNavigate();
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const text = (name: string) => String(form.get(name));
    setBusy(true);
    setError(null);
    try {
      const response = isSignup
        ? await api.signup(text("fullName"), text("email"), text("password"))
        : await api.login(text("email"), text("password"));
      start(response);
      navigate("/", { replace: true });
    } catch (e) {
      setError(e);
      setBusy(false);
    }
  }

  const fieldErrors = error instanceof ApiError ? error.fieldErrors : [];
  return (
    <main className="auth">
      <h1>
        <img src="/icon.svg" alt="" width="40" height="40" /> ClassSync
      </h1>
      <p className="lead">Your week of classes in one place, with clashes spotted for you.</p>
      <form className="card" onSubmit={submit}>
        <h2>{isSignup ? "Create your account" : "Log in"}</h2>
        {error !== null && (
          <p className="notice error" role="alert">
            {errorMessage(error)}
          </p>
        )}
        {isSignup && (
          <Field label="Full name" name="fullName" errors={fieldErrors} autoComplete="name" maxLength={100} required />
        )}
        <Field label="Email" name="email" errors={fieldErrors} type="email" autoComplete="email" required />
        <Field
          label="Password"
          name="password"
          errors={fieldErrors}
          type="password"
          autoComplete={isSignup ? "new-password" : "current-password"}
          hint={isSignup ? "At least 8 characters" : undefined}
          minLength={isSignup ? 8 : undefined}
          required
        />
        <button className="primary" disabled={busy}>
          {isSignup ? "Create account" : "Log in"}
        </button>
      </form>
      <p>
        {isSignup ? "Already have an account? " : "New here? "}
        <Link to={isSignup ? "/login" : "/signup"}>{isSignup ? "Log in" : "Create an account"}</Link>
      </p>
    </main>
  );
}
