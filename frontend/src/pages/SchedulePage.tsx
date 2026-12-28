import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api, errorMessage, type Course, type Schedule } from "../api";
import { ConflictList } from "../components/ConflictList";
import { CourseDialog } from "../components/CourseDialog";
import { ImportPanel } from "../components/ImportPanel";
import { ScreenshotPanel } from "../components/ScreenshotPanel";
import { WeekCalendar } from "../components/WeekCalendar";

export function SchedulePage({ studentId, own = false }: { studentId: number; own?: boolean }) {
  const [schedule, setSchedule] = useState<Schedule | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState<Course | "new" | null>(null);

  const reload = useCallback(async () => {
    try {
      setSchedule(await api.schedule(studentId));
      setError(null);
    } catch (e) {
      setError(errorMessage(e));
    }
  }, [studentId]);

  useEffect(() => {
    void reload();
  }, [reload]);

  return (
    <>
      {!own && <Link to="/students">← All students</Link>}
      <div className="page-head">
        <h1>{own ? "My week" : (schedule?.studentName ?? "Schedule")}</h1>
        <button className="primary" onClick={() => setEditing("new")} disabled={!schedule}>
          Add course
        </button>
      </div>

      {error && (
        <p className="notice error" role="alert">
          {error}{" "}
          <button className="quiet" onClick={reload}>
            Try again
          </button>
        </p>
      )}
      {schedule && (
        <>
          <ConflictList schedule={schedule} onEdit={setEditing} />
          <WeekCalendar schedule={schedule} onSelect={setEditing} />
        </>
      )}
      {!schedule && !error && <p className="muted">Loading schedule…</p>}
      <ScreenshotPanel studentId={studentId} onAdded={reload} />
      <ImportPanel studentId={studentId} onImported={reload} />

      {editing && (
        <CourseDialog
          studentId={studentId}
          course={editing === "new" ? null : editing}
          onClose={() => setEditing(null)}
          onChanged={() => {
            setEditing(null);
            void reload();
          }}
        />
      )}
    </>
  );
}
