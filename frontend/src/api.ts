export const DAYS = ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"] as const;
export type Day = (typeof DAYS)[number];

export interface User {
  id: number;
  email: string;
  fullName: string;
  role: "STUDENT" | "ADMIN";
}

export interface AuthResponse {
  token: string;
  expiresInSeconds: number;
  user: User;
}

export interface CourseInput {
  code: string;
  title: string;
  day: Day;
  startTime: string; // "HH:mm"
  endTime: string;
  location: string | null;
}

export interface Course extends CourseInput {
  id: number;
  version: number;
}

export interface Conflict {
  firstCourseId: number;
  secondCourseId: number;
  day: Day;
  overlapStart: string;
  overlapEnd: string;
}

export interface Schedule {
  studentId: number;
  studentName: string;
  courses: Course[];
  conflicts: Conflict[];
}

export interface MeetingCheck {
  meeting: CourseInput;
  conflicts: Course[];
}

export type ImportStatus = "QUEUED" | "RUNNING" | "DONE" | "FAILED";

export interface ImportJob {
  id: string;
  filename: string;
  status: ImportStatus;
  importedRows: number;
  message: string | null;
  errors: { row: number; column: string | null; message: string }[];
}

export interface ImportSummary {
  id: string;
  studentId: number;
  studentName: string;
  submittedBy: string;
  filename: string;
  status: ImportStatus;
  message: string | null;
  createdAt: string;
}

export interface StudentSummary {
  id: number;
  email: string;
  fullName: string;
  createdAt: string;
}

export interface Page<T> {
  items: T[];
  page: number;
  totalItems: number;
  totalPages: number;
}

/** The backend's error format. "code" is stable, so the UI checks that and never the message text. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly fieldErrors: { field: string; message: string }[] = [],
  ) {
    super(message);
  }
}

export function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : "Something went wrong. Please try again.";
}

let token: string | null = null;
let onUnauthorized: () => void = () => {};

/** Called by the auth provider, so this module does not need to know about React. */
export function configureApi(newToken: string | null, handleUnauthorized: () => void) {
  token = newToken;
  onUnauthorized = handleUnauthorized;
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers = new Headers();
  if (token) headers.set("Authorization", `Bearer ${token}`);
  const isFile = body instanceof FormData; // the browser sets the multipart header itself
  if (body !== undefined && !isFile) headers.set("Content-Type", "application/json");

  let response: Response;
  try {
    response = await fetch(`/api${path}`, {
      method,
      headers,
      body: isFile ? body : body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, "NETWORK", "Cannot reach the server. Check your connection and try again.");
  }

  if (response.ok) {
    return (response.status === 204 ? undefined : await response.json()) as T;
  }
  const error = await response.json().catch(() => null);
  if (response.status === 401 && token) onUnauthorized();
  throw new ApiError(
    response.status,
    error?.code ?? "UNKNOWN",
    error?.message ?? "The server is not available right now. Please try again.",
    error?.fieldErrors ?? [],
  );
}

const query = (params: Record<string, string | number>) =>
  new URLSearchParams(Object.entries(params).map(([key, value]) => [key, String(value)])).toString();

export const api = {
  login: (email: string, password: string) => request<AuthResponse>("POST", "/auth/login", { email, password }),
  signup: (fullName: string, email: string, password: string) =>
    request<AuthResponse>("POST", "/auth/signup", { fullName, email, password }),

  schedule: (studentId: number) => request<Schedule>("GET", `/students/${studentId}/schedule`),
  createCourse: (studentId: number, input: CourseInput) =>
    request<Course>("POST", `/students/${studentId}/courses`, input),
  /** Adds every meeting of a course, or none of them. */
  createCourses: (studentId: number, meetings: CourseInput[]) =>
    request<Course[]>("POST", `/students/${studentId}/courses/batch`, { meetings }),
  checkConflicts: (studentId: number, meetings: CourseInput[]) =>
    request<MeetingCheck[]>("POST", `/students/${studentId}/conflict-check`, { meetings }),
  /** Sends the version the user was looking at. The server answers 409 if the course has changed since. */
  updateCourse: (studentId: number, course: Course, input: CourseInput) =>
    request<Course>("PUT", `/students/${studentId}/courses/${course.id}?version=${course.version}`, input),
  deleteCourse: (studentId: number, course: Course) =>
    request<void>("DELETE", `/students/${studentId}/courses/${course.id}?version=${course.version}`),

  uploadCsv: (studentId: number, file: File) => {
    const form = new FormData();
    form.append("file", file);
    return request<{ jobId: string }>("POST", `/students/${studentId}/imports`, form);
  },
  importJob: (studentId: number, jobId: string) => request<ImportJob>("GET", `/students/${studentId}/imports/${jobId}`),

  students: (search: string, page: number) =>
    request<Page<StudentSummary>>("GET", `/admin/students?${query({ search, page })}`),
  imports: (status: ImportStatus | "", page: number) =>
    request<Page<ImportSummary>>("GET", `/admin/imports?${query(status ? { status, page } : { page })}`),
};
