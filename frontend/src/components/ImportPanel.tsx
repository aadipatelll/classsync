import { useEffect, useRef, useState, type ChangeEvent } from "react";
import { api, errorMessage, type ImportJob } from "../api";

const POLL_MS = 600;

export function ImportPanel({ studentId, onImported }: { studentId: number; onImported: () => void }) {
  const fileInput = useRef<HTMLInputElement>(null);
  const [jobId, setJobId] = useState<string | null>(null);
  const [job, setJob] = useState<ImportJob | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);

  // Poll until the job ends. Each request starts only after the previous one is answered, so a slow server is
  // never flooded, and leaving the page stops the loop.
  useEffect(() => {
    if (!jobId) return;
    let cancelled = false;
    let timer: number | undefined;

    async function poll() {
      try {
        const latest = await api.importJob(studentId, jobId!);
        if (cancelled) return;
        setJob(latest);
        if (latest.status === "DONE") {
          onImported();
        } else if (latest.status !== "FAILED") {
          timer = window.setTimeout(poll, POLL_MS);
        }
      } catch (e) {
        if (!cancelled) setError(errorMessage(e));
      }
    }
    void poll();
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [jobId, studentId, onImported]);

  async function upload(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = ""; // lets the user pick the same file again after fixing it
    if (!file) return;
    setUploading(true);
    setError(null);
    setJob(null);
    setJobId(null);
    try {
      setJobId((await api.uploadCsv(studentId, file)).jobId);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setUploading(false);
    }
  }

  const working = uploading || (jobId !== null && !error && job?.status !== "DONE" && job?.status !== "FAILED");
  return (
    <section className="card import" aria-label="Import from CSV">
      <div>
        <h2>Import from CSV</h2>
        <p className="muted">
          Columns: <code>code, title, day, start_time, end_time, location</code>. One row per weekly meeting.{" "}
          <a href="/sample-courses.csv" download>
            Download a sample
          </a>
        </p>
      </div>
      <input ref={fileInput} type="file" accept=".csv,text/csv" hidden onChange={upload} data-testid="csv-file" />
      <button onClick={() => fileInput.current?.click()} disabled={working}>
        {working ? "Importing…" : "Choose file"}
      </button>

      <div className="import-result" aria-live="polite">
        {error && <p className="notice error">{error}</p>}
        {job && (
          <p className={`notice ${job.status === "FAILED" ? "error" : job.status === "DONE" ? "ok" : ""}`}>
            <span className={`status ${job.status}`}>{job.status}</span> {job.message ?? job.filename}
          </p>
        )}
        {job && job.errors.length > 0 && (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Row</th>
                  <th>Column</th>
                  <th>Problem</th>
                </tr>
              </thead>
              <tbody>
                {job.errors.map((rowError, index) => (
                  <tr key={index}>
                    <td>{rowError.row}</td>
                    <td>{rowError.column ?? "Whole row"}</td>
                    <td>{rowError.message}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}
