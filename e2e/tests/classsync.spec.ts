import { randomUUID } from "node:crypto";
import { expect, test, type APIRequestContext, type Page } from "@playwright/test";

const PASSWORD = "e2e-test-password";

interface Student {
  id: number;
  email: string;
  headers: { Authorization: string };
  session: string;
}

/** Every test makes its own student, so tests can run in parallel and in any order. */
async function createStudent(request: APIRequestContext): Promise<Student> {
  const email = `${randomUUID()}@e2e.dev`;
  const response = await request.post("/api/auth/signup", {
    data: { email, password: PASSWORD, fullName: "Grace Hopper" },
  });
  expect(response.status()).toBe(201);
  const { token, expiresInSeconds, user } = await response.json();
  const session = JSON.stringify({ token, expiresAt: Date.now() + expiresInSeconds * 1000, user });
  return { id: user.id, email, headers: { Authorization: `Bearer ${token}` }, session };
}

async function addCourse(request: APIRequestContext, student: Student, code: string, startTime: string, endTime: string) {
  const response = await request.post(`/api/students/${student.id}/courses`, {
    headers: student.headers,
    data: { code, title: `${code} lecture`, day: "MONDAY", startTime, endTime, location: null },
  });
  expect(response.status()).toBe(201);
  return response.json();
}

/** Starts with a saved session. Only the login test uses the form, because login attempts are rate limited. */
async function openSchedule(page: Page, student: Student) {
  await page.addInitScript((session) => sessionStorage.setItem("classsync.session", session), student.session);
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "My week" })).toBeVisible();
}

const csv = (...rows: string[]) => ({
  name: "courses.csv",
  mimeType: "text/csv",
  buffer: Buffer.from(["code,title,day,start_time,end_time,location", ...rows].join("\n")),
});

test("log in", async ({ page, request }) => {
  const student = await createStudent(request);

  await page.goto("/");
  await page.getByLabel("Email").fill(student.email);
  await page.getByLabel("Password").fill("wrong-password");
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page.getByRole("alert")).toHaveText("Email or password is incorrect.");

  await page.getByLabel("Password").fill(PASSWORD);
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page.getByRole("heading", { name: "My week" })).toBeVisible();

  await page.reload(); // the session survives a refresh
  await expect(page.getByText("Grace Hopper")).toBeVisible();

  await page.getByRole("button", { name: "Log out" }).click();
  await expect(page.getByRole("heading", { name: "Log in" })).toBeVisible();
});

test("import a CSV, after fixing the reported errors", async ({ page, request }) => {
  await openSchedule(page, await createStudent(request));
  const importer = page.getByRole("region", { name: "Import from CSV" });
  const calendar = page.getByRole("region", { name: "Weekly calendar" });

  await page.getByTestId("csv-file").setInputFiles(csv("CS101,Intro,MON,09:00,10:00,", "MA201,Algebra,TUE,11:00,10:00,"));
  await expect(importer.getByText("FAILED")).toBeVisible();
  await expect(importer.getByRole("row", { name: "3 end_time must be after the start time" })).toBeVisible();
  await expect(calendar.getByRole("button")).toHaveCount(0); // the valid row was not imported either

  await page.getByTestId("csv-file").setInputFiles(csv("CS101,Intro,MON,09:00,10:00,", "MA201,Algebra,TUE,11:00,12:00,"));
  await expect(importer.getByText("Imported 2 courses.")).toBeVisible();
  await expect(calendar.getByRole("button")).toHaveCount(2);
  await expect(page.getByText("No time conflicts this week.")).toBeVisible();
});

test("resolve a time conflict", async ({ page, request }) => {
  const student = await createStudent(request);
  await addCourse(request, student, "CS101", "09:00", "10:30");
  await addCourse(request, student, "MA201", "10:00", "11:00");
  await openSchedule(page, student);

  const conflicts = page.getByRole("region", { name: "Time conflicts" });
  await expect(conflicts).toContainText("CS101 and MA201 overlap on Monday, 10:00–10:30");

  await conflicts.getByRole("button", { name: "Edit MA201" }).click();
  await page.getByLabel("Start time").fill("10:30");
  await page.getByLabel("End time").fill("11:30");
  await page.getByRole("button", { name: "Save" }).click();

  await expect(page.getByText("No time conflicts this week.")).toBeVisible();
  await expect(conflicts).toHaveCount(0);
});

test("a second editor is told to reload instead of overwriting", async ({ page, request }) => {
  const student = await createStudent(request);
  const course = await addCourse(request, student, "CS101", "09:00", "10:00");
  await openSchedule(page, student);
  const calendar = page.getByRole("region", { name: "Weekly calendar" });
  await calendar.getByRole("button", { name: /CS101/ }).click();

  // While the dialog is open, the same course is saved from somewhere else.
  const other = await request.put(`/api/students/${student.id}/courses/${course.id}?version=${course.version}`, {
    headers: student.headers,
    data: { ...course, title: "Saved first" },
  });
  expect(other.status()).toBe(200);

  const dialog = page.getByRole("dialog");
  await dialog.getByLabel("Title").fill("Saved second");
  await dialog.getByRole("button", { name: "Save" }).click();
  await expect(dialog.getByRole("alert")).toContainText("This course was changed, please reload.");

  await dialog.getByRole("button", { name: "Reload" }).click();
  await expect(calendar.getByRole("button", { name: /Saved first/ })).toBeVisible();
});
