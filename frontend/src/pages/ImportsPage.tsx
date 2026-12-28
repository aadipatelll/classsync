import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import { api, type ImportStatus } from "../api";
import { PagedTable } from "../components/PagedTable";

const STATUSES: ImportStatus[] = ["QUEUED", "RUNNING", "DONE", "FAILED"];

export function ImportsPage() {
  const [status, setStatus] = useState<ImportStatus | "">("");
  const load = useCallback((page: number) => api.imports(status, page), [status]);

  return (
    <>
      <div className="page-head">
        <h1>Import history</h1>
        <label className="inline">
          Status{" "}
          <select value={status} onChange={(event) => setStatus(event.target.value as ImportStatus | "")}>
            <option value="">All</option>
            {STATUSES.map((s) => (
              <option key={s}>{s}</option>
            ))}
          </select>
        </label>
      </div>
      <PagedTable
        key={status}
        load={load}
        columns={["Status", "Student", "File", "Result", "Uploaded by", "When"]}
        empty="No imports to show."
        row={(job) => (
          <>
            <td>
              <span className={`status ${job.status}`}>{job.status}</span>
            </td>
            <td>
              <Link to={`/students/${job.studentId}`}>{job.studentName}</Link>
            </td>
            <td>{job.filename}</td>
            <td>{job.message ?? "Not finished yet"}</td>
            <td>{job.submittedBy}</td>
            <td>{new Date(job.createdAt).toLocaleString()}</td>
          </>
        )}
      />
    </>
  );
}
