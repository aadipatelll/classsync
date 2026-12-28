import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { api, DAYS, errorMessage, type CourseInput, type Day, type MeetingCheck } from "../api";
import { dayName } from "../calendar";
import { parseCourseText, type CourseDraft, type Meeting } from "../courseText";
import { readText } from "../ocr";
import { Field } from "./Field";

const toInputs = (draft: CourseDraft): CourseInput[] =>
  draft.meetings.map((meeting) => ({
    code: draft.code,
    title: draft.title,
    ...meeting,
    location: meeting.location || null,
  }));

/** Reads a course from a screenshot, lets the user correct it, and checks it against the saved schedule. */
export function ScreenshotPanel({ studentId, onAdded }: { studentId: number; onAdded: () => void }) {
  const fileInput = useRef<HTMLInputElement>(null);
  const latestRead = useRef(0);
  const [preview, setPreview] = useState<string | null>(null);
  const [draft, setDraft] = useState<CourseDraft | null>(null);
  const [checks, setChecks] = useState<MeetingCheck[] | null>(null);
  const [reading, setReading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ kind: "error" | "ok"; text: string } | null>(null);

  const read = useCallback(async (file: File) => {
    const thisRead = ++latestRead.current; // a newer screenshot replaces one that is still being read
    setPreview(URL.createObjectURL(file));
    setDraft(null);
    setChecks(null);
    setMessage(null);
    setReading(true);
    try {
      const found = parseCourseText(await readText(file));
      if (thisRead !== latestRead.current) return;
      setDraft(found);
      if (found.meetings.length === 0) {
        setMessage({ kind: "error", text: "No days and times found. Try a sharper screenshot, or add them below." });
      }
    } catch {
      if (thisRead === latestRead.current) {
        setMessage({ kind: "error", text: "This image could not be read. Use a PNG, JPG or WebP screenshot." });
      }
    } finally {
      if (thisRead === latestRead.current) setReading(false);
    }
  }, []);

  useEffect(() => () => void (preview && URL.revokeObjectURL(preview)), [preview]);

  // Screenshots are usually on the clipboard, so Ctrl+V works anywhere on the page.
  useEffect(() => {
    const onPaste = (event: ClipboardEvent) => {
      const image = [...(event.clipboardData?.files ?? [])].find((file) => file.type.startsWith("image/"));
      if (image) void read(image);
    };
    document.addEventListener("paste", onPaste);
    return () => document.removeEventListener("paste", onPaste);
  }, [read]);

  /** Any edit makes the last answer outdated, so hide it. */
  function change(next: CourseDraft) {
    setDraft(next);
    setChecks(null);
    setMessage(null);
  }

  const changeMeeting = (index: number, values: Partial<Meeting>) =>
    draft && change({ ...draft, meetings: draft.meetings.map((m, i) => (i === index ? { ...m, ...values } : m)) });

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setMessage(null);
    try {
      await action();
    } catch (e) {
      setMessage({ kind: "error", text: errorMessage(e) });
    } finally {
      setBusy(false);
    }
  }

  function check(event: FormEvent) {
    event.preventDefault();
    if (draft) void run(async () => setChecks(await api.checkConflicts(studentId, toInputs(draft))));
  }

  const add = () =>
    draft &&
    run(async () => {
      await api.createCourses(studentId, toInputs(draft));
      setDraft(null);
      setChecks(null);
      setPreview(null);
      setMessage({ kind: "ok", text: `Added ${draft.code} to the schedule.` });
      onAdded();
    });

  const clashes = checks?.filter((c) => c.conflicts.length > 0) ?? [];
  return (
    <section className="card screenshot" aria-label="Check a course from a screenshot">
      <div className="panel-head">
        <div>
          <h2>Check a course from a screenshot</h2>
          <p className="muted">
            Paste a screenshot of a course with Ctrl+V, or choose an image, to see if it fits this schedule. The image
            stays in your browser.
          </p>
        </div>
        <input
          ref={fileInput}
          type="file"
          accept="image/*"
          hidden
          data-testid="screenshot-file"
          onChange={(event) => {
            const file = event.target.files?.[0];
            event.target.value = "";
            if (file) void read(file);
          }}
        />
        <button onClick={() => fileInput.current?.click()} disabled={reading}>
          {reading ? "Reading…" : "Choose image"}
        </button>
      </div>

      {preview && <img src={preview} alt="Your screenshot" />}
      {draft && (
        <form className="draft" onSubmit={check}>
          <p className="muted">Compare this with your screenshot and fix anything that was misread.</p>
          <div className="row">
            <Field
              label="Course code"
              name="code"
              errors={[]}
              value={draft.code}
              onChange={(e) => change({ ...draft, code: e.target.value })}
              maxLength={20}
              required
            />
            <Field
              label="Course title"
              name="title"
              errors={[]}
              value={draft.title}
              onChange={(e) => change({ ...draft, title: e.target.value })}
              maxLength={200}
              required
            />
          </div>
          {draft.meetings.map((meeting, index) => (
            <fieldset key={index} aria-label={`Meeting ${index + 1}`}>
              <select
                aria-label="Day"
                value={meeting.day}
                onChange={(e) => changeMeeting(index, { day: e.target.value as Day })}
              >
                {DAYS.map((day) => (
                  <option key={day} value={day}>
                    {dayName(day)}
                  </option>
                ))}
              </select>
              <input
                type="time"
                aria-label="Starts"
                value={meeting.startTime}
                onChange={(e) => changeMeeting(index, { startTime: e.target.value })}
                required
              />
              <input
                type="time"
                aria-label="Ends"
                value={meeting.endTime}
                onChange={(e) => changeMeeting(index, { endTime: e.target.value })}
                required
              />
              <input
                aria-label="Room"
                placeholder="Room (optional)"
                value={meeting.location}
                onChange={(e) => changeMeeting(index, { location: e.target.value })}
                maxLength={100}
              />
              <button
                type="button"
                aria-label={`Remove meeting ${index + 1}`}
                onClick={() => change({ ...draft, meetings: draft.meetings.filter((_, i) => i !== index) })}
              >
                Remove
              </button>
            </fieldset>
          ))}
          <div className="actions">
            <button className="primary" disabled={busy || draft.meetings.length === 0}>
              Check for conflicts
            </button>
            <button
              type="button"
              onClick={() =>
                change({
                  ...draft,
                  meetings: [...draft.meetings, { day: "MONDAY", startTime: "09:00", endTime: "10:00", location: "" }],
                })
              }
            >
              Add a time
            </button>
          </div>
        </form>
      )}

      <div aria-live="polite">
        {message && <p className={`notice ${message.kind}`}>{message.text}</p>}
        {checks && draft && (
          <div className={`notice ${clashes.length > 0 ? "warning" : "ok"}`}>
            <h2>{clashes.length > 0 ? `${draft.code} conflicts with this schedule` : `${draft.code} fits this schedule`}</h2>
            {clashes.length > 0 && (
              <ul>
                {clashes.flatMap(({ meeting, conflicts }) =>
                  conflicts.map((course) => (
                    <li key={`${meeting.day}-${meeting.startTime}-${course.id}`}>
                      <span>
                        {dayName(meeting.day)} {meeting.startTime}–{meeting.endTime} overlaps{" "}
                        <strong>{course.code}</strong> ({course.startTime}–{course.endTime})
                      </span>
                    </li>
                  )),
                )}
              </ul>
            )}
            <button onClick={add} disabled={busy}>
              {clashes.length > 0 ? "Add anyway" : "Add to schedule"}
            </button>
          </div>
        )}
      </div>
    </section>
  );
}
