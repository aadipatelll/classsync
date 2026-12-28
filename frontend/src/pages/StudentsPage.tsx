import { useCallback, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api } from "../api";
import { PagedTable } from "../components/PagedTable";

export function StudentsPage() {
  const [search, setSearch] = useState("");
  const load = useCallback((page: number) => api.students(search, page), [search]);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSearch(String(new FormData(event.currentTarget).get("search")).trim());
  }

  return (
    <>
      <div className="page-head">
        <h1>Students</h1>
        <form role="search" onSubmit={submit}>
          <input type="search" name="search" aria-label="Search by name or email" placeholder="Name or email" maxLength={100} />
          <button>Search</button>
        </form>
      </div>
      <PagedTable
        key={search}
        load={load}
        columns={["Name", "Email", "Joined"]}
        empty={search ? `No students match “${search}”.` : "No students have signed up yet."}
        row={(student) => (
          <>
            <td>
              <Link to={`/students/${student.id}`}>{student.fullName}</Link>
            </td>
            <td>{student.email}</td>
            <td>{new Date(student.createdAt).toLocaleDateString()}</td>
          </>
        )}
      />
    </>
  );
}
