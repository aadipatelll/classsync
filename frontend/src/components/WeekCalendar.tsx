import type { Course, Schedule } from "../api";
import { dayName, placeCourses, toMinutes, visibleDays, visibleHours } from "../calendar";

const HOUR_HEIGHT = 52; // px
const TINTS = 6;

/** The same course code always gets the same color. */
function tint(code: string): number {
  let hash = 0;
  for (const char of code) hash = (hash * 31 + char.charCodeAt(0)) % 9973;
  return hash % TINTS;
}

export function WeekCalendar({ schedule, onSelect }: { schedule: Schedule; onSelect: (course: Course) => void }) {
  const { courses, conflicts } = schedule;
  const { from, to } = visibleHours(courses);
  const hours = Array.from({ length: to - from }, (_, i) => from + i);
  const inConflict = new Set(conflicts.flatMap((c) => [c.firstCourseId, c.secondCourseId]));
  const y = (minutes: number) => ((minutes - from * 60) / 60) * HOUR_HEIGHT;

  return (
    <section className="calendar" aria-label="Weekly calendar" tabIndex={0}>
      <div className="hours" aria-hidden="true">
        {hours.map((hour) => (
          <span key={hour} style={{ height: HOUR_HEIGHT }}>
            {hour}:00
          </span>
        ))}
      </div>
      {visibleDays(courses).map((day) => (
        <div key={day} className="day">
          <h2>{dayName(day)}</h2>
          <div
            className="slots"
            style={{ height: hours.length * HOUR_HEIGHT, backgroundSize: `100% ${HOUR_HEIGHT}px` }}
          >
            {placeCourses(courses.filter((course) => course.day === day)).map(({ course, lane, lanes }) => (
              <button
                key={course.id}
                className={`course tint-${tint(course.code)}${inConflict.has(course.id) ? " conflict" : ""}`}
                style={{
                  top: y(toMinutes(course.startTime)),
                  height: Math.max(24, y(toMinutes(course.endTime)) - y(toMinutes(course.startTime)) - 2),
                  left: `${(lane / lanes) * 100}%`,
                  width: `calc(${100 / lanes}% - 3px)`,
                }}
                title={`${course.code} ${course.title}`}
                onClick={() => onSelect(course)}
              >
                <strong>{course.code}</strong>
                <span>
                  {course.startTime}–{course.endTime}
                </span>
                <span>{course.title}</span>
                {course.location && <span>{course.location}</span>}
                {inConflict.has(course.id) && <span className="sr-only">Has a time conflict</span>}
              </button>
            ))}
          </div>
        </div>
      ))}
      {courses.length === 0 && (
        <p className="empty">No courses yet. Add one, or import a CSV below.</p>
      )}
    </section>
  );
}
