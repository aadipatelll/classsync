import { DAYS, type Course, type Day } from "./api";

export interface PlacedCourse {
  course: Course;
  lane: number; // 0 is the leftmost
  lanes: number; // how many lanes share the width
}

export const toMinutes = (time: string): number => {
  const [hours = 0, minutes = 0] = time.split(":").map(Number);
  return hours * 60 + minutes;
};

/**
 * Places one day's courses so that overlapping ones sit side by side. Courses are taken by start time and go into
 * the first free lane. A group ends when a course starts after everything before it has finished, so one
 * conflict in the morning does not make the afternoon's courses narrow.
 */
export function placeCourses(courses: Course[]): PlacedCourse[] {
  const sorted = [...courses].sort((a, b) => toMinutes(a.startTime) - toMinutes(b.startTime) || a.id - b.id);
  const placed: PlacedCourse[] = [];
  let group: PlacedCourse[] = [];
  let laneEnds: number[] = [];

  const closeGroup = () => {
    for (const item of group) item.lanes = laneEnds.length;
    placed.push(...group);
    group = [];
    laneEnds = [];
  };

  for (const course of sorted) {
    const start = toMinutes(course.startTime);
    if (laneEnds.every((end) => end <= start)) closeGroup();
    const free = laneEnds.findIndex((end) => end <= start);
    const lane = free === -1 ? laneEnds.length : free;
    laneEnds[lane] = toMinutes(course.endTime);
    group.push({ course, lane, lanes: 1 });
  }
  closeGroup();
  return placed;
}

/** Shows 8:00 to 18:00, and more only if a course needs it. */
export function visibleHours(courses: Course[]): { from: number; to: number } {
  return {
    from: Math.min(8, ...courses.map((c) => Math.floor(toMinutes(c.startTime) / 60))),
    to: Math.max(18, ...courses.map((c) => Math.ceil(toMinutes(c.endTime) / 60))),
  };
}

/** Weekdays always, plus a weekend day only when it has a course. */
export function visibleDays(courses: Course[]): Day[] {
  return DAYS.filter((day, index) => index < 5 || courses.some((course) => course.day === day));
}

export const dayName = (day: Day): string => day.charAt(0) + day.slice(1).toLowerCase();
