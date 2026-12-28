import { Link, Navigate, NavLink, Route, Routes, useParams } from "react-router-dom";
import { useAuth } from "./auth";
import { AuthPage } from "./pages/AuthPage";
import { ImportsPage } from "./pages/ImportsPage";
import { SchedulePage } from "./pages/SchedulePage";
import { StudentsPage } from "./pages/StudentsPage";

/** Hiding admin pages here is only for convenience. The server checks the role on every request. */
export function App() {
  const { user, logOut } = useAuth();

  if (!user) {
    return (
      <Routes>
        <Route path="/signup" element={<AuthPage key="signup" mode="signup" />} />
        <Route path="*" element={<AuthPage key="login" mode="login" />} />
      </Routes>
    );
  }

  const isAdmin = user.role === "ADMIN";
  return (
    <>
      <header className="topbar">
        <Link to="/" className="brand">
          <img src="/icon.svg" alt="" width="26" height="26" /> ClassSync
        </Link>
        {isAdmin && (
          <nav aria-label="Admin">
            <NavLink to="/students">Students</NavLink>
            <NavLink to="/imports">Import history</NavLink>
          </nav>
        )}
        <span className="who">{user.fullName}</span>
        <button className="quiet" onClick={logOut}>
          Log out
        </button>
      </header>
      <main>
        <Routes>
          {isAdmin ? (
            <>
              <Route path="/students" element={<StudentsPage />} />
              <Route path="/students/:studentId" element={<StudentSchedule />} />
              <Route path="/imports" element={<ImportsPage />} />
              <Route path="*" element={<Navigate to="/students" replace />} />
            </>
          ) : (
            <>
              <Route path="/" element={<SchedulePage studentId={user.id} own />} />
              <Route path="*" element={<Navigate to="/" replace />} />
            </>
          )}
        </Routes>
      </main>
    </>
  );
}

function StudentSchedule() {
  const studentId = Number(useParams().studentId);
  // The key gives each student fresh state, so one student's data never flashes on another's page.
  return <SchedulePage key={studentId} studentId={studentId} />;
}
