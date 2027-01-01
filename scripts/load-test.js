// k6 script: students who mostly read their schedule, and sometimes add a course or import a file.
import http from "k6/http";
import { check, sleep } from "k6";

const BASE = __ENV.BASE_URL;
const STUDENTS = 10;

export const options = {
  scenarios: {
    students: { executor: "constant-vus", vus: Number(__ENV.USERS || 10), duration: __ENV.DURATION || "3m" },
  },
};

// Sign up once, so the test does not run into the login rate limit.
export function setup() {
  const run = Date.now();
  return Array.from({ length: STUDENTS }, (_, i) => {
    const body = JSON.stringify({
      email: `load-${run}-${i}@example.com`,
      password: "load-test-password",
      fullName: `Load Test ${i}`,
    });
    const response = http.post(`${BASE}/api/auth/signup`, body, { headers: { "Content-Type": "application/json" } });
    if (response.status !== 201) throw new Error(`signup failed: ${response.status} ${response.body}`);
    return { token: response.json("token"), id: response.json("user.id") };
  });
}

const DAYS = ["MON", "TUE", "WED", "THU", "FRI"];
const pick = (list) => list[Math.floor(Math.random() * list.length)];

export default function (students) {
  const student = pick(students);
  const url = `${BASE}/api/students/${student.id}`;
  const headers = { Authorization: `Bearer ${student.token}` };
  const code = `LT${Date.now() % 1e7}`;
  const dice = Math.random();

  if (dice < 0.04) {
    // One file in four has a mistake in it, so the dashboard shows rejected imports too.
    const day = Math.random() < 0.25 ? "NOTADAY" : pick(DAYS);
    const csv = `code,title,day,start_time,end_time,location\n${code},Imported,${day},08:00,09:00,Lab\n`;
    const response = http.post(`${url}/imports`, { file: http.file(csv, "load.csv", "text/csv") }, { headers });
    check(response, { "import accepted": (r) => r.status === 202 });
  } else if (dice < 0.1) {
    const course = { code, title: "Load test", day: pick(DAYS), startTime: "10:00", endTime: "11:00", location: "" };
    const response = http.post(`${url}/courses`, JSON.stringify(course), {
      headers: { ...headers, "Content-Type": "application/json" },
    });
    check(response, { "course created": (r) => r.status === 201 });
  } else {
    check(http.get(`${url}/schedule`, { headers }), { "schedule loaded": (r) => r.status === 200 });
  }
  sleep(0.2 + Math.random() * 0.3);
}
