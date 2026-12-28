import { useEffect, useState, type ReactNode } from "react";
import { errorMessage, type Page } from "../api";

interface Props<T> {
  load: (page: number) => Promise<Page<T>>; // must keep its identity between renders (useCallback)
  columns: string[];
  row: (item: T) => ReactNode;
  empty: string;
}

/** Used with a key that contains the filter, so that changing the filter starts again at the first page. */
export function PagedTable<T extends { id: string | number }>({ load, columns, row, empty }: Props<T>) {
  const [pageNumber, setPageNumber] = useState(0);
  const [data, setData] = useState<Page<T> | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false; // ignore an answer that arrives after the page has changed
    load(pageNumber)
      .then((page) => {
        if (cancelled) return;
        setData(page);
        setError(null);
      })
      .catch((e) => !cancelled && setError(errorMessage(e)));
    return () => {
      cancelled = true;
    };
  }, [load, pageNumber]);

  if (error)
    return (
      <p className="notice error" role="alert">
        {error}
      </p>
    );
  if (!data) return <p className="muted">Loading…</p>;
  if (data.items.length === 0) return <p className="muted">{empty}</p>;
  return (
    <>
      <div className="table-scroll card">
        <table>
          <thead>
            <tr>
              {columns.map((column) => (
                <th key={column}>{column}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {data.items.map((item) => (
              <tr key={item.id}>{row(item)}</tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="pager">
        <button disabled={pageNumber === 0} onClick={() => setPageNumber(pageNumber - 1)}>
          Previous
        </button>
        <span>
          Page {data.page + 1} of {data.totalPages} ({data.totalItems} in total)
        </span>
        <button disabled={pageNumber + 1 >= data.totalPages} onClick={() => setPageNumber(pageNumber + 1)}>
          Next
        </button>
      </div>
    </>
  );
}
