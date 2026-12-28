import { useEffect, useId, useRef, useState, type FormEvent } from "react";
import { ApiError, DAYS, api, errorMessage, type Course, type CourseInput, type Day } from "../api";
import { dayName } from "../calendar";
import { Field } from "./Field";

interface Props {
  studentId: number;
  course: Course | null; // null adds a new course
  onClose: () => void;
  onChanged: () => void; // closes the dialog and reloads the schedule
}

export function CourseDialog({ studentId, course, onClose, onChanged }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const dayId = useId();
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  // The native modal dialog handles focus, Escape and the backdrop.
  useEffect(() => dialog.current?.showModal(), []);

  async function run(action: () => Promise<unknown>) {
    setBusy(true);
    setError(null);
    try {
      await action();
      onChanged();
    } catch (e) {
      setError(e);
      setBusy(false);
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const text = (name: string) => String(form.get(name)).trim();
    const input: CourseInput = {
      code: text("code"),
      title: text("title"),
      day: text("day") as Day,
      startTime: text("startTime"),
      endTime: text("endTime"),
      location: text("location") || null,
    };
    void run(() => (course ? api.updateCourse(studentId, course, input) : api.createCourse(studentId, input)));
  }

  // Someone else saved first. Never retry with the newer version by itself: that would erase their change.
  const outdated = error instanceof ApiError && (error.code === "COURSE_CHANGED" || error.status === 404);
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : [];

  return (
    <dialog ref={dialog} onClose={onClose} aria-labelledby={`${dayId}-title`}>
      <form onSubmit={submit}>
        <h2 id={`${dayId}-title`}>{course ? `Edit ${course.code}` : "Add course"}</h2>
        {error !== null && (
          <p className="notice error" role="alert">
            {errorMessage(error)}{" "}
            {outdated && (
              <button type="button" onClick={onChanged}>
                Reload
              </button>
            )}
          </p>
        )}
        <Field label="Code" name="code" errors={fieldErrors} defaultValue={course?.code} maxLength={20} required />
        <Field label="Title" name="title" errors={fieldErrors} defaultValue={course?.title} maxLength={200} required />
        <div className="field">
          <label htmlFor={dayId}>Day</label>
          <select id={dayId} name="day" defaultValue={course?.day ?? "MONDAY"}>
            {DAYS.map((day) => (
              <option key={day} value={day}>
                {dayName(day)}
              </option>
            ))}
          </select>
        </div>
        <div className="row">
          <Field
            label="Start time"
            name="startTime"
            type="time"
            errors={fieldErrors}
            defaultValue={course?.startTime ?? "09:00"}
            required
          />
          <Field
            label="End time"
            name="endTime"
            type="time"
            errors={fieldErrors}
            defaultValue={course?.endTime ?? "10:00"}
            required
          />
        </div>
        <Field
          label="Location"
          name="location"
          errors={fieldErrors}
          defaultValue={course?.location ?? ""}
          maxLength={100}
          hint="Optional"
        />
        <div className="dialog-actions">
          {course && (
            <button
              type="button"
              className="danger"
              disabled={busy || outdated}
              onClick={() => {
                if (window.confirm(`Delete ${course.code} on ${dayName(course.day)}?`)) {
                  void run(() => api.deleteCourse(studentId, course));
                }
              }}
            >
              Delete
            </button>
          )}
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button className="primary" disabled={busy || outdated}>
            Save
          </button>
        </div>
      </form>
    </dialog>
  );
}
